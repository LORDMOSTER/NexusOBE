package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.service.PaperRequestService;
import com.nandhatech.nexusobe.service.PaperRequestService.CreatePaperRequestDto;
import com.nandhatech.nexusobe.service.PaperRequestService.PaperRequestDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/paper-requests")
@CrossOrigin(origins = "*")
public class PaperRequestController {

    public static class ReasonPayload {
        public String reason;
        public String comment;
    }

    private final PaperRequestService paperRequestService;

    public PaperRequestController(PaperRequestService paperRequestService) {
        this.paperRequestService = paperRequestService;
    }

    @PostMapping
    public ResponseEntity<?> createPaperRequest(
            @RequestBody CreatePaperRequestDto req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            PaperRequestDto created = paperRequestService.createRequest(req, callerUserId, callerFacultyId);
            return ResponseEntity.ok(created);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<?> listPaperRequests(
            @RequestParam(value = "view", defaultValue = "assigned") String view,
            @RequestParam(value = "status", required = false) String status,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            List<PaperRequestDto> list = paperRequestService.listRequests(view, status, callerUserId, callerFacultyId);
            return ResponseEntity.ok(list);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/{id}/start")
    public ResponseEntity<?> startRequest(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(paperRequestService.startRequest(id, callerUserId, callerFacultyId));
    }

    @PostMapping("/{id}/decline")
    public ResponseEntity<?> declineRequest(
            @PathVariable Long id,
            @RequestBody(required = false) ReasonPayload body,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            String reason = body != null ? body.reason : null;
            return ResponseEntity.ok(paperRequestService.declineRequest(id, reason, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<?> approveRequest(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(paperRequestService.approveRequest(id, callerUserId, callerFacultyId));
    }

    @PostMapping("/{id}/request-changes")
    public ResponseEntity<?> requestChanges(
            @PathVariable Long id,
            @RequestBody(required = false) ReasonPayload body,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            String comment = body != null ? (body.comment != null ? body.comment : body.reason) : null;
            return ResponseEntity.ok(paperRequestService.requestChanges(id, comment, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<?> cancelRequest(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(paperRequestService.cancelRequest(id, callerUserId, callerFacultyId));
    }
}
