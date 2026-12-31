package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.dto.exam.ExamSessionDtos.*;
import com.nandhatech.nexusobe.event.ExamCompletedEvent;
import com.nandhatech.nexusobe.exception.PaperSealedException;
import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.ExamChatMessage;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.model.PaperLanguage;
import com.nandhatech.nexusobe.model.VaultAction;
import com.nandhatech.nexusobe.model.VaultState;
import com.nandhatech.nexusobe.repository.ExamChatMessageRepository;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import com.nandhatech.nexusobe.service.ActivityLogger;
import com.nandhatech.nexusobe.service.ArchiveIngestionService;
import com.nandhatech.nexusobe.service.CourseAllocationService;
import com.nandhatech.nexusobe.service.ExamCodeService;
import com.nandhatech.nexusobe.service.ExamEditLockService;
import com.nandhatech.nexusobe.service.ExamSnapshotService;
import com.nandhatech.nexusobe.service.RepeatRadarService;
import com.nandhatech.nexusobe.service.VaultService;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/exams")
@CrossOrigin(origins = "*")
public class ExamController {

    private static final long EDIT_LOCK_TTL_SECONDS = 90L;

    @Autowired
    private ExamRepository examRepository;

    @Autowired
    private ExamChatMessageRepository examChatMessageRepository;

    @Autowired
    private FacultyRepository facultyRepository;

    @Autowired
    private ExamCodeService examCodeService;

    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    @Autowired(required = false)
    private ArchiveIngestionService archiveIngestionService;

    @Autowired(required = false)
    private RepeatRadarService repeatRadarService;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private CourseAllocationService courseAllocationService;

    @Autowired(required = false)
    private ExamSnapshotService examSnapshotService;

    @Autowired(required = false)
    private ActivityLogger activityLogger;

    @Autowired(required = false)
    private VaultService vaultService;

    @Autowired(required = false)
    private com.nandhatech.nexusobe.repository.PaperRequestRepository paperRequestRepository;

    @Autowired(required = false)
    private ExamEditLockService examEditLockService;

    @PostConstruct
    public void dropLegacyNotNullConstraintAndBackfillStage() {
        if (jdbcTemplate == null) return;
        try {
            jdbcTemplate.execute("ALTER TABLE exams ALTER COLUMN faculty_id DROP NOT NULL");
        } catch (Exception ignored) {
            // Column may not exist or constraint already dropped
        }
        try {
            jdbcTemplate.execute("UPDATE exams SET version = 0 WHERE version IS NULL");
        } catch (Exception ignored) {}
        try {
            jdbcTemplate.execute("UPDATE exams SET stage = CASE WHEN UPPER(status) = 'COMPLETED' THEN 'FINISHED' ELSE 'REVIEW' END WHERE stage IS NULL");
        } catch (Exception ignored) {}
        try {
            jdbcTemplate.execute("UPDATE exams e SET created_by = (SELECT f.faculty_id FROM faculties f WHERE f.id = e.faculty_ref_id) WHERE e.created_by IS NULL");
        } catch (Exception ignored) {}
        try {
            jdbcTemplate.execute("UPDATE exams SET approval_status = 'NOT_SUBMITTED' WHERE approval_status IS NULL");
        } catch (Exception ignored) {}
        try {
            jdbcTemplate.execute("UPDATE exams SET layout_density = 'NORMAL' WHERE layout_density IS NULL");
        } catch (Exception ignored) {}
    }

    public static class SaveExamRequest {
        public Long examId;
        public Long teacherId;
        public String courseId;
        public String examType;
        public String examDate;
        public String session;
        public Boolean saveAsCopy;
        public String title;
        public String status;
        public String stage;
        public Boolean editedManually;
        public String htmlContent;
        public String planJson;
        public String generationReportJson;
        public Boolean needsReview;
        public String reviewReason;
        public String paperLanguage;
        public String layoutDensity;
        public Long version;
        public Boolean forceOverwrite;
    }

    @PostMapping("/add")
    public ResponseEntity<?> saveOrUpdateExam(@RequestBody SaveExamRequest request,
                                              @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                              @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                              @RequestHeader(value = "X-User-Role", required = false) String userRole,
                                              @RequestHeader(value = "X-Client-Session", required = false) String clientSessionId) {
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Request body is required."));
        }

        Faculty faculty = null;
        if (request.teacherId != null) {
            faculty = facultyRepository.findById(request.teacherId).orElse(null);
        }
        if (faculty == null) {
            List<Faculty> allFaculty = facultyRepository.findAll();
            if (!allFaculty.isEmpty()) {
                faculty = allFaculty.get(0);
            }
        }
        if (faculty == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Faculty record not found."));
        }

