package com.nandhatech.nexusobe.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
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

    @Value("${exam.duplicate.threshold:0.82}")
    private double duplicateThreshold;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public static class ExamGenerationRequest {
        public String examType;
        public String units;
        public String subject;
        public String courseId;
        public int pattern = 1;
        public String maxMarks;
        public String part; // "A", "B", or "C"
        public Long examId;
        public String model;
        public Long teacherId;
        public String title;
        public String examDate;
        public String session;
    }

    public static class GeneratePaperRequest {
        public String courseId;
        public String subject;
        public String examType;
        public int pattern = 1;
        public String maxMarks;
        public String model;
        public Long examId;
        public Long teacherId;
        public String title;
        public String examDate;
        public String session;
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
        long confirmedCount = historicalQuestionRepository
                .countByHistoricalExam_Course_CourseIdAndTagStatus(c.getCourseId(), "CONFIRMED");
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
                                          @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAllowedRole(userRole);
        ValidationOutcome cfg = examConfigValidator.validate(
                request.courseId,
                request.subject,
                request.examType,
                request.pattern,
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
        Faculty faculty = existing != null && existing.getFaculty() != null
                ? existing.getFaculty()
                : (request.teacherId != null ? facultyRepository.findById(request.teacherId).orElse(null) : null);
        if (faculty == null) {
            List<Faculty> allFaculty = facultyRepository.findAll();
            if (!allFaculty.isEmpty()) faculty = allFaculty.get(0);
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
            Exam saved = examCodeService.saveExamWithCodePolicy(
                    targetExam, previousStatus, course.getCourseId(), examType, cfg.examDate, false);
            resolvedExamId = saved.getId();
            resolvedPaperCode = saved.getPaperCode();
        }

        ExamPlan plan = plannerService.buildPlan(course, examType, pattern);
        List<HistoricalQuestion> archive = historicalQuestionRepository.findByHistoricalExam_Course_CourseId(course.getCourseId());

        List<GeneratedSlotResult> slotResults = slotGeneratorService.generateSlots(
                plan, part, archive, request.model, null);

        String renderedHtml = templateBuilder.renderPartHtmlFromSlots(plan, slotResults, part);
        Long finalVersion = null;
        if (resolvedExamId != null) {
            savePartialReport(resolvedExamId, plan, slotResults);
            finalVersion = examRepository.findById(resolvedExamId).map(Exam::getVersion).orElse(null);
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
                                                @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAllowedRole(userRole);
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Request body is required."));
        }

        ValidationOutcome cfg = examConfigValidator.validate(
                request.courseId,
                request.subject,
                request.examType,
                request.pattern,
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

        Faculty faculty = null;
        if (existing != null && existing.getFaculty() != null) {
            faculty = existing.getFaculty();
        } else if (request.teacherId != null) {
            faculty = facultyRepository.findById(request.teacherId).orElse(null);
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
                persistedExam.getSession()
        );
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
    public ResponseEntity<?> editSingleSlot(@RequestBody SlotEditRequest request) {
        if (request == null || request.slotId == null || request.slotId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "slotId is required."));
        }

        ExamPlan plan = request.plan;
        if (plan == null && request.examId != null) {
            Exam exam = examRepository.findById(request.examId).orElse(null);
            if (exam != null && exam.getPlanJson() != null && !exam.getPlanJson().isBlank()) {
                try {
                    plan = objectMapper.readValue(exam.getPlanJson(), ExamPlan.class);
                } catch (Exception e) {
                    logger.warn("Could not parse planJson on exam {}: {}", request.examId, e.getMessage());
                }
            }
        }
        if (plan == null || plan.slots == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Valid examId with saved plan or inline plan is required."));
        }

        PlannedSlot targetSlot = plan.slots.stream()
                .filter(s -> request.slotId.equalsIgnoreCase(s.id))
                .findFirst()
                .orElse(null);
        if (targetSlot == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Slot not found in plan: " + request.slotId));
        }

        List<HistoricalQuestion> archive = (plan.courseId != null && !plan.courseId.isBlank())
                ? historicalQuestionRepository.findByHistoricalExam_Course_CourseId(plan.courseId)
                : Collections.emptyList();

        List<String> otherTexts = request.otherSlotTexts != null ? request.otherSlotTexts : Collections.emptyList();
        ParsedInstruction directive = instructionParser.parse(
                request.instruction, targetSlot.marks, targetSlot.subMarks);

        if (request.checkOnly && request.currentSlot != null) {
            ValidationResult checkVr = validatorService.validateSlot(
                    targetSlot, request.currentSlot, archive, otherTexts, duplicateThreshold, false, null);
            boolean checkIsSplit = request.currentSlot.subparts != null && request.currentSlot.subparts.size() > 1;
            Map<String, Object> checkOut = new LinkedHashMap<>();
            checkOut.put("slotId", targetSlot.id);
            checkOut.put("proposal", request.currentSlot);
            checkOut.put("renderedHtml", templateBuilder.renderSlotQuestionHtml(request.currentSlot));
            checkOut.put("valid", checkVr.valid);
            checkOut.put("needsReview", !checkVr.valid);
            checkOut.put("reviewReason", checkVr.valid ? null : String.join("; ", checkVr.violations));
            checkOut.put("violations", checkVr.violations);
            checkOut.put("similarity", checkVr.maxSimilarity);
            checkOut.put("matchedDuplicate", checkVr.matchedDuplicate);
            checkOut.put("attemptLogs", Collections.emptyList());
            checkOut.put("instructionSummary", "Check question rules");
            checkOut.put("parsedShape", "KEEP");
            checkOut.put("effectiveShape", checkIsSplit ? "SPLIT" : "SINGLE");
            checkOut.put("effectiveMarks", targetSlot.marks);
            checkOut.put("effectiveBloom", targetSlot.bloomLevel);
            checkOut.put("effectiveSubMarks", targetSlot.subMarks);
            checkOut.put("shapeChanged", false);
            return ResponseEntity.ok(checkOut);
        }

        boolean allowLonger = request.instruction != null
                && request.instruction.toLowerCase(Locale.ROOT).matches(".*\\b(longer|expand|more words|lengthy|more detail)\\b.*");

        GeneratedSlotResult res = slotGeneratorService.generateSingleSlotWithRetries(
                plan.courseName,
                targetSlot,
                archive,
                otherTexts,
                request.currentSlot,
                request.instruction,
                request.selectedText,
                request.model
        );

        PlannedSlot effectiveSlot = res.slot != null ? res.slot : targetSlot;
        ValidationResult finalVr = validatorService.validateSlot(
                effectiveSlot, res.content, archive, otherTexts, duplicateThreshold, allowLonger, directive);

        // Merge any failed self-check or attempt violations if finalValid is false
        LinkedHashSet<String> mergedViolations = new LinkedHashSet<>(finalVr.violations);
        if (!res.finalValid && res.attemptLogs != null && !res.attemptLogs.isEmpty()) {
            SlotAttemptLog lastLog = res.attemptLogs.get(res.attemptLogs.size() - 1);
            if (lastLog.violations != null) {
                mergedViolations.addAll(lastLog.violations);
            }
        }
        boolean overallValid = res.finalValid && finalVr.valid && mergedViolations.isEmpty();

        boolean wasSplit = request.currentSlot != null
                && request.currentSlot.subparts != null && request.currentSlot.subparts.size() > 1;
        boolean isNowSplit = res.content != null
                && res.content.subparts != null && res.content.subparts.size() > 1;
        boolean shapeChanged = !"KEEP".equals(directive.shape)
                || (request.currentSlot != null && wasSplit != isNowSplit);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("slotId", effectiveSlot.id);
        out.put("proposal", res.content);
        out.put("renderedHtml", templateBuilder.renderSlotQuestionHtml(res.content));
        out.put("valid", overallValid);
        out.put("needsReview", !overallValid || res.needsReview);
        out.put("reviewReason", overallValid ? null : String.join("; ", mergedViolations));
        out.put("violations", new ArrayList<>(mergedViolations));
        out.put("similarity", res.maxSimilarity);
        out.put("matchedDuplicate", res.matchedDuplicate);
        out.put("attemptLogs", res.attemptLogs);
        out.put("instructionSummary", directive.summary);
        out.put("parsedShape", directive.shape);
        out.put("effectiveShape", isNowSplit ? "SPLIT" : "SINGLE");
        out.put("effectiveMarks", effectiveSlot.marks);
        out.put("effectiveBloom", effectiveSlot.bloomLevel);
        out.put("effectiveSubMarks", effectiveSlot.subMarks);
        out.put("shapeChanged", shapeChanged);
        return ResponseEntity.ok(out);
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
    public ResponseEntity<?> getExamPlan(@PathVariable Long id) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null || exam.getPlanJson() == null || exam.getPlanJson().isBlank()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(exam.getPlanJson());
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

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, String>> handleSecurity(SecurityException e) {
        return ResponseEntity.status(403).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Forbidden"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleMethodArgNotValid(MethodArgumentNotValidException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "Invalid request parameters."));
    }
}
