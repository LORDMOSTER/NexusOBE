package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.HistoricalUploadResponse;
import com.nandhatech.nexusobe.dto.HistoricalUploadResponse.UploadWarning;
import com.nandhatech.nexusobe.model.ArchiveJob;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveSource;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.model.HistoricalQuestion.MarksSource;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.repository.ArchiveJobRepository;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import com.nandhatech.nexusobe.repository.HistoricalExamRepository;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropBox;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropResult;
import com.nandhatech.nexusobe.service.QuestionCropperService.CroppedQuestion;
import jakarta.annotation.PostConstruct;
import net.sourceforge.tess4j.Tesseract;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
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
    private final PaperStructureParser paperStructureParser;
    private final NemotronService nemotronService;
    private final ChromaService chromaService;
    private final PlatformTransactionManager transactionManager;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, UploadProgress> uploadProgressMap = new ConcurrentHashMap<>();

    @Autowired(required = false)
    private ArchiveJobRepository archiveJobRepository;

    @Autowired(required = false)
    private FacultyRepository facultyRepository;

    @Autowired(required = false)
    private ArchiveIngestionService archiveIngestionService;

    public static class UploadProgress {
        public String uploadId;
        public int percent;
        public String stage;
        public String detail;
        public int completedQuestions;
        public int totalQuestions;
        public boolean done;
        public String error;
        public long updatedAt = System.currentTimeMillis();
    }

    @Autowired
    public HistoricalExamService(CourseRepository courseRepository,
                                 HistoricalExamRepository historicalExamRepository,
                                 HistoricalQuestionRepository historicalQuestionRepository,
                                 ImagePreprocessorService imagePreprocessorService,
                                 QuestionCropperService questionCropperService,
                                 QuestionTaggingService questionTaggingService,
                                 PaperStructureParser paperStructureParser,
                                 NemotronService nemotronService,
                                 ChromaService chromaService,
                                 @Autowired(required = false) PlatformTransactionManager transactionManager,
                                 @Autowired(required = false) JdbcTemplate jdbcTemplate) {
        this.courseRepository = courseRepository;
        this.historicalExamRepository = historicalExamRepository;
        this.historicalQuestionRepository = historicalQuestionRepository;
        this.imagePreprocessorService = imagePreprocessorService;
        this.questionCropperService = questionCropperService;
        this.questionTaggingService = questionTaggingService;
        this.paperStructureParser = paperStructureParser != null ? paperStructureParser : new PaperStructureParser();
        this.nemotronService = nemotronService;
        this.chromaService = chromaService;
        this.transactionManager = transactionManager;
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Convenience constructor for unit tests without Spring TX/JDBC. */
    public HistoricalExamService(CourseRepository courseRepository,
                                 HistoricalExamRepository historicalExamRepository,
                                 HistoricalQuestionRepository historicalQuestionRepository,
                                 ImagePreprocessorService imagePreprocessorService,
                                 QuestionCropperService questionCropperService,
                                 QuestionTaggingService questionTaggingService,
                                 NemotronService nemotronService,
                                 ChromaService chromaService) {
        this(courseRepository, historicalExamRepository, historicalQuestionRepository,
                imagePreprocessorService, questionCropperService, questionTaggingService,
                new PaperStructureParser(), nemotronService, chromaService, null, null);
    }

    @PostConstruct
    public void ensureNullableMarksColumn() {
        if (jdbcTemplate == null) return;
        try {
            jdbcTemplate.execute("ALTER TABLE historical_questions ALTER COLUMN marks DROP NOT NULL");
        } catch (Exception ignored) {
            // Table may not exist yet or column is already nullable
        }
    }

    /**
     * Backward-compatible wrapper returning the saved HistoricalExam entity.
     */
    public HistoricalExam processAndSaveHistoricalExam(MultipartFile file,
                                                       String courseId,
                                                       Integer inputYear,
                                                       String inputMonth,
                                                       String inputQpCode) throws Exception {
        HistoricalUploadResponse resp = processAndSaveHistoricalExamWithSummary(
                file, courseId, inputYear, inputMonth, inputQpCode);
        return historicalExamRepository.findById(resp.examId).orElse(null);
    }

    public HistoricalUploadResponse processAndSaveHistoricalExamWithSummary(MultipartFile file,
                                                                            String courseId,
                                                                            Integer inputYear,
                                                                            String inputMonth,
                                                                            String inputQpCode) throws Exception {
        return processAndSaveHistoricalExamWithSummary(file, courseId, inputYear, inputMonth, inputQpCode, null);
    }

    public UploadProgress getUploadProgress(String uploadId) {
        if (uploadId == null || uploadId.isBlank()) {
            UploadProgress empty = new UploadProgress();
            empty.percent = 0;
            empty.stage = "Waiting";
            empty.detail = "Preparing upload...";
            return empty;
        }
        // Evict stale entries older than 15 minutes
        long cutoff = System.currentTimeMillis() - (15 * 60 * 1000L);
        uploadProgressMap.entrySet().removeIf(e -> e.getValue().updatedAt < cutoff);
        UploadProgress p = uploadProgressMap.get(uploadId);
        if (p == null) {
            p = new UploadProgress();
            p.uploadId = uploadId;
            p.percent = 5;
            p.stage = "Starting";
            p.detail = "Initializing document ingestion...";
        }
        return p;
    }

    private void updateProgress(String uploadId, int percent, String stage, String detail,
                                int completedQ, int totalQ, boolean done, String error) {
        if (uploadId == null || uploadId.isBlank()) return;
        UploadProgress p = new UploadProgress();
        p.uploadId = uploadId;
        p.percent = Math.max(0, Math.min(100, percent));
        p.stage = stage;
        p.detail = detail;
        p.completedQuestions = completedQ;
        p.totalQuestions = totalQ;
        p.done = done;
        p.error = error;
        p.updatedAt = System.currentTimeMillis();
        uploadProgressMap.put(uploadId, p);
    }

    /**
     * Hardened end-to-end ingestion pipeline:
     * 1. Preprocess document (200 DPI grayscale + Gaussian blur division + deskew)
     * 2. Parse dynamic paper structure + crop questions (strict "(b)" after OR rule + PSM-6 gap recovery)
     * 3. Per-crop OCR + Bloom/CO tagging (English verbs + confidence flags)
     * 4. Persist each question inside its own REQUIRES_NEW transaction so one bad row never fails the upload
     * 5. Log stage timings at INFO without logging full question text
     */
    public HistoricalUploadResponse processAndSaveHistoricalExamWithSummary(MultipartFile file,
                                                                            String courseId,
                                                                            Integer inputYear,
                                                                            String inputMonth,
                                                                            String inputQpCode,
                                                                            String uploadId) throws Exception {
        long tStart = System.nanoTime();
        updateProgress(uploadId, 6, "Preprocessing", "Validating course and rendering PDF pages at 200 DPI...", 0, 0, false, null);

        try {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new IllegalArgumentException("Course not found with ID: " + courseId));

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file is empty.");
        }

        File tempFile = File.createTempFile("exam_upload_", "_" + sanitizeFileName(file.getOriginalFilename()));
        try (FileOutputStream fos = new FileOutputStream(tempFile)) {
            fos.write(file.getBytes());
        }

        List<BufferedImage> cleanedPages;
        CropResult cropResult;
        long preprocessMs;
        long cropMs;
        try {
            long tPre = System.nanoTime();
            updateProgress(uploadId, 10, "Preprocessing", "Cleaning scan background & deskewing pages...", 0, 0, false, null);
            cleanedPages = imagePreprocessorService.processDocument(tempFile);
            preprocessMs = (System.nanoTime() - tPre) / 1_000_000;
            if (cleanedPages.isEmpty()) {
                throw new IllegalArgumentException("Could not render any pages from the uploaded file.");
            }
            long tCrop = System.nanoTime();
            updateProgress(uploadId, 22, "Cropping", "Scanning layout & detecting questions across " + cleanedPages.size() + " page(s)...", 0, 0, false, null);
            cropResult = questionCropperService.detectAndCrop(cleanedPages, DEFAULT_TESSDATA);
            cropMs = (System.nanoTime() - tCrop) / 1_000_000;
        } finally {
            if (tempFile.exists()) {
                tempFile.delete();
            }
        }

        int detectedTotal = cropResult.questions != null ? cropResult.questions.size() : 0;
        updateProgress(uploadId, 34, "Cropping", "Saving cleaned pages (" + detectedTotal + " question slots detected)...", 0, detectedTotal, false, null);

        // Resolve header metadata: explicit form value wins, otherwise OCR header
        HeaderInfo headerInfo = extractHeaderFromOcr(cropResult.headerText);
        int finalYear = (inputYear != null && inputYear > 1900) ? inputYear
                : (headerInfo.examYear != null && headerInfo.examYear > 1900 ? headerInfo.examYear : LocalDate.now().getYear());
        String finalMonth = (inputMonth != null && !inputMonth.trim().isEmpty()) ? inputMonth.trim()
                : (headerInfo.examMonth != null && !headerInfo.examMonth.trim().isEmpty() ? headerInfo.examMonth.trim() : "April/May");
        String finalQpCode = (inputQpCode != null && !inputQpCode.trim().isEmpty()) ? inputQpCode.trim().toUpperCase()
                : (headerInfo.qpCode != null && !headerInfo.qpCode.trim().isEmpty() ? headerInfo.qpCode.trim().toUpperCase() : courseId + "-" + finalYear);

        // Create parent HistoricalExam in its own transaction so upload directory and per-question TXs have a valid FK
        final OffsetDateTime visibleNow = OffsetDateTime.now(ZoneId.of("Asia/Kolkata"));
        HistoricalExam examSeed = new HistoricalExam();
        examSeed.setCourse(course);
        examSeed.setExamYear(finalYear);
        examSeed.setExamMonth(finalMonth);
        examSeed.setQpCode(finalQpCode);
        examSeed.setPaperCode(finalQpCode);
        examSeed.setTitle(finalMonth + " " + finalYear + " (" + courseId + ")");
        examSeed.setRawOcrText(cropResult.headerText);
        examSeed.setPageCount(cleanedPages.size());
        examSeed.setNeedsReview(cropResult.needsReview);
        examSeed.setReviewReason(cropResult.reviewReasons.isEmpty() ? null : String.join("; ", cropResult.reviewReasons));
        examSeed.setSource(ArchiveSource.UPLOADED);
        examSeed.setArchiveStatus(ArchiveStatus.ACTIVE);
        examSeed.setVisibleFrom(visibleNow);
        HistoricalExam savedExamHeader = runInNewTransaction(() -> historicalExamRepository.save(examSeed));
        final Long examId = savedExamHeader.getId();

        Path examDir = getExamDir(examId);
        Files.createDirectories(examDir);

        for (int p = 0; p < cleanedPages.size(); p++) {
            Path pagePath = resolveSafe(examDir, "page_" + (p + 1) + ".png");
            imagePreprocessorService.savePng(cleanedPages.get(p), pagePath);
        }

        // Thread-safe per-call Tess4J instance for crop OCR
        Tesseract cropTesseract = new Tesseract();
        cropTesseract.setDatapath(DEFAULT_TESSDATA);
        cropTesseract.setLanguage("eng");
        cropTesseract.setPageSegMode(6);

        long tSaveStart = System.nanoTime();
        List<HistoricalQuestion> persistedQuestions = new ArrayList<>();
        List<UploadWarning> warnings = new ArrayList<>();
        int questionsSaved = 0;
        int questionsFlagged = 0;
        List<String> examReasonSummaries = new ArrayList<>(cropResult.reviewReasons);

        StringBuilder fullOcr = new StringBuilder();
        if (cropResult.headerText != null && !cropResult.headerText.isEmpty()) {
            fullOcr.append(cropResult.headerText).append("\n\n");
        }
        Map<Integer, String> savedGroupJsonCache = new HashMap<>();

        for (int qi = 0; qi < cropResult.questions.size(); qi++) {
            CroppedQuestion cq = cropResult.questions.get(qi);
            int qPct = 35 + (int) Math.round(((qi + 1) * 55.0) / Math.max(1, detectedTotal));
            updateProgress(uploadId, Math.min(90, qPct), "OCR & AI Tagging",
                    "Processing Q" + cq.questionNumber + " (" + (qi + 1) + " of " + detectedTotal + "): Crop OCR & Bloom/CO tagging...",
                    qi, detectedTotal, false, null);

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
                    logger.warn("Crop OCR failed for exam {} Q{} box {}", examId, cq.questionNumber, ci);
                }
            }

            String finalText = qText.toString().trim();
            if (!finalText.isEmpty()) {
                fullOcr.append(cq.questionNumber).append(": ").append(finalText).append("\n");
            }

            // Marks resolution precedence: HEADING -> TOTAL_LINE -> INLINE -> MISSING
            Integer resolvedMarks = cq.marks;
            MarksSource resolvedSource = cq.marksSource != null ? cq.marksSource : MarksSource.MISSING;
            if (resolvedMarks == null) {
                Integer inlineMarks = paperStructureParser.extractInlineMarks(finalText);
                if (inlineMarks != null) {
                    resolvedMarks = inlineMarks;
                    resolvedSource = MarksSource.INLINE;
                } else {
                    resolvedMarks = null;
                    resolvedSource = MarksSource.MISSING;
                }
            }

            List<String> qCodes = new ArrayList<>(cq.reviewReasonCodes);
            List<String> qReasons = new ArrayList<>(cq.reviewReasons);
            if (resolvedMarks == null) {
                if (!qCodes.contains("MARKS_MISSING")) qCodes.add("MARKS_MISSING");
                if (qReasons.stream().noneMatch(r -> r.toLowerCase().contains("marks missing"))) {
                    qReasons.add("Marks missing - enter manually.");
                }
            }

            Integer egPosition = "MAIN".equalsIgnoreCase(cq.part) ? cq.groupNumber : null;
            QuestionTaggingService.TagOutcome outcome = questionTaggingService.tagQuestion(course, finalText, resolvedMarks, egPosition);
            for (String fc : outcome.flagCodes) {
                if (!qCodes.contains(fc)) qCodes.add(fc);
            }
            qReasons.addAll(outcome.flagReasons);

            String groupCropsJsonStr = null;
            if (cq.groupCrops != null && !cq.groupCrops.isEmpty()) {
                int grpHash = System.identityHashCode(cq.groupCrops);
                groupCropsJsonStr = savedGroupJsonCache.get(grpHash);
                if (groupCropsJsonStr == null) {
                    List<CropBox> persistedGroupBoxes = new ArrayList<>();
                    for (int gi = 0; gi < cq.groupCrops.size(); gi++) {
                        CropBox gBox = cq.groupCrops.get(gi);
                        int pIdx = gBox.page - 1;
                        if (pIdx < 0 || pIdx >= cleanedPages.size()) continue;
                        BufferedImage gImg = questionCropperService.cropImage(cleanedPages.get(pIdx), gBox);
                        String gFile = "q_group_" + (cq.groupNumber != null ? cq.groupNumber : qi) + "_" + gi + "_" + System.nanoTime() + ".png";
                        Path gPath = resolveSafe(examDir, gFile);
                        imagePreprocessorService.savePng(gImg, gPath);
                        persistedGroupBoxes.add(new CropBox(gFile, gBox.page, gBox.x, gBox.y, gBox.w, gBox.h));
                    }
                    if (!persistedGroupBoxes.isEmpty()) {
                        groupCropsJsonStr = objectMapper.writeValueAsString(persistedGroupBoxes);
                        savedGroupJsonCache.put(grpHash, groupCropsJsonStr);
                    }
                }
            }

            boolean qReview = cq.needsReview || outcome.flagged || resolvedMarks == null || !qCodes.isEmpty();

            HistoricalQuestion hq = new HistoricalQuestion();
            hq.setHistoricalExam(savedExamHeader);
            hq.setQuestionNumber(cq.questionNumber);
            hq.setText(finalText.isEmpty() ? "" : finalText);
            hq.setPart(cq.part != null ? cq.part : "MAIN");
            hq.setSubChoice(cq.subChoice);
            hq.setMarks(resolvedMarks);
            hq.setMarksSource(resolvedSource);
            hq.setCo(outcome.co);
            hq.setBloomLevel(outcome.bloomLevel);
            hq.setUnitNumber(outcome.suggestedUnit != null ? outcome.suggestedUnit : egPosition);
            hq.setProblemType(outcome.problemType);
            hq.setGroupCropsJson(groupCropsJsonStr);
            hq.setConfidence(outcome.coConfidence);
            hq.setTagStatus("SUGGESTED");
            hq.setSource(ArchiveSource.UPLOADED);
            hq.setArchiveStatus(ArchiveStatus.ACTIVE);
            hq.setVisibleFrom(visibleNow);
            hq.setCropsJson(objectMapper.writeValueAsString(persistedBoxes));
            hq.setNeedsReview(qReview);
            hq.setReviewReasons(qCodes);
            hq.setReviewReason(qReasons.isEmpty() ? null : String.join("; ", qReasons));

            try {
                HistoricalQuestion savedQ = runInNewTransaction(() -> historicalQuestionRepository.save(hq));
                persistedQuestions.add(savedQ);
                questionsSaved++;
                if (Boolean.TRUE.equals(savedQ.getNeedsReview())) {
                    questionsFlagged++;
                    for (String code : savedQ.getReviewReasons()) {
                        warnings.add(new UploadWarning(
                                savedQ.getQuestionNumber(),
                                code,
                                savedQ.getReviewReason() != null ? savedQ.getReviewReason() : code
                        ));
                    }
                    if (savedQ.getReviewReasons().isEmpty() && savedQ.getReviewReason() != null) {
                        warnings.add(new UploadWarning(savedQ.getQuestionNumber(), "REVIEW", savedQ.getReviewReason()));
                    }
                }
            } catch (Exception persistEx) {
                logger.warn("Skipped persisting question Q{} on exam {} due to data issue", cq.questionNumber, examId);
                warnings.add(new UploadWarning(
                        cq.questionNumber,
                        "SAVE_SKIPPED",
                        "Question " + cq.questionNumber + " could not be stored cleanly; review manually."
                ));
                examReasonSummaries.add("Q" + cq.questionNumber + ": could not persist automatically.");
            }
        }
        long ocrTagSaveMs = (System.nanoTime() - tSaveStart) / 1_000_000;

        final boolean finalNeedsReview = cropResult.needsReview || questionsFlagged > 0 || !warnings.isEmpty();
        final String finalReviewReason = examReasonSummaries.isEmpty() ? null : String.join(" | ", new LinkedHashSet<>(examReasonSummaries));
        final String rawOcrFull = fullOcr.toString().trim();

        runInNewTransaction(() -> {
            HistoricalExam ex = historicalExamRepository.findById(examId).orElse(savedExamHeader);
            ex.setRawOcrText(rawOcrFull);
            ex.setNeedsReview(finalNeedsReview);
            ex.setReviewReason(finalReviewReason);
            return historicalExamRepository.save(ex);
        });

        updateProgress(uploadId, 94, "Indexing", "Indexing questions into ChromaDB vector store...", detectedTotal, detectedTotal, false, null);
        long tChroma = System.nanoTime();
        try {
            chromaService.upsertQuestions(courseId, finalYear, persistedQuestions);
        } catch (Exception ex) {
            logger.warn("ChromaDB push skipped: {}", ex.getMessage());
        }
        long chromaMs = (System.nanoTime() - tChroma) / 1_000_000;
        long totalMs = (System.nanoTime() - tStart) / 1_000_000;

        logger.info("Historical exam {} upload stages (ms): preprocess={}, crop={}, ocrTagSave={}, chroma={}, total={} | saved={}, flagged={}, warnings={}",
                examId, preprocessMs, cropMs, ocrTagSaveMs, chromaMs, totalMs, questionsSaved, questionsFlagged, warnings.size());

        updateProgress(uploadId, 100, "Completed",
                "Completed: " + questionsSaved + " saved" + (questionsFlagged > 0 ? ", " + questionsFlagged + " flagged for review." : "."),
                detectedTotal, detectedTotal, true, null);

        HistoricalUploadResponse dto = new HistoricalUploadResponse();
        dto.examId = examId;
        dto.title = savedExamHeader.getTitle();
        dto.paperCode = savedExamHeader.getPaperCode();
        dto.questionsSaved = questionsSaved;
        dto.questionsFlagged = questionsFlagged;
        dto.warnings = warnings;
        return dto;
        } catch (Exception ex) {
            updateProgress(uploadId, 100, "Failed", "Upload failed", 0, 0, true, ex.getMessage());
            throw ex;
        }
    }

    public <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }

    /**
     * Human view: returns only ACTIVE historical exams whose visibleFrom <= now.
     */
    public List<HistoricalExam> getHistoricalExamsByCourse(String courseId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneId.of("Asia/Kolkata"));
        List<HistoricalExam> exams = historicalExamRepository.findVisibleActiveByCourse(courseId, now);
        for (HistoricalExam exam : exams) {
            sortExamQuestions(exam);
        }
        return exams;
    }

    /**
     * Human-facing archive list API payload:
     * - ACTIVE + visibleFrom <= now -> full unlocked exam payload
     * - ACTIVE + visibleFrom > now  -> unlocked for author; {locked:true, paperCode, visibleFrom} (no questions/count) for same-department users; omitted for unrelated depts
     * - WITHDRAWN -> never returned
     */
    public List<Map<String, Object>> getCourseArchiveListing(String courseId,
                                                             Long viewerUserId,
                                                             String viewerFacultyId,
                                                             String viewerDeptCode,
                                                             String viewerRole) {
        OffsetDateTime now = OffsetDateTime.now(ZoneId.of("Asia/Kolkata"));
        String resolvedDept = viewerDeptCode;
        if ((resolvedDept == null || resolvedDept.isBlank()) && facultyRepository != null) {
            Optional<Faculty> vf = Optional.empty();
            if (viewerUserId != null) vf = facultyRepository.findById(viewerUserId);
            else if (viewerFacultyId != null && !viewerFacultyId.isBlank()) vf = facultyRepository.findByFacultyId(viewerFacultyId.trim());
            if (vf.isPresent() && vf.get().getDepartment() != null) {
                resolvedDept = vf.get().getDepartment().getDepartmentCode();
            }
        }

        List<HistoricalExam> active = historicalExamRepository.findActiveByCourseOrdered(courseId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (HistoricalExam exam : active) {
            if (exam.getArchiveStatus() == ArchiveStatus.WITHDRAWN) continue;
            boolean visible = exam.getVisibleFrom() == null || !exam.getVisibleFrom().isAfter(now);
            boolean isAuthor = (viewerUserId != null && viewerUserId.equals(exam.getAuthorUserId()))
                    || (viewerFacultyId != null && !viewerFacultyId.isBlank()
                    && viewerFacultyId.trim().equalsIgnoreCase(exam.getAuthorFacultyId()));

            if (visible || isAuthor) {
                sortExamQuestions(exam);
                out.add(toVisibleArchiveMap(exam));
            } else {
                boolean differentDept = resolvedDept != null && !resolvedDept.isBlank()
                        && exam.getDepartmentCode() != null && !exam.getDepartmentCode().isBlank()
                        && !resolvedDept.trim().equalsIgnoreCase(exam.getDepartmentCode().trim());
                if (differentDept && !"ROLE_ADMIN".equalsIgnoreCase(viewerRole)) {
                    continue;
                }
                Map<String, Object> locked = new LinkedHashMap<>();
                locked.put("id", exam.getId());
                locked.put("locked", true);
                locked.put("paperCode", exam.getPaperCode());
                locked.put("qpCode", exam.getPaperCode());
                locked.put("visibleFrom", exam.getVisibleFrom());
                locked.put("examYear", exam.getExamYear());
                locked.put("examMonth", exam.getExamMonth());
                locked.put("source", exam.getSource().name());
                out.add(locked);
            }
        }
        return out;
    }

    private Map<String, Object> toVisibleArchiveMap(HistoricalExam e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("locked", false);
        m.put("examYear", e.getExamYear());
        m.put("examMonth", e.getExamMonth());
        m.put("examDate", e.getExamDate());
        m.put("qpCode", e.getQpCode());
        m.put("paperCode", e.getPaperCode());
        m.put("title", e.getTitle());
        m.put("patternType", e.getPatternType());
        m.put("createdAt", e.getCreatedAt());
        m.put("pageCount", e.getPageCount());
        m.put("needsReview", e.getNeedsReview());
        m.put("reviewReason", e.getReviewReason());
        m.put("source", e.getSource().name());
        m.put("sourceExamId", e.getSourceExamId());
        m.put("visibleFrom", e.getVisibleFrom());
        m.put("archiveStatus", e.getArchiveStatus().name());
        m.put("examType", e.getExamType());
        m.put("examSession", e.getExamSession());
        m.put("questions", e.getQuestions() != null ? e.getQuestions() : Collections.emptyList());
        return m;
    }

    public HistoricalExam getHistoricalExamById(Long id) {
        HistoricalExam exam = historicalExamRepository.findById(id).orElse(null);
        if (exam != null) {
            if (exam.getArchiveStatus() == ArchiveStatus.WITHDRAWN) {
                return null;
            }
            sortExamQuestions(exam);
        }
        return exam;
    }

    public boolean isVisibleOrAuthor(HistoricalExam exam, Long viewerUserId, String viewerFacultyId) {
        if (exam == null || exam.getArchiveStatus() == ArchiveStatus.WITHDRAWN) return false;
        OffsetDateTime now = OffsetDateTime.now(ZoneId.of("Asia/Kolkata"));
        if (exam.getVisibleFrom() == null || !exam.getVisibleFrom().isAfter(now)) return true;
        return (viewerUserId != null && viewerUserId.equals(exam.getAuthorUserId()))
                || (viewerFacultyId != null && !viewerFacultyId.isBlank()
                && viewerFacultyId.trim().equalsIgnoreCase(exam.getAuthorFacultyId()));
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
        if (archiveJobRepository != null && id != null) {
            List<ArchiveJob> linkedJobs = archiveJobRepository.findByExamId(id);
            if (linkedJobs != null && !linkedJobs.isEmpty()) {
                for (ArchiveJob job : linkedJobs) {
                    if (job.getId() != null) {
                        Path jobsRoot = getUploadsRoot().resolve("jobs").normalize();
                        Path jobDir = jobsRoot.resolve("job_" + job.getId()).normalize();
                        if (jobDir.startsWith(jobsRoot)) {
                            deleteDirectoryQuietly(jobDir);
                        }
                    }
                }
                archiveJobRepository.deleteAll(linkedJobs);
            }
        }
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
        if (archiveIngestionService != null) {
            archiveIngestionService.bumpArchiveRevision();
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
     * Loads a question's combined group crop PNG (a + Or + b) at index with path traversal protection.
     */
    public byte[] loadQuestionGroupImage(Long questionId, int index) throws IOException {
        HistoricalQuestion q = historicalQuestionRepository.findById(questionId)
                .orElseThrow(() -> new NoSuchElementException("Question not found: " + questionId));
        List<CropBox> boxes = parseCropsJson(q.getGroupCropsJson());
        if (index < 0 || index >= boxes.size()) {
            throw new NoSuchElementException("Group crop image index out of range: " + index);
        }
        String fileName = boxes.get(index).file;
        if (fileName == null || fileName.isBlank()) {
            throw new NoSuchElementException("Group crop file missing at index: " + index);
        }
        Path examDir = getExamDir(q.getHistoricalExam().getId());
        Path filePath = resolveSafe(examDir, fileName);
        if (!Files.exists(filePath)) {
            throw new NoSuchElementException("Group crop image file not found on disk: " + fileName);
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
        if (!savedBoxes.isEmpty()) {
            q.removeReviewReasonCode("NUMBER_GAP");
            q.removeReviewReasonCode("EMPTY_CROP");
            if (q.getReviewReason() != null) {
                q.setReviewReason(removeReasonPhrase(q.getReviewReason(), "not found - draw a box"));
            }
            if (q.getReviewReasons().isEmpty() && q.getMarks() != null) {
                q.setNeedsReview(false);
            }
        }
        HistoricalQuestion saved = historicalQuestionRepository.save(q);
        recomputeExamReviewStatus(saved.getHistoricalExam());
        return saved;
    }

    /**
     * Updates a question's editable metadata (numbering, part, subChoice, marks, CO, Bloom, review flags).
     * Rejects marking CONFIRMED when marks are missing; saving marks sets marksSource=MANUAL and clears MARKS_MISSING.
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
        return updateQuestionMeta(
                questionId, questionNumber, part, subChoice, marks,
                co, bloomLevel, needsReview, reviewReason, tagStatus, null, null
        );
    }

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
                                                 String tagStatus,
                                                 Integer unitNumber,
                                                 String problemType) {
        HistoricalQuestion q = historicalQuestionRepository.findById(questionId)
                .orElseThrow(() -> new NoSuchElementException("Question not found: " + questionId));
        if (questionNumber != null) q.setQuestionNumber(questionNumber.trim());
        if (part != null && !part.isBlank()) q.setPart(part.trim().toUpperCase());
        if (subChoice != null) q.setSubChoice(subChoice.isBlank() ? null : subChoice.trim().toLowerCase());
        if (unitNumber != null && unitNumber > 0) {
            q.setUnitNumber(unitNumber);
        }
        if (problemType != null) {
            q.setProblemType(problemType.isBlank() ? null : problemType.trim().toLowerCase(Locale.ROOT));
        }

        if (marks != null) {
            if (marks > 0) {
                q.setMarks(marks);
                q.setMarksSource(MarksSource.MANUAL);
                q.removeReviewReasonCode("MARKS_MISSING");
                if (q.getReviewReason() != null) {
                    q.setReviewReason(removeReasonPhrase(q.getReviewReason(), "Marks missing"));
                }
            } else {
                q.setMarks(null);
                q.setMarksSource(MarksSource.MISSING);
                q.addReviewReasonCode("MARKS_MISSING");
                q.setNeedsReview(true);
            }
        }

        String requestedStatus = (tagStatus != null && !tagStatus.isBlank())
                ? tagStatus.trim().toUpperCase()
                : q.getTagStatus();
        if ("CONFIRMED".equalsIgnoreCase(requestedStatus) && q.getMarks() == null) {
            throw new IllegalArgumentException("Marks must be entered before confirming Q" + q.getQuestionNumber() + ".");
        }

        // Allow explicitly clearing CO / Bloom to null
        if (co != null) {
            String cleanCo = co.isBlank() ? null : co.trim().toUpperCase();
            q.setCo(cleanCo);
            if (cleanCo != null) {
                q.removeReviewReasonCode("MISSING_CO");
                q.removeReviewReasonCode("LOW_CONFIDENCE");
                q.setConfidence(1.0);
                if (q.getReviewReason() != null) {
                    q.setReviewReason(removeReasonPhrase(q.getReviewReason(), "Missing CO"));
                    q.setReviewReason(removeReasonPhrase(q.getReviewReason(), "Confidence below"));
                }
            }
        }
        if (bloomLevel != null) {
            String cleanBloom = bloomLevel.isBlank() ? null : bloomLevel.trim().toUpperCase();
            q.setBloomLevel(cleanBloom);
            if (cleanBloom != null) {
                q.removeReviewReasonCode("MISSING_BLOOM");
                if (q.getReviewReason() != null) {
                    q.setReviewReason(removeReasonPhrase(q.getReviewReason(), "Missing Bloom"));
                }
            }
        }
        if ("CONFIRMED".equalsIgnoreCase(requestedStatus)) {
            q.setReviewReasons(Collections.emptyList());
            q.setNeedsReview(false);
            q.setReviewReason(null);
            if (q.getConfidence() == null || q.getConfidence() < 0.7) {
                q.setConfidence(1.0);
            }
        } else if (needsReview != null) {
            if (!Boolean.TRUE.equals(needsReview)) {
                q.setReviewReasons(Collections.emptyList());
                q.setNeedsReview(false);
                q.setReviewReason(null);
            } else {
                q.setNeedsReview(true);
            }
        } else if (q.getMarks() != null && q.getMarks() > 0 && q.getReviewReasons().isEmpty()) {
            q.setNeedsReview(false);
        }
        if (reviewReason != null && !"CONFIRMED".equalsIgnoreCase(requestedStatus) && !Boolean.FALSE.equals(needsReview)) {
            q.setReviewReason(reviewReason.isBlank() ? null : reviewReason.trim());
        }
        if (tagStatus != null && !tagStatus.isBlank()) q.setTagStatus(requestedStatus);
        HistoricalQuestion saved = historicalQuestionRepository.save(q);
        HistoricalExam parent = saved.getHistoricalExam();
        recomputeExamReviewStatus(parent);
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
        q.setMarksSource(q.getMarks() != null ? MarksSource.MANUAL : MarksSource.MISSING);
        q.setTagStatus("SUGGESTED");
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
        recomputeExamReviewStatus(exam);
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
        HistoricalExam exam = source.getHistoricalExam();
        exam.getQuestions().remove(source);
        historicalQuestionRepository.delete(source);
        recomputeExamReviewStatus(exam);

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
            QuestionTaggingService.TagOutcome outcome = questionTaggingService.tagQuestion(course, q.getText(), q.getMarks());
            q.setCo(outcome.co);
            q.setBloomLevel(outcome.bloomLevel);
            q.setTagStatus("SUGGESTED");
            q.setConfidence(outcome.coConfidence != null
                    ? outcome.coConfidence
                    : (outcome.flagged ? 0.5 : 0.85));

            List<String> codes = new ArrayList<>();
            if (q.getMarks() == null) codes.add("MARKS_MISSING");
            for (String fc : outcome.flagCodes) {
                if (!codes.contains(fc)) codes.add(fc);
            }
            q.setReviewReasons(codes);

            List<String> reasons = new ArrayList<>(outcome.flagReasons);
            if (q.getMarks() == null) reasons.add("Marks missing - enter manually.");
            boolean needs = outcome.flagged || q.getMarks() == null;
            q.setNeedsReview(needs);
            q.setReviewReason(reasons.isEmpty() ? null : String.join("; ", reasons));
            if (needs) {
                examFlag = true;
                examReasons.add("Q" + q.getQuestionNumber() + ": " + String.join("; ", reasons));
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

    public static class SkippedConfirmItem {
        public Long questionId;
        public String questionNumber;
        public String reason;

        public SkippedConfirmItem(Long questionId, String questionNumber, String reason) {
            this.questionId = questionId;
            this.questionNumber = questionNumber;
            this.reason = reason;
        }
    }

    public static class ConfirmAllResult {
        public int confirmed;
        public List<SkippedConfirmItem> skipped = new ArrayList<>();
        public HistoricalExam exam;
    }

    /**
     * Backward-compatible wrapper confirming all eligible questions without high-confidence filter.
     */
    @Transactional
    public HistoricalExam confirmAllTags(Long examId) {
        return confirmAllSuggested(examId, false).exam;
    }

    /**
     * Batch-confirms every SUGGESTED question that has marks (>0), CO, Bloom level,
     * and (when onlyHighConfidence=true) meets the 0.70 confidence threshold.
     * Skips ineligible questions individually inside one transaction without rolling back valid ones.
     */
    @Transactional
    public ConfirmAllResult confirmAllSuggested(Long examId, boolean onlyHighConfidence) {
        HistoricalExam exam = historicalExamRepository.findById(examId)
                .orElseThrow(() -> new NoSuchElementException("Historical exam not found: " + examId));

        ConfirmAllResult result = new ConfirmAllResult();
        boolean stillNeedsReview = false;
        List<String> remainingReasons = new ArrayList<>();
        List<HistoricalQuestion> newlyConfirmed = new ArrayList<>();

        for (HistoricalQuestion q : exam.getQuestions()) {
            if ("CONFIRMED".equalsIgnoreCase(q.getTagStatus())) {
                continue;
            }
            String skipReason = null;
            if (q.getMarks() == null || q.getMarks() <= 0) {
                skipReason = "Missing marks";
            } else if (q.getCo() == null || q.getCo().isBlank()) {
                skipReason = "Missing CO";
            } else if (q.getBloomLevel() == null || q.getBloomLevel().isBlank()) {
                skipReason = "Missing Bloom level";
            } else if (onlyHighConfidence) {
                boolean lowConf = q.getConfidence() != null
                        ? q.getConfidence() < 0.7
                        : q.getReviewReasons().contains("LOW_CONFIDENCE");
                if (lowConf) {
                    skipReason = "Confidence below 0.70";
                }
            }

            if (skipReason != null) {
                if (q.getMarks() == null) {
                    q.addReviewReasonCode("MARKS_MISSING");
                }
                q.setNeedsReview(true);
                q.setTagStatus("SUGGESTED");
                result.skipped.add(new SkippedConfirmItem(q.getId(), q.getQuestionNumber(), skipReason));
                stillNeedsReview = true;
                remainingReasons.add("Q" + q.getQuestionNumber() + ": " + skipReason);
                continue;
            }

            q.setTagStatus("CONFIRMED");
            q.setReviewReasons(Collections.emptyList());
            q.setNeedsReview(false);
            q.setReviewReason(null);
            if (q.getConfidence() == null || q.getConfidence() < 0.7) {
                q.setConfidence(1.0);
            }
            result.confirmed++;
            newlyConfirmed.add(q);
        }

        if (!stillNeedsReview) {
            exam.setNeedsReview(false);
            exam.setReviewReason(null);
        } else if (Boolean.TRUE.equals(exam.getNeedsReview()) || !onlyHighConfidence) {
            exam.setNeedsReview(true);
            exam.setReviewReason(remainingReasons.isEmpty() ? null : String.join(" | ", remainingReasons));
        }
        HistoricalExam saved = historicalExamRepository.save(exam);
        if (archiveIngestionService != null) {
            archiveIngestionService.bumpArchiveRevision();
        }
        if (saved.getCourse() != null && !newlyConfirmed.isEmpty()) {
            try {
                chromaService.upsertQuestions(saved.getCourse().getCourseId(), saved.getExamYear(), saved.getQuestions());
            } catch (Exception ignored) {
                // Non-fatal if ChromaDB offline
            }
        }
        result.exam = saved;
        return result;
    }

    private String removeReasonPhrase(String joined, String substringToRemove) {
        if (joined == null || joined.isBlank()) return null;
        String[] parts = joined.split(";");
        List<String> kept = new ArrayList<>();
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty() && !trimmed.toLowerCase().contains(substringToRemove.toLowerCase())) {
                kept.add(trimmed);
            }
        }
        return kept.isEmpty() ? null : String.join("; ", kept);
    }

    private void recomputeExamReviewStatus(HistoricalExam exam) {
        if (exam == null || exam.getId() == null) return;
        HistoricalExam fresh = historicalExamRepository.findById(exam.getId()).orElse(exam);
        List<String> remaining = new ArrayList<>();
        boolean anyFlagged = false;
        if (fresh.getQuestions() != null) {
            for (HistoricalQuestion q : fresh.getQuestions()) {
                boolean missingMarks = q.getMarks() == null || q.getMarks() <= 0;
                boolean hasCodes = q.getReviewReasons() != null && !q.getReviewReasons().isEmpty();
                boolean qNeeds = Boolean.TRUE.equals(q.getNeedsReview()) || missingMarks || hasCodes;
                if (qNeeds) {
                    anyFlagged = true;
                    String msg = (q.getReviewReason() != null && !q.getReviewReason().isBlank())
                            ? q.getReviewReason()
                            : (missingMarks ? "Missing marks" : String.join(", ", q.getReviewReasons()));
                    if (msg != null && !msg.isBlank()) {
                        remaining.add("Q" + q.getQuestionNumber() + ": " + msg);
                    }
                }
            }
        }
        fresh.setNeedsReview(anyFlagged);
        fresh.setReviewReason(remaining.isEmpty() ? null : String.join(" | ", remaining));
        historicalExamRepository.save(fresh);
    }

    /**
     * Marks an exam's needsReview flag (e.g., cleared after admin review).
     * When clearing review, also clears stale question-level review warnings and confirms complete questions.
     */
    @Transactional
    public HistoricalExam updateExamReviewStatus(Long examId, boolean needsReview, String reviewReason) {
        HistoricalExam exam = historicalExamRepository.findById(examId)
                .orElseThrow(() -> new NoSuchElementException("Historical exam not found: " + examId));
        exam.setNeedsReview(needsReview);
        exam.setReviewReason(reviewReason != null && !reviewReason.isBlank() ? reviewReason.trim() : null);
        if (!needsReview && exam.getQuestions() != null) {
            for (HistoricalQuestion q : exam.getQuestions()) {
                q.setNeedsReview(false);
                q.setReviewReason(null);
                q.setReviewReasons(Collections.emptyList());
                if (q.getMarks() != null && q.getMarks() > 0
                        && q.getCo() != null && !q.getCo().isBlank()
                        && q.getBloomLevel() != null && !q.getBloomLevel().isBlank()) {
                    q.setConfidence(1.0);
                    q.setTagStatus("CONFIRMED");
                }
            }
        }
        HistoricalExam saved = historicalExamRepository.save(exam);
        if (archiveIngestionService != null) {
            archiveIngestionService.bumpArchiveRevision();
        }
        if (!needsReview && saved.getCourse() != null && saved.getQuestions() != null && !saved.getQuestions().isEmpty()) {
            try {
                chromaService.upsertQuestions(saved.getCourse().getCourseId(), saved.getExamYear(), saved.getQuestions());
            } catch (Exception ignored) { /* non-fatal */ }
        }
        return saved;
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

    public HeaderInfo extractHeaderFromOcr(String headerText) {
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

    public void deleteDirectoryQuietly(Path dir) {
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

    public static class HeaderInfo {
        public Integer examYear;
        public String examMonth;
        public String qpCode;
    }

    private static class TagResult {
        String co = null;
        String bloomLevel = null;
    }
}
