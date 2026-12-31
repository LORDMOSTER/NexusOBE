package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.dto.figure.FigureDtos.GenerateDiagramRequest;
import com.nandhatech.nexusobe.service.DiagramGenerationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@CrossOrigin(origins = "http://localhost:5173")
public class DiagramController {

    private final DiagramGenerationService diagramGenerationService;

    @Autowired
    public DiagramController(DiagramGenerationService diagramGenerationService) {
        this.diagramGenerationService = diagramGenerationService;
    }

    @PostMapping("/api/exams/{examId}/slots/{slotId}/generate-diagram")
    public ResponseEntity<Map<String, Object>> generateForExamSlot(
            @PathVariable Long examId,
            @PathVariable String slotId,
            @RequestBody(required = false) GenerateDiagramRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(
                diagramGenerationService.generateForExamSlot(examId, slotId, req, callerUserId, callerFacultyId)
        );
    }

    @PostMapping("/api/courses/{courseId}/diagrams/generate")
    public ResponseEntity<Map<String, Object>> generateForCourse(
            @PathVariable String courseId,
            @RequestBody(required = false) GenerateDiagramRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(
                diagramGenerationService.generateForCourse(courseId, req, callerUserId, callerFacultyId)
        );
    }

    @GetMapping("/api/diagrams/templates")
    public ResponseEntity<Map<String, Object>> listTemplates() {
        return ResponseEntity.ok(diagramGenerationService.listTemplates());
    }
}