        boolean forceCopy = Boolean.TRUE.equals(request.saveAsCopy);
        Exam existing = (!forceCopy && request.examId != null)
                ? examRepository.findById(request.examId).orElse(null)
                : null;
        if (existing != null) {
            assertCanEdit(existing, request.teacherId, headerUserId, headerFacultyId, userRole);
            if (!forceCopy && existing.getApprovalStatus() == com.nandhatech.nexusobe.model.ApprovalStatus.APPROVED) {
                throw new com.nandhatech.nexusobe.exception.ForbiddenException(
                        "Paper is approved and frozen. Ask your HOD to reopen before editing.");
            }
            if (!forceCopy && existing.getVaultState() == VaultState.SEALED) {
                throw new PaperSealedException(
                        "Sealed exam paper cannot be modified while locked in vault.",
                        existing.getReleaseAt(),
                        vaultService != null ? vaultService.formatDisplayIst(existing.getReleaseAt()) : "",
                        false);
            }
            if (!forceCopy && examEditLockService != null) {
                Long callerIdForLock = request.teacherId != null ? request.teacherId : headerUserId;
                Optional<ExamEditLockService.LockOutcome> lockConflict =
                        examEditLockService.checkConflictForWrite(existing, callerIdForLock, clientSessionId, false);
                if (lockConflict.isPresent()) {
                    return ResponseEntity.status(423).body(buildLockConflictBody(lockConflict.get()));
                }
            }
            if (!forceCopy && request.version != null && !Boolean.TRUE.equals(request.forceOverwrite)
                    && !Objects.equals(existing.getVersion(), request.version)) {
                return ResponseEntity.status(409).body(buildVersionConflictBody(existing));
            }
        }
        if (courseAllocationService != null) {
            Faculty actorForCheck = headerFacultyId != null && !headerFacultyId.isBlank()
                    ? facultyRepository.findByFacultyId(headerFacultyId.trim()).orElse(faculty)
                    : faculty;
            courseAllocationService.assertFacultyAllowedForCourse(
                    request.courseId != null ? request.courseId : (existing != null ? existing.getCourseId() : null),
                    actorForCheck);
        }

        LocalDate parsedDate;
        try {
            parsedDate = examCodeService.parseExamDate(request.examDate);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }

        if (existing == null) {
            if (parsedDate != null) {
                try {
                    examCodeService.validateExamDateNotPast(parsedDate);
                } catch (IllegalArgumentException e) {
                    return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
                }
            }
        } else if (parsedDate != null && !Objects.equals(parsedDate, existing.getExamDate())) {
            try {
                examCodeService.validateExamDateNotPast(parsedDate);
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
            }
        }

        Exam exam = existing != null ? existing : new Exam();
        String previousStatus = existing != null ? existing.getStatus() : null;
        if (exam.getFaculty() == null) {
            exam.setFaculty(faculty);
        }

        String cleanTitle = (request.title != null && !request.title.trim().isEmpty())
                ? request.title.trim()
                : (exam.getTitle() != null ? exam.getTitle() : "Untitled Exam");
        String cleanStatus = (request.status != null && !request.status.trim().isEmpty())
                ? request.status.trim().toUpperCase(Locale.ROOT)
                : "DRAFT";

        exam.setTitle(cleanTitle);
        exam.setStatus(cleanStatus);
        if (request.stage != null && !request.stage.isBlank()) {
            exam.setStage(request.stage.trim().toUpperCase(Locale.ROOT));
        } else if ("COMPLETED".equals(cleanStatus)) {
            exam.setStage("FINISHED");
        } else if (exam.getStage() == null || "CONFIGURE".equals(exam.getStage()) || "GENERATING".equals(exam.getStage())) {
            exam.setStage("REVIEW");
        }
        exam.setLastAutosaveAt(LocalDateTime.now());
        if (request.courseId != null && !request.courseId.trim().isEmpty()) {
            exam.setCourseId(request.courseId.trim());
        }
        if (request.paperLanguage != null && !request.paperLanguage.isBlank()) {
            exam.setPaperLanguage(PaperLanguage.parseOrDefault(request.paperLanguage));
        }
        if (request.layoutDensity != null && !request.layoutDensity.isBlank()) {
            exam.setLayoutDensity(Exam.normalizeLayoutDensity(request.layoutDensity));
        } else if (exam.getLayoutDensity() == null) {
            exam.setLayoutDensity("NORMAL");
        }

        LocalDate effectiveDate = parsedDate != null
                ? parsedDate
                : (exam.getExamDate() != null ? exam.getExamDate() : examCodeService.todayInAppZone());
        exam.setExamDate(effectiveDate);
        exam.setSession(examCodeService.normalizeSession(
                request.session != null && !request.session.isBlank() ? request.session : exam.getSession()
        ));

        exam.setHtmlContent(request.htmlContent != null ? request.htmlContent : "");
        if (request.planJson != null && !request.planJson.isBlank()) {
            exam.setPlanJson(request.planJson);
        }
        if (request.generationReportJson != null && !request.generationReportJson.isBlank()) {
            exam.setGenerationReportJson(request.generationReportJson);
        }
        if (request.needsReview != null) {
            exam.setNeedsReview(request.needsReview);
        }
        if (request.reviewReason != null) {
            exam.setReviewReason(request.reviewReason);
        }
        exam.setUpdatedAt(LocalDateTime.now());
        if (exam.getCreatedAt() == null) {
            exam.setCreatedAt(LocalDateTime.now());
        }

        String courseCode = examCodeService.inferCourseCode(exam);
        String resolvedExamType = (request.examType != null && !request.examType.isBlank())
                ? request.examType
                : examCodeService.inferExamType(exam);

