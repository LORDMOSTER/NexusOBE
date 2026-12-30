package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.service.QuestionBankService;
import com.nandhatech.nexusobe.service.QuestionBankService.BrowseResult;
import com.nandhatech.nexusobe.service.QuestionBankService.ManualCreateRequest;
import com.nandhatech.nexusobe.service.QuestionBankService.PromoteRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/question-bank")
@CrossOrigin(origins = "*")
public class QuestionBankController {

    private final QuestionBankService questionBankService;

    public QuestionBankController(QuestionBankService questionBankService) {
        this.questionBankService = questionBankService;
    }

    @PostMapping("/promote")
    public ResponseEntity<?> promoteFromArchive(
            @RequestBody PromoteRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            return ResponseEntity.ok(questionBankService.promoteFromArchive(req, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<?> createQuestion(
            @RequestBody ManualCreateRequest req,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            return ResponseEntity.ok(questionBankService.createManual(req, callerUserId, callerFacultyId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<?> browseQuestions(
            @RequestParam(value = "course", required = false) String course,
            @RequestParam(value = "unit", required = false) Integer unit,
            @RequestParam(value = "co", required = false) String co,
            @RequestParam(value = "kLevel", required = false) String kLevel,
            @RequestParam(value = "marks", required = false) Integer marks,
            @RequestParam(value = "part", required = false) String part,
            @RequestParam(value = "source", required = false) String source,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "q", required = false) String keyword,
            @RequestParam(value = "examType", required = false) String examType,
            @RequestParam(value = "showCooling", defaultValue = "false") boolean showCooling,
            @RequestParam(value = "sort", defaultValue = "lru") String sort,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            BrowseResult res = questionBankService.browse(
                    callerUserId, callerFacultyId, course, unit, co, kLevel, marks, part,
                    source, status, keyword, examType, showCooling, sort, page, size);
            return ResponseEntity.ok(res);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<?> approveQuestion(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(questionBankService.approveQuestion(id, callerUserId, callerFacultyId));
    }

    @PostMapping("/{id}/retire")
    public ResponseEntity<?> retireQuestion(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(questionBankService.retireQuestion(id, callerUserId, callerFacultyId));
    }
}
