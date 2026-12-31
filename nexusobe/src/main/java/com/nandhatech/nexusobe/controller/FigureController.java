package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.dto.figure.FigureDtos.*;
import com.nandhatech.nexusobe.service.DiagramGenerationService;
import com.nandhatech.nexusobe.service.FigureService;
import com.nandhatech.nexusobe.service.FigureService.ImageResource;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/figures")
@CrossOrigin(origins = "*")
public class FigureController {

    private final FigureService figureService;

    @Autowired(required = false)
    private DiagramGenerationService diagramGenerationService;

    public FigureController(FigureService figureService) {
        this.figureService = figureService;
    }

    @GetMapping("/course/{courseId}")
    public ResponseEntity<CourseFigureListResponse> listForCourse(
            @PathVariable String courseId,
            @RequestParam(value = "unit", required = false) Integer unit,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "co", required = false) String co,
            @RequestParam(value = "kLevel", required = false) String kLevel,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(figureService.listCourseFigures(
                courseId, unit, type, status, co, kLevel, callerUserId, callerFacultyId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<FigureSummaryDto> getFigure(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(figureService.getFigure(id, callerUserId, callerFacultyId));
    }

    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> getFigureImage(@PathVariable Long id) {
        ImageResource res = figureService.loadImageBytes(id);
        MediaType mt;
        try {
            mt = MediaType.parseMediaType(res.mimeType);
        } catch (Exception e) {
            mt = MediaType.IMAGE_PNG;
        }
        return ResponseEntity.ok()
                .contentType(mt)
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES))
                .body(res.bytes);
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FigureSummaryDto> uploadFigure(
            @RequestParam("file") MultipartFile file,
            @RequestParam("courseId") String courseId,
            @RequestParam("title") String title,
            @RequestParam(value = "caption", required = false) String caption,
            @RequestParam(value = "figureType", required = false) String figureType,
            @RequestParam(value = "unit", required = false) Integer unit,
            @RequestParam(value = "coCodes", required = false) List<String> coCodes,
            @RequestParam(value = "kLevels", required = false) List<String> kLevels,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.status(201).body(figureService.uploadFigure(
                file, courseId, title, caption, figureType, unit, coCodes, kLevels, callerUserId, callerFacultyId));
    }

    @PostMapping("/drawio")
    public ResponseEntity<FigureSummaryDto> createDrawio(
            @Valid @RequestBody CreateDrawioFigureRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.status(201).body(figureService.createDrawioFigure(req, callerUserId, callerFacultyId));
    }

    @PutMapping("/{id}/drawio")
    public ResponseEntity<FigureSummaryDto> updateDrawio(
            @PathVariable Long id,
            @Valid @RequestBody UpdateDrawioFigureRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(figureService.updateDrawioFigure(id, req, callerUserId, callerFacultyId));
    }

    @PutMapping("/{id}/facts")
    public ResponseEntity<FigureSummaryDto> updateFacts(
            @PathVariable Long id,
            @Valid @RequestBody UpdateFigureFactsRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(figureService.updateFacts(id, req, callerUserId, callerFacultyId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> retireFigure(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        figureService.retireFigure(id, callerUserId, callerFacultyId);
        return ResponseEntity.ok(Map.of("retired", true, "id", id));
    }

    @PostMapping("/{id}/generate-question")
    public ResponseEntity<Map<String, Object>> generateQuestionFromFigure(
            @PathVariable Long id,
            @Valid @RequestBody GenerateFromFigureRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(figureService.generateQuestionFromFigure(id, req, callerUserId, callerFacultyId));
    }

    @PostMapping("/suggest-idea")
    public ResponseEntity<DiagramIdeaDto> suggestDiagramIdea(
            @RequestBody DiagramIdeaRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(figureService.suggestDiagramIdea(req, callerUserId, callerFacultyId));
    }

    @PostMapping("/{id}/regenerate")
    public ResponseEntity<Map<String, Object>> regenerateGeneratedFigure(
            @PathVariable Long id,
            @RequestBody(required = false) RegenerateDiagramRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(diagramGenerationService.regenerateFigure(id, req, callerUserId, callerFacultyId));
    }

    @GetMapping("/{id}/drawio")
    public ResponseEntity<Map<String, Object>> getFigureDrawioXml(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(diagramGenerationService.getDrawioPayload(id, callerUserId, callerFacultyId));
    }

    @PutMapping("/{id}/verify")
    public ResponseEntity<FigureSummaryDto> verifyGeneratedFigure(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        boolean verified = body == null || !Boolean.FALSE.equals(body.get("verified"));
        return ResponseEntity.ok(figureService.verifyGeneratedFigure(id, verified, callerUserId, callerFacultyId));
    }
}
