package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.service.ChromaService;
import com.nandhatech.nexusobe.service.HistoricalExamService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@CrossOrigin(origins = "*")
@RestController
@RequestMapping("/api/historical-exams")
public class HistoricalExamController {

    private static final Logger logger = LoggerFactory.getLogger(HistoricalExamController.class);

    private final HistoricalExamService historicalExamService;
    private final ChromaService chromaService;

    public HistoricalExamController(HistoricalExamService historicalExamService, ChromaService chromaService) {
        this.historicalExamService = historicalExamService;
        this.chromaService = chromaService;
    }

    /**
     * Upload previous year question paper (PDF or Image), extract, parse via LLM, and store.
     */
    @PostMapping("/upload")
    public ResponseEntity<?> uploadHistoricalExam(
            @RequestParam("file") MultipartFile file,
            @RequestParam("courseId") String courseId,
            @RequestParam(value = "examYear", required = false) Integer examYear,
            @RequestParam(value = "examMonth", required = false) String examMonth,
            @RequestParam(value = "qpCode", required = false) String qpCode) {

        try {
            logger.info("Received historical exam upload for course: {}, file: {}", courseId, file.getOriginalFilename());
            HistoricalExam saved = historicalExamService.processAndSaveHistoricalExam(
                    file, courseId, examYear, examMonth, qpCode
            );
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            logger.warn("Validation error on historical exam upload: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            logger.error("Failed to process historical exam: ", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error processing question paper: " + e.getMessage()));
        }
    }

    /**
     * Get all historical exams for a specific course.
     */
    @GetMapping("/course/{courseId}")
    public ResponseEntity<List<HistoricalExam>> getExamsByCourse(@PathVariable String courseId) {
        List<HistoricalExam> exams = historicalExamService.getHistoricalExamsByCourse(courseId);
        return ResponseEntity.ok(exams);
    }

    /**
     * Get single historical exam with all questions.
     */
    @GetMapping("/{id}")
    public ResponseEntity<?> getExamById(@PathVariable Long id) {
        HistoricalExam exam = historicalExamService.getHistoricalExamById(id);
        if (exam == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Historical exam not found"));
        }
        return ResponseEntity.ok(exam);
    }

    /**
     * Delete a historical exam.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteExam(@PathVariable Long id) {
        try {
            historicalExamService.deleteHistoricalExam(id);
            return ResponseEntity.ok(Map.of("message", "Historical exam deleted successfully"));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Could not delete historical exam: " + e.getMessage()));
        }
    }

    /**
     * Query ChromaDB for similar historical questions (Anti-Duplication Filter).
     */
    @GetMapping("/similar")
    public ResponseEntity<List<String>> getSimilarQuestions(
            @RequestParam("courseId") String courseId,
            @RequestParam("topic") String topic,
            @RequestParam(value = "topK", defaultValue = "3") int topK) {

        List<String> similar = chromaService.querySimilarHistoricalQuestions(courseId, topic, topK);
        return ResponseEntity.ok(similar);
    }
}
