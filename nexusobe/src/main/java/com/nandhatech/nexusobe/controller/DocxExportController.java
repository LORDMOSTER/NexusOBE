package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.exception.PaperSealedException;
import com.nandhatech.nexusobe.service.DocxExportService;
import com.nandhatech.nexusobe.service.DocxExportService.DocxExportPayload;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/exams")
@CrossOrigin(origins = "*")
public class DocxExportController {

    private static final MediaType DOCX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    private final DocxExportService docxExportService;

    public DocxExportController(DocxExportService docxExportService) {
        this.docxExportService = docxExportService;
    }

    @GetMapping("/{id}/export/docx")
    public ResponseEntity<?> exportDocx(
            @PathVariable Long id,
            @RequestParam(value = "reason", required = false) String reason,
            @RequestParam(value = "reasonText", required = false) String reasonText,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId,
            HttpServletRequest request) {
        try {
            DocxExportPayload payload = docxExportService.exportExamDocx(
                    id,
                    reason,
                    reasonText,
                    callerUserId,
                    callerFacultyId,
                    VaultController.extractIp(request),
                    request != null ? request.getHeader("User-Agent") : ""
            );

            ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                    .contentType(DOCX_MEDIA_TYPE)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + payload.filename + "\"")
                    .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Content-Disposition, X-Docx-Math-Warnings, X-Docx-Figure-Warnings");

            if (payload.mathWarnings != null && !payload.mathWarnings.isEmpty()) {
                builder.header("X-Docx-Math-Warnings", String.join(" | ", payload.mathWarnings));
            }
            if (payload.figureWarnings != null && !payload.figureWarnings.isEmpty()) {
                builder.header("X-Docx-Figure-Warnings", String.join(" | ", payload.figureWarnings));
            }
            return builder.body(payload.bytes);
        } catch (PaperSealedException ex) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("code", ex.getCode());
            body.put("releaseAt", ex.getReleaseAt() != null ? ex.getReleaseAt().toString() : null);
            body.put("releaseAtDisplay", ex.getReleaseAtDisplay());
            body.put("authorizedForReasonUnlock", ex.isAuthorizedForReasonUnlock());
            body.put("error", ex.getMessage());
            return ResponseEntity.status(423).body(body);
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error",
                    ex.getMessage() != null ? ex.getMessage() : "Could not export Word document."));
        }
    }
}
