package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.HistoricalExamRepository;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropBox;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropResult;
import com.nandhatech.nexusobe.service.QuestionCropperService.CroppedQuestion;
import net.sourceforge.tess4j.Tesseract;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Service
public class HistoricalExamService {

    private static final Logger logger = LoggerFactory.getLogger(HistoricalExamService.class);
    private static final String DEFAULT_TESSDATA = "src/main/resources/tessdata";

    @Value("${app.uploads.dir:./uploads/historical-exams}")
    private String uploadsDir;

    private final CourseRepository courseRepository;
    private final HistoricalExamRepository historicalExamRepository;
    private final HistoricalQuestionRepository historicalQuestionRepository;
    private final ImagePreprocessorService imagePreprocessorService;
    private final QuestionCropperService questionCropperService;
    private final QuestionTaggingService questionTaggingService;
    private final NemotronService nemotronService;
    private final ChromaService chromaService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public HistoricalExamService(CourseRepository courseRepository,
                                 HistoricalExamRepository historicalExamRepository,
                                 HistoricalQuestionRepository historicalQuestionRepository,
                                 ImagePreprocessorService imagePreprocessorService,
                                 QuestionCropperService questionCropperService,
                                 QuestionTaggingService questionTaggingService,
                                 NemotronService nemotronService,
                                 ChromaService chromaService) {
        this.courseRepository = courseRepository;
        this.historicalExamRepository = historicalExamRepository;
        this.historicalQuestionRepository = historicalQuestionRepository;
        this.imagePreprocessorService = imagePreprocessorService;
        this.questionCropperService = questionCropperService;
        this.questionTaggingService = questionTaggingService;
        this.nemotronService = nemotronService;
        this.chromaService = chromaService;
    }

