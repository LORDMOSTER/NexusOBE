package com.nandhatech.nexusobe.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.dto.figure.FigureDtos.FigureSummaryDto;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import com.nandhatech.nexusobe.service.*;
import com.nandhatech.nexusobe.service.ExamConfigValidator.ValidationOutcome;
import com.nandhatech.nexusobe.service.ExamGenerationJobService.ExamGenerationJob;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService.ValidationResult;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/exam")
@CrossOrigin(origins = "*")
public class ExamGenerationController {

    private static final Logger logger = LoggerFactory.getLogger(ExamGenerationController.class);

    @Autowired
    private ExamTemplateBuilder templateBuilder;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private HistoricalQuestionRepository historicalQuestionRepository;

    @Autowired
    private ExamRepository examRepository;

    @Autowired
    private ExamPlannerService plannerService;

    @Autowired
    private ExamSlotGeneratorService slotGeneratorService;

    @Autowired
    private ExamSlotValidatorService validatorService;

    @Autowired(required = false)
    private McqValidatorService mcqValidatorService;

    @Autowired(required = false)
    private AnswerKeyService answerKeyService;

    @Autowired
    private ComplianceReportService complianceReportService;

    @Autowired
    private ExamGenerationJobService jobService;

    @Autowired
    private ExamCodeService examCodeService;

    @Autowired
    private ExamConfigValidator examConfigValidator;

    @Autowired
    private FacultyRepository facultyRepository;

    @Autowired
    private InstructionParser instructionParser;

    @Autowired(required = false)
    private InstructionSatisfactionChecker satisfactionChecker;

    @Autowired(required = false)
    private SlotLockGuard slotLockGuard;

    private InstructionSatisfactionChecker resolveSatisfactionChecker() {
        if (satisfactionChecker == null) {
            satisfactionChecker = new InstructionSatisfactionChecker(validatorService, new BlueprintConfigService());
        }
        return satisfactionChecker;
    }

    private SlotLockGuard resolveSlotLockGuard() {
        if (slotLockGuard == null) {
            slotLockGuard = new SlotLockGuard(new BlueprintConfigService());
        }
        return slotLockGuard;
    }

    @Autowired(required = false)
    private com.nandhatech.nexusobe.service.CourseAllocationService courseAllocationService;

    @Autowired(required = false)
    private com.nandhatech.nexusobe.service.ActivityLogger activityLogger;

    @Autowired(required = false)
    private FigureService figureService;

    @Autowired(required = false)
    private com.nandhatech.nexusobe.service.QuestionBankService questionBankService;

    @Autowired(required = false)
    private TamilTranslationService tamilTranslationService;

    @Autowired(required = false)
    private VaultService vaultService;

    @Autowired(required = false)
    private DiagramGenerationService diagramGenerationService;

    @Autowired(required = false)
    private com.nandhatech.nexusobe.diagram.DiagramGeneratorRegistry diagramGeneratorRegistry;

    @Value("${exam.duplicate.threshold:0.82}")
    private double duplicateThreshold;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public static class ExamGenerationRequest {
        public String examType;
        public String units;
        public String subject;
        public String courseId;
        public int pattern = 1;
        public String patternCode;
        public String maxMarks;
        public String part; // "A", "B", or "C"
        public Long examId;
        public String model;
        public Long teacherId;
        public String title;
        public String examDate;
        public String session;
        public String paperLanguage;
    }

    public static class GeneratePaperRequest {
        public String courseId;
        public String subject;
        public String examType;
        public int pattern = 1;
        public String patternCode;
        public String maxMarks;
        public String model;
        public Long examId;
        public Long teacherId;
        public String title;
        public String examDate;
        public String session;
        public String paperLanguage;
    }

    public static class SlotEditRequest {
        public Long examId;
        public ExamPlan plan;
        public String slotId;
        public String instruction;
        public SlotContent currentSlot;
        public String selectedText;
        public List<String> otherSlotTexts;
        public String model;
        public boolean checkOnly;
        public Long variationSeed;
        public Long selectedFigureId;
        public List<String> explicitTargetSlots;
        public Map<String, SlotContent> slotContentsById;
        public Map<String, String> paperSlotTexts;
        public Map<String, List<String>> avoidProposalsBySlot;
        public String diagramType;
        public String diagramTemplateId;
        public Integer diagramDifficulty;
    }

    public static class SlotApplyRequest {
        public Long examId;
        public String slotId;
        public PlannedSlot updatedSlot;
        public String action;
        public Long seed;
        public Integer attemptCount;
        public List<String> failedCheckCodes;
    }

    private void requireAllowedRole(String userRole) {
        if (userRole != null && !userRole.isBlank()) {
            String upper = userRole.trim().toUpperCase(Locale.ROOT);
            if (!"ROLE_ADMIN".equals(upper) && !"ROLE_HOD".equals(upper) && !"ROLE_FACULTY".equals(upper)) {
                throw new SecurityException("Unauthorized role for exam generation.");
            }
        }
    }

