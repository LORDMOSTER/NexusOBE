package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.LockedException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.ActivityAction;
import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.ExamSnapshot;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.ExamSnapshotRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class ExamSnapshotService {

    public static final int MAX_SNAPSHOTS_PER_EXAM = 20;

    public static class SnapshotSummaryDto {
        public Long id;
        public Long examId;
        public int versionNo;
        public String createdBy;
        public String createdAt;
        public String reason;
        public String status;
        public String title;
    }

    public static class SnapshotDetailDto extends SnapshotSummaryDto {
        public String contentJson;
        public Map<String, Object> content;
    }

    private final ExamSnapshotRepository snapshotRepository;
    private final ExamRepository examRepository;
    private final CallerIdentityService callerIdentityService;
    private final ActivityLogger activityLogger;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    private ExamEditLockService examEditLockService;

    @Autowired
    public ExamSnapshotService(ExamSnapshotRepository snapshotRepository,
                               ExamRepository examRepository,
                               CallerIdentityService callerIdentityService,
                               @Autowired(required = false) ActivityLogger activityLogger) {
        this.snapshotRepository = snapshotRepository;
        this.examRepository = examRepository;
        this.callerIdentityService = callerIdentityService;
        this.activityLogger = activityLogger;
    }

    @Transactional
    public ExamSnapshot createSnapshot(Exam exam, Faculty actor, String reason) {
        if (exam == null || exam.getId() == null) return null;
        int nextVersion = snapshotRepository.findTopByExamIdOrderByVersionNoDesc(exam.getId())
                .map(s -> s.getVersionNo() + 1)
                .orElse(1);

        ExamSnapshot snapshot = new ExamSnapshot();
        snapshot.setExamId(exam.getId());
        snapshot.setVersionNo(nextVersion);
        snapshot.setCreatedBy(actor != null && actor.getFacultyId() != null
                ? actor.getFacultyId()
                : (exam.getCreatedBy() != null ? exam.getCreatedBy() : "SYSTEM"));
        snapshot.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        snapshot.setReason(reason != null ? reason : "MANUAL_SAVE");
        snapshot.setContentJson(serializeExamContent(exam));

        ExamSnapshot saved = snapshotRepository.save(snapshot);
        pruneExcessSnapshots(exam.getId());
        return saved;
    }

    @Transactional(readOnly = true)
    public List<SnapshotSummaryDto> getVersions(Long examId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = examRepository.findById(examId)
                .orElseThrow(() -> new ResourceNotFoundException("Exam not found: " + examId));
        assertCanAccessExam(exam, caller);

        List<ExamSnapshot> rows = snapshotRepository.findByExamIdOrderByVersionNoDesc(examId);
        return rows.stream().map(this::toSummaryDto).toList();
    }

    @Transactional(readOnly = true)
    public SnapshotDetailDto getVersion(Long examId, int versionNo, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = examRepository.findById(examId)
                .orElseThrow(() -> new ResourceNotFoundException("Exam not found: " + examId));
        assertCanAccessExam(exam, caller);

        ExamSnapshot row = snapshotRepository.findByExamIdAndVersionNo(examId, versionNo)
                .orElseThrow(() -> new ResourceNotFoundException("Version v" + versionNo + " not found."));
        return toDetailDto(row);
    }

    @Transactional
    public Map<String, Object> restoreVersion(Long examId, int versionNo, Long callerUserId, String callerFacultyId) {
        return restoreVersion(examId, versionNo, callerUserId, callerFacultyId, null);
    }

    @Transactional
    public Map<String, Object> restoreVersion(Long examId, int versionNo, Long callerUserId, String callerFacultyId, String clientSessionId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = examRepository.findById(examId)
                .orElseThrow(() -> new ResourceNotFoundException("Exam not found: " + examId));
        assertCanModifyExam(exam, caller);
        if (exam.getApprovalStatus() == com.nandhatech.nexusobe.model.ApprovalStatus.APPROVED) {
            throw new ForbiddenException("Paper is approved and frozen. Ask your HOD to reopen before restoring versions.");
        }

        // Respect foreign edit lock (423) using the separate lock table cleanly
        if (examEditLockService != null) {
            Optional<ExamEditLockService.LockOutcome> lockConflict =
                    examEditLockService.checkConflictForWrite(exam, caller.getId(), clientSessionId, false);
            if (lockConflict.isPresent()) {
                throw new LockedException(lockConflict.get().message != null
                        ? lockConflict.get().message
                        : "Exam is currently locked for editing by another user.");
            }
        } else if (exam.getLockedByUserId() != null
                && !Objects.equals(exam.getLockedByUserId(), caller.getId())
                && exam.getLockExpiresAt() != null
                && exam.getLockExpiresAt().isAfter(LocalDateTime.now())) {
            throw new LockedException("Exam is currently locked for editing by another user.");
        }

        ExamSnapshot target = snapshotRepository.findByExamIdAndVersionNo(examId, versionNo)
                .orElseThrow(() -> new ResourceNotFoundException("Version v" + versionNo + " not found."));

        // Take a BEFORE_RESTORE snapshot of current state first
        createSnapshot(exam, caller, "BEFORE_RESTORE");

        Map<String, Object> content = parseContentJson(target.getContentJson());
        if (content.containsKey("title") && content.get("title") != null) {
            exam.setTitle(String.valueOf(content.get("title")));
        }
        if (content.containsKey("htmlContent") && content.get("htmlContent") != null) {
            exam.setHtmlContent(String.valueOf(content.get("htmlContent")));
        }
        if (content.containsKey("planJson") && content.get("planJson") != null) {
            exam.setPlanJson(String.valueOf(content.get("planJson")));
        }
        if (content.containsKey("generationReportJson") && content.get("generationReportJson") != null) {
            exam.setGenerationReportJson(String.valueOf(content.get("generationReportJson")));
        }
        if (content.containsKey("session") && content.get("session") != null) {
            exam.setSession(String.valueOf(content.get("session")));
        }
        if (content.containsKey("layoutDensity") && content.get("layoutDensity") != null) {
            exam.setLayoutDensity(Exam.normalizeLayoutDensity(String.valueOf(content.get("layoutDensity"))));
        }
        if (content.containsKey("examDate") && content.get("examDate") != null) {
            try {
                exam.setExamDate(LocalDate.parse(String.valueOf(content.get("examDate"))));
            } catch (Exception ignored) {}
        }
        if ("COMPLETED".equalsIgnoreCase(exam.getStatus())) {
            // Do not accidentally un-complete a published completed exam when restoring content,
            // or if it is a draft keep stage REVIEW
        } else {
            exam.setStage("REVIEW");
        }
        exam.recordSavedBy(caller.getId(), caller.getFullName(), clientSessionId, LocalDateTime.now());
        Exam saved = examRepository.saveAndFlush(exam);

        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.EXAM_SNAPSHOT_RESTORED,
                    "EXAM",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    "Restored version v" + versionNo + " of "
                            + (saved.getPaperCode() != null ? saved.getPaperCode() : saved.getTitle()),
                    Map.of("examId", saved.getId(), "restoredVersion", versionNo)
            );
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("examId", saved.getId());
        result.put("version", saved.getVersion());
        result.put("lastAutosaveAt", saved.getLastAutosaveAt());
        result.put("paperCode", saved.getPaperCode());
        result.put("restoredVersion", versionNo);
        result.put("title", saved.getTitle());
        result.put("htmlContent", saved.getHtmlContent());
        result.put("planJson", saved.getPlanJson());
        result.put("generationReportJson", saved.getGenerationReportJson());
        result.put("layoutDensity", saved.getLayoutDensity());
        result.put("versions", getVersions(examId, callerUserId, callerFacultyId));
        return result;
    }

    private void pruneExcessSnapshots(Long examId) {
        List<ExamSnapshot> all = snapshotRepository.findByExamIdOrderByVersionNoDesc(examId);
        if (all.size() <= MAX_SNAPSHOTS_PER_EXAM) return;
        List<ExamSnapshot> toRemove = all.subList(MAX_SNAPSHOTS_PER_EXAM, all.size());
        snapshotRepository.deleteAll(toRemove);
    }

    private void assertCanAccessExam(Exam exam, Faculty caller) {
        if (callerIdentityService.isAdmin(caller)) return;
        if (isOwner(exam, caller)) return;
        if (callerIdentityService.isHod(caller) && exam.getFaculty() != null
                && callerIdentityService.sameDepartment(caller, exam.getFaculty())) {
            return;
        }
        throw new ForbiddenException("Access denied to this exam's version history.");
    }

    private void assertCanModifyExam(Exam exam, Faculty caller) {
        if (callerIdentityService.isAdmin(caller)) return;
        if (isOwner(exam, caller)) return;
        throw new ForbiddenException("Only the paper author or Admin can restore versions.");
    }

    private boolean isOwner(Exam exam, Faculty caller) {
        if (exam.getFaculty() != null && Objects.equals(exam.getFaculty().getId(), caller.getId())) {
            return true;
        }
        return exam.getCreatedBy() != null && exam.getCreatedBy().equalsIgnoreCase(caller.getFacultyId());
    }

    private String serializeExamContent(Exam exam) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("title", exam.getTitle());
        map.put("courseId", exam.getCourseId());
        map.put("paperCode", exam.getPaperCode());
        map.put("examDate", exam.getExamDate() != null ? exam.getExamDate().toString() : null);
        map.put("session", exam.getSession());
        map.put("status", exam.getStatus());
        map.put("stage", exam.getStage());
        map.put("htmlContent", exam.getHtmlContent() != null ? exam.getHtmlContent() : "");
        map.put("planJson", exam.getPlanJson());
        map.put("generationReportJson", exam.getGenerationReportJson());
        map.put("layoutDensity", exam.getLayoutDensity());
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private Map<String, Object> parseContentJson(String json) {
        if (json == null || json.isBlank()) return Collections.emptyMap();
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ex) {
            return Collections.emptyMap();
        }
    }

    private SnapshotSummaryDto toSummaryDto(ExamSnapshot row) {
        SnapshotSummaryDto dto = new SnapshotSummaryDto();
        fillSummary(dto, row);
        return dto;
    }

    private SnapshotDetailDto toDetailDto(ExamSnapshot row) {
        SnapshotDetailDto dto = new SnapshotDetailDto();
        fillSummary(dto, row);
        dto.contentJson = row.getContentJson();
        dto.content = parseContentJson(row.getContentJson());
        return dto;
    }

    private void fillSummary(SnapshotSummaryDto dto, ExamSnapshot row) {
        dto.id = row.getId();
        dto.examId = row.getExamId();
        dto.versionNo = row.getVersionNo();
        dto.createdBy = row.getCreatedBy();
        dto.createdAt = row.getCreatedAt() != null ? row.getCreatedAt().toString() : null;
        dto.reason = row.getReason();
        Map<String, Object> parsed = parseContentJson(row.getContentJson());
        dto.status = parsed.get("status") != null ? String.valueOf(parsed.get("status")) : null;
        dto.title = parsed.get("title") != null ? String.valueOf(parsed.get("title")) : null;
    }
}
