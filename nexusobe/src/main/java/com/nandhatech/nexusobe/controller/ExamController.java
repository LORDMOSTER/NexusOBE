package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import com.nandhatech.nexusobe.service.ExamCodeService;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/exams")
@CrossOrigin(origins = "*")
public class ExamController {

    @Autowired
    private ExamRepository examRepository;

    @Autowired
    private FacultyRepository facultyRepository;

    @Autowired
    private ExamCodeService examCodeService;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @PostConstruct
    public void dropLegacyNotNullConstraint() {
        if (jdbcTemplate == null) return;
        try {
            jdbcTemplate.execute("ALTER TABLE exams ALTER COLUMN faculty_id DROP NOT NULL");
        } catch (Exception ignored) {
            // Column may not exist or constraint already dropped
        }
    }

    public static class SaveExamRequest {
        public Long examId;
        public Long teacherId;
        public String courseId;
        public String examType;
        public String examDate;
        public String session;
        public Boolean saveAsCopy;
        public String title;
        public String status;
        public String htmlContent;
        public String planJson;
        public String generationReportJson;
        public Boolean needsReview;
        public String reviewReason;
    }

    @PostMapping("/add")
    public ResponseEntity<?> saveOrUpdateExam(@RequestBody SaveExamRequest request) {
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Request body is required."));
        }

        Faculty faculty = null;
        if (request.teacherId != null) {
            faculty = facultyRepository.findById(request.teacherId).orElse(null);
        }
        if (faculty == null) {
            List<Faculty> allFaculty = facultyRepository.findAll();
            if (!allFaculty.isEmpty()) {
                faculty = allFaculty.get(0);
            }
        }
        if (faculty == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Faculty record not found."));
        }

        boolean forceCopy = Boolean.TRUE.equals(request.saveAsCopy);
        Exam existing = (!forceCopy && request.examId != null)
                ? examRepository.findById(request.examId).orElse(null)
                : null;

        LocalDate parsedDate;
        try {
            parsedDate = examCodeService.parseExamDate(request.examDate);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }

        if (existing == null) {
            if (parsedDate != null) {
                try {
                    examCodeService.validateExamDateNotPast(parsedDate);
                } catch (IllegalArgumentException e) {
                    return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
                }
            }
        } else if (parsedDate != null && !Objects.equals(parsedDate, existing.getExamDate())) {
            try {
                examCodeService.validateExamDateNotPast(parsedDate);
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
            }
        }

        Exam exam = existing != null ? existing : new Exam();
        String previousStatus = existing != null ? existing.getStatus() : null;
        if (exam.getFaculty() == null) {
            exam.setFaculty(faculty);
        }

        String cleanTitle = (request.title != null && !request.title.trim().isEmpty())
                ? request.title.trim()
                : (exam.getTitle() != null ? exam.getTitle() : "Untitled Exam");
        String cleanStatus = (request.status != null && !request.status.trim().isEmpty())
                ? request.status.trim().toUpperCase(Locale.ROOT)
                : "DRAFT";

        exam.setTitle(cleanTitle);
        exam.setStatus(cleanStatus);
        if (request.courseId != null && !request.courseId.trim().isEmpty()) {
            exam.setCourseId(request.courseId.trim());
        }

        LocalDate effectiveDate = parsedDate != null
                ? parsedDate
                : (exam.getExamDate() != null ? exam.getExamDate() : examCodeService.todayInAppZone());
        exam.setExamDate(effectiveDate);
        exam.setSession(examCodeService.normalizeSession(
                request.session != null && !request.session.isBlank() ? request.session : exam.getSession()
        ));

        exam.setHtmlContent(request.htmlContent != null ? request.htmlContent : "");
        if (request.planJson != null && !request.planJson.isBlank()) {
            exam.setPlanJson(request.planJson);
        }
        if (request.generationReportJson != null && !request.generationReportJson.isBlank()) {
            exam.setGenerationReportJson(request.generationReportJson);
        }
        if (request.needsReview != null) {
            exam.setNeedsReview(request.needsReview);
        }
        if (request.reviewReason != null) {
            exam.setReviewReason(request.reviewReason);
        }
        exam.setUpdatedAt(LocalDateTime.now());
        if (exam.getCreatedAt() == null) {
            exam.setCreatedAt(LocalDateTime.now());
        }