    @GetMapping("/course-readiness/{courseId}")
    public ResponseEntity<?> getCourseReadiness(@PathVariable String courseId,
                                                @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAllowedRole(userRole);
        Optional<Course> opt = courseRepository.findById(courseId.trim());
        if (opt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Course c = opt.get();
        long confirmedCount = historicalQuestionRepository.countVisibleByCourseAndTagStatus(
                c.getCourseId(), "CONFIRMED", OffsetDateTime.now(ZoneId.of("Asia/Kolkata")));
        List<Integer> emptyUnits = new ArrayList<>();
        Map<Integer, SyllabusUnit> byNum = new LinkedHashMap<>();
        if (c.getSyllabusUnits() != null) {
            for (SyllabusUnit u : c.getSyllabusUnits()) {
                if (u != null && u.getUnitNumber() != null) byNum.put(u.getUnitNumber(), u);
            }
        }
        for (int u = 1; u <= 5; u++) {
            SyllabusUnit su = byNum.get(u);
            if (su == null || su.getContent() == null || su.getContent().isBlank()) {
                emptyUnits.add(u);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("courseId", c.getCourseId());
        out.put("courseName", c.getCourseName());
        out.put("confirmedQuestionCount", confirmedCount);
        out.put("emptyUnits", emptyUnits);
        out.put("hasStyleExamples", confirmedCount > 0);
        return ResponseEntity.ok(out);
    }

    /**
     * Per-part generation endpoint kept backward-compatible for ExamWizard.jsx,
     * gated by ExamConfigValidator before any planner or AI call.
     */
    @PostMapping("/generate")
    public ResponseEntity<?> generateExam(@Valid @RequestBody ExamGenerationRequest request,
                                          @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                          @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                          @RequestHeader(value = "X-User-Role", required = false) String userRole,
                                          @RequestHeader(value = "X-Client-Session", required = false) String clientSessionId) {
        requireAllowedRole(userRole);
        int requestedPattern = "EG_5x20_EITHER_OR".equalsIgnoreCase(request.patternCode) ? 3 : request.pattern;
        ValidationOutcome cfg = examConfigValidator.validate(
                request.courseId,
                request.subject,
                request.examType,
                requestedPattern,
                request.maxMarks,
                request.examDate,
                request.session
        );
        if (!cfg.isValid()) {
            return ResponseEntity.status(422).body(Map.of(
                    "code", "CONFIG_INVALID",
                    "details", cfg.errors
            ));
        }

        Course course = cfg.resolvedCourse;
        int pattern = cfg.pattern;
        String examType = cfg.blueprintExamType;
        String part = (request.part != null && !request.part.isBlank()) ? request.part.trim().toUpperCase(Locale.ROOT) : "A";

        Long resolvedExamId = request.examId;
        String resolvedPaperCode = null;
        Exam existing = resolvedExamId != null ? examRepository.findById(resolvedExamId).orElse(null) : null;
        if (existing != null && existing.getApprovalStatus() == com.nandhatech.nexusobe.model.ApprovalStatus.APPROVED) {
            throw new com.nandhatech.nexusobe.exception.ForbiddenException(
                    "Paper is approved and frozen. Ask your HOD to reopen before regenerating.");
        }
        Faculty faculty = existing != null && existing.getFaculty() != null
                ? existing.getFaculty()
                : (headerFacultyId != null && !headerFacultyId.isBlank()
                        ? facultyRepository.findByFacultyId(headerFacultyId.trim()).orElse(null)
                        : (request.teacherId != null ? facultyRepository.findById(request.teacherId).orElse(null)
                                : (headerUserId != null ? facultyRepository.findById(headerUserId).orElse(null) : null)));
        if (faculty == null) {
            List<Faculty> allFaculty = facultyRepository.findAll();
            if (!allFaculty.isEmpty()) faculty = allFaculty.get(0);
        }
        if (courseAllocationService != null && faculty != null) {
            courseAllocationService.assertFacultyAllowedForCourse(course.getCourseId(), faculty);
        }
        if (faculty != null) {
            Exam targetExam = existing != null ? existing : new Exam();
            String previousStatus = existing != null ? existing.getStatus() : null;
            targetExam.setFaculty(faculty);
            targetExam.setTitle(request.title != null && !request.title.isBlank()
                    ? request.title.trim()
                    : (examType + " - " + course.getCourseId() + " " + course.getCourseName()));
            targetExam.setCourseId(course.getCourseId());
            targetExam.setExamDate(cfg.examDate);
            targetExam.setSession(cfg.session);
            targetExam.setPaperLanguage(com.nandhatech.nexusobe.model.PaperLanguage.parseOrDefault(request.paperLanguage));
            if (targetExam.getStatus() == null || targetExam.getStatus().isBlank()) {
                targetExam.setStatus("DRAFT");
            }
            if (!"COMPLETED".equalsIgnoreCase(targetExam.getStatus())) {
                targetExam.setStage("GENERATING");
            }
            if (targetExam.getCreatedAt() == null) {
                targetExam.setCreatedAt(LocalDateTime.now());
            }
            targetExam.setUpdatedAt(LocalDateTime.now());
            targetExam.recordSavedBy(faculty.getId(), faculty.getFullName(), clientSessionId, LocalDateTime.now());
            Exam saved = examCodeService.saveExamWithCodePolicy(
                    targetExam, previousStatus, course.getCourseId(), examType, cfg.examDate, false);
            resolvedExamId = saved.getId();
            resolvedPaperCode = saved.getPaperCode();
        }

        ExamPlan plan = plannerService.buildPlan(course, examType, pattern);
        plan.paperLanguage = com.nandhatech.nexusobe.model.PaperLanguage.parseOrDefault(request.paperLanguage).name();
        List<HistoricalQuestion> archive = new ArrayList<>(historicalQuestionRepository.findForEngine(course.getCourseId()));
        if (questionBankService != null) {
            archive.addAll(questionBankService.getApprovedBankStyleExamples(course));
        }

        List<GeneratedSlotResult> slotResults = slotGeneratorService.generateSlots(
                plan, part, archive, request.model, null);

        String renderedHtml = templateBuilder.renderPartHtmlFromSlots(plan, slotResults, part);
        Long finalVersion = null;
        if (resolvedExamId != null) {
            savePartialReport(resolvedExamId, plan, slotResults);
            if ("Q".equalsIgnoreCase(part) && answerKeyService != null) {
                try {
                    answerKeyService.autoSaveMcqAnswerKeys(resolvedExamId, plan, slotResults);
                } catch (Exception ex) {
                    logger.warn("Auto-saving MCQ answer key failed for exam {}: {}", resolvedExamId, ex.getMessage());
                }
            }
            finalVersion = examRepository.findById(resolvedExamId).map(Exam::getVersion).orElse(null);
        }
        if (activityLogger != null && faculty != null) {
            activityLogger.log(faculty, com.nandhatech.nexusobe.model.ActivityAction.EXAM_GENERATED,
                    "EXAM", resolvedExamId != null ? String.valueOf(resolvedExamId) : course.getCourseId(),
                    course.getCourseId(),
                    "Generated Part " + part + " for " + (resolvedPaperCode != null ? resolvedPaperCode : course.getCourseId()),
                    Map.of("part", part, "paperCode", String.valueOf(resolvedPaperCode)));
        }
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                .header("Access-Control-Expose-Headers", "X-Exam-Id, X-Paper-Code, X-Exam-Version");
        if (resolvedExamId != null) {
            builder.header("X-Exam-Id", String.valueOf(resolvedExamId));
        }
        if (resolvedPaperCode != null && !resolvedPaperCode.isBlank()) {
            builder.header("X-Paper-Code", resolvedPaperCode);
        }
        if (finalVersion != null) {
            builder.header("X-Exam-Version", String.valueOf(finalVersion));
        }
        return builder.body(renderedHtml);
    }

    /**
     * Launches full-paper asynchronous slot-by-slot generation and assigns the unique
     * paperCode + validated examDate/session immediately on the Exam record.
     * Gated by ExamConfigValidator: returns HTTP 422 {code:"CONFIG_INVALID", details:[...]} on failure.
     */
    @PostMapping("/generate-paper")
    public ResponseEntity<?> generatePaperAsync(@Valid @RequestBody GeneratePaperRequest request,
                                                @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                                @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                                @RequestHeader(value = "X-User-Role", required = false) String userRole,
                                                @RequestHeader(value = "X-Client-Session", required = false) String clientSessionId) {
        requireAllowedRole(userRole);
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Request body is required."));
        }

        int requestedPattern2 = "EG_5x20_EITHER_OR".equalsIgnoreCase(request.patternCode) ? 3 : request.pattern;
        ValidationOutcome cfg = examConfigValidator.validate(
                request.courseId,
                request.subject,
                request.examType,
                requestedPattern2,
                request.maxMarks,
                request.examDate,
                request.session
        );
        if (!cfg.isValid()) {
            return ResponseEntity.status(422).body(Map.of(
                    "code", "CONFIG_INVALID",
                    "details", cfg.errors
            ));
        }

        Course course = cfg.resolvedCourse;
        int pattern = cfg.pattern;
        String examType = cfg.blueprintExamType;

        Exam existing = (request.examId != null)
                ? examRepository.findById(request.examId).orElse(null)
                : null;
        if (existing != null && existing.getApprovalStatus() == com.nandhatech.nexusobe.model.ApprovalStatus.APPROVED) {
            throw new com.nandhatech.nexusobe.exception.ForbiddenException(
                    "Paper is approved and frozen. Ask your HOD to reopen before regenerating.");
        }

        Faculty faculty = null;
        if (existing != null && existing.getFaculty() != null) {
            faculty = existing.getFaculty();
        } else if (request.teacherId != null) {
            faculty = facultyRepository.findById(request.teacherId).orElse(null);
        }
        if (faculty == null && headerFacultyId != null && !headerFacultyId.isBlank()) {
            faculty = facultyRepository.findByFacultyId(headerFacultyId.trim()).orElse(null);
        }
        if (faculty == null && headerUserId != null) {
            faculty = facultyRepository.findById(headerUserId).orElse(null);
        }
        if (faculty == null) {
            List<Faculty> allFaculty = facultyRepository.findAll();
            if (!allFaculty.isEmpty()) {
                faculty = allFaculty.get(0);
            }
        }
        if (faculty == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Faculty record not found to own exam."));
        }
        if (courseAllocationService != null) {
            courseAllocationService.assertFacultyAllowedForCourse(course.getCourseId(), faculty);
        }

        String resolvedTitle = (request.title != null && !request.title.isBlank())
                ? request.title.trim()
                : (examType + " - " + course.getCourseId() + " " + course.getCourseName());

        Exam targetExam = existing != null ? existing : new Exam();
        String previousStatus = existing != null ? existing.getStatus() : null;
        targetExam.setFaculty(faculty);
        targetExam.setTitle(resolvedTitle);
        targetExam.setCourseId(course.getCourseId());
        targetExam.setExamDate(cfg.examDate);
        targetExam.setSession(cfg.session);
        targetExam.setPaperLanguage(com.nandhatech.nexusobe.model.PaperLanguage.parseOrDefault(request.paperLanguage));
        if (targetExam.getStatus() == null || targetExam.getStatus().isBlank()) {
            targetExam.setStatus("DRAFT");
        }
        if (!"COMPLETED".equalsIgnoreCase(targetExam.getStatus())) {
            targetExam.setStage("GENERATING");
        }
        if (targetExam.getCreatedAt() == null) {
            targetExam.setCreatedAt(LocalDateTime.now());
        }
        targetExam.setUpdatedAt(LocalDateTime.now());
        targetExam.recordSavedBy(faculty.getId(), faculty.getFullName(), clientSessionId, LocalDateTime.now());

        Exam persistedExam = examCodeService.saveExamWithCodePolicy(
                targetExam,
                previousStatus,
                course.getCourseId(),
                examType,
                cfg.examDate,
                false
        );

        ExamGenerationJob job = jobService.startPaperJob(
                course,
                examType,
                pattern,
                request.model,
                persistedExam.getId(),
                persistedExam.getPaperCode(),
                persistedExam.getExamDate(),
                persistedExam.getSession(),
                persistedExam.getPaperLanguage().name()
        );
        if (activityLogger != null) {
            activityLogger.log(faculty, com.nandhatech.nexusobe.model.ActivityAction.EXAM_GENERATED,
                    "EXAM", String.valueOf(persistedExam.getId()), course.getCourseId(),
                    "Started AI paper generation for " + persistedExam.getPaperCode(),
                    Map.of("examId", persistedExam.getId(), "paperCode", String.valueOf(persistedExam.getPaperCode())));
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jobId", job.jobId);
        response.put("status", job.status);
        response.put("totalSlots", job.totalSlots);
        response.put("plan", job.plan);
        response.put("partProgress", job.partProgress);
        response.put("examId", persistedExam.getId());
        response.put("paperCode", persistedExam.getPaperCode());
        response.put("examDate", persistedExam.getExamDate());
        response.put("session", persistedExam.getSession());
        response.put("stage", persistedExam.getStage());
        response.put("version", persistedExam.getVersion());
        return ResponseEntity.ok(response);
    }

    /**
     * Polls generation progress and finished slots for a given jobId.
     */
    @GetMapping("/jobs/{id}")
    public ResponseEntity<?> getJobStatus(@PathVariable String id,
                                          @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAllowedRole(userRole);
        ExamGenerationJob job = jobService.getJob(id);
        if (job == null) {
            return ResponseEntity.notFound().build();
        }
        int pct = job.totalSlots > 0 ? (int) Math.round((job.completedSlots * 100.0) / job.totalSlots) : 0;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jobId", job.jobId);
        out.put("examId", job.examId);
        out.put("paperCode", job.paperCode);
        out.put("examDate", job.examDate);
        out.put("session", job.session);
        out.put("status", job.status);
        out.put("completedSlots", job.completedSlots);
        out.put("totalSlots", job.totalSlots);
        out.put("progressPercent", pct);
        out.put("plan", job.plan);
        out.put("finishedSlots", job.finishedSlots);
        out.put("partProgress", job.partProgress);
        out.put("manualFallbackSlots", job.manualFallbackSlots);
        out.put("html", job.html);
        out.put("complianceReport", job.complianceReport);
        out.put("error", job.error);
        if (job.examId != null && "COMPLETED".equals(job.status)) {
            examRepository.findById(job.examId).ifPresent(ex -> out.put("version", ex.getVersion()));
        }
        return ResponseEntity.ok(out);
    }

    @PostMapping("/jobs/{jobId}/slots/{slotId}/manual-fallback")
    public ResponseEntity<?> markSlotManual(@PathVariable String jobId,
                                            @PathVariable String slotId,
                                            @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAllowedRole(userRole);
        ExamGenerationJob updated = jobService.markSlotManualFallback(jobId, slotId);
        if (updated == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(Map.of(
                "jobId", updated.jobId,
                "manualFallbackSlots", updated.manualFallbackSlots,
                "partProgress", updated.partProgress
        ));
    }

    /**
     * Re-generates or edits a single slot without touching any other slot in the paper.
     */
    @PostMapping("/slot/edit")
    public ResponseEntity<?> editSingleSlot(@RequestBody SlotEditRequest request,
                                            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
                                            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Request body is required."));
        }

        Exam loadedExam = null;
        ExamPlan plan = request.plan;
        if (request.examId != null) {
            loadedExam = examRepository.findById(request.examId).orElse(null);
            if (plan == null && loadedExam != null && loadedExam.getPlanJson() != null && !loadedExam.getPlanJson().isBlank()) {
                try {
                    plan = objectMapper.readValue(loadedExam.getPlanJson(), ExamPlan.class);
                } catch (Exception e) {
                    logger.warn("Could not parse planJson on exam {}: {}", request.examId, e.getMessage());
                }
            }
        }
        if (plan == null || plan.slots == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Valid examId with saved plan or inline plan is required."));
        }

        // Parse EditIntent deterministically BEFORE checking slotId so named slots & paper-wide requests work cleanly
        EditIntent intent = instructionParser.parseIntent(request.instruction, request.slotId, plan);
        if (!request.checkOnly && intent.action == EditAction.UNKNOWN) {
            Map<String, Object> clarifyOut = new LinkedHashMap<>();
            clarifyOut.put("status", "CLARIFY");
            clarifyOut.put("clarify", true);
            clarifyOut.put("action", "UNKNOWN");
            clarifyOut.put("clarifyingQuestion", intent.clarifyingQuestion != null
                    ? intent.clarifyingQuestion
                    : "How should I edit this question (for example: replace it, shorten it, change the verb, or add a diagram)?");
            clarifyOut.put("proposals", Collections.emptyList());
            return ResponseEntity.ok(clarifyOut);
        }
        if (!request.checkOnly && intent.action == EditAction.KEEP) {
            Map<String, Object> keepOut = new LinkedHashMap<>();
            keepOut.put("status", "CLARIFY");
            keepOut.put("clarify", true);
            keepOut.put("action", "KEEP");
            keepOut.put("clarifyingQuestion", "You asked to keep this question as is — no change was generated. What would you like me to change instead?");
            keepOut.put("proposals", Collections.emptyList());
            return ResponseEntity.ok(keepOut);
        }

        // Paper-wide figure scan (e.g., "add figures to this paper", "diagram for any possible question")
        if (!request.checkOnly && intent.paperWideFigure && figureService != null) {
            boolean requireFacts = intent.action == EditAction.FIGURE_QUESTION;
            List<Map<String, Object>> matchingSlots = new ArrayList<>();
            for (PlannedSlot ps : plan.slots) {
                if (ps == null || ps.id == null) continue;
                List<FigureSummaryDto> cands = figureService.findCandidateFiguresForSlot(plan.courseId, ps, requireFacts, 2);
                if (!cands.isEmpty()) {
                    FigureSummaryDto top = cands.get(0);
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("slotId", ps.id);
                    row.put("qNo", ps.qNo);
                    row.put("unit", ps.unit);
                    row.put("co", ps.co);
                    row.put("bloomLevel", ps.bloomLevel);
                    row.put("marks", ps.marks);
                    row.put("reason", top.matchReason != null && !top.matchReason.isBlank()
                            ? top.matchReason
                            : ("Unit " + ps.unit + " · " + ps.co + " match"));
                    row.put("figures", cands);
                    matchingSlots.add(row);
                }
            }
            Map<String, Object> scanOut = new LinkedHashMap<>();
            scanOut.put("status", "PAPER_FIGURE_SCAN");
            scanOut.put("action", intent.action.name());
            scanOut.put("paperWideFigure", true);
            scanOut.put("originalInstruction", request.instruction);
            scanOut.put("matchingSlots", matchingSlots);
            scanOut.put("message", matchingSlots.isEmpty()
                    ? "There is no matching figure for any question in this course yet."
                    : "Found matching usable figures for " + matchingSlots.size() + " question slot(s). Pick one to use:");
            scanOut.put("proposals", Collections.emptyList());
            return ResponseEntity.ok(scanOut);
        }

        List<String> targetSlotIds = new ArrayList<>();
        if (request.explicitTargetSlots != null && !request.explicitTargetSlots.isEmpty()) {
            for (String s : request.explicitTargetSlots) {
                if (s != null && !s.isBlank() && targetSlotIds.size() < InstructionParser.MAX_SLOTS_PER_MESSAGE) {
                    targetSlotIds.add(s.trim());
                }
            }
        } else if (!intent.targetSlots.isEmpty()) {
            targetSlotIds.addAll(intent.targetSlots);
        } else if (request.slotId != null && !request.slotId.isBlank()) {
            targetSlotIds.add(request.slotId.trim());
        }

        if (targetSlotIds.isEmpty()) {
            List<Map<String, Object>> availableSlots = new ArrayList<>();
            for (PlannedSlot ps : plan.slots) {
                if (ps == null || ps.id == null) continue;
                Map<String, Object> sMeta = new LinkedHashMap<>();
                sMeta.put("slotId", ps.id);
                sMeta.put("qNo", ps.qNo);
                sMeta.put("part", ps.part);
                sMeta.put("unit", ps.unit);
                sMeta.put("co", ps.co);
                sMeta.put("bloomLevel", ps.bloomLevel);
                sMeta.put("marks", ps.marks);
                availableSlots.add(sMeta);
            }
            Map<String, Object> targetErr = new LinkedHashMap<>();
            targetErr.put("code", "TARGET_REQUIRED");
            targetErr.put("message", "Which question?");
            targetErr.put("availableSlots", availableSlots);
            targetErr.put("proposals", Collections.emptyList());
            return ResponseEntity.status(422).body(targetErr);
        }

        // Generate a fresh validated diagram + question when asked in chat
        if (!request.checkOnly
                && request.selectedFigureId == null
                && intent.action == EditAction.GENERATE_DIAGRAM
                && diagramGenerationService != null
                && request.examId != null) {
            String firstTargetId = targetSlotIds.get(0);
            PlannedSlot firstSlot = plan.slots.stream()
                    .filter(s -> firstTargetId.equalsIgnoreCase(s.id))
                    .findFirst()
                    .orElse(null);
            String resolvedType = (request.diagramType != null && !request.diagramType.isBlank())
                    ? request.diagramType.trim().toUpperCase(Locale.ROOT)
                    : null;
            if (resolvedType == null && diagramGeneratorRegistry != null) {
                String hintCorpus = String.join(" ",
                        request.instruction != null ? request.instruction : "",
                        firstSlot != null && firstSlot.topic != null ? firstSlot.topic : "",
                        firstSlot != null && firstSlot.unitTitle != null ? firstSlot.unitTitle : "",
                        plan.courseName != null ? plan.courseName : ""
                ).trim();
                resolvedType = diagramGeneratorRegistry.inferTypeFromText(hintCorpus)
                        .map(Enum::name)
                        .orElse(null);
            }
            if (resolvedType == null) {
                Map<String, Object> typeErr = new LinkedHashMap<>();
                typeErr.put("code", "TYPE_REQUIRED");
                typeErr.put("message", "Which diagram type should I generate for " + firstTargetId + "?");
                typeErr.put("slotId", firstTargetId);
                typeErr.put("choices", List.of("CIRCUIT", "FLOWCHART", "TREE"));
                typeErr.put("originalInstruction", request.instruction);
                typeErr.put("proposals", Collections.emptyList());
                return ResponseEntity.status(422).body(typeErr);
            }

            String effFacultyId = (callerFacultyId != null && !callerFacultyId.isBlank())
                    ? callerFacultyId
                    : (loadedExam != null && loadedExam.getFaculty() != null ? loadedExam.getFaculty().getFacultyId() : null);
            var genReq = new com.nandhatech.nexusobe.dto.figure.FigureDtos.GenerateDiagramRequest();
            genReq.type = resolvedType;
            genReq.templateId = request.diagramTemplateId;
            genReq.difficulty = request.diagramDifficulty;
            genReq.seed = request.variationSeed;
            genReq.topicHint = request.instruction;
            Map<String, Object> genOut = diagramGenerationService.generateForExamSlot(
                    request.examId, firstTargetId, genReq, callerUserId, effFacultyId);
            Map<String, Object> propItem = new LinkedHashMap<>(genOut);
            propItem.putIfAbsent("instructionSummary", "Generated " + resolvedType + " diagram & question");
            Map<String, Object> resp = new LinkedHashMap<>(genOut);
            resp.put("action", "GENERATE_DIAGRAM");
            resp.put("proposals", List.of(propItem));
            return ResponseEntity.ok(resp);
        }

        // Handle figure search BEFORE running text generation when slot(s) are known and no figure is chosen yet
        if (!request.checkOnly
                && request.selectedFigureId == null
                && figureService != null
                && (intent.action == EditAction.ADD_FIGURE || intent.action == EditAction.FIGURE_QUESTION)) {
            String firstTargetId = targetSlotIds.get(0);
            PlannedSlot firstSlot = plan.slots.stream()
                    .filter(s -> firstTargetId.equalsIgnoreCase(s.id))
                    .findFirst()
                    .orElse(null);
            if (firstSlot != null) {
                boolean requireFacts = intent.action == EditAction.FIGURE_QUESTION;
                List<FigureSummaryDto> cands = figureService.findCandidateFiguresForSlot(plan.courseId, firstSlot, requireFacts, 3);
                Map<String, Object> slotMeta = new LinkedHashMap<>();
                slotMeta.put("slotId", firstSlot.id);
                slotMeta.put("unit", firstSlot.unit);
                slotMeta.put("co", firstSlot.co);
                slotMeta.put("bloomLevel", firstSlot.bloomLevel);
                slotMeta.put("marks", firstSlot.marks);
                slotMeta.put("topic", firstSlot.topic);

                Map<String, Object> figResp = new LinkedHashMap<>();
                figResp.put("action", intent.action.name());
                figResp.put("slotId", firstSlot.id);
                figResp.put("targetSlotIds", targetSlotIds);
                figResp.put("slotMeta", slotMeta);
                figResp.put("originalInstruction", request.instruction);
                figResp.put("proposals", Collections.emptyList());
                if (!cands.isEmpty()) {
                    figResp.put("status", "FIGURE_OPTIONS");
                    figResp.put("figures", cands);
                    figResp.put("message", requireFacts
                            ? "Pick a confirmed figure to write this question from its facts:"
                            : "Pick a matching figure to attach to this question:");
                } else {
                    figResp.put("status", "NO_FIGURE_MATCH");
                    figResp.put("figures", Collections.emptyList());
                    figResp.put("message", "There is no matching figure for this question yet.");
                }
                return ResponseEntity.ok(figResp);
            }
        }

        Course course = (plan.courseId != null && !plan.courseId.isBlank())
                ? courseRepository.findById(plan.courseId.trim()).orElse(null)
                : null;
        Map<Integer, List<String>> unitTopicsByUnit = new LinkedHashMap<>();
        if (course != null && course.getSyllabusUnits() != null) {
            for (SyllabusUnit su : course.getSyllabusUnits()) {
                if (su == null || su.getUnitNumber() == null) continue;
                try {
                    unitTopicsByUnit.put(su.getUnitNumber(), plannerService.splitUnitIntoTopics(su, su.getUnitNumber()));
                } catch (Exception ignored) {}
            }
        }

        List<HistoricalQuestion> archive = (plan.courseId != null && !plan.courseId.isBlank())
                ? historicalQuestionRepository.findForEngine(plan.courseId)
                : Collections.emptyList();

        InstructionSatisfactionChecker checker = resolveSatisfactionChecker();
        SlotLockGuard lockGuard = resolveSlotLockGuard();

        // Live mutable maps for sequential multi-slot processing so earlier slots feed the avoid-list of later slots
        Map<String, String> liveTextsBySlot = new LinkedHashMap<>();
        if (request.paperSlotTexts != null) {
            liveTextsBySlot.putAll(request.paperSlotTexts);
        }
        Map<String, String> liveSubTopicBySlot = new LinkedHashMap<>();
        for (PlannedSlot ps : plan.slots) {
            if (ps == null || ps.id == null) continue;
            if (ps.subTopic != null && !ps.subTopic.isBlank()) {
                liveSubTopicBySlot.put(ps.id, ps.subTopic);
            } else {
                String txt = liveTextsBySlot.get(ps.id);
                List<String> uTopics = unitTopicsByUnit.getOrDefault(ps.unit, Collections.emptyList());
                String st = checker.assignSubTopic(txt != null ? txt : ps.topic, uTopics);
                if (st != null) liveSubTopicBySlot.put(ps.id, st);
            }
        }

        List<Map<String, Object>> proposalsOut = new ArrayList<>();
        com.nandhatech.nexusobe.model.PaperLanguage reqLang =
                com.nandhatech.nexusobe.model.PaperLanguage.parseOrDefault(plan.paperLanguage);

        for (String targetId : targetSlotIds) {
            PlannedSlot targetSlot = plan.slots.stream()
                    .filter(s -> targetId.equalsIgnoreCase(s.id))
                    .findFirst()
                    .orElse(null);
            if (targetSlot == null) continue;

            SlotContent beforeContent = (request.slotContentsById != null && request.slotContentsById.containsKey(targetSlot.id))
                    ? request.slotContentsById.get(targetSlot.id)
                    : request.currentSlot;

            List<String> otherTexts = new ArrayList<>();
            if (!liveTextsBySlot.isEmpty()) {
                for (Map.Entry<String, String> entry : liveTextsBySlot.entrySet()) {
                    if (!targetSlot.id.equalsIgnoreCase(entry.getKey()) && entry.getValue() != null && !entry.getValue().isBlank()) {
                        otherTexts.add(entry.getValue());
                    }
                }
            } else if (request.otherSlotTexts != null) {
                otherTexts.addAll(request.otherSlotTexts);
            }

            Set<String> usedSubTopicsSamePart = new HashSet<>();
            for (PlannedSlot ps : plan.slots) {
                if (ps == null || ps.id == null || targetSlot.id.equalsIgnoreCase(ps.id)) continue;
                if (ps.part != null && ps.part.equalsIgnoreCase(targetSlot.part)) {
                    String st = liveSubTopicBySlot.get(ps.id);
                    if (st != null && !st.isBlank()) usedSubTopicsSamePart.add(st.toLowerCase(Locale.ROOT));
                }
            }

            int effectiveUnit = (intent.constraints != null && intent.constraints.unitOverride != null)
                    ? intent.constraints.unitOverride : targetSlot.unit;
            List<String> unitTopics = unitTopicsByUnit.getOrDefault(effectiveUnit,
                    targetSlot.topic != null ? List.of(targetSlot.topic) : Collections.emptyList());

            List<String> avoidProposals = (request.avoidProposalsBySlot != null && request.avoidProposalsBySlot.containsKey(targetSlot.id))
                    ? request.avoidProposalsBySlot.get(targetSlot.id)
                    : Collections.emptyList();

            ParsedInstruction directive = instructionParser.parse(
                    request.instruction, targetSlot.marks, targetSlot.subMarks, targetSlot.id, plan);
            boolean isMcq = targetSlot.part != null && "Q".equalsIgnoreCase(targetSlot.part);

            if (request.checkOnly && beforeContent != null) {
                CheckReport checkRep = checker.checkCandidate(
                        null, null, targetSlot, targetSlot, null, beforeContent,
                        archive, otherTexts, usedSubTopicsSamePart, unitTopics, Collections.emptyList(), duplicateThreshold);
                boolean checkIsSplit = beforeContent.subparts != null && beforeContent.subparts.size() > 1;
                Map<String, Object> checkOut = new LinkedHashMap<>();
                checkOut.put("slotId", targetSlot.id);
                checkOut.put("status", checkRep.allPassed ? "VALID" : "RULE_WARNING");
                checkOut.put("proposal", beforeContent);
                checkOut.put("beforeSlot", beforeContent);
                checkOut.put("renderedHtml", templateBuilder.renderSlotQuestionHtml(beforeContent, targetSlot.id, reqLang.name()));
                checkOut.put("valid", checkRep.allPassed);
                checkOut.put("needsReview", !checkRep.allPassed);
                checkOut.put("reviewReason", checkRep.allPassed ? null : String.join("; ", checkRep.failureReasons));
                checkOut.put("violations", checkRep.failureReasons);
                checkOut.put("checks", checkRep.checks);
                checkOut.put("failedCheckCodes", checkRep.failedCodes);
                checkOut.put("changedChips", Collections.emptyList());
                checkOut.put("similarity", checkRep.maxSimilarity);
                checkOut.put("matchedDuplicate", checkRep.matchedDuplicate);
                checkOut.put("attemptLogs", Collections.emptyList());
                checkOut.put("attemptCount", 1);
                checkOut.put("seed", 0L);
                checkOut.put("instructionSummary", "Inspect slot compliance");
                checkOut.put("parsedShape", "KEEP");
                checkOut.put("effectiveShape", checkIsSplit ? "SPLIT" : "SINGLE");
                checkOut.put("effectiveMarks", targetSlot.marks);
                checkOut.put("effectiveBloom", targetSlot.bloomLevel);
                checkOut.put("effectiveSubMarks", targetSlot.subMarks);
                checkOut.put("shapeChanged", false);
                checkOut.put("isCheckOnly", true);
                proposalsOut.add(checkOut);
                continue;
            }

            GeneratedSlotResult res;
            if (request.selectedFigureId != null && figureService != null) {
                if (intent.action == EditAction.ADD_FIGURE) {
                    res = figureService.proposeAttachmentForSlot(
                            request.selectedFigureId, targetSlot, beforeContent, request.instruction);
                } else {
                    res = figureService.generateChatQuestionFromFigure(
                            plan.courseName, request.selectedFigureId, targetSlot, request.instruction);
                }
            } else {
                res = slotGeneratorService.generateChatEditWithGuards(
                        plan.courseName,
                        targetSlot,
                        intent,
                        directive,
                        archive,
                        otherTexts,
                        usedSubTopicsSamePart,
                        unitTopics,
                        avoidProposals,
                        beforeContent,
                        request.selectedText,
                        request.model,
                        request.variationSeed
                );
            }

            PlannedSlot effectiveSlot = res.slot != null ? res.slot : targetSlot;
            if (reqLang != com.nandhatech.nexusobe.model.PaperLanguage.EN && tamilTranslationService != null && res.content != null) {
                tamilTranslationService.translateResultIfNeeded(res, reqLang);
            }

            String beforeSub = liveSubTopicBySlot.getOrDefault(targetSlot.id, targetSlot.topic);
            String afterSub = effectiveSlot.subTopic != null ? effectiveSlot.subTopic : beforeSub;
            List<String> changedChips = (res.content != null && beforeContent != null)
                    ? new ArrayList<>(checker.computeChangedChips(targetSlot, beforeContent, effectiveSlot, res.content, beforeSub, afterSub))
                    : new ArrayList<>();
            if (res.content != null && res.content.figure != null
                    && (beforeContent == null || beforeContent.figure == null)
                    && !changedChips.contains("Figure")) {
                changedChips.add("Figure");
            }

            CoverageImpact coverageImpact = lockGuard.computeCoverageImpact(
                    plan, targetSlot, effectiveSlot, res.maxSimilarity, duplicateThreshold, changedChips);

            boolean wasSplit = beforeContent != null && beforeContent.subparts != null && beforeContent.subparts.size() > 1;
            boolean isNowSplit = res.content != null && res.content.subparts != null && res.content.subparts.size() > 1;
            boolean shapeChanged = request.selectedFigureId == null
                    && (!"KEEP".equals(directive.shape) || (beforeContent != null && wasSplit != isNowSplit));

            List<String> warningCodes = new ArrayList<>();
            List<String> warnings = new ArrayList<>();
            if (validatorService.hasNumericDataMissingWarning(res.content)) {
                warningCodes.add("NUMERIC_DATA_MISSING");
                warnings.add("Question uses a calculation verb without enough given numerical values, table, or attached figure.");
            }

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("slotId", effectiveSlot.id);
            item.put("status", res.status != null ? res.status : (res.finalValid ? "VALID" : "FAILED"));
            item.put("honestMessage", res.honestMessage);
            item.put("secondOpinionNote", res.secondOpinionNote);
            item.put("beforeSlot", beforeContent);
            item.put("proposal", res.content);
            item.put("renderedHtml", res.content != null
                    ? templateBuilder.renderSlotQuestionHtml(res.content, effectiveSlot.id, reqLang.name())
                    : "");
            item.put("translationNeedsReview", res.translationNeedsReview);
            item.put("translationReason", res.translationReason);
            item.put("valid", res.finalValid);
            item.put("needsReview", !res.finalValid || res.needsReview);
            item.put("reviewReason", res.finalValid ? null : (res.honestMessage != null ? res.honestMessage : res.reviewReason));
            item.put("violations", res.reviewReason != null && !res.finalValid ? List.of(res.reviewReason) : Collections.emptyList());
            item.put("warningCodes", warningCodes);
            item.put("warnings", warnings);
            item.put("checks", res.checks);
            item.put("failedCheckCodes", res.failedCheckCodes);
            item.put("changedChips", changedChips);
            item.put("coverageImpact", coverageImpact);
            item.put("requiresConfirmation", coverageImpact != null && coverageImpact.requiresConfirmation);
            item.put("coverageWarning", coverageImpact != null ? coverageImpact.warning : null);
            item.put("similarity", res.maxSimilarity);
            item.put("matchedDuplicate", res.matchedDuplicate);
            item.put("attemptLogs", res.attemptLogs);
            item.put("attemptCount", res.totalAttempts);
            item.put("seed", res.seed);
            item.put("instructionSummary", directive.summary);
            item.put("action", intent.action.name());
            item.put("parsedShape", directive.shape);
            item.put("effectiveShape", isNowSplit ? "SPLIT" : "SINGLE");
            item.put("effectiveMarks", effectiveSlot.marks);
            item.put("effectiveBloom", effectiveSlot.bloomLevel);
            item.put("effectiveSubMarks", effectiveSlot.subMarks);
            item.put("shapeChanged", shapeChanged);
            item.put("updatedSlot", effectiveSlot);
            if ("FAILED".equals(item.get("status"))) {
                item.put("quickActions", List.of("Try a different topic", "Edit manually"));
            }

            // If valid in this multi-slot loop, propagate into avoid-list for subsequent slots in order
            if (res.finalValid && res.content != null) {
                String flat = validatorService.flattenSlotText(res.content);
                if (!flat.isBlank()) liveTextsBySlot.put(effectiveSlot.id, flat);
                if (afterSub != null && !afterSub.isBlank()) liveSubTopicBySlot.put(effectiveSlot.id, afterSub);
            }

            logger.info("Chat edit completed exam={} slot={} action={} status={} attempts={} seed={} failed={}",
                    request.examId, effectiveSlot.id, intent.action, item.get("status"),
                    res.totalAttempts, res.seed, res.failedCheckCodes);

            proposalsOut.add(item);
        }

        if (proposalsOut.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "No matching slots found for request."));
        }

        // Preserve top-level single-slot keys for backward compatibility alongside multi-slot proposals[]
        Map<String, Object> out = new LinkedHashMap<>(proposalsOut.get(0));
        out.put("status", proposalsOut.size() > 1 ? "MULTI" : proposalsOut.get(0).get("status"));
        out.put("action", intent.action.name());
        out.put("requestedMoreThanCap", intent.requestedMoreThanCap);
        out.put("proposals", proposalsOut);
        return ResponseEntity.ok(out);
    }

    /**
     * Persists applied slot plan updates (subTopic, K-level, unit/CO override) and writes an
     * ActivityLog entry ONLY when a proposal is actually applied (never logs question text).
     */
    @PostMapping("/slot/apply")
    public ResponseEntity<?> recordSlotApply(@RequestBody SlotApplyRequest req,
                                             @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                             @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                             @RequestHeader(value = "X-Client-Session", required = false) String clientSessionId) {
        if (req == null || req.examId == null || req.slotId == null || req.slotId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "examId and slotId are required."));
        }
        Exam exam = examRepository.findById(req.examId).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        Faculty actor = exam.getFaculty();
        if (actor == null && headerUserId != null) actor = facultyRepository.findById(headerUserId).orElse(null);
        if (actor == null && headerFacultyId != null) actor = facultyRepository.findByFacultyId(headerFacultyId.trim()).orElse(null);

