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
import com.nandhatech.nexusobe.service.ExamGenerationJobService.ExamGenerationJob;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService.ValidationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
    private FacultyRepository facultyRepository;

    @Value("${exam.duplicate.threshold:0.82}")
    private double duplicateThreshold;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public static class ExamGenerationRequest {
        public String examType;
        public String units;
        public String subject;
        public String courseId;
        public int pattern;
        public String part; // "A", "B", or "C"
        public Long examId;
        public String model;
    }

    public static class GeneratePaperRequest {
        public String courseId;
        public String subject;
        public String examType;
        public int pattern = 1;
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
    }

    /**
     * Per-part generation endpoint kept backward-compatible for ExamWizard.jsx,
     * now executed through the deterministic planner -> per-slot JSON generator -> validator -> HTML renderer pipeline.
     */
    @PostMapping("/generate")
    public ResponseEntity<String> generateExam(@RequestBody ExamGenerationRequest request) {
        Course course = resolveCourseOrSynthetic(request.courseId, request.subject, request.units);
        int pattern = (request.pattern == 2) ? 2 : 1;
        String examType = (request.examType != null && !request.examType.isBlank()) ? request.examType : "CAT-1";
        String part = (request.part != null && !request.part.isBlank()) ? request.part.trim().toUpperCase(Locale.ROOT) : "A";

        ExamPlan plan = plannerService.buildPlan(course, examType, pattern);
        List<HistoricalQuestion> archive = (course.getCourseId() != null && !course.getCourseId().isBlank())
                ? historicalQuestionRepository.findByHistoricalExam_Course_CourseId(course.getCourseId())
                : Collections.emptyList();

        List<GeneratedSlotResult> slotResults = slotGeneratorService.generateSlots(
                plan, part, archive, request.model, null);

        String renderedHtml = templateBuilder.renderPartHtmlFromSlots(plan, slotResults, part);
        if (request.examId != null) {
            savePartialReport(request.examId, plan, slotResults);
        }
        return ResponseEntity.ok(renderedHtml);
    }

    /**
     * Launches full-paper asynchronous slot-by-slot generation and assigns the unique
     * paperCode + validated examDate/session immediately on the Exam record.
     */
    @PostMapping("/generate-paper")
    public ResponseEntity<?> generatePaperAsync(@RequestBody GeneratePaperRequest request) {
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Request body is required."));
        }

        Course course = resolveCourseOrSynthetic(request.courseId, request.subject, null);
        int pattern = (request.pattern == 2) ? 2 : 1;
        String examType = (request.examType != null && !request.examType.isBlank()) ? request.examType : "CAT-1";

        Exam existing = (request.examId != null)
                ? examRepository.findById(request.examId).orElse(null)
                : null;

        LocalDate requestedDate;
        try {
            requestedDate = examCodeService.parseExamDate(request.examDate);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }

        LocalDate effectiveDate;
        if (existing == null) {
            try {
                examCodeService.validateExamDateNotPast(requestedDate);
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
            }
            effectiveDate = requestedDate;
        } else {
            boolean dateChanged = requestedDate != null && !requestedDate.equals(existing.getExamDate());
            if (dateChanged || existing.getExamDate() == null) {
                LocalDate candidate = requestedDate != null ? requestedDate : existing.getExamDate();
                try {
                    examCodeService.validateExamDateNotPast(candidate);
                } catch (IllegalArgumentException e) {
                    return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
                }
                effectiveDate = candidate;
            } else {
                effectiveDate = existing.getExamDate();
            }
        }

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

        String effectiveSession = examCodeService.normalizeSession(
                request.session != null && !request.session.isBlank()
                        ? request.session
                        : (existing != null ? existing.getSession() : null)
        );
        String resolvedCourseCode = (course.getCourseId() != null && !course.getCourseId().isBlank())
                ? course.getCourseId()
                : request.subject;
        String resolvedTitle = (request.title != null && !request.title.isBlank())
                ? request.title.trim()
                : (examType + " - " + (request.subject != null && !request.subject.isBlank() ? request.subject.trim() : course.getCourseName()));

        Exam targetExam = existing != null ? existing : new Exam();
        String previousStatus = existing != null ? existing.getStatus() : null;
        targetExam.setFaculty(faculty);
        targetExam.setTitle(resolvedTitle);
        targetExam.setCourseId(course.getCourseId());
        targetExam.setExamDate(effectiveDate);
        targetExam.setSession(effectiveSession);
        if (targetExam.getStatus() == null || targetExam.getStatus().isBlank()) {
            targetExam.setStatus("DRAFT");
        }
        if (targetExam.getCreatedAt() == null) {
            targetExam.setCreatedAt(LocalDateTime.now());
        }
        targetExam.setUpdatedAt(LocalDateTime.now());

        Exam persistedExam = examCodeService.saveExamWithCodePolicy(
                targetExam,
                previousStatus,
                resolvedCourseCode,
                examType,
                effectiveDate,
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
        response.put("examId", persistedExam.getId());
        response.put("paperCode", persistedExam.getPaperCode());
        response.put("examDate", persistedExam.getExamDate());
        response.put("session", persistedExam.getSession());
        return ResponseEntity.ok(response);
    }

    /**
     * Polls generation progress and finished slots for a given jobId.
     */
    @GetMapping("/jobs/{id}")
    public ResponseEntity<?> getJobStatus(@PathVariable String id) {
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
        out.put("html", job.html);
        out.put("complianceReport", job.complianceReport);
        out.put("error", job.error);
        return ResponseEntity.ok(out);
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

        ValidationResult finalVr = validatorService.validateSlot(
                targetSlot, res.content, archive, otherTexts, duplicateThreshold);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("slotId", targetSlot.id);
        out.put("proposal", res.content);
        out.put("renderedHtml", templateBuilder.renderSlotQuestionHtml(res.content));
        out.put("valid", res.finalValid);
        out.put("needsReview", res.needsReview);
        out.put("reviewReason", res.reviewReason);
        out.put("violations", finalVr.violations);
        out.put("similarity", res.maxSimilarity);
        out.put("matchedDuplicate", res.matchedDuplicate);
        out.put("attemptLogs", res.attemptLogs);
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

    private Course resolveCourseOrSynthetic(String explicitCourseId, String subject, String unitsText) {
        String cid = null;
        if (explicitCourseId != null && !explicitCourseId.isBlank()) {
            cid = explicitCourseId.trim();
        } else if (subject != null && !subject.isBlank()) {
            String firstToken = subject.trim().split("\\s+")[0];
            if (courseRepository.existsById(firstToken)) {
                cid = firstToken;
            }
        }

        if (cid != null) {
            Optional<Course> found = courseRepository.findById(cid);
            if (found.isPresent()) {
                return found.get();
            }
        }

        Course synthetic = new Course();
        synthetic.setCourseId(cid != null ? cid : "CUSTOM");
        synthetic.setCourseName(subject != null && !subject.isBlank() ? subject.trim() : "Engineering Subject");
        List<SyllabusUnit> unitList = new ArrayList<>();
        String fallbackContent = (unitsText != null && !unitsText.isBlank())
                ? unitsText
                : synthetic.getCourseName();
        for (int u = 1; u <= 5; u++) {
            unitList.add(new SyllabusUnit(u, "Unit " + u, fallbackContent, synthetic));
        }
        synthetic.setSyllabusUnits(unitList);
        return synthetic;
    }
}