        Faculty actor = (headerFacultyId != null && !headerFacultyId.isBlank())
                ? facultyRepository.findByFacultyId(headerFacultyId.trim()).orElse(faculty)
                : (headerUserId != null ? facultyRepository.findById(headerUserId).orElse(faculty) : faculty);
        exam.recordSavedBy(actor != null ? actor.getId() : null, actor != null ? actor.getFullName() : null,
                clientSessionId, LocalDateTime.now());

        Exam saved;
        try {
            saved = examCodeService.saveExamWithCodePolicy(
                    exam,
                    previousStatus,
                    courseCode,
                    resolvedExamType,
                    effectiveDate,
                    forceCopy
            );
        } catch (ObjectOptimisticLockingFailureException ex) {
            Exam fresh = (existing != null && existing.getId() != null)
                    ? examRepository.findById(existing.getId()).orElse(exam)
                    : exam;
            return ResponseEntity.status(409).body(buildVersionConflictBody(fresh));
        }
        if (examSnapshotService != null) {
            String snapshotReason = "COMPLETED".equalsIgnoreCase(saved.getStatus()) ? "COMPLETED" : "MANUAL_SAVE";
            examSnapshotService.createSnapshot(saved, actor, snapshotReason);
        }
        if (activityLogger != null) {
            if (existing == null || forceCopy) {
                activityLogger.log(actor, com.nandhatech.nexusobe.model.ActivityAction.EXAM_CREATED,
                        "EXAM", String.valueOf(saved.getId()), saved.getCourseId(),
                        "Created exam paper " + saved.getPaperCode(),
                        Map.of("examId", saved.getId(), "paperCode", String.valueOf(saved.getPaperCode())));
            }
            if ("COMPLETED".equalsIgnoreCase(saved.getStatus())) {
                activityLogger.log(actor, com.nandhatech.nexusobe.model.ActivityAction.EXAM_COMPLETED,
                        "EXAM", String.valueOf(saved.getId()), saved.getCourseId(),
                        "Completed exam paper " + saved.getPaperCode(),
                        Map.of("examId", saved.getId(), "paperCode", String.valueOf(saved.getPaperCode())));
            } else {
                activityLogger.log(actor,
                        Boolean.TRUE.equals(request.editedManually)
                                ? com.nandhatech.nexusobe.model.ActivityAction.EXAM_EDITED_MANUAL
                                : com.nandhatech.nexusobe.model.ActivityAction.EXAM_DRAFT_SAVED,
                        "EXAM", String.valueOf(saved.getId()), saved.getCourseId(),
                        (Boolean.TRUE.equals(request.editedManually) ? "Edited questions in " : "Saved draft ")
                                + saved.getPaperCode(),
                        Map.of("examId", saved.getId(), "paperCode", String.valueOf(saved.getPaperCode())));
            }
        }
        if ("COMPLETED".equalsIgnoreCase(saved.getStatus())) {
            if (eventPublisher != null) {
                eventPublisher.publishEvent(new ExamCompletedEvent(saved.getId()));
            } else if (archiveIngestionService != null) {
                archiveIngestionService.archive(saved);
            }
        } else if ("COMPLETED".equalsIgnoreCase(previousStatus) && archiveIngestionService != null) {
            archiveIngestionService.withdrawForExam(saved.getId());
        }
        return ResponseEntity.ok(toDto(saved));
    }

    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> listAllExams(
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "paperCode", required = false) String paperCode,
            @RequestParam(value = "teacherId", required = false) Long teacherId) {
        List<Exam> exams = teacherId != null
                ? examRepository.findByFaculty_IdOrderByUpdatedAtDesc(teacherId)
                : examRepository.findAllByOrderByUpdatedAtDesc();
        String needle = (paperCode != null && !paperCode.isBlank()) ? paperCode : query;
        return ResponseEntity.ok(filterAndMap(exams, needle));
    }

    @GetMapping("/teacher/{facultyId}")
    public ResponseEntity<List<Map<String, Object>>> getExamsByTeacher(
            @PathVariable Long facultyId,
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "paperCode", required = false) String paperCode) {
        List<Exam> exams = examRepository.findByFaculty_IdOrderByUpdatedAtDesc(facultyId);
        String needle = (paperCode != null && !paperCode.isBlank()) ? paperCode : query;
        return ResponseEntity.ok(filterAndMap(exams, needle));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getExamById(@PathVariable Long id,
                                         @RequestParam(value = "reason", required = false) String reason,
                                         @RequestParam(value = "reasonText", required = false) String reasonText,
                                         @RequestParam(value = "action", required = false) String actionParam,
                                         @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                         @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                         HttpServletRequest request) {
        Optional<Exam> opt = examRepository.findById(id);
        if (opt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Exam exam = opt.get();
        if (vaultService != null && exam.getVaultState() == VaultState.SEALED) {
            VaultAction va = "EXPORT_PDF".equalsIgnoreCase(actionParam) ? VaultAction.EXPORT_PDF : VaultAction.VIEW;
            VaultService.VaultAccessResult access = vaultService.resolveContentForAccess(
                    id, va, reason, reasonText, headerUserId, headerFacultyId,
                    VaultController.extractIp(request), request != null ? request.getHeader("User-Agent") : "");
            Exam refreshed = examRepository.findById(id).orElse(exam);
            Map<String, Object> dto = toDto(refreshed);
            dto.put("htmlContent", access.htmlContent);
            dto.put("planJson", access.planJson);
            dto.put("sealedConfidentialHeader", access.sealedConfidentialHeader);
            return ResponseEntity.ok(dto);
        }
        return ResponseEntity.ok(toDto(exam));
    }

    @Transactional
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteExam(@PathVariable Long id,
                                        @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                        @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                        @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        assertCanEdit(exam, null, headerUserId, headerFacultyId, userRole);
        if (exam.getApprovalStatus() == com.nandhatech.nexusobe.model.ApprovalStatus.APPROVED) {
            throw new com.nandhatech.nexusobe.exception.ForbiddenException(
                    "Paper is approved and frozen. Ask your HOD to reopen before deleting.");
        }
        if (archiveIngestionService != null) {
            archiveIngestionService.withdrawForExam(id);
        }
        examRepository.deleteById(id);
        return ResponseEntity.ok(Map.of("deleted", true));
    }

    /**
     * Duplicates ONLY the configuration of an existing paper into a new CONFIGURE-stage draft
     * with a fresh unique paperCode and no generated question slots.
     */
    @PostMapping("/{id}/duplicate")
    public ResponseEntity<?> duplicateExamConfig(@PathVariable Long id,
                                                 @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                                 @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                                 @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        Exam src = examRepository.findById(id).orElse(null);
        if (src == null) {
            return ResponseEntity.notFound().build();
        }
        assertCanEdit(src, null, headerUserId, headerFacultyId, userRole);

        LocalDate today = examCodeService.todayInAppZone();
        LocalDate effectiveDate = (src.getExamDate() != null && !src.getExamDate().isBefore(today))
                ? src.getExamDate()
                : today;

        Exam copy = new Exam();
        copy.setFaculty(src.getFaculty());
        copy.setCreatedBy(src.getCreatedBy());
        copy.setCourseId(src.getCourseId());
        copy.setTitle(src.getTitle() != null ? src.getTitle() : "Duplicated Draft");
        copy.setStatus("DRAFT");
        copy.setStage("CONFIGURE");
        copy.setExamDate(effectiveDate);
        copy.setSession(examCodeService.normalizeSession(src.getSession()));
        copy.setLayoutDensity(src.getLayoutDensity());
        copy.setHtmlContent("");
        copy.setPlanJson(null);
        copy.setGenerationReportJson(null);
        copy.setNeedsReview(false);
        copy.setReviewReason(null);
        copy.setCreatedAt(LocalDateTime.now());
        copy.setUpdatedAt(LocalDateTime.now());

        String courseCode = examCodeService.inferCourseCode(src);
        String examType = examCodeService.inferExamType(src);
        Exam saved = examCodeService.saveExamWithCodePolicy(copy, null, courseCode, examType, effectiveDate, true);
        return ResponseEntity.status(201).body(toDto(saved));
    }

    /**
     * Optimistic-locked draft autosave endpoint (HTTP 409 on version conflict, HTTP 423 on active lock).
     */
    @PutMapping("/{id}/autosave")
    public ResponseEntity<?> autosaveDraft(@PathVariable Long id,
                                           @Valid @RequestBody AutosaveRequest req,
                                           @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                           @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                           @RequestHeader(value = "X-User-Role", required = false) String userRole,
                                           @RequestHeader(value = "X-Client-Session", required = false) String clientSessionId) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        Long callerId = req.userId != null ? req.userId : headerUserId;
        assertCanEdit(exam, callerId, headerUserId, headerFacultyId, userRole);
        if (exam.getApprovalStatus() == com.nandhatech.nexusobe.model.ApprovalStatus.APPROVED) {
            throw new com.nandhatech.nexusobe.exception.ForbiddenException(
                    "Paper is approved and frozen. Ask your HOD to reopen before editing.");
        }

        LocalDateTime now = LocalDateTime.now();
        if (examEditLockService != null) {
            Optional<ExamEditLockService.LockOutcome> lockConflict =
                    examEditLockService.checkConflictForWrite(exam, callerId, clientSessionId, true);
            if (lockConflict.isPresent()) {
                return ResponseEntity.status(423).body(buildLockConflictBody(lockConflict.get()));
            }
        } else if (exam.getLockedByUserId() != null
                && callerId != null
                && !Objects.equals(exam.getLockedByUserId(), callerId)
                && exam.getLockExpiresAt() != null
                && exam.getLockExpiresAt().isAfter(now)) {
            String holder = exam.getLockedByName() != null ? exam.getLockedByName() : ("User #" + exam.getLockedByUserId());
            return ResponseEntity.status(423).body(Map.of(
                    "code", "LOCKED",
                    "message", "Being edited by " + holder,
                    "lockedByUserId", exam.getLockedByUserId(),
                    "lockedByName", holder
            ));
        }

        if (!Objects.equals(exam.getVersion(), req.version)) {
            return ResponseEntity.status(409).body(buildVersionConflictBody(exam));
        }

        if (req.htmlContent != null) exam.setHtmlContent(req.htmlContent);
        if (req.title != null && !req.title.isBlank()) exam.setTitle(req.title.trim());
        if (req.stage != null && !req.stage.isBlank()) {
            exam.setStage(req.stage.trim().toUpperCase(Locale.ROOT));
        } else if (!"COMPLETED".equalsIgnoreCase(exam.getStatus())) {
            exam.setStage("REVIEW");
        }
        if (req.planJson != null && !req.planJson.isBlank()) exam.setPlanJson(req.planJson);
        if (req.generationReportJson != null && !req.generationReportJson.isBlank()) {
            exam.setGenerationReportJson(req.generationReportJson);
        }
        if (req.needsReview != null) exam.setNeedsReview(req.needsReview);
        if (req.layoutDensity != null && !req.layoutDensity.isBlank()) {
            exam.setLayoutDensity(Exam.normalizeLayoutDensity(req.layoutDensity));
        }

        String callerName = null;
        if (callerId != null) {
            callerName = facultyRepository.findById(callerId).map(Faculty::getFullName).orElse("User #" + callerId);
        } else if (headerFacultyId != null && !headerFacultyId.isBlank()) {
            callerName = facultyRepository.findByFacultyId(headerFacultyId.trim()).map(Faculty::getFullName).orElse(headerFacultyId.trim());
        }
        exam.recordSavedBy(callerId, callerName, clientSessionId, now);
        exam.setUpdatedAt(now);

        try {
            Exam saved = examRepository.saveAndFlush(exam);
            Map<String, Object> lastSavedBy = new LinkedHashMap<>();
            lastSavedBy.put("userId", saved.getLastSavedByUserId());
            lastSavedBy.put("userName", saved.getLastSavedByName());
            lastSavedBy.put("clientSessionId", saved.getLastSavedClientSessionId());
            lastSavedBy.put("savedAt", saved.getLastAutosaveAt() != null ? saved.getLastAutosaveAt().toString() : null);

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", saved.getId());
            out.put("version", saved.getVersion());
            out.put("lastAutosaveAt", saved.getLastAutosaveAt());
            out.put("stage", saved.getStage());
            out.put("lastSavedBy", lastSavedBy);
            return ResponseEntity.ok(out);
        } catch (ObjectOptimisticLockingFailureException ex) {
            Exam fresh = examRepository.findById(id).orElse(exam);
            return ResponseEntity.status(409).body(buildVersionConflictBody(fresh));
        }
    }

    /**
     * Acquire or renew (heartbeat) a review edit lock inside {@code exam_edit_locks}.
     * Heartbeats never write to {@code exams}, so {@code Exam.version} is never bumped by locks.
     */
    @PostMapping("/{id}/lock")
    public ResponseEntity<?> acquireOrRenewLock(@PathVariable Long id,
                                                @Valid @RequestBody LockRequest req,
                                                @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                                @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                                @RequestHeader(value = "X-User-Role", required = false) String userRole,
                                                @RequestHeader(value = "X-Client-Session", required = false) String headerClientSession) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        assertCanEdit(exam, req.userId, headerUserId, headerFacultyId, userRole);

        String effectiveSession = (headerClientSession != null && !headerClientSession.isBlank())
                ? headerClientSession
                : req.clientSessionId;

        if (examEditLockService != null) {
            ExamEditLockService.LockOutcome outcome = examEditLockService.acquireOrRenew(
                    exam, req.userId, req.userName, effectiveSession, Boolean.TRUE.equals(req.forceTakeover));
            if (outcome.readOnly) {
                return ResponseEntity.status(423).body(buildLockConflictBody(outcome));
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("acquired", true);
            out.put("readOnly", false);
            out.put("sameUserOtherTab", false);
            out.put("lockedByUserId", outcome.lockedByUserId);
            out.put("lockedByName", outcome.lockedByName);
            out.put("clientSessionId", outcome.clientSessionId);
            out.put("lockExpiresAt", outcome.lockExpiresAt);
            out.put("version", exam.getVersion());
            return ResponseEntity.ok(out);
        }

        return ResponseEntity.ok(Map.of(
                "acquired", true,
                "readOnly", false,
                "sameUserOtherTab", false,
                "version", exam.getVersion()
        ));
    }

    @DeleteMapping("/{id}/lock")
    public ResponseEntity<?> releaseLock(@PathVariable Long id,
                                         @RequestParam(value = "userId", required = false) Long userId,
                                         @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                         @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                         @RequestHeader(value = "X-User-Role", required = false) String userRole,
                                         @RequestHeader(value = "X-Client-Session", required = false) String clientSessionId) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        Long callerId = userId != null ? userId : headerUserId;
        assertCanEdit(exam, callerId, headerUserId, headerFacultyId, userRole);

        boolean isAdmin = userRole != null && ("ROLE_ADMIN".equalsIgnoreCase(userRole) || "ROLE_HOD".equalsIgnoreCase(userRole));
        if (examEditLockService != null) {
            examEditLockService.release(exam, callerId, clientSessionId, isAdmin);
        } else {
            examRepository.clearLegacyLockColumns(id);
        }
        return ResponseEntity.ok(Map.of("released", true));
    }

    /* ── REPEAT RADAR (REFERENCE ONLY, NEVER BLOCKING) ── */

    public static class RepeatCheckRequest {
        public String slotText;
        public String queryText;
    }

    public static class RepeatScanSlotItem {
        public String slotId;
        public String text;
    }

    public static class RepeatScanRequest {
        public List<RepeatScanSlotItem> slots;
    }

    @PostMapping("/{id}/slots/{slotId}/repeat-check")
    public ResponseEntity<?> repeatCheckSlot(@PathVariable Long id,
                                             @PathVariable String slotId,
                                             @RequestBody(required = false) RepeatCheckRequest req,
                                             @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                             @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                             @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        assertCanEdit(exam, null, headerUserId, headerFacultyId, userRole);
        if (exam.getApprovalStatus() == com.nandhatech.nexusobe.model.ApprovalStatus.APPROVED) {
            throw new com.nandhatech.nexusobe.exception.ForbiddenException(
                    "Paper is approved and frozen. Ask your HOD to reopen before deleting.");
        }
        String text = req != null ? (req.slotText != null ? req.slotText : req.queryText) : null;
        return ResponseEntity.ok(repeatRadarService.checkSingleSlot(exam, slotId, text));
    }

    @PostMapping("/{id}/repeat-scan")
    public ResponseEntity<?> repeatScanExam(@PathVariable Long id,
                                            @RequestBody(required = false) RepeatScanRequest req,
                                            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                            @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                            @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        assertCanEdit(exam, null, headerUserId, headerFacultyId, userRole);
        if (exam.getApprovalStatus() == com.nandhatech.nexusobe.model.ApprovalStatus.APPROVED) {
            throw new com.nandhatech.nexusobe.exception.ForbiddenException(
                    "Paper is approved and frozen. Ask your HOD to reopen before deleting.");
        }
        List<RepeatRadarService.SlotInput> inputs = new ArrayList<>();
        if (req != null && req.slots != null) {
            for (RepeatScanSlotItem item : req.slots) {
                if (item != null) {
                    inputs.add(new RepeatRadarService.SlotInput(item.slotId, item.text));
                }
            }
        }
        return ResponseEntity.ok(repeatRadarService.scanExam(exam, inputs));
    }

    /* ── CHAT HISTORY PER PAPER ── */

    @GetMapping("/{id}/chat")
    public ResponseEntity<?> getChatHistory(@PathVariable Long id,
                                            @RequestParam(value = "userId", required = false) Long userId,
                                            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                            @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                            @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        assertCanEdit(exam, userId, headerUserId, headerFacultyId, userRole);

        List<ExamChatMessage> latest = examChatMessageRepository.findTop50ByExam_IdOrderByCreatedAtDescIdDesc(id);
        List<ExamChatMessage> chronological = new ArrayList<>(latest);
        Collections.reverse(chronological);

        List<Map<String, Object>> out = new ArrayList<>(chronological.size());
        for (ExamChatMessage m : chronological) {
            out.add(toChatDto(m));
        }
        return ResponseEntity.ok(out);
    }

    @PostMapping("/{id}/chat")
    public ResponseEntity<?> appendChatMessage(@PathVariable Long id,
                                               @Valid @RequestBody ChatPostRequest req,
                                               @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                               @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                               @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        assertCanEdit(exam, req.userId, headerUserId, headerFacultyId, userRole);

        String role = req.role.trim().toUpperCase(Locale.ROOT);
        if (!"USER".equals(role) && !"ASSISTANT".equals(role)) {
            return ResponseEntity.badRequest().body(Map.of("error", "role must be USER or ASSISTANT."));
        }

        ExamChatMessage msg = new ExamChatMessage();
        msg.setExam(exam);
        msg.setRole(role);
        msg.setContent(req.content.trim());
        msg.setSlotLabel(req.slotLabel != null ? req.slotLabel.trim() : null);
        msg.setProposalJson(req.proposalJson);
        msg.setCreatedAt(LocalDateTime.now());
        ExamChatMessage saved = examChatMessageRepository.save(msg);
        return ResponseEntity.status(201).body(toChatDto(saved));
    }

    @PutMapping("/{id}/chat/{msgId}")
    public ResponseEntity<?> updateChatProposal(@PathVariable Long id,
                                                @PathVariable Long msgId,
                                                @Valid @RequestBody ChatProposalUpdateRequest req,
                                                @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                                @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                                @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        assertCanEdit(exam, req.userId, headerUserId, headerFacultyId, userRole);

        ExamChatMessage msg = examChatMessageRepository.findById(msgId).orElse(null);
        if (msg == null || msg.getExam() == null || !Objects.equals(msg.getExam().getId(), id)) {
            return ResponseEntity.notFound().build();
        }
        msg.setProposalJson(req.proposalJson);
        ExamChatMessage saved = examChatMessageRepository.save(msg);
        return ResponseEntity.ok(toChatDto(saved));
    }

    @DeleteMapping("/{id}/chat")
    public ResponseEntity<?> clearChatHistory(@PathVariable Long id,
                                              @RequestParam(value = "userId", required = false) Long userId,
                                              @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                              @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
                                              @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        Exam exam = examRepository.findById(id).orElse(null);
        if (exam == null) {
            return ResponseEntity.notFound().build();
        }
        assertCanEdit(exam, userId, headerUserId, headerFacultyId, userRole);

        examChatMessageRepository.deleteByExam_Id(id);
        return ResponseEntity.ok(Map.of("cleared", true));
    }

    private void assertCanEdit(Exam exam, Long bodyUserId, Long headerUserId, String headerFacultyId, String userRole) {
        if (userRole != null && !userRole.isBlank()) {
            String upper = userRole.trim().toUpperCase(Locale.ROOT);
            if ("ROLE_ADMIN".equals(upper) || "ROLE_HOD".equals(upper)) {
                return;
            }
            if (!"ROLE_FACULTY".equals(upper)) {
                throw new SecurityException("Unauthorized role.");
            }
        }
        if (exam.getFaculty() == null) return;

        Long callerId = bodyUserId != null ? bodyUserId : headerUserId;
        if (callerId != null && !Objects.equals(exam.getFaculty().getId(), callerId)) {
            throw new SecurityException("You do not have permission to edit or view this exam session.");
        }
        if (headerFacultyId != null && !headerFacultyId.isBlank()
                && exam.getFaculty().getFacultyId() != null
                && !headerFacultyId.trim().equalsIgnoreCase(exam.getFaculty().getFacultyId().trim())) {
            throw new SecurityException("You do not have permission to edit or view this exam session.");
        }
    }

    private Map<String, Object> toChatDto(ExamChatMessage m) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", m.getId());
        dto.put("examId", m.getExam() != null ? m.getExam().getId() : null);
        dto.put("role", m.getRole());
        dto.put("slotLabel", m.getSlotLabel());
        dto.put("content", m.getContent());
        dto.put("proposalJson", m.getProposalJson());
        dto.put("createdAt", m.getCreatedAt());
        return dto;
    }

    @GetMapping("/{id}/versions")
    public ResponseEntity<?> listExamVersions(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId) {
        if (examSnapshotService == null) {
            return ResponseEntity.ok(Collections.emptyList());
        }
        return ResponseEntity.ok(examSnapshotService.getVersions(id, headerUserId, headerFacultyId));
    }

    @GetMapping("/{id}/versions/{no}")
    public ResponseEntity<?> getExamVersion(
            @PathVariable Long id,
            @PathVariable("no") int versionNo,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId) {
        if (examSnapshotService == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(examSnapshotService.getVersion(id, versionNo, headerUserId, headerFacultyId));
    }

    @PostMapping("/{id}/versions/{no}/restore")
    public ResponseEntity<?> restoreExamVersion(
            @PathVariable Long id,
            @PathVariable("no") int versionNo,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
            @RequestHeader(value = "X-Client-Session", required = false) String clientSessionId) {
        if (examSnapshotService == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Snapshot service unavailable."));
        }
        return ResponseEntity.ok(examSnapshotService.restoreVersion(id, versionNo, headerUserId, headerFacultyId, clientSessionId));
    }

    private Map<String, Object> buildLockConflictBody(ExamEditLockService.LockOutcome outcome) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", "LOCKED");
        body.put("acquired", false);
        body.put("readOnly", true);
        body.put("sameUserOtherTab", outcome.sameUserOtherTab);
        body.put("lockedByUserId", outcome.lockedByUserId);
        body.put("lockedByName", outcome.lockedByName);
        body.put("clientSessionId", outcome.clientSessionId);
        body.put("lockExpiresAt", outcome.lockExpiresAt);
        body.put("message", outcome.message);
        return body;
    }

    private Map<String, Object> buildVersionConflictBody(Exam current) {
        String userName = null;
        if (current.getLastSavedByName() != null && !current.getLastSavedByName().isBlank()) {
            userName = current.getLastSavedByName();
        } else if (current.getLastSavedByUserId() != null) {
            userName = facultyRepository.findById(current.getLastSavedByUserId())
                    .map(Faculty::getFullName)
                    .orElse("User #" + current.getLastSavedByUserId());
        } else if (current.getFaculty() != null) {
            userName = current.getFaculty().getFullName();
        }
        LocalDateTime savedAt = current.getLastAutosaveAt() != null
                ? current.getLastAutosaveAt()
                : current.getUpdatedAt();
        Map<String, Object> lastSavedBy = new LinkedHashMap<>();
        lastSavedBy.put("userId", current.getLastSavedByUserId());
        lastSavedBy.put("userName", userName != null ? userName : "Another user");
        lastSavedBy.put("clientSessionId", current.getLastSavedClientSessionId());
        lastSavedBy.put("savedAt", savedAt != null ? savedAt.toString() : null);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", "VERSION_CONFLICT");
        body.put("message", "This draft was changed in another window.");
        body.put("currentVersion", current.getVersion());
        body.put("lastSavedBy", lastSavedBy);
        return body;
    }

    @ExceptionHandler(PaperSealedException.class)
    public ResponseEntity<Map<String, Object>> handlePaperSealed(PaperSealedException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", e.getCode());
        body.put("releaseAt", e.getReleaseAt() != null ? e.getReleaseAt().toString() : null);
        body.put("releaseAtDisplay", e.getReleaseAtDisplay());
        body.put("authorizedForReasonUnlock", e.isAuthorizedForReasonUnlock());
        body.put("error", e.getMessage());
        return ResponseEntity.status(423).body(body);
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, String>> handleForbidden(SecurityException e) {
        return ResponseEntity.status(403).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Forbidden"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidationError(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .findFirst()
                .orElse("Invalid request payload.");
        return ResponseEntity.badRequest().body(Map.of("error", msg));
    }

    private List<Map<String, Object>> filterAndMap(List<Exam> exams, String query) {
        String cleanQ = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        return exams.stream()
                .filter(e -> {
                    if (cleanQ.isEmpty()) return true;
                    String pc = e.getPaperCode() != null ? e.getPaperCode().toLowerCase(Locale.ROOT) : "";
                    String title = e.getTitle() != null ? e.getTitle().toLowerCase(Locale.ROOT) : "";
                    String cid = e.getCourseId() != null ? e.getCourseId().toLowerCase(Locale.ROOT) : "";
                    return pc.contains(cleanQ) || title.contains(cleanQ) || cid.contains(cleanQ);
                })
                .map(this::toDto)
                .collect(Collectors.toList());
    }

    private Map<String, Object> toDto(Exam exam) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", exam.getId());
        dto.put("paperCode", exam.getPaperCode());
        dto.put("examDate", exam.getExamDate() != null ? exam.getExamDate().toString() : null);
        dto.put("session", exam.getSession());
        dto.put("title", exam.getTitle());
        dto.put("status", exam.getStatus());
        dto.put("courseId", exam.getCourseId());
        dto.put("date", exam.getUpdatedAt() != null ? exam.getUpdatedAt() : exam.getCreatedAt());
        dto.put("createdAt", exam.getCreatedAt());
        dto.put("updatedAt", exam.getUpdatedAt());
        dto.put("htmlContent", exam.getVaultState() == VaultState.SEALED ? null : exam.getHtmlContent());
        dto.put("planJson", exam.getVaultState() == VaultState.SEALED ? null : exam.getPlanJson());
        dto.put("paperLanguage", exam.getPaperLanguage().name());
        dto.put("layoutDensity", exam.getLayoutDensity());
        dto.put("vaultState", exam.getVaultState().name());
        dto.put("releaseAt", exam.getReleaseAt() != null ? exam.getReleaseAt().toString() : null);
        if (vaultService != null && exam.getReleaseAt() != null) {
            dto.put("releaseAtDisplay", vaultService.formatDisplayIst(exam.getReleaseAt()));
        }
        dto.put("generationReportJson", exam.getGenerationReportJson());
        dto.put("needsReview", exam.getNeedsReview());
        dto.put("reviewReason", exam.getReviewReason());
        dto.put("stage", exam.getStage());
        dto.put("version", exam.getVersion());
        dto.put("lastAutosaveAt", exam.getLastAutosaveAt());
        dto.put("lockedByUserId", exam.getLockedByUserId());
        dto.put("lockedByName", exam.getLockedByName());
        dto.put("lockExpiresAt", exam.getLockExpiresAt());
        if (exam.getFaculty() != null) {
            dto.put("teacherId", exam.getFaculty().getId());
            dto.put("facultyName", exam.getFaculty().getFullName());
        }
        dto.put("approvalStatus", exam.getApprovalStatus().name());
        dto.put("approvedById", exam.getApprovedById());
        dto.put("approvedByName", exam.getApprovedByName());
        dto.put("approvedByDesignation", exam.getApprovedByDesignation());
        dto.put("approvedAt", exam.getApprovedAt() != null ? exam.getApprovedAt().toString() : null);
        dto.put("contentHash", exam.getContentHash());
        dto.put("approvalFooter", com.nandhatech.nexusobe.service.ApprovalService.formatApprovalFooter(exam));
        if (paperRequestRepository != null && exam.getId() != null) {
            paperRequestRepository.findByLinkedExamId(exam.getId()).ifPresent(pr -> {
                dto.put("paperRequestId", pr.getId());
                dto.put("requestStatus", pr.getStatus() != null ? pr.getStatus().name() : null);
                dto.put("dueDate", pr.getDueDate() != null ? pr.getDueDate().toString() : null);
                dto.put("reviewComment", pr.getReviewComment());
                dto.put("lockedFields", com.nandhatech.nexusobe.service.PaperRequestService.LOCKED_FIELDS);
                String reqName = facultyRepository.findByFacultyId(pr.getRequestedBy())
                        .map(Faculty::getFullName)
                        .orElse(pr.getRequestedBy());
                String dueFmt = pr.getDueDate() != null
                        ? pr.getDueDate().format(java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu", java.util.Locale.ENGLISH))
                        : "";
                dto.put("requestedByName", reqName);
                dto.put("requestBanner", "Requested by " + reqName + ", due " + dueFmt);
            });
        }
        return dto;
    }
}
