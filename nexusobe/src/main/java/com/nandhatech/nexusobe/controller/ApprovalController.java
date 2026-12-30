package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.service.ApprovalService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
public class ApprovalController {

    public static class CommentPayload {
        public String slotId;
        public String text;
        public String comment;
    }

    private final ApprovalService approvalService;

    public ApprovalController(ApprovalService approvalService) {
        this.approvalService = approvalService;
    }

    @GetMapping("/api/approvals")
    public ResponseEntity<?> listQueue(
            @RequestParam(value = "status", required = false) String status,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            return ResponseEntity.ok(approvalService.listQueue(status, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/api/exams/{examId}/approval")
    public ResponseEntity<?> getApprovalDetail(
            @PathVariable Long examId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(approvalService.getApprovalDetail(examId, callerUserId, callerFacultyId));
    }

    @PostMapping("/api/exams/{examId}/approval/submit")
    public ResponseEntity<?> submitForApproval(
            @PathVariable Long examId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            return ResponseEntity.ok(approvalService.submitForApproval(examId, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/api/exams/{examId}/approval/approve")
    public ResponseEntity<?> approveExam(
            @PathVariable Long examId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(approvalService.approveExam(examId, callerUserId, callerFacultyId));
    }

    @PostMapping("/api/exams/{examId}/approval/request-changes")
    public ResponseEntity<?> requestChanges(
            @PathVariable Long examId,
            @RequestBody(required = false) CommentPayload body,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            String comment = body != null ? (body.comment != null ? body.comment : body.text) : null;
            String slotId = body != null ? body.slotId : null;
            return ResponseEntity.ok(approvalService.requestChanges(
                    examId, comment, slotId, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/api/exams/{examId}/approval/reopen")
    public ResponseEntity<?> reopenExam(
            @PathVariable Long examId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(approvalService.reopenApprovedExam(examId, callerUserId, callerFacultyId));
    }

    @GetMapping("/api/exams/{examId}/approval/verify")
    public ResponseEntity<?> verifyApproval(@PathVariable Long examId) {
        return ResponseEntity.ok(approvalService.verifyApprovalHash(examId));
    }

    @PostMapping("/api/exams/{examId}/approval/comments")
    public ResponseEntity<?> addComment(
            @PathVariable Long examId,
            @RequestBody CommentPayload body,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            String txt = body != null ? (body.text != null ? body.text : body.comment) : null;
            String slotId = body != null ? body.slotId : null;
            return ResponseEntity.ok(approvalService.addComment(examId, slotId, txt, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/api/exams/{examId}/approval/comments/{commentId}/resolve")
    public ResponseEntity<?> resolveComment(
            @PathVariable Long examId,
            @PathVariable Long commentId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(approvalService.resolveComment(examId, commentId, callerUserId, callerFacultyId));
    }
}
