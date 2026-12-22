package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.service.ChromaService;
import com.nandhatech.nexusobe.service.HistoricalExamService;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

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
     * Upload previous year question paper (PDF or Image), preprocess, crop, OCR per crop, tag via Ollama, and store.
     */
    @PostMapping("/upload")
    public ResponseEntity<?> uploadHistoricalExam(
            @RequestParam("file") MultipartFile file,
            @RequestParam("courseId") String courseId,
            @RequestParam(value = "examYear", required = false) Integer examYear,
            @RequestParam(value = "examMonth", required = false) String examMonth,
            @RequestParam(value = "qpCode", required = false) String qpCode,
            @RequestParam(value = "paperCode", required = false) String paperCode) {

        try {
            String effectiveCode = (paperCode != null && !paperCode.isBlank()) ? paperCode : qpCode;
            logger.info("Received historical exam upload for course: {}, file: {}", courseId, file.getOriginalFilename());
            HistoricalExam saved = historicalExamService.processAndSaveHistoricalExam(
                    file, courseId, examYear, examMonth, effectiveCode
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

    @GetMapping("/course/{courseId}")
    public ResponseEntity<List<HistoricalExam>> getExamsByCourse(@PathVariable String courseId) {
        List<HistoricalExam> exams = historicalExamService.getHistoricalExamsByCourse(courseId);
        return ResponseEntity.ok(exams);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getExamById(@PathVariable Long id) {
        HistoricalExam exam = historicalExamService.getHistoricalExamById(id);
        if (exam == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Historical exam not found"));
        }
        return ResponseEntity.ok(exam);
    }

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
     * Serve a question's cropped PNG image at the given 0-based index.
     */
    @GetMapping(value = "/questions/{id}/images/{index}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<?> getQuestionCropImage(@PathVariable Long id, @PathVariable int index) {
        try {
            byte[] png = historicalExamService.loadQuestionCropImage(id, index);
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(png);
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Serve a cleaned full page PNG (1-based page number) for the admin review screen.
     */
    @GetMapping(value = "/{id}/pages/{n}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<?> getCleanedPage(@PathVariable Long id, @PathVariable int n) {
        try {
            byte[] png = historicalExamService.loadCleanedPageImage(id, n);
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(png);
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Replace a question's crop boxes, regenerate PNGs from saved cleaned pages, and re-run OCR.
     */
    @PutMapping("/questions/{id}/crops")
    public ResponseEntity<?> updateQuestionCrops(@PathVariable Long id, @RequestBody List<CropBox> boxes) {
        try {
            HistoricalQuestion updated = historicalExamService.updateQuestionCrops(id, boxes);
            return ResponseEntity.ok(updated);
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    public static class QuestionMetaRequest {
        public String questionNumber;
        public String part;
        public String subChoice;
        public Integer marks;
        public String co;
        public String bloomLevel;
        public Boolean needsReview;
        public String reviewReason;
        public String tagStatus;
    }

    @PutMapping("/questions/{id}")
    public ResponseEntity<?> updateQuestionMeta(@PathVariable Long id, @RequestBody QuestionMetaRequest req) {
        try {
            HistoricalQuestion updated = historicalExamService.updateQuestionMeta(
                    id, req.questionNumber, req.part, req.subChoice, req.marks,
                    req.co, req.bloomLevel, req.needsReview, req.reviewReason, req.tagStatus
            );
            return ResponseEntity.ok(updated);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{examId}/retag")
    public ResponseEntity<?> retagExam(@PathVariable Long examId) {
        try {
            HistoricalExam updated = historicalExamService.retagExam(examId);
            return ResponseEntity.ok(updated);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            logger.error("Failed to re-tag exam {}: ", examId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{examId}/confirm-all")
    public ResponseEntity<?> confirmAllTags(@PathVariable Long examId) {
        try {
            HistoricalExam updated = historicalExamService.confirmAllTags(examId);
            return ResponseEntity.ok(updated);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    public static class AddQuestionRequest {
        public String questionNumber;
        public String part;
        public String subChoice;
        public Integer marks;
        public String co;
        public String bloomLevel;
        public List<CropBox> crops;
    }

    @PostMapping("/{examId}/questions")
    public ResponseEntity<?> addQuestion(@PathVariable Long examId, @RequestBody AddQuestionRequest req) {
        try {
            HistoricalQuestion created = historicalExamService.addQuestion(
                    examId, req.questionNumber, req.part, req.subChoice,
                    req.marks, req.co, req.bloomLevel, req.crops
            );
            return ResponseEntity.ok(created);
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/questions/{id}")
    public ResponseEntity<?> deleteQuestion(@PathVariable Long id) {
        try {
            historicalExamService.deleteQuestion(id);
            return ResponseEntity.ok(Map.of("message", "Question deleted successfully"));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/questions/{targetId}/merge/{sourceId}")
    public ResponseEntity<?> mergeQuestions(@PathVariable Long targetId, @PathVariable Long sourceId) {
        try {
            HistoricalQuestion merged = historicalExamService.mergeQuestions(targetId, sourceId);
            return ResponseEntity.ok(merged);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    public static class ExamReviewRequest {
        public boolean needsReview;
        public String reviewReason;
    }

    @PutMapping("/{examId}/review")
    public ResponseEntity<?> updateExamReview(@PathVariable Long examId, @RequestBody ExamReviewRequest req) {
        try {
            HistoricalExam updated = historicalExamService.updateExamReviewStatus(examId, req.needsReview, req.reviewReason);
            return ResponseEntity.ok(updated);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/similar")
    public ResponseEntity<List<String>> getSimilarQuestions(
            @RequestParam("courseId") String courseId,
            @RequestParam("topic") String topic,
            @RequestParam(value = "topK", defaultValue = "3") int topK) {

        List<String> similar = chromaService.querySimilarHistoricalQuestions(courseId, topic, topK);
        return ResponseEntity.ok(similar);
    }
}
