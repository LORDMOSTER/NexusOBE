package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.exception.PaperSealedException;
import com.nandhatech.nexusobe.model.VaultAction;
import com.nandhatech.nexusobe.service.VaultService;
import com.nandhatech.nexusobe.service.VaultService.VaultAccessResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
public class VaultController {

    public static class ReasonedAccessRequest {
        @NotBlank public String reason; // PRINTING | REVIEW | OTHER
        @NotBlank @Size(min = 3, max = 450) public String reasonText;
        public String action; // VIEW | EXPORT_PDF
    }

    public static class EmergencyUnsealRequest {
        @NotBlank @Size(min = 10, max = 500) public String reason;
    }

    private final VaultService vaultService;

    public VaultController(VaultService vaultService) {
        this.vaultService = vaultService;
    }

    @GetMapping("/api/vault/status")
    public ResponseEntity<?> getStatus() {
        return ResponseEntity.ok(vaultService.getVaultStatus());
    }

    @PostMapping("/api/exams/{id}/seal")
    public ResponseEntity<?> sealExam(@PathVariable Long id,
                                      @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
                                      @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId,
                                      HttpServletRequest request) {
        return ResponseEntity.ok(vaultService.sealExam(
                id, callerUserId, callerFacultyId, extractIp(request), request.getHeader("User-Agent")));
    }

    @PostMapping("/api/exams/{id}/vault/access")
    public ResponseEntity<?> reasonedOpen(@PathVariable Long id,
                                          @Valid @RequestBody ReasonedAccessRequest req,
                                          @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
                                          @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId,
                                          HttpServletRequest request) {
        VaultAction action = "EXPORT_PDF".equalsIgnoreCase(req.action) ? VaultAction.EXPORT_PDF : VaultAction.VIEW;
        VaultAccessResult res = vaultService.resolveContentForAccess(
                id, action, req.reason, req.reasonText, callerUserId, callerFacultyId,
                extractIp(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(res);
    }

    @PostMapping("/api/exams/{id}/emergency-unseal")
    public ResponseEntity<?> emergencyUnseal(@PathVariable Long id,
                                             @Valid @RequestBody EmergencyUnsealRequest req,
                                             @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
                                             @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId,
                                             HttpServletRequest request) {
        return ResponseEntity.ok(vaultService.emergencyUnseal(
                id, req.reason, callerUserId, callerFacultyId, extractIp(request), request.getHeader("User-Agent")));
    }

    @GetMapping("/api/vault/access-logs")
    public ResponseEntity<?> getAccessLogs(
            @RequestParam(value = "examId", required = false) Long examId,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "success", required = false) Boolean success,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "25") int size,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(vaultService.searchAccessLogs(
                examId, action, success, q, page, size, callerUserId, callerFacultyId));
    }

    @ExceptionHandler(PaperSealedException.class)
    public ResponseEntity<Map<String, Object>> handleSealed(PaperSealedException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", ex.getCode());
        body.put("releaseAt", ex.getReleaseAt() != null ? ex.getReleaseAt().toString() : null);
        body.put("releaseAtDisplay", ex.getReleaseAtDisplay());
        body.put("authorizedForReasonUnlock", ex.isAuthorizedForReasonUnlock());
        body.put("error", ex.getMessage());
        return ResponseEntity.status(423).body(body);
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, String>> handleBadRequest(RuntimeException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Invalid request."));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidation(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .findFirst().orElse("Invalid request payload.");
        return ResponseEntity.badRequest().body(Map.of("error", msg));
    }

    public static String extractIp(HttpServletRequest req) {
        if (req == null) return "unknown";
        String fwd = req.getHeader("X-Forwarded-For");
        if (fwd != null && !fwd.isBlank()) {
            return fwd.split(",")[0].trim();
        }
        return req.getRemoteAddr() != null ? req.getRemoteAddr() : "unknown";
    }
}