        String courseCode = examCodeService.inferCourseCode(exam);
        String resolvedExamType = (request.examType != null && !request.examType.isBlank())
                ? request.examType
                : examCodeService.inferExamType(exam);

        Exam saved = examCodeService.saveExamWithCodePolicy(
                exam,
                previousStatus,
                courseCode,
                resolvedExamType,
                effectiveDate,
                forceCopy
        );
        return ResponseEntity.ok(toDto(saved));
    }

    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> listAllExams(
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "paperCode", required = false) String paperCode,
            @RequestParam(value = "teacherId", required = false) Long teacherId) {
        List<Exam> exams = teacherId != null
                ? examRepository.findByFaculty_IdOrderByUpdatedAtDesc(teacherId)
                : examRepository.findAllByOrderByUpdatedAtDesc();
        String needle = (paperCode != null && !paperCode.isBlank()) ? paperCode : query;
        return ResponseEntity.ok(filterAndMap(exams, needle));
    }

    @GetMapping("/teacher/{facultyId}")
    public ResponseEntity<List<Map<String, Object>>> getExamsByTeacher(
            @PathVariable Long facultyId,
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "paperCode", required = false) String paperCode) {
        List<Exam> exams = examRepository.findByFaculty_IdOrderByUpdatedAtDesc(facultyId);
        String needle = (paperCode != null && !paperCode.isBlank()) ? paperCode : query;
        return ResponseEntity.ok(filterAndMap(exams, needle));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getExamById(@PathVariable Long id) {
        Optional<Exam> opt = examRepository.findById(id);
        if (opt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(toDto(opt.get()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteExam(@PathVariable Long id) {
        if (!examRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }
        examRepository.deleteById(id);
        return ResponseEntity.ok(Map.of("deleted", true));
    }

    private List<Map<String, Object>> filterAndMap(List<Exam> exams, String query) {
        String cleanQ = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        return exams.stream()
                .filter(e -> {
                    if (cleanQ.isEmpty()) return true;
                    String pc = e.getPaperCode() != null ? e.getPaperCode().toLowerCase(Locale.ROOT) : "";
                    String title = e.getTitle() != null ? e.getTitle().toLowerCase(Locale.ROOT) : "";
                    String cid = e.getCourseId() != null ? e.getCourseId().toLowerCase(Locale.ROOT) : "";
                    return pc.contains(cleanQ) || title.contains(cleanQ) || cid.contains(cleanQ);
                })
                .map(this::toDto)
                .collect(Collectors.toList());
    }

    private Map<String, Object> toDto(Exam exam) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", exam.getId());
        dto.put("paperCode", exam.getPaperCode());
        dto.put("examDate", exam.getExamDate() != null ? exam.getExamDate().toString() : null);
        dto.put("session", exam.getSession());
        dto.put("title", exam.getTitle());
        dto.put("status", exam.getStatus());
        dto.put("courseId", exam.getCourseId());
        dto.put("date", exam.getUpdatedAt() != null ? exam.getUpdatedAt() : exam.getCreatedAt());
        dto.put("createdAt", exam.getCreatedAt());
        dto.put("updatedAt", exam.getUpdatedAt());
        dto.put("htmlContent", exam.getHtmlContent());
        dto.put("planJson", exam.getPlanJson());
        dto.put("generationReportJson", exam.getGenerationReportJson());
        dto.put("needsReview", exam.getNeedsReview());
        dto.put("reviewReason", exam.getReviewReason());
        if (exam.getFaculty() != null) {
            dto.put("teacherId", exam.getFaculty().getId());
            dto.put("facultyName", exam.getFaculty().getFullName());
        }
        return dto;
    }
}
