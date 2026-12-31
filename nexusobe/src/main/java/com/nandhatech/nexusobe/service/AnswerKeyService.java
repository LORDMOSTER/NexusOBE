package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.AnswerKeyItemRepository;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.service.ExamHtmlSlotParser.ParsedExamSlot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class AnswerKeyService {

    private static final Logger logger = LoggerFactory.getLogger(AnswerKeyService.class);
    private static final int MAX_RETRIES = 3;
    private static final Pattern DIAGRAM_QUESTION_PATTERN = Pattern.compile(
            "(?i)\\b(diagram|flowchart|flow chart|architecture|circuit|sketch|draw|block diagram|timing diagram|er diagram|state diagram|graph)\\b");

    public static class SchemePoint {
        public String point;
        public int marks;

        public SchemePoint() {}

        public SchemePoint(String point, int marks) {
            this.point = point;
            this.marks = marks;
        }
    }

    public static class AnswerKeyItemDto {
        public Long id;
        public Long examId;
        public String slotId;
        public String part;
        public int marks;
        public List<Integer> subMarks = new ArrayList<>();
        public String questionText;
        public String answerText;
        public List<SchemePoint> scheme = new ArrayList<>();
        public boolean verified;
        public boolean needsManualEntry;
        public String validationError;
        public String generatedBy;
        public String updatedBy;
        public String updatedAt;
    }

    public static class AnswerKeyBundleDto {
        public Long examId;
        public String paperCode;
        public String courseId;
        public String title;
        public boolean isQuiz;
        public String compactKeySummary;
        public String aiDraftNotice;
        public List<AnswerKeyItemDto> items;
    }

    public static class UpdateAnswerKeyRequest {
        public String answerText;
        public List<SchemePoint> scheme;
        public Boolean verified;
    }

    public static class AnswerKeyExportDto {
        public String headerLine;
        public Long examId;
        public String paperCode;
        public String courseId;
        public String title;
        public String examDate;
        public String session;
        public boolean isQuiz;
        public String compactKeySummary;
        public String approvalFooter;
        public List<AnswerKeyItemDto> items;
    }

    private final AnswerKeyItemRepository answerKeyRepository;
    private final ExamRepository examRepository;
    private final CallerIdentityService callerIdentityService;
    private final NemotronService nemotronService;
    private final ActivityLogger activityLogger;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public AnswerKeyService(AnswerKeyItemRepository answerKeyRepository,
                            ExamRepository examRepository,
                            CallerIdentityService callerIdentityService,
                            NemotronService nemotronService,
                            @Autowired(required = false) ActivityLogger activityLogger) {
        this.answerKeyRepository = answerKeyRepository;
        this.examRepository = examRepository;
        this.callerIdentityService = callerIdentityService;
        this.nemotronService = nemotronService;
        this.activityLogger = activityLogger;
    }

    @Transactional
    public void autoSaveMcqAnswerKeys(Long examId,
                                        com.nandhatech.nexusobe.dto.exam.ExamPlanModels.ExamPlan plan,
                                        List<com.nandhatech.nexusobe.dto.exam.ExamPlanModels.GeneratedSlotResult> results) {
        if (examId == null || results == null || results.isEmpty()) return;
        boolean isQuiz = plan != null && "QUIZ".equalsIgnoreCase(plan.examType);
        if (!isQuiz && results.stream().noneMatch(r -> r != null && r.content != null && r.content.options != null && !r.content.options.isEmpty())) {
            return;
        }
        String authorId = examRepository.findById(examId)
                .map(ex -> (ex.getCreatedBy() != null && !ex.getCreatedBy().isBlank())
                        ? ex.getCreatedBy()
                        : (ex.getFaculty() != null && ex.getFaculty().getFacultyId() != null ? ex.getFaculty().getFacultyId() : "SYSTEM"))
                .orElse("SYSTEM");

        for (com.nandhatech.nexusobe.dto.exam.ExamPlanModels.GeneratedSlotResult r : results) {
            if (r == null || r.slot == null || r.content == null || r.content.options == null || r.content.options.isEmpty()) {
                continue;
            }
            com.nandhatech.nexusobe.dto.exam.ExamPlanModels.McqOption correctOpt =
                    McqValidatorService.resolveCorrectOption(r.content);
            String label = r.content.correctLabel != null && !r.content.correctLabel.isBlank()
                    ? r.content.correctLabel.trim().toUpperCase(Locale.ROOT)
                    : (correctOpt != null ? correctOpt.label : "A");
            String ansText = label + (correctOpt != null && correctOpt.text != null ? " (" + correctOpt.text.trim() + ")" : "");
            List<SchemePoint> scheme = new ArrayList<>();
            if (r.content.explanation != null && !r.content.explanation.isBlank()) {
                scheme.add(new SchemePoint(r.content.explanation.trim(), Math.max(1, r.slot.marks)));
            } else {
                scheme.add(new SchemePoint("Correct option: " + label, Math.max(1, r.slot.marks)));
            }

            AnswerKeyItem item = answerKeyRepository.findByExamIdAndSlotId(examId, r.slot.id)
                    .orElseGet(AnswerKeyItem::new);
            item.setExamId(examId);
            item.setSlotId(r.slot.id);
            item.setPart(r.slot.part != null ? r.slot.part : "Q");
            item.setMarks(Math.max(1, r.slot.marks));
            item.setAnswerText(ansText);
            item.setSchemeJson(serializeScheme(scheme));
            item.setVerified(false);
            item.setNeedsManualEntry(r.needsReview);
            item.setValidationError(r.needsReview ? r.reviewReason : null);
            item.setGeneratedBy("MCQ_AUTO");
            item.setUpdatedBy(authorId);
            item.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
            answerKeyRepository.save(item);
        }
    }

    @Transactional(readOnly = true)
    public AnswerKeyBundleDto getAnswerKey(Long examId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertCanAccessAnswerKey(exam, caller);
        return buildBundleDto(exam, answerKeyRepository.findByExamIdOrderByIdAsc(examId));
    }

    @Transactional
    public AnswerKeyBundleDto generateAnswerKey(Long examId, String onlySlotId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertCanAccessAnswerKey(exam, caller);

        List<ParsedExamSlot> slots = ExamHtmlSlotParser.parseExamSlots(exam);
        if (onlySlotId != null && !onlySlotId.isBlank()) {
            String target = onlySlotId.trim();
            slots = slots.stream().filter(s -> target.equalsIgnoreCase(s.slotId)).toList();
            if (slots.isEmpty()) {
                throw new ResourceNotFoundException("Slot not found in exam: " + onlySlotId);
            }
        }
        if (slots.isEmpty()) {
            throw new IllegalArgumentException("Exam has no question slots to generate an answer key for.");
        }

        int generatedCount = 0;
        for (ParsedExamSlot slot : slots) {
            generateAndSaveSlot(exam, slot, caller);
            generatedCount++;
        }

        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.ANSWER_KEY_GENERATED,
                    "ANSWER_KEY",
                    String.valueOf(examId),
                    exam.getCourseId(),
                    "Generated answer key for " + (onlySlotId != null && !onlySlotId.isBlank() ? onlySlotId : (generatedCount + " slots"))
                            + " on " + (exam.getPaperCode() != null ? exam.getPaperCode() : exam.getTitle()),
                    Map.of("examId", examId, "slotsCount", generatedCount)
            );
        }
        return buildBundleDto(exam, answerKeyRepository.findByExamIdOrderByIdAsc(examId));
    }

    @Transactional
    public void saveComputedAnswerKeyForSlot(Long examId,
                                              String slotId,
                                              String part,
                                              int marks,
                                              String answerText,
                                              List<com.nandhatech.nexusobe.diagram.DiagramModels.AnswerSchemeEntry> entries,
                                              Faculty actor) {
        if (examId == null || slotId == null || slotId.isBlank() || answerText == null || answerText.isBlank()) {
            return;
        }
        int safeMarks = Math.max(1, marks);
        List<SchemePoint> scheme = new ArrayList<>();
        if (entries != null && !entries.isEmpty()) {
            int sum = 0;
            for (com.nandhatech.nexusobe.diagram.DiagramModels.AnswerSchemeEntry e : entries) {
                if (e == null || e.point == null || e.point.isBlank()) continue;
                int m = Math.max(1, e.marks);
                scheme.add(new SchemePoint(e.point.trim(), m));
                sum += m;
            }
            if (!scheme.isEmpty() && sum != safeMarks) {
                int diff = safeMarks - sum;
                SchemePoint last = scheme.get(scheme.size() - 1);
                last.marks = Math.max(1, last.marks + diff);
            }
        }
        if (scheme.isEmpty()) {
            scheme.add(new SchemePoint("Stepwise derivation and final values", safeMarks));
        }

        String actorId = actor != null && actor.getFacultyId() != null ? actor.getFacultyId() : "SYSTEM";
        AnswerKeyItem item = answerKeyRepository.findByExamIdAndSlotId(examId, slotId)
                .orElseGet(AnswerKeyItem::new);
        item.setExamId(examId);
        item.setSlotId(slotId);
        item.setPart(part != null && !part.isBlank() ? part : "B");
        item.setMarks(safeMarks);
        item.setAnswerText(answerText.trim());
        item.setSchemeJson(serializeScheme(scheme));
        item.setVerified(false);
        item.setNeedsManualEntry(false);
        item.setValidationError("computed by the system, faculty to verify");
        item.setGeneratedBy("SYSTEM_COMPUTED");
        item.setUpdatedBy(actorId);
        item.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        answerKeyRepository.save(item);
    }

    @Transactional
    public AnswerKeyItemDto updateSlotAnswerKey(Long examId,
                                                String slotId,
                                                UpdateAnswerKeyRequest req,
                                                Long callerUserId,
                                                String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertCanAccessAnswerKey(exam, caller);

        if (req == null) {
            throw new IllegalArgumentException("Update payload is required.");
        }

        Map<String, ParsedExamSlot> parsedSlots = ExamHtmlSlotParser.parseExamSlots(exam).stream()
                .collect(Collectors.toMap(s -> s.slotId, Function.identity(), (a, b) -> a));
        ParsedExamSlot slotMeta = parsedSlots.get(slotId);

        AnswerKeyItem item = answerKeyRepository.findByExamIdAndSlotId(examId, slotId)
                .orElseGet(() -> {
                    AnswerKeyItem fresh = new AnswerKeyItem();
                    fresh.setExamId(examId);
                    fresh.setSlotId(slotId);
                    fresh.setPart(slotMeta != null ? slotMeta.part : slotId.substring(0, 1).toUpperCase(Locale.ROOT));
                    fresh.setMarks(slotMeta != null && slotMeta.marks > 0 ? slotMeta.marks : 2);
                    return fresh;
                });

        if (req.answerText != null) {
            item.setAnswerText(req.answerText.trim());
        }
        List<SchemePoint> updatedScheme = req.scheme != null ? req.scheme : parseScheme(item.getSchemeJson());
        if (req.scheme != null) {
            item.setSchemeJson(serializeScheme(req.scheme));
        }

        int expectedMarks = slotMeta != null && slotMeta.marks > 0 ? slotMeta.marks : item.getMarks();
        List<Integer> expectedSubMarks = slotMeta != null ? slotMeta.subMarks : Collections.emptyList();
        boolean isDiagram = slotMeta != null && isDiagramQuestion(slotMeta.plainText);
        List<String> errors = validateAnswerAndScheme(
                item.getAnswerText(), updatedScheme, expectedMarks, expectedSubMarks, isDiagram, true);

        boolean wantsVerify = req.verified != null ? req.verified : item.isVerified();
        if (wantsVerify && !errors.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", errors));
        }
        item.setVerified(wantsVerify);
        item.setNeedsManualEntry(!errors.isEmpty());
        item.setValidationError(errors.isEmpty() ? null : String.join("; ", errors));
        item.setGeneratedBy("MANUAL");
        item.setUpdatedBy(caller.getFacultyId());
        item.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));

        AnswerKeyItem saved = answerKeyRepository.save(item);
        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.ANSWER_KEY_UPDATED,
                    "ANSWER_KEY",
                    String.valueOf(examId),
                    exam.getCourseId(),
                    "Updated answer key slot " + slotId + (wantsVerify ? " (verified)" : ""),
                    Map.of("examId", examId, "slotId", slotId, "verified", wantsVerify)
            );
        }
        return toDto(saved, slotMeta);
    }

    @Transactional(readOnly = true)
    public AnswerKeyExportDto exportAnswerKey(Long examId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertCanAccessAnswerKey(exam, caller);

        List<AnswerKeyItem> rows = answerKeyRepository.findByExamIdOrderByIdAsc(examId);
        AnswerKeyBundleDto bundle = buildBundleDto(exam, rows);

        AnswerKeyExportDto out = new AnswerKeyExportDto();
        out.headerLine = "CONFIDENTIAL - FOR EVALUATORS ONLY";
        out.examId = exam.getId();
        out.paperCode = exam.getPaperCode();
        out.courseId = exam.getCourseId();
        out.title = exam.getTitle();
        out.examDate = exam.getExamDate() != null ? exam.getExamDate().toString() : null;
        out.session = exam.getSession();
        out.isQuiz = bundle.isQuiz;
        out.compactKeySummary = bundle.compactKeySummary;
        out.items = bundle.items;
        if (exam.getApprovalStatus() == ApprovalStatus.APPROVED && exam.getApprovedByName() != null) {
            out.approvalFooter = ApprovalService.formatApprovalFooter(exam);
        }
        return out;
    }

    private void generateAndSaveSlot(Exam exam, ParsedExamSlot slot, Faculty caller) {
        int marks = slot.marks > 0 ? slot.marks : 2;
        boolean isDiagram = isDiagramQuestion(slot.plainText);
        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "answer", Map.of("type", "string"),
                        "scheme", Map.of(
                                "type", "array",
                                "minItems", 1,
                                "items", Map.of(
                                        "type", "object",
                                        "properties", Map.of(
                                                "point", Map.of("type", "string"),
                                                "marks", Map.of("type", "integer")
                                        ),
                                        "required", List.of("point", "marks")
                                )
                        )
                ),
                "required", List.of("answer", "scheme")
        );

        String sysPrompt = "You are a university OBE exam evaluator creating a concise answer key and marking scheme. "
                + "Return ONLY JSON matching {\"answer\": string, \"scheme\": [{\"point\": string, \"marks\": integer}]}. "
                + "Scheme marks must be positive integers summing EXACTLY to the question's total marks.";

        String bestAnswer = "";
        List<SchemePoint> bestScheme = Collections.emptyList();
        List<String> lastErrors = Collections.emptyList();
        boolean valid = false;

        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            String userPrompt = buildAnswerKeyPrompt(slot, marks, isDiagram, lastErrors);
            String raw = nemotronService.generateStructuredJson(sysPrompt, userPrompt, schema, null, 0.2, marks <= 2 ? 220 : 520);

            String parsedAnswer = "";
            List<SchemePoint> parsedScheme = Collections.emptyList();
            if (raw != null && !raw.isBlank()) {
                try {
                    int s = raw.indexOf('{');
                    int e = raw.lastIndexOf('}');
                    if (s != -1 && e > s) {
                        JsonNode root = objectMapper.readTree(raw.substring(s, e + 1));
                        parsedAnswer = root.path("answer").asText("").trim();
                        JsonNode arr = root.get("scheme");
                        if (arr != null && arr.isArray()) {
                            List<SchemePoint> pts = new ArrayList<>();
                            for (JsonNode n : arr) {
                                pts.add(new SchemePoint(n.path("point").asText("").trim(), n.path("marks").asInt(0)));
                            }
                            parsedScheme = pts;
                        }
                    }
                } catch (Exception ex) {
                    logger.debug("Answer key JSON parse failure on slot {} attempt {}", slot.slotId, attempt);
                }
            }

            List<String> errors = validateAnswerAndScheme(
                    parsedAnswer, parsedScheme, marks, slot.subMarks, isDiagram, false);
            if (bestScheme.isEmpty() && !parsedScheme.isEmpty()) {
                bestAnswer = parsedAnswer;
                bestScheme = parsedScheme;
            }
            if (errors.isEmpty()) {
                bestAnswer = parsedAnswer;
                bestScheme = parsedScheme;
                lastErrors = Collections.emptyList();
                valid = true;
                break;
            }
            lastErrors = errors;
            if (!parsedAnswer.isBlank()) {
                bestAnswer = parsedAnswer;
                if (!parsedScheme.isEmpty()) bestScheme = parsedScheme;
            }
            logger.info("Answer key slot {} attempt {} failed validation: {}", slot.slotId, attempt, errors);
        }

        AnswerKeyItem item = answerKeyRepository.findByExamIdAndSlotId(exam.getId(), slot.slotId)
                .orElseGet(AnswerKeyItem::new);
        item.setExamId(exam.getId());
        item.setSlotId(slot.slotId);
        item.setPart(slot.part);
        item.setMarks(marks);
        item.setAnswerText(bestAnswer);
        item.setSchemeJson(serializeScheme(bestScheme));
        item.setVerified(false);
        item.setNeedsManualEntry(!valid);
        item.setValidationError(valid ? null : (lastErrors.isEmpty() ? "needs manual entry" : String.join("; ", lastErrors)));
        item.setGeneratedBy("AI");
        item.setUpdatedBy(caller.getFacultyId());
        item.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        answerKeyRepository.save(item);
    }

    private String buildAnswerKeyPrompt(ParsedExamSlot slot, int marks, boolean isDiagram, List<String> lastErrors) {
        int maxWords = resolveMaxWords(marks);
        StringBuilder sb = new StringBuilder();
        sb.append("Course question slot ").append(slot.slotId).append(" (").append(marks).append(" marks).\n");
        if (slot.subMarks != null && slot.subMarks.size() > 1) {
            sb.append("Sub-part marks split: ").append(slot.subMarks).append(". Produce contiguous scheme points whose marks match each sub-part.\n");
        }
        sb.append("Question: ").append(slot.plainText).append("\n");
        sb.append("Requirements:\n");
        sb.append("- Keep 'answer' concise and strictly at most ").append(maxWords).append(" words.\n");
        sb.append("- Sum of all scheme[].marks MUST equal exactly ").append(marks).append(".\n");
        sb.append("- Every scheme[].point must be non-empty.\n");
        if (isDiagram) {
            sb.append("- Because this question involves a diagram/sketch, include an explicit 'Expected diagram elements: ...' entry in scheme[].point.\n");
        }
        if (lastErrors != null && !lastErrors.isEmpty()) {
            sb.append("Previous attempt failed with: ").append(String.join("; ", lastErrors)).append(". Fix these issues.\n");
        }
        return sb.toString();
    }

    /**
     * Public validation helper tested directly in unit tests.
     */
    public List<String> validateAnswerAndScheme(String answerText,
                                                List<SchemePoint> scheme,
                                                int expectedMarks,
                                                List<Integer> expectedSubMarks,
                                                boolean isDiagram,
                                                boolean manualMode) {
        List<String> errors = new ArrayList<>();
        if (answerText == null || answerText.isBlank()) {
            errors.add("Answer text must not be blank.");
        } else {
            int maxWords = resolveMaxWords(expectedMarks);
            int wc = countWords(answerText);
            if (!manualMode && wc > maxWords) {
                errors.add("Answer exceeds " + maxWords + " words for a " + expectedMarks + "-mark question (found " + wc + ").");
            }
        }

        if (scheme == null || scheme.isEmpty()) {
            errors.add("Marking scheme must contain at least one point.");
            return errors;
        }

        int total = 0;
        boolean hasDiagramElements = false;
        for (int i = 0; i < scheme.size(); i++) {
            SchemePoint sp = scheme.get(i);
            if (sp == null || sp.point == null || sp.point.isBlank()) {
                errors.add("Scheme point #" + (i + 1) + " must not be empty.");
            } else if (sp.point.toLowerCase(Locale.ROOT).contains("diagram element")) {
                hasDiagramElements = true;
            }
            if (sp == null || sp.marks <= 0) {
                errors.add("Scheme point #" + (i + 1) + " must have positive marks.");
            } else {
                total += sp.marks;
            }
        }

        if (total != expectedMarks) {
            errors.add("Scheme marks sum (" + total + ") must equal question marks (" + expectedMarks + ").");
        } else if (expectedSubMarks != null && expectedSubMarks.size() > 1 && !canPartitionBySubMarks(scheme, expectedSubMarks)) {
            errors.add("Scheme marks must align cleanly with sub-part marks " + expectedSubMarks + ".");
        }

        if (!manualMode && isDiagram && !hasDiagramElements) {
            errors.add("Diagram-type question scheme must list 'Expected diagram elements'.");
        }
        return errors;
    }

    private boolean canPartitionBySubMarks(List<SchemePoint> scheme, List<Integer> subMarks) {
        int idx = 0;
        for (int target : subMarks) {
            int acc = 0;
            while (idx < scheme.size() && acc < target) {
                acc += Math.max(0, scheme.get(idx).marks);
                idx++;
            }
            if (acc != target) return false;
        }
        return idx == scheme.size();
    }

    public static int resolveMaxWords(int marks) {
        if (marks <= 2) return 40;
        if (marks <= 13) return 200;
        return 260;
    }

    static boolean isDiagramQuestion(String text) {
        return text != null && DIAGRAM_QUESTION_PATTERN.matcher(text).find();
    }

    private static int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        return text.trim().split("\\s+").length;
    }

    private void assertCanAccessAnswerKey(Exam exam, Faculty caller) {
        if (callerIdentityService.isAdmin(caller)) return;
        if (exam.getFaculty() != null && Objects.equals(exam.getFaculty().getId(), caller.getId())) return;
        if (exam.getCreatedBy() != null && exam.getCreatedBy().equalsIgnoreCase(caller.getFacultyId())) return;
        if (callerIdentityService.isHod(caller) && exam.getFaculty() != null
                && callerIdentityService.sameDepartment(caller, exam.getFaculty())) {
            return;
        }
        throw new ForbiddenException("Access to this answer key is restricted to the paper author, department HOD, or Admin.");
    }

    private Exam getExamOrThrow(Long examId) {
        return examRepository.findById(examId)
                .orElseThrow(() -> new ResourceNotFoundException("Exam not found: " + examId));
    }

    private AnswerKeyBundleDto buildBundleDto(Exam exam, List<AnswerKeyItem> rows) {
        List<ParsedExamSlot> parsedSlots = ExamHtmlSlotParser.parseExamSlots(exam);
        Map<String, ParsedExamSlot> metaMap = parsedSlots.stream()
                .collect(Collectors.toMap(s -> s.slotId, Function.identity(), (a, b) -> a));
        Map<String, AnswerKeyItem> itemMap = rows.stream()
                .collect(Collectors.toMap(AnswerKeyItem::getSlotId, Function.identity(), (a, b) -> a));

        List<AnswerKeyItemDto> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ParsedExamSlot slot : parsedSlots) {
            seen.add(slot.slotId);
            AnswerKeyItem existing = itemMap.get(slot.slotId);
            if (existing != null) {
                items.add(toDto(existing, slot));
            } else {
                AnswerKeyItemDto placeholder = new AnswerKeyItemDto();
                placeholder.examId = exam.getId();
                placeholder.slotId = slot.slotId;
                placeholder.part = slot.part;
                placeholder.marks = slot.marks > 0 ? slot.marks : 2;
                placeholder.subMarks = slot.subMarks != null ? slot.subMarks : Collections.emptyList();
                placeholder.questionText = slot.plainText;
                placeholder.generatedBy = "PENDING";
                items.add(placeholder);
            }
        }
        for (AnswerKeyItem extra : rows) {
            if (!seen.contains(extra.getSlotId())) {
                items.add(toDto(extra, metaMap.get(extra.getSlotId())));
            }
        }

        AnswerKeyBundleDto bundle = new AnswerKeyBundleDto();
        bundle.examId = exam.getId();
        bundle.paperCode = exam.getPaperCode();
        bundle.courseId = exam.getCourseId();
        bundle.title = exam.getTitle();
        boolean quizExam = (exam.getPaperCode() != null && exam.getPaperCode().toUpperCase(Locale.ROOT).contains("-QUIZ-"))
                || (exam.getTitle() != null && exam.getTitle().toUpperCase(Locale.ROOT).startsWith("QUIZ"))
                || items.stream().anyMatch(i -> "Q".equalsIgnoreCase(i.part));
        bundle.isQuiz = quizExam;
        if (quizExam) {
            bundle.compactKeySummary = buildCompactQuizKey(items);
        }
        bundle.aiDraftNotice = "AI draft - faculty must verify";
        bundle.items = items;
        return bundle;
    }

    public static String buildCompactQuizKey(List<AnswerKeyItemDto> items) {
        if (items == null || items.isEmpty()) return "";
        List<String> pairs = new ArrayList<>();
        for (AnswerKeyItemDto item : items) {
            if (item == null || item.slotId == null) continue;
            String num = item.slotId.replaceAll("[^0-9]", "");
            if (num.isEmpty()) num = item.slotId;
            String letter = extractMcqLetter(item.answerText);
            if (!letter.isEmpty()) {
                pairs.add(num + "-" + letter);
            }
        }
        return String.join(", ", pairs);
    }

    private static String extractMcqLetter(String answerText) {
        if (answerText == null || answerText.isBlank()) return "";
        java.util.regex.Matcher m = Pattern.compile("^\\s*\\(?([A-D])\\)?(?:\\b|\\s|\\(|:|-)").matcher(answerText.trim().toUpperCase(Locale.ROOT));
        return m.find() ? m.group(1) : "";
    }

    private AnswerKeyItemDto toDto(AnswerKeyItem row, ParsedExamSlot meta) {
        AnswerKeyItemDto dto = new AnswerKeyItemDto();
        dto.id = row.getId();
        dto.examId = row.getExamId();
        dto.slotId = row.getSlotId();
        dto.part = row.getPart();
        dto.marks = row.getMarks();
        dto.subMarks = meta != null && meta.subMarks != null ? meta.subMarks : Collections.emptyList();
        dto.questionText = meta != null ? meta.plainText : "";
        dto.answerText = row.getAnswerText() != null ? row.getAnswerText() : "";
        dto.scheme = parseScheme(row.getSchemeJson());
        dto.verified = row.isVerified();
        dto.needsManualEntry = row.isNeedsManualEntry();
        dto.validationError = row.getValidationError();
        dto.generatedBy = row.getGeneratedBy();
        dto.updatedBy = row.getUpdatedBy();
        dto.updatedAt = row.getUpdatedAt() != null ? row.getUpdatedAt().toString() : null;
        return dto;
    }

    private List<SchemePoint> parseScheme(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(json, new TypeReference<List<SchemePoint>>() {});
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private String serializeScheme(List<SchemePoint> scheme) {
        if (scheme == null) return "[]";
        try {
            return objectMapper.writeValueAsString(scheme);
        } catch (Exception ex) {
            return "[]";
        }
    }
}
