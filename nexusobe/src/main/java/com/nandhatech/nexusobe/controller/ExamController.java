package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
        public String title;
        public String status;
        public String htmlContent;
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

        Exam exam = null;
        if (request.examId != null) {
            exam = examRepository.findById(request.examId).orElse(null);
        }
        if (exam == null) {
            exam = new Exam();
            exam.setFaculty(faculty);
        }

        String cleanTitle = (request.title != null && !request.title.trim().isEmpty())
                ? request.title.trim()
                : "Untitled Exam";
        String cleanStatus = (request.status != null && !request.status.trim().isEmpty())
                ? request.status.trim().toUpperCase()
                : "DRAFT";

        exam.setTitle(cleanTitle);
        exam.setStatus(cleanStatus);
        if (request.courseId != null && !request.courseId.trim().isEmpty()) {
            exam.setCourseId(request.courseId.trim());
        }
        exam.setHtmlContent(request.htmlContent != null ? request.htmlContent : "");
        exam.setUpdatedAt(LocalDateTime.now());
        if (exam.getCreatedAt() == null) {
            exam.setCreatedAt(LocalDateTime.now());
        }

        Exam saved = examRepository.save(exam);
        return ResponseEntity.ok(toDto(saved));
    }

    @GetMapping("/teacher/{facultyId}")
    public ResponseEntity<List<Map<String, Object>>> getExamsByTeacher(@PathVariable Long facultyId) {
        List<Exam> exams = examRepository.findByFaculty_IdOrderByUpdatedAtDesc(facultyId);
        List<Map<String, Object>> result = exams.stream().map(this::toDto).collect(Collectors.toList());
        return ResponseEntity.ok(result);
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

    private Map<String, Object> toDto(Exam exam) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", exam.getId());
        dto.put("title", exam.getTitle());
        dto.put("status", exam.getStatus());
        dto.put("courseId", exam.getCourseId());
        dto.put("date", exam.getUpdatedAt() != null ? exam.getUpdatedAt() : exam.getCreatedAt());
        dto.put("createdAt", exam.getCreatedAt());
        dto.put("updatedAt", exam.getUpdatedAt());
        dto.put("htmlContent", exam.getHtmlContent());
        if (exam.getFaculty() != null) {
            dto.put("teacherId", exam.getFaculty().getId());
            dto.put("facultyName", exam.getFaculty().getFullName());
        }
        return dto;
    }
}
