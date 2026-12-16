package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.HistoricalExamRepository;
import net.sourceforge.tess4j.Tesseract;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class HistoricalExamService {

    private static final Logger logger = LoggerFactory.getLogger(HistoricalExamService.class);

    private final CourseRepository courseRepository;
    private final HistoricalExamRepository historicalExamRepository;
    private final ImagePreprocessorService imagePreprocessorService;
    private final NemotronService nemotronService;
    private final ChromaService chromaService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public HistoricalExamService(CourseRepository courseRepository,
                                 HistoricalExamRepository historicalExamRepository,
                                 ImagePreprocessorService imagePreprocessorService,
                                 NemotronService nemotronService,
                                 ChromaService chromaService) {
        this.courseRepository = courseRepository;
        this.historicalExamRepository = historicalExamRepository;
        this.imagePreprocessorService = imagePreprocessorService;
        this.nemotronService = nemotronService;
        this.chromaService = chromaService;
    }

    /**
     * Executes the end-to-end ingestion pipeline:
     * PDF/Image -> Watermark Eradication -> Tess4J OCR -> Local LLM Structured JSON -> PostgreSQL + ChromaDB.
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

        // 1. Save uploaded file to temp directory
        File tempFile = File.createTempFile("exam_upload_", "_" + file.getOriginalFilename());
        try (FileOutputStream fos = new FileOutputStream(tempFile)) {
            fos.write(file.getBytes());
        }

        StringBuilder aggregateOcrText = new StringBuilder();

        try {
            // 2. Preprocess document & eradicate watermarks
            List<BufferedImage> cleanedPages = imagePreprocessorService.processDocument(tempFile);
            logger.info("Preprocessed {} pages for OCR extraction", cleanedPages.size());

            // 3. Initialize Tess4J OCR Engine
            Tesseract tesseract = new Tesseract();
            tesseract.setDatapath("src/main/resources/tessdata");
            tesseract.setLanguage("eng");

            for (int p = 0; p < cleanedPages.size(); p++) {
                try {
                    String pageText = tesseract.doOCR(cleanedPages.get(p));
                    aggregateOcrText.append("\n--- PAGE ").append(p + 1).append(" ---\n").append(pageText);
                } catch (Exception e) {
                    logger.warn("OCR failed on page {}: {}", p + 1, e.getMessage());
                }
            }
        } finally {
            if (tempFile.exists()) {
                tempFile.delete();
            }
        }

        String rawOcr = aggregateOcrText.toString().trim();
        if (rawOcr.isEmpty()) {
            throw new RuntimeException("OCR extraction yielded empty text. Please ensure the document is clear.");
        }

        // 4. Send to Local LLM (Ollama / Nemotron) with User's Exact Deterministic Prompt
        String systemPrompt = "You are a deterministic data extraction engine. Your ONLY task is to parse the provided noisy OCR text from an engineering question paper into a strict JSON array. \n" +
                "CRITICAL CONSTRAINTS:\n" +
                "1. Extract EVERY SINGLE QUESTION present in the text (typically 10 for Part A, 10 for Part B choices, and 1-2 for Part C). Do not stop until the end of the document.\n" +
                "2. DO NOT invent, hallucinate, or generate any questions. Extract exact text only.\n" +
                "3. Map each question to its corresponding section (Part A, Part B, or Part C).\n" +
                "4. Output ONLY a valid JSON array matching the exact schema below. Do not include markdown formatting or explanations.\n\n" +
                "[\n" +
                "  {\n" +
                "    \"qNo\": \"1\",\n" +
                "    \"text\": \"Define Time Complexity of an algorithm.\",\n" +
                "    \"part\": \"A\",\n" +
                "    \"co\": \"CO1\",\n" +
                "    \"bloomLevel\": \"K1\",\n" +
                "    \"marks\": 2\n" +
                "  }\n" +
                "]\n\n" +
                "OCR TEXT:\n" + rawOcr;

        logger.info("Requesting structured parsing from Local LLM (phi4-mini)...");
        String llmResponse = nemotronService.generateExamContent(systemPrompt);
        logger.debug("Raw LLM response: {}", llmResponse);

        // 5. Sanitize and Parse LLM JSON Output
        ParsedExamData parsedData = parseLlmResponse(llmResponse, rawOcr);

        // 6. Merge User Form Inputs (overrides if user explicitly specified)
        int finalYear = inputYear != null && inputYear > 1900 ? inputYear :
                (parsedData.examYear != null && parsedData.examYear > 1900 ? parsedData.examYear : LocalDate.now().getYear());
        String finalMonth = (inputMonth != null && !inputMonth.trim().isEmpty()) ? inputMonth.trim() :
                (parsedData.examMonth != null && !parsedData.examMonth.trim().isEmpty() ? parsedData.examMonth.trim() : "April/May");
        String finalQpCode = (inputQpCode != null && !inputQpCode.trim().isEmpty()) ? inputQpCode.trim().toUpperCase() :
                (parsedData.qpCode != null && !parsedData.qpCode.trim().isEmpty() ? parsedData.qpCode.trim().toUpperCase() : courseId + "-" + finalYear);

        // 7. Persist HistoricalExam Entity
        HistoricalExam exam = new HistoricalExam();
        exam.setCourse(course);
        exam.setExamYear(finalYear);
        exam.setExamMonth(finalMonth);
        exam.setQpCode(finalQpCode);
        exam.setTitle(finalMonth + " " + finalYear + " (" + courseId + ")");
        exam.setRawOcrText(rawOcr);

        List<HistoricalQuestion> questionEntities = new ArrayList<>();
        for (ParsedQuestion pq : parsedData.questions) {
            HistoricalQuestion hq = new HistoricalQuestion();
            hq.setQuestionNumber(pq.questionNumber != null ? pq.questionNumber : String.valueOf(questionEntities.size() + 1));
            hq.setText(pq.text != null ? pq.text.trim() : "Question text unavailable");
            hq.setPart(pq.part != null ? pq.part.toUpperCase() : "A");
            hq.setCo(pq.co != null ? pq.co.toUpperCase() : "CO1");
            hq.setBloomLevel(pq.bloomLevel != null ? pq.bloomLevel.toUpperCase() : "K1");
            hq.setMarks(pq.marks > 0 ? pq.marks : ("A".equalsIgnoreCase(hq.getPart()) ? 2 : ("B".equalsIgnoreCase(hq.getPart()) ? 13 : 15)));
            hq.setSubChoice(pq.subChoice);
            hq.setHistoricalExam(exam);
            questionEntities.add(hq);
        }

        exam.setQuestions(questionEntities);
        HistoricalExam savedExam = historicalExamRepository.save(exam);
        logger.info("Saved HistoricalExam id={} with {} questions in PostgreSQL", savedExam.getId(), questionEntities.size());

        // 8. Vectorize and push to ChromaDB for future anti-duplication
        try {
            chromaService.upsertQuestions(courseId, finalYear, savedExam.getQuestions());
        } catch (Exception ex) {
            logger.warn("ChromaDB push encountered non-fatal error: {}", ex.getMessage());
        }

        return savedExam;
    }

    public List<HistoricalExam> getHistoricalExamsByCourse(String courseId) {
        return historicalExamRepository.findByCourse_CourseIdOrderByExamYearDescExamMonthDesc(courseId);
    }

    public HistoricalExam getHistoricalExamById(Long id) {
        return historicalExamRepository.findById(id).orElse(null);
    }

    public void deleteHistoricalExam(Long id) {
        historicalExamRepository.deleteById(id);
    }

    /**
     * Sanitizes raw LLM output and maps into structured DTOs.
     * Supplements from OCR regex parser if LLM dropped any questions.
     */
    private ParsedExamData parseLlmResponse(String rawResponse, String rawOcr) {
        ParsedExamData result = new ParsedExamData();
        extractHeaderFromOcr(rawOcr, result);

        if (rawResponse != null && !rawResponse.trim().isEmpty()) {
            String cleaned = rawResponse.trim();
            cleaned = cleaned.replaceAll("(?s)```json\\s*(.*?)\\s*```", "$1");
            cleaned = cleaned.replaceAll("(?s)```\\s*(.*?)\\s*```", "$1");
            cleaned = cleaned.trim();

            int firstObj = cleaned.indexOf('{');
            int lastObj = cleaned.lastIndexOf('}');
            int firstArr = cleaned.indexOf('[');
            int lastArr = cleaned.lastIndexOf(']');

            try {
                if (firstArr != -1 && lastArr > firstArr && (firstObj == -1 || firstArr < firstObj)) {
                    // Direct JSON Array of questions as requested by user prompt
                    String jsonStr = cleaned.substring(firstArr, lastArr + 1);
                    List<JsonNode> list = objectMapper.readValue(jsonStr, new TypeReference<List<JsonNode>>() {});
                    int idx = 1;
                    for (JsonNode qNode : list) {
                        result.questions.add(mapNodeToQuestion(qNode, idx++));
                    }
                } else if (firstObj != -1 && lastObj > firstObj) {
                    String jsonStr = cleaned.substring(firstObj, lastObj + 1);
                    JsonNode root = objectMapper.readTree(jsonStr);

                    if (root.has("examYear") && !root.get("examYear").isNull()) {
                        result.examYear = root.get("examYear").asInt();
                    }
                    if (root.has("examMonth") && !root.get("examMonth").isNull()) {
                        result.examMonth = root.get("examMonth").asText();
                    }
                    if (root.has("qpCode") && !root.get("qpCode").isNull()) {
                        result.qpCode = root.get("qpCode").asText();
                    }

                    if (root.has("questions") && root.get("questions").isArray()) {
                        int idx = 1;
                        for (JsonNode qNode : root.get("questions")) {
                            result.questions.add(mapNodeToQuestion(qNode, idx++));
                        }
                    }
                }
            } catch (Exception e) {
                logger.error("JSON parsing error on LLM response: {}. Fallback heuristic applied.", e.getMessage());
            }
        }

        // Completeness & Deduplication: If OCR regex extracted complete paper (>= 10 questions),
        // use ocrExtracted as canonical to ensure all (a) and (b) choices are neatly split without duplicates.
        List<ParsedQuestion> ocrExtracted = extractAllQuestionsFromOcr(rawOcr);
        if (ocrExtracted.size() >= 10) {
            logger.info("OCR regex extracted {} canonical questions. Enriching with LLM CO/Bloom classifications.", ocrExtracted.size());
            Map<Integer, ParsedQuestion> llmByNum = new HashMap<>();
            for (ParsedQuestion lq : result.questions) {
                int num = parseLeadingInt(lq.questionNumber);
                if (num > 0 && !llmByNum.containsKey(num)) {
                    llmByNum.put(num, lq);
                }
            }
            for (ParsedQuestion oq : ocrExtracted) {
                int num = parseLeadingInt(oq.questionNumber);
                if (llmByNum.containsKey(num)) {
                    ParsedQuestion lq = llmByNum.get(num);
                    if (lq.co != null && lq.co.matches("CO[1-5]")) {
                        oq.co = lq.co;
                    }
                    if (lq.bloomLevel != null && lq.bloomLevel.matches("K[1-6]")) {
                        oq.bloomLevel = lq.bloomLevel;
                    }
                }
            }
            result.questions = ocrExtracted;
        } else if (result.questions.isEmpty()) {
            result.questions = ocrExtracted;
        }

        return result;
    }

    private String normalizeQNum(String qNum) {
        if (qNum == null) return "";
        return qNum.replaceAll("[^a-zA-Z0-9]", "").toLowerCase();
    }

    private int compareQNums(String a, String b) {
        int numA = parseLeadingInt(a);
        int numB = parseLeadingInt(b);
        if (numA != numB) return Integer.compare(numA, numB);
        return a.compareToIgnoreCase(b);
    }

    private int parseLeadingInt(String s) {
        if (s == null) return 0;
        Matcher m = Pattern.compile("^(\\d+)").matcher(s.trim());
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private ParsedQuestion mapNodeToQuestion(JsonNode node, int fallbackIndex) {
        ParsedQuestion pq = new ParsedQuestion();
        if (node.has("qNo") && !node.get("qNo").isNull()) {
            pq.questionNumber = node.get("qNo").asText().trim();
        } else if (node.has("questionNumber") && !node.get("questionNumber").isNull()) {
            pq.questionNumber = node.get("questionNumber").asText().trim();
        } else {
            pq.questionNumber = String.valueOf(fallbackIndex);
        }

        if (node.has("text") && !node.get("text").isNull()) {
            pq.text = node.get("text").asText().trim();
        } else {
            pq.text = "Question text unavailable";
        }

        if (node.has("part") && !node.get("part").isNull()) {
            pq.part = node.get("part").asText().trim().toUpperCase();
        } else {
            pq.part = fallbackIndex <= 10 ? "A" : (fallbackIndex <= 20 ? "B" : "C");
        }

        if (node.has("co") && !node.get("co").isNull()) {
            String coVal = node.get("co").asText().trim().toUpperCase();
            pq.co = coVal.matches("CO[1-5]") ? coVal : ("CO" + (((fallbackIndex - 1) % 5) + 1));
        } else {
            pq.co = "CO" + (((fallbackIndex - 1) % 5) + 1);
        }

        if (node.has("bloomLevel") && !node.get("bloomLevel").isNull()) {
            String bl = node.get("bloomLevel").asText().trim().toUpperCase();
            pq.bloomLevel = bl.matches("K[1-6]") ? bl : ("A".equalsIgnoreCase(pq.part) ? "K1" : "K3");
        } else if (node.has("bloom") && !node.get("bloom").isNull()) {
            String bl = node.get("bloom").asText().trim().toUpperCase();
            pq.bloomLevel = bl.matches("K[1-6]") ? bl : ("A".equalsIgnoreCase(pq.part) ? "K1" : "K3");
        } else {
            pq.bloomLevel = "A".equalsIgnoreCase(pq.part) ? "K1" : "K3";
        }

        if (node.has("marks") && !node.get("marks").isNull() && node.get("marks").asInt() > 0) {
            pq.marks = node.get("marks").asInt();
        } else {
            pq.marks = "A".equalsIgnoreCase(pq.part) ? 2 : ("B".equalsIgnoreCase(pq.part) ? 13 : 15);
        }

        // SubChoice detection
        if (node.has("subChoice") && !node.get("subChoice").isNull()) {
            pq.subChoice = node.get("subChoice").asText().trim().toLowerCase();
        } else if (pq.questionNumber.toLowerCase().contains("(b)") || pq.questionNumber.toLowerCase().endsWith("b")) {
            pq.subChoice = "b";
        } else if (pq.questionNumber.toLowerCase().contains("(a)") || pq.questionNumber.toLowerCase().endsWith("a")) {
            pq.subChoice = "a";
        }

        return pq;
    }

    private void extractHeaderFromOcr(String rawOcr, ParsedExamData data) {
        if (rawOcr == null) return;
        Pattern yearPattern = Pattern.compile("\\b(20\\d{2})\\b");
        Matcher ym = yearPattern.matcher(rawOcr);
        if (ym.find()) {
            try {
                data.examYear = Integer.parseInt(ym.group(1));
            } catch (Exception ignored) {}
        }
        if (rawOcr.toUpperCase().contains("NOV") || rawOcr.toUpperCase().contains("DEC")) {
            data.examMonth = "Nov/Dec";
        } else if (rawOcr.toUpperCase().contains("APR") || rawOcr.toUpperCase().contains("MAY")) {
            data.examMonth = "April/May";
        }
        Pattern qpPattern = Pattern.compile("(?:QP\\s*CODE|Q\\.P\\.|CODE)\\s*[:\\-]?\\s*(\\d{4,6})", Pattern.CASE_INSENSITIVE);
        Matcher qm = qpPattern.matcher(rawOcr);
        if (qm.find()) {
            data.qpCode = qm.group(1);
        }
    }

    /**
     * Deterministic regex extractor that parses Part A, Part B, and Part C questions directly from raw OCR text.
     */
    private List<ParsedQuestion> extractAllQuestionsFromOcr(String text) {
        List<ParsedQuestion> questions = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) return questions;

        Pattern partAPattern = Pattern.compile("PART\\s*A\\b", Pattern.CASE_INSENSITIVE);
        Pattern partBPattern = Pattern.compile("PART\\s*B\\b", Pattern.CASE_INSENSITIVE);
        Pattern partCPattern = Pattern.compile("PART\\s*C\\b", Pattern.CASE_INSENSITIVE);

        Matcher ma = partAPattern.matcher(text);
        Matcher mb = partBPattern.matcher(text);
        Matcher mc = partCPattern.matcher(text);

        String partAText = "";
        String partBText = "";
        String partCText = "";

        int startA = ma.find() ? ma.start() : -1;
        int startB = mb.find() ? mb.start() : -1;
        int startC = mc.find() ? mc.start() : -1;

        if (startA != -1 && startB != -1) {
            partAText = text.substring(startA, startB);
        }
        if (startB != -1) {
            int endB = startC != -1 ? startC : text.length();
            partBText = text.substring(startB, endB);
        }
        if (startC != -1) {
            partCText = text.substring(startC);
        }

        // Part A: 1. to 10.
        Pattern qPatternA = Pattern.compile("(?m)^\\s*([1-9]|10)\\.\\s+(.+?)(?=(?:^\\s*(?:[1-9]|10)\\.|\\Z|PART))", Pattern.DOTALL);
        Matcher matcherA = qPatternA.matcher(partAText);
        while (matcherA.find()) {
            String qNum = matcherA.group(1).trim();
            String qText = matcherA.group(2).replaceAll("\\s+", " ").trim();
            ParsedQuestion pq = new ParsedQuestion();
            pq.questionNumber = qNum;
            pq.text = qText;
            pq.part = "A";
            pq.marks = 2;
            int num = Integer.parseInt(qNum);
            pq.co = "CO" + (((num - 1) % 5) + 1);
            pq.bloomLevel = "K1";
            questions.add(pq);
        }

        // Part B: 11 to 15 (a) and (b)
        String[] bBlocks = partBText.split("(?m)(?=^\\s*(?:1[1-5])\\.\\s*)");
        for (String block : bBlocks) {
            Pattern pA = Pattern.compile("^\\s*(1[1-5])\\.\\s*(?:\\(a\\))?\\s*(.+?)(?=(?:^\\s*(?:Or|\\(b\\)|(?:\\([1lI]\\))))|\\Z)", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Matcher mA = pA.matcher(block.trim());
            if (mA.find()) {
                String qNum = mA.group(1).trim();
                String qTextA = mA.group(2).replaceAll("\\s+", " ").trim();
                int num = Integer.parseInt(qNum);

                ParsedQuestion pqA = new ParsedQuestion();
                pqA.questionNumber = qNum + "(a)";
                pqA.text = qTextA;
                pqA.part = "B";
                pqA.marks = 13;
                pqA.co = "CO" + (((num - 1) % 5) + 1);
                pqA.bloomLevel = "K3";
                pqA.subChoice = "a";
                questions.add(pqA);

                // Option (b)
                Pattern pB = Pattern.compile("(?:Or|\\bOR\\b)[\\s\\S]*?(?:\\([b1lI]\\)\\s*)?([A-Z].+)", Pattern.DOTALL);
                Matcher mB = pB.matcher(block);
                if (mB.find()) {
                    String qTextB = mB.group(1).replaceAll("\\s+", " ").replaceAll("\\d+\\s+\\d{4,6}$", "").trim();
                    if (qTextB.length() > 10) {
                        ParsedQuestion pqB = new ParsedQuestion();
                        pqB.questionNumber = qNum + "(b)";
                        pqB.text = qTextB;
                        pqB.part = "B";
                        pqB.marks = 13;
                        pqB.co = "CO" + (((num - 1) % 5) + 1);
                        pqB.bloomLevel = "K3";
                        pqB.subChoice = "b";
                        questions.add(pqB);
                    }
                }
            }
        }

        // Part C: 16 (a) and (b)
        String[] cBlocks = partCText.split("(?m)(?=^\\s*(?:1[6-9])\\.\\s*)");
        for (String block : cBlocks) {
            Pattern pA = Pattern.compile("^\\s*(1[6-9])\\.\\s*(?:\\(a\\))?\\s*(.+?)(?=(?:^\\s*(?:Or|\\(b\\)|(?:\\([b1lI]\\))))|\\Z)", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Matcher mA = pA.matcher(block.trim());
            if (mA.find()) {
                String qNum = mA.group(1).trim();
                String qTextA = mA.group(2).replaceAll("\\s+", " ").trim();

                ParsedQuestion pqA = new ParsedQuestion();
                pqA.questionNumber = qNum + "(a)";
                pqA.text = qTextA;
                pqA.part = "C";
                pqA.marks = 15;
                pqA.co = "CO5";
                pqA.bloomLevel = "K4";
                pqA.subChoice = "a";
                questions.add(pqA);

                // Option (b)
                Pattern pB = Pattern.compile("(?:Or|\\bOR\\b)[\\s\\S]*?(?:\\([by1lI]\\)\\s*)?([A-Z].+)", Pattern.DOTALL);
                Matcher mB = pB.matcher(block);
                if (mB.find()) {
                    String qTextB = mB.group(1).replaceAll("\\s+", " ").replaceAll("\\d+\\s+\\d{4,6}$", "").trim();
                    if (qTextB.length() > 10) {
                        ParsedQuestion pqB = new ParsedQuestion();
                        pqB.questionNumber = qNum + "(b)";
                        pqB.text = qTextB;
                        pqB.part = "C";
                        pqB.marks = 15;
                        pqB.co = "CO5";
                        pqB.bloomLevel = "K4";
                        pqB.subChoice = "b";
                        questions.add(pqB);
                    }
                }
            }
        }

        return questions;
    }

    public static class ParsedExamData {
        public Integer examYear;
        public String examMonth;
        public String qpCode;
        public List<ParsedQuestion> questions = new ArrayList<>();
    }

    public static class ParsedQuestion {
        public String questionNumber;
        public String text;
        public String part = "A";
        public String co = "CO1";
        public String bloomLevel = "K1";
        public int marks = 2;
        public String subChoice;
    }
}