    /**
     * End-to-end ingestion pipeline:
     * PDF/Image -> 200 DPI grayscale + Gaussian background division + deskew
     * -> Tess4J line-level anchor detection & cropping (with multi-page continuation)
     * -> Save cleaned pages & crop PNGs
     * -> Per-crop OCR -> Per-question Ollama CO/Bloom tagging (strictly null if invalid)
     * -> PostgreSQL + ChromaDB
     */
    @Transactional
    public HistoricalExam processAndSaveHistoricalExam(MultipartFile file,
                                                       String courseId,
                                                       Integer inputYear,
                                                       String inputMonth,
                                                       String inputQpCode) throws Exception {

        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new IllegalArgumentException("Course not found with ID: " + courseId));

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file is empty");
        }

        File tempFile = File.createTempFile("exam_upload_", "_" + sanitizeFileName(file.getOriginalFilename()));
        try (FileOutputStream fos = new FileOutputStream(tempFile)) {
            fos.write(file.getBytes());
        }

        List<BufferedImage> cleanedPages;
        CropResult cropResult;
        try {
            cleanedPages = imagePreprocessorService.processDocument(tempFile);
            if (cleanedPages.isEmpty()) {
                throw new RuntimeException("Could not render any pages from the uploaded file.");
            }
            cropResult = questionCropperService.detectAndCrop(cleanedPages, DEFAULT_TESSDATA);
        } finally {
            if (tempFile.exists()) {
                tempFile.delete();
            }
        }

        // Resolve header metadata: explicit form value wins, otherwise OCR header
        HeaderInfo headerInfo = extractHeaderFromOcr(cropResult.headerText);
        int finalYear = (inputYear != null && inputYear > 1900) ? inputYear
                : (headerInfo.examYear != null && headerInfo.examYear > 1900 ? headerInfo.examYear : LocalDate.now().getYear());
        String finalMonth = (inputMonth != null && !inputMonth.trim().isEmpty()) ? inputMonth.trim()
                : (headerInfo.examMonth != null && !headerInfo.examMonth.trim().isEmpty() ? headerInfo.examMonth.trim() : "April/May");
        String finalQpCode = (inputQpCode != null && !inputQpCode.trim().isEmpty()) ? inputQpCode.trim().toUpperCase()
                : (headerInfo.qpCode != null && !headerInfo.qpCode.trim().isEmpty() ? headerInfo.qpCode.trim().toUpperCase() : courseId + "-" + finalYear);

        // Save exam first so we have an ID for the upload directory
        HistoricalExam exam = new HistoricalExam();
        exam.setCourse(course);
        exam.setExamYear(finalYear);
        exam.setExamMonth(finalMonth);
        exam.setQpCode(finalQpCode);
        exam.setPaperCode(finalQpCode);
        exam.setTitle(finalMonth + " " + finalYear + " (" + courseId + ")");
        exam.setRawOcrText(cropResult.headerText);
        exam.setPageCount(cleanedPages.size());
        exam.setNeedsReview(cropResult.needsReview);
        exam.setReviewReason(cropResult.reviewReasons.isEmpty() ? null : String.join("; ", cropResult.reviewReasons));
        exam = historicalExamRepository.save(exam);

        Path examDir = getExamDir(exam.getId());
        Files.createDirectories(examDir);

        // Persist cleaned full-page PNGs for later re-cropping
        for (int p = 0; p < cleanedPages.size(); p++) {
            Path pagePath = resolveSafe(examDir, "page_" + (p + 1) + ".png");
            imagePreprocessorService.savePng(cleanedPages.get(p), pagePath);
        }

        // Prepare syllabus context for per-question CO/Bloom tagging
        List<SyllabusUnit> syllabusUnits = course.getSyllabusUnits() != null ? course.getSyllabusUnits() : Collections.emptyList();
        String syllabusContext = buildSyllabusContext(syllabusUnits);

        Tesseract cropTesseract = new Tesseract();
        cropTesseract.setDatapath(DEFAULT_TESSDATA);
        cropTesseract.setLanguage("eng");
        cropTesseract.setPageSegMode(6); // Assume uniform block of text inside each crop

        List<HistoricalQuestion> savedQuestions = new ArrayList<>();
        StringBuilder fullOcr = new StringBuilder();
        if (cropResult.headerText != null && !cropResult.headerText.isEmpty()) {
            fullOcr.append(cropResult.headerText).append("\n\n");
        }

        for (int qi = 0; qi < cropResult.questions.size(); qi++) {
            CroppedQuestion cq = cropResult.questions.get(qi);

            List<CropBox> persistedBoxes = new ArrayList<>();
            StringBuilder qText = new StringBuilder();

            for (int ci = 0; ci < cq.crops.size(); ci++) {
                CropBox box = cq.crops.get(ci);
                int pageIdx = box.page - 1;
                if (pageIdx < 0 || pageIdx >= cleanedPages.size()) continue;

                BufferedImage subImg = questionCropperService.cropImage(cleanedPages.get(pageIdx), box);
                String fileName = "q_" + qi + "_" + ci + "_" + System.nanoTime() + ".png";
                Path cropPath = resolveSafe(examDir, fileName);
                imagePreprocessorService.savePng(subImg, cropPath);

                persistedBoxes.add(new CropBox(fileName, box.page, box.x, box.y, box.w, box.h));

                try {
                    String ocrPart = cropTesseract.doOCR(subImg);
                    if (ocrPart != null && !ocrPart.trim().isEmpty()) {
                        if (qText.length() > 0) qText.append("\n");
                        qText.append(ocrPart.trim());
                    }
                } catch (Exception e) {
                    logger.warn("Crop OCR failed for Q{} image {}: {}", cq.questionNumber, ci, e.getMessage());
                }
            }

            String finalText = qText.toString().trim();
            if (!finalText.isEmpty()) {
                fullOcr.append(cq.questionNumber).append(": ").append(finalText).append("\n");
            }

            // Tag Bloom (verb rules first, Ollama only if no verb matches) & CO (Ollama + keyword overlap)
            QuestionTaggingService.TagOutcome outcome = questionTaggingService.tagQuestion(course, finalText);

            HistoricalQuestion hq = new HistoricalQuestion();
            hq.setHistoricalExam(exam);
            hq.setQuestionNumber(cq.questionNumber);
            hq.setText(finalText.isEmpty() ? "" : finalText);
            hq.setPart(cq.part != null ? cq.part : "A");
            hq.setSubChoice(cq.subChoice);
            hq.setMarks(cq.marks);
            hq.setCo(outcome.co);
            hq.setBloomLevel(outcome.bloomLevel);
            hq.setTagStatus("SUGGESTED");
            hq.setCropsJson(objectMapper.writeValueAsString(persistedBoxes));

            boolean qReview = cq.needsReview || outcome.flagged;
            List<String> qReasons = new ArrayList<>(cq.reviewReasons);
            qReasons.addAll(outcome.flagReasons);
            hq.setNeedsReview(qReview);
            hq.setReviewReason(qReasons.isEmpty() ? null : String.join("; ", qReasons));

            savedQuestions.add(hq);
        }

        exam.setRawOcrText(fullOcr.toString().trim());
        exam.setQuestions(savedQuestions);
        HistoricalExam savedExam = historicalExamRepository.save(exam);

        // Push to ChromaDB (non-fatal if offline)
        try {
            chromaService.upsertQuestions(courseId, finalYear, savedExam.getQuestions());
        } catch (Exception ex) {
            logger.warn("ChromaDB push skipped: {}", ex.getMessage());
        }

        return savedExam;
    }

    public List<HistoricalExam> getHistoricalExamsByCourse(String courseId) {
        List<HistoricalExam> exams = historicalExamRepository.findByCourse_CourseIdOrderByExamYearDescExamMonthDesc(courseId);
        for (HistoricalExam exam : exams) {
            sortExamQuestions(exam);
        }
        return exams;
    }

    public HistoricalExam getHistoricalExamById(Long id) {
        HistoricalExam exam = historicalExamRepository.findById(id).orElse(null);
        if (exam != null) {
            sortExamQuestions(exam);
        }
        return exam;
    }

    private void sortExamQuestions(HistoricalExam exam) {
        if (exam == null || exam.getQuestions() == null) return;
        exam.getQuestions().sort((a, b) -> {
            int pa = partRank(a.getPart());
            int pb = partRank(b.getPart());
            if (pa != pb) return Integer.compare(pa, pb);

            String naStr = a.getQuestionNumber() != null ? a.getQuestionNumber().trim() : "";
            String nbStr = b.getQuestionNumber() != null ? b.getQuestionNumber().trim() : "";
            int na = parseLeadingInt(naStr);
            int nb = parseLeadingInt(nbStr);
            if (na != nb) return Integer.compare(na, nb);

            int strCmp = naStr.compareToIgnoreCase(nbStr);
            if (strCmp != 0) return strCmp;

            String sa = a.getSubChoice() != null ? a.getSubChoice().trim().toLowerCase() : "";
            String sb = b.getSubChoice() != null ? b.getSubChoice().trim().toLowerCase() : "";
            int subCmp = sa.compareTo(sb);
            if (subCmp != 0) return subCmp;

            long ia = a.getId() != null ? a.getId() : Long.MAX_VALUE;
            long ib = b.getId() != null ? b.getId() : Long.MAX_VALUE;
            return Long.compare(ia, ib);
        });
    }

    private int partRank(String part) {
        if (part == null) return 3;
        return switch (part.trim().toUpperCase()) {
            case "A" -> 0;
            case "B" -> 1;
            case "C" -> 2;
            default -> 3;
        };
    }

    private int parseLeadingInt(String s) {
        if (s == null || s.isBlank()) return Integer.MAX_VALUE;
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c)) digits.append(c);
            else break;
        }
        if (digits.length() == 0) return Integer.MAX_VALUE;
        try {
            return Integer.parseInt(digits.toString());
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    /**
     * Deletes an exam from PostgreSQL, removes its upload directory (cleaned pages & crops),
     * and deletes its vectors from ChromaDB (non-fatal if ChromaDB is offline).
     */
    @Transactional
    public void deleteHistoricalExam(Long id) {
        HistoricalExam exam = historicalExamRepository.findById(id).orElse(null);
        if (exam != null) {
            List<Long> qIds = new ArrayList<>();
            if (exam.getQuestions() != null) {
                for (HistoricalQuestion q : exam.getQuestions()) {
                    if (q.getId() != null) qIds.add(q.getId());
                }
            }
            chromaService.deleteQuestions(qIds);
            historicalExamRepository.delete(exam);
            deleteDirectoryQuietly(getExamDir(id));
        } else {
            historicalExamRepository.deleteById(id);
            deleteDirectoryQuietly(getExamDir(id));
        }
    }

    /**
     * Loads a question's crop PNG at index with path traversal protection.
     */
    public byte[] loadQuestionCropImage(Long questionId, int index) throws IOException {
        HistoricalQuestion q = historicalQuestionRepository.findById(questionId)
                .orElseThrow(() -> new NoSuchElementException("Question not found: " + questionId));
        List<CropBox> boxes = parseCropsJson(q.getCropsJson());
        if (index < 0 || index >= boxes.size()) {
            throw new NoSuchElementException("Crop image index out of range: " + index);
        }
        String fileName = boxes.get(index).file;
        if (fileName == null || fileName.isBlank()) {
            throw new NoSuchElementException("Crop file missing at index: " + index);
        }
        Path examDir = getExamDir(q.getHistoricalExam().getId());
        Path filePath = resolveSafe(examDir, fileName);
        if (!Files.exists(filePath)) {
            throw new NoSuchElementException("Crop image file not found on disk: " + fileName);
        }
        return Files.readAllBytes(filePath);
    }

    /**
     * Loads a cleaned full page PNG (1-based pageNumber) with path traversal protection.
     */
    public byte[] loadCleanedPageImage(Long examId, int pageNumber) throws IOException {
        if (pageNumber < 1) {
            throw new IllegalArgumentException("Page number must be >= 1");
        }
        Path examDir = getExamDir(examId);
        Path pagePath = resolveSafe(examDir, "page_" + pageNumber + ".png");
        if (!Files.exists(pagePath)) {
            throw new NoSuchElementException("Cleaned page image not found: page_" + pageNumber + ".png");
        }
        return Files.readAllBytes(pagePath);
    }

    /**
     * Replaces a question's crop boxes, regenerates PNGs from the saved cleaned page images,
     * re-runs OCR on each new crop, updates cropsJson and text, and persists.
     */
    @Transactional
    public HistoricalQuestion updateQuestionCrops(Long questionId, List<CropBox> newBoxes) throws IOException {
        HistoricalQuestion q = historicalQuestionRepository.findById(questionId)
                .orElseThrow(() -> new NoSuchElementException("Question not found: " + questionId));
        Long examId = q.getHistoricalExam().getId();
        Path examDir = getExamDir(examId);
        Files.createDirectories(examDir);

        // Delete old crop PNGs
        List<CropBox> oldBoxes = parseCropsJson(q.getCropsJson());
        for (CropBox old : oldBoxes) {
            if (old.file != null && !old.file.isBlank()) {
                try {
                    Files.deleteIfExists(resolveSafe(examDir, old.file));
                } catch (Exception ignored) {}
            }
        }

        List<CropBox> savedBoxes = new ArrayList<>();
        StringBuilder newText = new StringBuilder();

        Tesseract cropTesseract = new Tesseract();
        cropTesseract.setDatapath(DEFAULT_TESSDATA);
        cropTesseract.setLanguage("eng");
        cropTesseract.setPageSegMode(6);

        if (newBoxes != null) {
            for (int i = 0; i < newBoxes.size(); i++) {
                CropBox box = newBoxes.get(i);
                if (box.page < 1) {
                    throw new IllegalArgumentException("Invalid page number in crop box: " + box.page);
                }
                Path pagePath = resolveSafe(examDir, "page_" + box.page + ".png");
                if (!Files.exists(pagePath)) {
                    throw new NoSuchElementException("Cleaned page not found for re-cropping: page " + box.page);
                }
                BufferedImage pageImg = imagePreprocessorService.loadPng(pagePath);
                BufferedImage subImg = questionCropperService.cropImage(pageImg, box);

                String fileName = "q_" + q.getId() + "_" + i + "_" + System.nanoTime() + ".png";
                Path outPath = resolveSafe(examDir, fileName);
                imagePreprocessorService.savePng(subImg, outPath);

                CropBox saved = new CropBox(
                        fileName,
                        box.page,
                        Math.max(0, box.x),
                        Math.max(0, box.y),
                        Math.max(1, box.w),
                        Math.max(1, box.h)
                );
                savedBoxes.add(saved);

                try {
                    String ocr = cropTesseract.doOCR(subImg);
                    if (ocr != null && !ocr.trim().isEmpty()) {
                        if (newText.length() > 0) newText.append("\n");
                        newText.append(ocr.trim());
                    }
                } catch (Exception e) {
                    logger.warn("Re-crop OCR failed for Q{} box {}: {}", q.getQuestionNumber(), i, e.getMessage());
                }
            }
        }

        q.setCropsJson(objectMapper.writeValueAsString(savedBoxes));
        q.setText(newText.toString().trim());
        HistoricalQuestion saved = historicalQuestionRepository.save(q);
        return saved;
    }

    /**
     * Updates a question's editable metadata (numbering, part, subChoice, marks, CO, Bloom, review flags).
     */
    @Transactional
    public HistoricalQuestion updateQuestionMeta(Long questionId,
                                                 String questionNumber,
                                                 String part,
                                                 String subChoice,
                                                 Integer marks,
                                                 String co,
                                                 String bloomLevel,
                                                 Boolean needsReview,
                                                 String reviewReason,
                                                 String tagStatus) {
        HistoricalQuestion q = historicalQuestionRepository.findById(questionId)
                .orElseThrow(() -> new NoSuchElementException("Question not found: " + questionId));
        if (questionNumber != null) q.setQuestionNumber(questionNumber.trim());
        if (part != null && !part.isBlank()) q.setPart(part.trim().toUpperCase());
        if (subChoice != null) q.setSubChoice(subChoice.isBlank() ? null : subChoice.trim().toLowerCase());
        if (marks != null) q.setMarks(marks > 0 ? marks : null);
        // Allow explicitly clearing CO / Bloom to null
        if (co != null) q.setCo(co.isBlank() ? null : co.trim().toUpperCase());
        if (bloomLevel != null) q.setBloomLevel(bloomLevel.isBlank() ? null : bloomLevel.trim().toUpperCase());
        if (needsReview != null) q.setNeedsReview(needsReview);
        if (reviewReason != null) q.setReviewReason(reviewReason.isBlank() ? null : reviewReason.trim());
        if (tagStatus != null && !tagStatus.isBlank()) q.setTagStatus(tagStatus.trim().toUpperCase());
        HistoricalQuestion saved = historicalQuestionRepository.save(q);
        HistoricalExam parent = saved.getHistoricalExam();
        if (parent != null && parent.getCourse() != null) {
            chromaService.upsertQuestions(parent.getCourse().getCourseId(), parent.getExamYear(), List.of(saved));
        }
        return saved;
    }

    /**
     * Adds a new question with initial crop boxes to an existing historical exam.
     */
    @Transactional
    public HistoricalQuestion addQuestion(Long examId,
                                          String questionNumber,
                                          String part,
                                          String subChoice,
                                          Integer marks,
                                          String co,
                                          String bloomLevel,
                                          List<CropBox> boxes) throws IOException {
        HistoricalExam exam = historicalExamRepository.findById(examId)
                .orElseThrow(() -> new NoSuchElementException("Historical exam not found: " + examId));
        HistoricalQuestion q = new HistoricalQuestion();
        q.setHistoricalExam(exam);
        q.setQuestionNumber(questionNumber != null && !questionNumber.isBlank() ? questionNumber.trim() : "NEW");
        q.setPart(part != null && !part.isBlank() ? part.trim().toUpperCase() : "A");
        q.setSubChoice(subChoice != null && !subChoice.isBlank() ? subChoice.trim().toLowerCase() : null);
        q.setMarks(marks != null && marks > 0 ? marks : null);
        q.setCo(co != null && !co.isBlank() ? co.trim().toUpperCase() : null);
        q.setBloomLevel(bloomLevel != null && !bloomLevel.isBlank() ? bloomLevel.trim().toUpperCase() : null);
        q.setText("");
        q.setCropsJson("[]");
        q = historicalQuestionRepository.save(q);
        if (boxes != null && !boxes.isEmpty()) {
            q = updateQuestionCrops(q.getId(), boxes);
        }
        return q;
    }

    /**
     * Deletes a single question, its crop PNGs, and its ChromaDB vector.
     */
    @Transactional
    public void deleteQuestion(Long questionId) {
        HistoricalQuestion q = historicalQuestionRepository.findById(questionId)
                .orElseThrow(() -> new NoSuchElementException("Question not found: " + questionId));
        Path examDir = getExamDir(q.getHistoricalExam().getId());
        for (CropBox box : parseCropsJson(q.getCropsJson())) {
            if (box.file != null && !box.file.isBlank()) {
                try {
                    Files.deleteIfExists(resolveSafe(examDir, box.file));
                } catch (Exception ignored) {}
            }
        }
        chromaService.deleteQuestions(List.of(questionId));
        HistoricalExam exam = q.getHistoricalExam();
        exam.getQuestions().remove(q);
        historicalQuestionRepository.delete(q);
    }

    /**
     * Merges sourceQuestion's crops and text into targetQuestion, then deletes sourceQuestion.
     */
    @Transactional
    public HistoricalQuestion mergeQuestions(Long targetQuestionId, Long sourceQuestionId) throws IOException {
        if (Objects.equals(targetQuestionId, sourceQuestionId)) {
            throw new IllegalArgumentException("Cannot merge a question with itself.");
        }
        HistoricalQuestion target = historicalQuestionRepository.findById(targetQuestionId)
                .orElseThrow(() -> new NoSuchElementException("Target question not found: " + targetQuestionId));
        HistoricalQuestion source = historicalQuestionRepository.findById(sourceQuestionId)
                .orElseThrow(() -> new NoSuchElementException("Source question not found: " + sourceQuestionId));
        if (!Objects.equals(target.getHistoricalExam().getId(), source.getHistoricalExam().getId())) {
            throw new IllegalArgumentException("Questions must belong to the same exam.");
        }

        List<CropBox> combined = new ArrayList<>(parseCropsJson(target.getCropsJson()));
        combined.addAll(parseCropsJson(source.getCropsJson()));
        target.setCropsJson(objectMapper.writeValueAsString(combined));

        String tText = target.getText() != null ? target.getText().trim() : "";
        String sText = source.getText() != null ? source.getText().trim() : "";
        String mergedText = (tText.isEmpty() ? sText : (sText.isEmpty() ? tText : tText + "\n" + sText));
        target.setText(mergedText);

        historicalQuestionRepository.save(target);
        chromaService.deleteQuestions(List.of(sourceQuestionId));
        source.getHistoricalExam().getQuestions().remove(source);
        historicalQuestionRepository.delete(source);

        return target;
    }

    /**
     * Re-tags all non-CONFIRMED questions in an existing exam without re-uploading.
     * CONFIRMED questions are strictly left untouched.
     */
    @Transactional
    public HistoricalExam retagExam(Long examId) {
        HistoricalExam exam = historicalExamRepository.findById(examId)
                .orElseThrow(() -> new NoSuchElementException("Historical exam not found: " + examId));
        Course course = exam.getCourse();
        List<String> examReasons = new ArrayList<>();
        boolean examFlag = false;

        for (HistoricalQuestion q : exam.getQuestions()) {
            if ("CONFIRMED".equalsIgnoreCase(q.getTagStatus())) {
                continue; // Never overwrite confirmed values
            }
            QuestionTaggingService.TagOutcome outcome = questionTaggingService.tagQuestion(course, q.getText());
            q.setCo(outcome.co);
            q.setBloomLevel(outcome.bloomLevel);
            q.setTagStatus("SUGGESTED");
            q.setNeedsReview(outcome.flagged);
            q.setReviewReason(outcome.flagReasons.isEmpty() ? null : String.join("; ", outcome.flagReasons));
            if (outcome.flagged) {
                examFlag = true;
                examReasons.add("Q" + q.getQuestionNumber() + ": " + String.join("; ", outcome.flagReasons));
            }
        }

        exam.setNeedsReview(examFlag);
        exam.setReviewReason(examReasons.isEmpty() ? null : String.join(" | ", examReasons));
        HistoricalExam saved = historicalExamRepository.save(exam);
        if (saved.getCourse() != null) {
            chromaService.upsertQuestions(saved.getCourse().getCourseId(), saved.getExamYear(), saved.getQuestions());
        }
        return saved;
    }

    /**
     * Marks all questions in an exam as CONFIRMED, clears review flags, and syncs CONFIRMED status to ChromaDB.
     */
    @Transactional
    public HistoricalExam confirmAllTags(Long examId) {
        HistoricalExam exam = historicalExamRepository.findById(examId)
                .orElseThrow(() -> new NoSuchElementException("Historical exam not found: " + examId));
        for (HistoricalQuestion q : exam.getQuestions()) {
            q.setTagStatus("CONFIRMED");
            q.setNeedsReview(false);
            q.setReviewReason(null);
        }
        exam.setNeedsReview(false);
        exam.setReviewReason(null);
        HistoricalExam saved = historicalExamRepository.save(exam);
        if (saved.getCourse() != null) {
            chromaService.upsertQuestions(saved.getCourse().getCourseId(), saved.getExamYear(), saved.getQuestions());
        }
        return saved;
    }

    /**
     * Marks an exam's needsReview flag (e.g., cleared after admin review).
     */
    @Transactional
    public HistoricalExam updateExamReviewStatus(Long examId, boolean needsReview, String reviewReason) {
        HistoricalExam exam = historicalExamRepository.findById(examId)
                .orElseThrow(() -> new NoSuchElementException("Historical exam not found: " + examId));
        exam.setNeedsReview(needsReview);
        exam.setReviewReason(reviewReason != null && !reviewReason.isBlank() ? reviewReason.trim() : null);
        return historicalExamRepository.save(exam);
    }

    private TagResult tagQuestionWithLlm(Course course, String syllabusContext, int unitCount,
                                         String part, Integer marks, String questionText) {
        TagResult res = new TagResult();
        if (questionText == null || questionText.isBlank()) {
            return res; // Keep null
        }

        String maxCo = String.valueOf(Math.max(5, unitCount));
        String prompt = "You are an Outcome-Based Education (OBE) expert.\n" +
                "Given the course syllabus units and ONE exam question below, return ONLY a valid JSON object " +
                "with keys \"co\" (CO1..CO" + maxCo + ") and \"bloomLevel\" (K1..K6). " +
                "Do not include markdown fences or explanations. If unsure, use null.\n\n" +
                "COURSE: " + course.getCourseId() + " - " + course.getCourseName() + "\n" +
                "SYLLABUS UNITS:\n" + syllabusContext + "\n" +
                "PART: " + (part != null ? part : "") + " | MARKS: " + (marks != null ? marks : "") + "\n" +
                "QUESTION:\n" + questionText + "\n\n" +
                "OUTPUT FORMAT: {\"co\":\"CO1\",\"bloomLevel\":\"K2\"}";

        try {
            String raw = nemotronService.generateExamContent(prompt);
            if (raw == null || raw.isBlank() || raw.startsWith("Error generating") || raw.startsWith("Failed to generate")) {
                return res;
            }
            String cleaned = raw.trim()
                    .replaceAll("(?s)```json\\s*(.*?)\\s*```", "$1")
                    .replaceAll("(?s)```\\s*(.*?)\\s*```", "$1")
                    .trim();
            int start = cleaned.indexOf('{');
            int end = cleaned.lastIndexOf('}');
            if (start == -1 || end <= start) {
                return res;
            }
            JsonNode node = objectMapper.readTree(cleaned.substring(start, end + 1));

            if (node.has("co") && !node.get("co").isNull()) {
                String coVal = node.get("co").asText().trim().toUpperCase();
                if (coVal.matches("CO[1-" + maxCo + "]")) {
                    res.co = coVal;
                }
            }
            if (node.has("bloomLevel") && !node.get("bloomLevel").isNull()) {
                String bl = node.get("bloomLevel").asText().trim().toUpperCase();
                if (bl.matches("K[1-6]")) {
                    res.bloomLevel = bl;
                }
            } else if (node.has("bloom") && !node.get("bloom").isNull()) {
                String bl = node.get("bloom").asText().trim().toUpperCase();
                if (bl.matches("K[1-6]")) {
                    res.bloomLevel = bl;
                }
            }
        } catch (Exception e) {
            logger.warn("Per-question LLM tagging failed (storing null): {}", e.getMessage());
        }
        return res;
    }

    private String buildSyllabusContext(List<SyllabusUnit> units) {
        if (units == null || units.isEmpty()) {
            return "(No syllabus units configured for this course.)";
        }
        StringBuilder sb = new StringBuilder();
        units.stream()
                .sorted(Comparator.comparingInt(u -> u.getUnitNumber() != null ? u.getUnitNumber() : 0))
                .forEach(u -> {
                    sb.append("Unit ").append(u.getUnitNumber()).append(" (CO").append(u.getUnitNumber()).append("): ")
                            .append(u.getUnitTitle()).append(" - ");
                    String c = u.getContent() != null ? u.getContent().replaceAll("\\s+", " ").trim() : "";
                    if (c.length() > 350) c = c.substring(0, 350) + "...";
                    sb.append(c).append("\n");
                });
        return sb.toString();
    }

    private HeaderInfo extractHeaderFromOcr(String headerText) {
        HeaderInfo info = new HeaderInfo();
        if (headerText == null || headerText.isBlank()) return info;

        String upper = headerText.toUpperCase();

        Matcher ym = Pattern.compile("\\b(20\\d{2})\\b").matcher(upper);
        if (ym.find()) {
            try {
                info.examYear = Integer.parseInt(ym.group(1));
            } catch (NumberFormatException ignored) {}
        }

        if (upper.contains("NOVEMBER") || upper.contains("DECEMBER") || upper.contains("NOV/DEC") || upper.contains("NOV")) {
            info.examMonth = "Nov/Dec";
        } else if (upper.contains("APRIL") || upper.contains("MAY") || upper.contains("APR/MAY") || upper.contains("APR")) {
            info.examMonth = "April/May";
        } else if (upper.contains("JANUARY") || upper.contains("FEBRUARY") || upper.contains("JAN/FEB") || upper.contains("JAN")) {
            info.examMonth = "Jan/Feb";
        }

        Matcher structuredCode = Pattern.compile("\\b([A-Z0-9]+-(?:CAT1|CAT2|ESE)-[A-Z]{3}\\d{2}-\\d{2,3})\\b", Pattern.CASE_INSENSITIVE).matcher(headerText);
        if (structuredCode.find()) {
            info.qpCode = structuredCode.group(1).trim().toUpperCase();
        } else {
            Matcher qm = Pattern.compile("(?:QUESTION\\s*PAPER\\s*CODE|QP\\s*CODE|Q\\.P\\.|CODE)\\s*[:\\-]?\\s*([A-Z0-9\\-]{4,40})", Pattern.CASE_INSENSITIVE).matcher(headerText);
            if (qm.find()) {
                info.qpCode = qm.group(1).trim().toUpperCase();
            }
        }
        return info;
    }

    private List<CropBox> parseCropsJson(String cropsJson) {
        if (cropsJson == null || cropsJson.isBlank()) return new ArrayList<>();
        try {
            return objectMapper.readValue(cropsJson, new TypeReference<List<CropBox>>() {});
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public Path getUploadsRoot() {
        return Paths.get(uploadsDir).toAbsolutePath().normalize();
    }

    public Path getExamDir(Long examId) {
        if (examId == null) {
            throw new IllegalArgumentException("Exam ID is required");
        }
        Path root = getUploadsRoot();
        Path examDir = root.resolve("exam_" + examId).normalize();
        if (!examDir.startsWith(root)) {
            throw new SecurityException("Invalid exam directory path.");
        }
        return examDir;
    }

    public Path resolveSafe(Path baseDir, String fileName) {
        if (fileName == null || fileName.isBlank() || fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            throw new SecurityException("Invalid file name (path traversal blocked): " + fileName);
        }
        Path normalizedBase = baseDir.toAbsolutePath().normalize();
        Path target = normalizedBase.resolve(fileName).normalize();
        if (!target.startsWith(normalizedBase)) {
            throw new SecurityException("Path traversal blocked: " + fileName);
        }
        return target;
    }

    private String sanitizeFileName(String original) {
        if (original == null || original.isBlank()) return "upload.pdf";
        return original.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void deleteDirectoryQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) return;
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    logger.warn("Could not delete {}: {}", p, e.getMessage());
                }
            });
        } catch (IOException e) {
            logger.warn("Could not walk directory {}: {}", dir, e.getMessage());
        }
    }

    private static class HeaderInfo {
        Integer examYear;
        String examMonth;
        String qpCode;
    }

    private static class TagResult {
        String co = null;
        String bloomLevel = null;
    }
}