        Long updatedVersion = exam.getVersion();
        try {
            if (req.updatedSlot != null && exam.getPlanJson() != null && !exam.getPlanJson().isBlank()) {
                ExamPlan plan = objectMapper.readValue(exam.getPlanJson(), ExamPlan.class);
                if (plan.slots != null) {
                    for (int i = 0; i < plan.slots.size(); i++) {
                        PlannedSlot cur = plan.slots.get(i);
                        if (cur != null && req.slotId.equalsIgnoreCase(cur.id)) {
                            plan.slots.set(i, req.updatedSlot);
                            break;
                        }
                    }
                    exam.setPlanJson(objectMapper.writeValueAsString(plan));
                    exam.recordSavedBy(actor != null ? actor.getId() : headerUserId,
                            actor != null ? actor.getFullName() : null, clientSessionId, LocalDateTime.now());
                    Exam savedExam = examRepository.saveAndFlush(exam);
                    updatedVersion = savedExam.getVersion();
                }
            }
        } catch (Exception e) {
            logger.warn("Could not persist updatedSlot plan on apply for exam={}: {}", req.examId, e.getMessage());
        }

        if (activityLogger != null) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("examId", req.examId);
            meta.put("slotId", req.slotId);
            if (req.action != null) meta.put("action", req.action);
            if (req.seed != null) meta.put("seed", req.seed);
            if (req.attemptCount != null) meta.put("attemptCount", req.attemptCount);
            activityLogger.log(
                    actor,
                    com.nandhatech.nexusobe.model.ActivityAction.EXAM_EDITED_AI,
                    "EXAM",
                    String.valueOf(req.examId),
                    exam.getCourseId(),
                    "Applied AI edit to " + req.slotId,
                    meta
            );
        }
        return ResponseEntity.ok(Map.of("applied", true, "version", updatedVersion != null ? updatedVersion : 0L));
    }

    @GetMapping("/{id}/compliance")
    public ResponseEntity<?> getExamCompliance(@PathVariable Long id) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null || exam.getGenerationReportJson() == null || exam.getGenerationReportJson().isBlank()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(exam.getGenerationReportJson());
    }

    @GetMapping("/{id}/plan")
    public ResponseEntity<?> getExamPlan(@PathVariable Long id,
                                         @RequestParam(value = "reason", required = false) String reason,
                                         @RequestParam(value = "reasonText", required = false) String reasonText,
                                         @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                         @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                         jakarta.servlet.http.HttpServletRequest request) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        String planJson = exam.getPlanJson();
        if (vaultService != null && exam.getVaultState() == com.nandhatech.nexusobe.model.VaultState.SEALED) {
            VaultService.VaultAccessResult access = vaultService.resolveContentForAccess(
                    id, com.nandhatech.nexusobe.model.VaultAction.VIEW, reason, reasonText,
                    headerUserId, headerFacultyId, VaultController.extractIp(request),
                    request != null ? request.getHeader("User-Agent") : "");
            planJson = access.planJson;
        }
        if (planJson == null || planJson.isBlank()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(planJson);
    }

    private void savePartialReport(Long examId, ExamPlan plan, List<GeneratedSlotResult> slotResults) {
        examRepository.findById(examId).ifPresent(exam -> {
            try {
                ComplianceReport report = complianceReportService.buildReport(examId, plan, slotResults, duplicateThreshold);
                exam.setPlanJson(objectMapper.writeValueAsString(plan));
                exam.setGenerationReportJson(objectMapper.writeValueAsString(report));
                exam.setNeedsReview(report.overallNeedsReview);
                examRepository.save(exam);
            } catch (Exception e) {
                logger.warn("Could not save compliance on exam {}: {}", examId, e.getMessage());
            }
        });
    }

    @ExceptionHandler(com.nandhatech.nexusobe.exception.PaperSealedException.class)
    public ResponseEntity<Map<String, Object>> handleSealed(com.nandhatech.nexusobe.exception.PaperSealedException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", e.getCode());
        body.put("releaseAt", e.getReleaseAt() != null ? e.getReleaseAt().toString() : null);
        body.put("releaseAtDisplay", e.getReleaseAtDisplay());
        body.put("authorizedForReasonUnlock", e.isAuthorizedForReasonUnlock());
        body.put("error", e.getMessage());
        return ResponseEntity.status(423).body(body);
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, String>> handleSecurity(SecurityException e) {
        return ResponseEntity.status(403).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Forbidden"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleMethodArgNotValid(MethodArgumentNotValidException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "Invalid request parameters."));
    }
}
