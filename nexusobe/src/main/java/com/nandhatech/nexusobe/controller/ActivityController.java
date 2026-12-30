package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.ActivityAction;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.service.ActivityLogger;
import com.nandhatech.nexusobe.service.ActivityService;
import com.nandhatech.nexusobe.service.ActivityService.ActivityPageDto;
import com.nandhatech.nexusobe.service.CallerIdentityService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/api/activity")
@CrossOrigin(origins = "*")
public class ActivityController {

    public static class ClientActivityPayload {
        public String action;
        public String entityType;
        public String entityId;
        public String courseId;
        public String paperCode;
    }

    private final ActivityService activityService;
    private final ActivityLogger activityLogger;
    private final CallerIdentityService callerIdentityService;

    public ActivityController(ActivityService activityService,
                              ActivityLogger activityLogger,
                              CallerIdentityService callerIdentityService) {
        this.activityService = activityService;
        this.activityLogger = activityLogger;
        this.callerIdentityService = callerIdentityService;
    }

    @GetMapping
    public ResponseEntity<?> getActivityTimeline(
            @RequestParam(value = "actor", required = false) String actor,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "course", required = false) String course,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sort", defaultValue = "desc") String sort,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "40") int size,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            ActivityPageDto res = activityService.queryActivity(
                    callerUserId, callerFacultyId, actor, action, course, from, to, sort, page, size);
            return ResponseEntity.ok(res);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(value = "actor", required = false) String actor,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "course", required = false) String course,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "sort", defaultValue = "desc") String sort,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        String csv = activityService.exportCsv(callerUserId, callerFacultyId, actor, action, course, from, to, sort);
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"nexus-activity.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(bytes);
    }

    @PostMapping("/client")
    public ResponseEntity<?> logClientEvent(
            @RequestBody ClientActivityPayload body,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        if (body == null || !"EXAM_EXPORTED_PDF".equalsIgnoreCase(String.valueOf(body.action).trim())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Unsupported client activity action."));
        }
        String entityId = (body.entityId != null && !body.entityId.isBlank()) ? body.entityId.trim() : "0";
        String code = (body.paperCode != null && !body.paperCode.isBlank()) ? body.paperCode.trim() : ("#" + entityId);
        activityLogger.log(
                caller,
                ActivityAction.EXAM_EXPORTED_PDF,
                "EXAM",
                entityId,
                body.courseId,
                "Exported PDF for " + code,
                Map.of("paperCode", code)
        );
        return ResponseEntity.ok(Map.of("logged", true));
    }
}
