package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.service.NotificationService;
import com.nandhatech.nexusobe.service.NotificationService.NotificationsFeedDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@CrossOrigin(origins = "*")
public class NotificationController {

    public static class MarkReadRequest {
        public List<Long> ids;
        public boolean all;
    }

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<NotificationsFeedDto> listNotifications(
            @RequestParam(value = "unreadOnly", defaultValue = "false") boolean unreadOnly,
            @RequestParam(value = "limit", defaultValue = "30") int limit,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(notificationService.getNotifications(callerUserId, callerFacultyId, unreadOnly, limit));
    }

    @PostMapping("/read")
    public ResponseEntity<?> markRead(
            @RequestBody(required = false) MarkReadRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        List<Long> ids = req != null ? req.ids : null;
        boolean all = req != null && req.all;
        return ResponseEntity.ok(notificationService.markRead(callerUserId, callerFacultyId, ids, all));
    }
}
