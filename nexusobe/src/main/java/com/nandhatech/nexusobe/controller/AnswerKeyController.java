package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.service.AnswerKeyService;
import com.nandhatech.nexusobe.service.AnswerKeyService.UpdateAnswerKeyRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/exams/{examId}/answer-key")
@CrossOrigin(origins = "*")
public class AnswerKeyController {

    private final AnswerKeyService answerKeyService;

    public AnswerKeyController(AnswerKeyService answerKeyService) {
        this.answerKeyService = answerKeyService;
    }

    @GetMapping
    public ResponseEntity<?> getAnswerKey(
            @PathVariable Long examId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(answerKeyService.getAnswerKey(examId, callerUserId, callerFacultyId));
    }

    @PostMapping("/generate")
    public ResponseEntity<?> generateAnswerKey(
            @PathVariable Long examId,
            @RequestParam(value = "slotId", required = false) String slotIdParam,
            @RequestBody(required = false) Map<String, String> body,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            String effectiveSlotId = (slotIdParam != null && !slotIdParam.isBlank())
                    ? slotIdParam
                    : (body != null ? body.get("slotId") : null);
            return ResponseEntity.ok(answerKeyService.generateAnswerKey(
                    examId, effectiveSlotId, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PutMapping("/{slotId}")
    public ResponseEntity<?> updateSlotAnswerKey(
            @PathVariable Long examId,
            @PathVariable String slotId,
            @RequestBody UpdateAnswerKeyRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            return ResponseEntity.ok(answerKeyService.updateSlotAnswerKey(
                    examId, slotId, req, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/export")
    public ResponseEntity<?> exportAnswerKey(
            @PathVariable Long examId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(answerKeyService.exportAnswerKey(examId, callerUserId, callerFacultyId));
    }
}
