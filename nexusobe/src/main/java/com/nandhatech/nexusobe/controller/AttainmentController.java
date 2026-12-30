package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.service.AttainmentService;
import com.nandhatech.nexusobe.service.AttainmentService.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
public class AttainmentController {

    public static class CsvPayload {
        public String csv;
    }

    private final AttainmentService attainmentService;

    public AttainmentController(AttainmentService attainmentService) {
        this.attainmentService = attainmentService;
    }

    @GetMapping("/api/courses/{courseId}/co-po-matrix")
    public ResponseEntity<?> getMatrix(
            @PathVariable String courseId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(attainmentService.getCoPoMatrix(courseId, callerUserId, callerFacultyId));
    }

    @PutMapping("/api/courses/{courseId}/co-po-matrix")
    public ResponseEntity<?> saveMatrix(
            @PathVariable String courseId,
            @Valid @RequestBody CoPoMatrixSaveRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            return ResponseEntity.ok(attainmentService.saveCoPoMatrix(courseId, req, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/api/courses/{courseId}/attainment/settings")
    public ResponseEntity<?> getSettings(
            @PathVariable String courseId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(attainmentService.getSettings(courseId, callerUserId, callerFacultyId));
    }

    @PutMapping("/api/courses/{courseId}/attainment/settings")
    public ResponseEntity<?> saveSettings(
            @PathVariable String courseId,
            @Valid @RequestBody AttainmentSettingsDto req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            return ResponseEntity.ok(attainmentService.saveSettings(courseId, req, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/api/courses/{courseId}/assessments")
    public ResponseEntity<?> listAssessments(
            @PathVariable String courseId,
            @RequestParam(value = "semester", required = false) String semester,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(attainmentService.listAssessments(courseId, semester, callerUserId, callerFacultyId));
    }

    @PostMapping("/api/courses/{courseId}/assessments")
    public ResponseEntity<?> createAssessment(
            @PathVariable String courseId,
            @Valid @RequestBody CreateAssessmentRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            return ResponseEntity.ok(attainmentService.createAssessment(courseId, req, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @DeleteMapping("/api/courses/{courseId}/assessments/{assessmentId}")
    public ResponseEntity<?> deleteAssessment(
            @PathVariable String courseId,
            @PathVariable Long assessmentId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        attainmentService.deleteAssessment(courseId, assessmentId, callerUserId, callerFacultyId);
        return ResponseEntity.ok(Map.of("deleted", true));
    }

    @PostMapping(value = "/api/assessments/{assessmentId}/scores/import", consumes = "multipart/form-data")
    public ResponseEntity<?> importScoresFile(
            @PathVariable Long assessmentId,
            @RequestParam("file") MultipartFile file,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            String csv = file != null ? new String(file.getBytes(), StandardCharsets.UTF_8) : "";
            return ResponseEntity.ok(attainmentService.importCsvScores(assessmentId, csv, callerUserId, callerFacultyId));
        } catch (AttainmentService.CsvValidationException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage(), "rowErrors", ex.rowErrors));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping(value = "/api/assessments/{assessmentId}/scores/import", consumes = "application/json")
    public ResponseEntity<?> importScoresJson(
            @PathVariable Long assessmentId,
            @RequestBody CsvPayload payload,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            String csv = payload != null ? payload.csv : "";
            return ResponseEntity.ok(attainmentService.importCsvScores(assessmentId, csv, callerUserId, callerFacultyId));
        } catch (AttainmentService.CsvValidationException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage(), "rowErrors", ex.rowErrors));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/api/courses/{courseId}/attainment/report")
    public ResponseEntity<?> getAttainmentReport(
            @PathVariable String courseId,
            @RequestParam(value = "semester", required = false) String semester,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(attainmentService.computeReport(courseId, semester, callerUserId, callerFacultyId));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidation(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .findFirst().orElse("Invalid request payload.");
        return ResponseEntity.badRequest().body(Map.of("error", msg));
    }
}
