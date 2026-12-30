package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.nandhatech.nexusobe.exception.ConflictException;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import com.nandhatech.nexusobe.repository.PaperRequestRepository;
import com.nandhatech.nexusobe.repository.ReviewCommentRepository;
import com.nandhatech.nexusobe.service.ExamHtmlSlotParser.ParsedExamSlot;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class ApprovalService {

    private static final ZoneId APP_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter FOOTER_DATE_FMT = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);
    private static final ObjectMapper CANONICAL_MAPPER = new ObjectMapper()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);

    public static class ReviewCommentDto {
        public Long id;
        public Long examId;
        public String slotId;
        public String authorId;
        public String authorName;
        public String text;
        public boolean resolved;
        public String createdAt;
    }

    public static class ApprovalSummaryDto {
        public Long examId;
        public String paperCode;
        public String courseId;
        public String title;
        public String examDate;
        public String session;
        public String status;
        public String approvalStatus;
        public String authorId;
        public String authorName;
        public String approvedById;
        public String approvedByName;
        public String approvedByDesignation;
        public String approvedAt;
        public String contentHash;
        public String approvalFooter;
        public long unresolvedComments;
        public String updatedAt;
    }

    public static class ApprovalDetailDto extends ApprovalSummaryDto {
        public String htmlContent;
        public List<ReviewCommentDto> comments = new ArrayList<>();
        public VerifyHashResult verification;
    }

    public static class VerifyHashResult {
        public Long examId;
        public String approvalStatus;
        public boolean matches;
        public String status; // MATCHES | MODIFIED | NOT_APPROVED
        public String message;
        public String recordedHash;
        public String currentHash;
        public String approvedByName;
        public String approvedByDesignation;
        public String approvedAt;
        public String approvalFooter;
    }

    private final ExamRepository examRepository;
    private final ReviewCommentRepository reviewCommentRepository;
    private final FacultyRepository facultyRepository;
    private final PaperRequestRepository paperRequestRepository;
    private final CallerIdentityService callerIdentityService;
    private final NotificationService notificationService;
    private final ActivityLogger activityLogger;

    @Value("${nexus.approval.allow-self-approval:false}")
    private boolean allowSelfApproval = false;

    @Autowired
    public ApprovalService(ExamRepository examRepository,
                           ReviewCommentRepository reviewCommentRepository,
                           FacultyRepository facultyRepository,
                           @Autowired(required = false) PaperRequestRepository paperRequestRepository,
                           CallerIdentityService callerIdentityService,
                           NotificationService notificationService,
                           @Autowired(required = false) ActivityLogger activityLogger) {
        this.examRepository = examRepository;
        this.reviewCommentRepository = reviewCommentRepository;
        this.facultyRepository = facultyRepository;
        this.paperRequestRepository = paperRequestRepository;
        this.callerIdentityService = callerIdentityService;
        this.notificationService = notificationService;
        this.activityLogger = activityLogger;
    }

    public boolean isAllowSelfApproval() {
        return allowSelfApproval;
    }

    public void setAllowSelfApproval(boolean allowSelfApproval) {
        this.allowSelfApproval = allowSelfApproval;
    }

    @Transactional
    public ApprovalSummaryDto submitForApproval(Long examId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertAuthorOrAdmin(exam, caller);

        if (!"COMPLETED".equalsIgnoreCase(exam.getStatus())) {
            throw new IllegalArgumentException("Complete and save the exam paper before submitting for HOD approval.");
        }
        if (exam.getApprovalStatus() == ApprovalStatus.APPROVED) {
            throw new ConflictException("This exam is already approved and frozen.");
        }

        exam.setApprovalStatus(ApprovalStatus.PENDING_APPROVAL);
        Exam saved = examRepository.save(exam);

        notifyDepartmentHods(caller, saved);
        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.EXAM_SUBMITTED_FOR_APPROVAL,
                    "EXAM",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    "Submitted " + (saved.getPaperCode() != null ? saved.getPaperCode() : saved.getTitle()) + " for HOD approval",
                    Map.of("examId", saved.getId())
            );
        }
        return toSummaryDto(saved);
    }

    @Transactional(readOnly = true)
    public List<ApprovalSummaryDto> listQueue(String statusFilter, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        if (!callerIdentityService.isAdminOrHod(caller)) {
            throw new ForbiddenException("Only HOD or Admin can access the approval queue.");
        }
        ApprovalStatus targetStatus = parseStatusFilter(statusFilter);
        boolean isAdmin = callerIdentityService.isAdmin(caller);

        List<Exam> exams = examRepository.findAllByOrderByUpdatedAtDesc();
        List<ApprovalSummaryDto> out = new ArrayList<>();
        for (Exam e : exams) {
            ApprovalStatus st = e.getApprovalStatus();
            if (targetStatus != null) {
                if (st != targetStatus) continue;
            } else if (st == ApprovalStatus.NOT_SUBMITTED) {
                continue;
            }
            if (!isAdmin && e.getFaculty() != null && !callerIdentityService.sameDepartment(caller, e.getFaculty())) {
                continue;
            }
            out.add(toSummaryDto(e));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public ApprovalDetailDto getApprovalDetail(Long examId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertCanViewApproval(exam, caller);

        ApprovalSummaryDto base = toSummaryDto(exam);
        ApprovalDetailDto detail = new ApprovalDetailDto();
        detail.examId = base.examId;
        detail.paperCode = base.paperCode;
        detail.courseId = base.courseId;
        detail.title = base.title;
        detail.examDate = base.examDate;
        detail.session = base.session;
        detail.status = base.status;
        detail.approvalStatus = base.approvalStatus;
        detail.authorId = base.authorId;
        detail.authorName = base.authorName;
        detail.approvedById = base.approvedById;
        detail.approvedByName = base.approvedByName;
        detail.approvedByDesignation = base.approvedByDesignation;
        detail.approvedAt = base.approvedAt;
        detail.contentHash = base.contentHash;
        detail.approvalFooter = base.approvalFooter;
        detail.unresolvedComments = base.unresolvedComments;
        detail.updatedAt = base.updatedAt;
        detail.htmlContent = exam.getHtmlContent();
        detail.comments = reviewCommentRepository.findByExamIdOrderByCreatedAtAscIdAsc(examId)
                .stream().map(this::toCommentDto).toList();
        detail.verification = buildVerifyResult(exam);
        return detail;
    }

    @Transactional
    public ReviewCommentDto addComment(Long examId, String slotId, String text, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertCanViewApproval(exam, caller);

        String cleanText = text != null ? text.trim() : "";
        if (cleanText.isEmpty()) {
            throw new IllegalArgumentException("Comment text is required.");
        }
        ReviewComment rc = new ReviewComment();
        rc.setExamId(examId);
        rc.setSlotId(slotId != null && !slotId.isBlank() ? slotId.trim() : null);
        rc.setAuthorId(caller.getFacultyId());
        rc.setAuthorName(caller.getFullName());
        rc.setText(cleanText);
        rc.setResolved(false);
        return toCommentDto(reviewCommentRepository.save(rc));
    }

    @Transactional
    public ReviewCommentDto resolveComment(Long examId, Long commentId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertCanViewApproval(exam, caller);
        ReviewComment rc = reviewCommentRepository.findById(commentId)
                .orElseThrow(() -> new ResourceNotFoundException("Comment not found: " + commentId));
        if (!Objects.equals(rc.getExamId(), examId)) {
            throw new ResourceNotFoundException("Comment does not belong to this exam.");
        }
        rc.setResolved(true);
        return toCommentDto(reviewCommentRepository.save(rc));
    }

    @Transactional
    public ApprovalDetailDto approveExam(Long examId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertHodOrAdminOfExamDept(exam, caller);

        if (!allowSelfApproval && isAuthor(exam, caller)) {
            throw new ForbiddenException("Self-approval is disabled. Another HOD or Admin must approve this paper.");
        }
        if (exam.getApprovalStatus() == ApprovalStatus.APPROVED) {
            throw new ConflictException("Paper is already approved.");
        }
        if (exam.getApprovalStatus() != ApprovalStatus.PENDING_APPROVAL) {
            throw new ConflictException("Paper must be submitted (PENDING_APPROVAL) before approval.");
        }

        String deptCode = callerIdentityService.departmentCode(caller);
        String designation = callerIdentityService.isAdmin(caller)
                ? "Admin"
                : ("HOD" + (deptCode.isEmpty() ? "" : ", " + deptCode));

        exam.setApprovalStatus(ApprovalStatus.APPROVED);
        exam.setApprovedById(caller.getFacultyId());
        exam.setApprovedByName(caller.getFullName());
        exam.setApprovedByDesignation(designation);
        exam.setApprovedAt(OffsetDateTime.now(APP_ZONE));
        exam.setContentHash(computeCanonicalContentHash(exam));
        Exam saved = examRepository.save(exam);

        syncLinkedPaperRequestOnApproval(saved, ApprovalStatus.APPROVED, null);

        String authorFacId = resolveAuthorFacultyId(saved);
        if (authorFacId != null && !authorFacId.equalsIgnoreCase(caller.getFacultyId())) {
            notificationService.notify(
                    authorFacId,
                    "EXAM_APPROVED",
                    "Paper approved: " + (saved.getPaperCode() != null ? saved.getPaperCode() : saved.getCourseId()),
                    caller.getFullName() + " approved and signed off your question paper.",
                    "/faculty?examId=" + saved.getId()
            );
        }
        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.EXAM_APPROVED,
                    "EXAM",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    "Approved & signed off " + (saved.getPaperCode() != null ? saved.getPaperCode() : saved.getTitle()),
                    Map.of("examId", saved.getId(), "hash", String.valueOf(saved.getContentHash()))
            );
        }
        return getApprovalDetail(saved.getId(), callerUserId, callerFacultyId);
    }

    @Transactional
    public ApprovalDetailDto requestChanges(Long examId,
                                            String commentText,
                                            String slotId,
                                            Long callerUserId,
                                            String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertHodOrAdminOfExamDept(exam, caller);

        if (exam.getApprovalStatus() == ApprovalStatus.APPROVED) {
            throw new ConflictException("Approved papers must be reopened before requesting changes.");
        }

        String cleanComment = commentText != null ? commentText.trim() : "";
        if (!cleanComment.isEmpty()) {
            ReviewComment rc = new ReviewComment();
            rc.setExamId(examId);
            rc.setSlotId(slotId != null && !slotId.isBlank() ? slotId.trim() : null);
            rc.setAuthorId(caller.getFacultyId());
            rc.setAuthorName(caller.getFullName());
            rc.setText(cleanComment);
            rc.setResolved(false);
            reviewCommentRepository.save(rc);
        }

        List<ReviewComment> unresolved = reviewCommentRepository.findByExamIdAndResolvedFalse(examId);
        if (unresolved.isEmpty() && cleanComment.isEmpty()) {
            throw new IllegalArgumentException("At least one review comment is required when requesting changes.");
        }

        String summaryComment = !cleanComment.isEmpty() ? cleanComment : unresolved.get(0).getText();
        exam.setApprovalStatus(ApprovalStatus.CHANGES_REQUESTED);
        // Unfreeze paper to DRAFT / REVIEW so author can revise & re-complete
        exam.setStatus("DRAFT");
        exam.setStage("REVIEW");
        Exam saved = examRepository.save(exam);

        syncLinkedPaperRequestOnApproval(saved, ApprovalStatus.CHANGES_REQUESTED, summaryComment);

        String authorFacId = resolveAuthorFacultyId(saved);
        if (authorFacId != null) {
            notificationService.notify(
                    authorFacId,
                    "EXAM_CHANGES_REQUESTED",
                    "Changes requested: " + (saved.getPaperCode() != null ? saved.getPaperCode() : saved.getCourseId()),
                    caller.getFullName() + ": " + summaryComment,
                    "/faculty?examId=" + saved.getId()
            );
        }
        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.EXAM_CHANGES_REQUESTED,
                    "EXAM",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    "Requested changes on " + (saved.getPaperCode() != null ? saved.getPaperCode() : saved.getTitle()),
                    Map.of("examId", saved.getId())
            );
        }
        return getApprovalDetail(saved.getId(), callerUserId, callerFacultyId);
    }

    @Transactional
    public ApprovalDetailDto reopenApprovedExam(Long examId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);
        assertHodOrAdminOfExamDept(exam, caller);

        exam.setApprovalStatus(ApprovalStatus.NOT_SUBMITTED);
        exam.setApprovedById(null);
        exam.setApprovedByName(null);
        exam.setApprovedByDesignation(null);
        exam.setApprovedAt(null);
        exam.setContentHash(null);
        exam.setStatus("DRAFT");
        exam.setStage("REVIEW");
        Exam saved = examRepository.save(exam);

        String authorFacId = resolveAuthorFacultyId(saved);
        if (authorFacId != null && !authorFacId.equalsIgnoreCase(caller.getFacultyId())) {
            notificationService.notify(
                    authorFacId,
                    "EXAM_REOPENED",
                    "Paper reopened: " + (saved.getPaperCode() != null ? saved.getPaperCode() : saved.getCourseId()),
                    caller.getFullName() + " reopened the approved paper for editing.",
                    "/faculty?examId=" + saved.getId()
            );
        }
        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.EXAM_REOPENED,
                    "EXAM",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    "Reopened approved paper " + (saved.getPaperCode() != null ? saved.getPaperCode() : saved.getTitle()),
                    Map.of("examId", saved.getId())
            );
        }
        return getApprovalDetail(saved.getId(), callerUserId, callerFacultyId);
    }

    @Transactional(readOnly = true)
    public VerifyHashResult verifyApprovalHash(Long examId) {
        Exam exam = getExamOrThrow(examId);
        return buildVerifyResult(exam);
    }

    public static String computeCanonicalContentHash(Exam exam) {
        Map<String, Object> canonical = new LinkedHashMap<>();
        canonical.put("courseId", exam.getCourseId() != null ? exam.getCourseId().trim() : "");
        canonical.put("examDate", exam.getExamDate() != null ? exam.getExamDate().toString() : "");
        canonical.put("paperCode", exam.getPaperCode() != null ? exam.getPaperCode().trim() : "");
        canonical.put("session", exam.getSession() != null ? exam.getSession().trim() : "");
        canonical.put("title", exam.getTitle() != null ? exam.getTitle().trim() : "");

        List<ParsedExamSlot> slots = ExamHtmlSlotParser.parseExamSlots(exam);
        if (!slots.isEmpty()) {
            List<Map<String, Object>> slotMaps = new ArrayList<>();
            for (ParsedExamSlot s : slots) {
                Map<String, Object> sm = new LinkedHashMap<>();
                sm.put("bloom", s.bloom != null ? s.bloom : "");
                sm.put("co", s.co != null ? s.co : "");
                sm.put("marks", s.marks);
                sm.put("part", s.part != null ? s.part : "");
                sm.put("slotId", s.slotId != null ? s.slotId : "");
                sm.put("stem", s.stem != null ? s.stem : "");
                List<Map<String, Object>> spList = new ArrayList<>();
                if (s.subparts != null) {
                    for (ExamHtmlSlotParser.SubpartEntry sp : s.subparts) {
                        Map<String, Object> spm = new LinkedHashMap<>();
                        spm.put("marks", sp.marks);
                        spm.put("text", sp.text != null ? sp.text : "");
                        spList.add(spm);
                    }
                }
                sm.put("subparts", spList);
                sm.put("table", s.tableJson != null ? ExamHtmlSlotParser.cleanWhitespace(s.tableJson) : "");
                slotMaps.add(sm);
            }
            canonical.put("slots", slotMaps);
        } else {
            canonical.put("rawHtml", ExamHtmlSlotParser.cleanWhitespace(exam.getHtmlContent()));
        }

        try {
            String json = CANONICAL_MAPPER.writeValueAsString(canonical);
            return ExamHtmlSlotParser.sha256Hex(json);
        } catch (Exception ex) {
            return ExamHtmlSlotParser.sha256Hex(String.valueOf(canonical));
        }
    }

    public static String formatApprovalFooter(Exam exam) {
        if (exam == null || exam.getApprovedByName() == null) return null;
        String datePart = exam.getApprovedAt() != null
                ? exam.getApprovedAt().atZoneSameInstant(APP_ZONE).toLocalDate().format(FOOTER_DATE_FMT)
                : "";
        return "Approved by " + exam.getApprovedByName() + (datePart.isEmpty() ? "" : " on " + datePart);
    }

    private void syncLinkedPaperRequestOnApproval(Exam exam, ApprovalStatus approvalStatus, String comment) {
        if (paperRequestRepository == null || exam.getId() == null) return;
        paperRequestRepository.findByLinkedExamId(exam.getId()).ifPresent(req -> {
            if (approvalStatus == ApprovalStatus.APPROVED
                    && (req.getStatus() == PaperRequestStatus.SUBMITTED || req.getStatus() == PaperRequestStatus.IN_PROGRESS)) {
                req.setStatus(PaperRequestStatus.APPROVED);
                paperRequestRepository.save(req);
            } else if (approvalStatus == ApprovalStatus.CHANGES_REQUESTED
                    && PaperRequestStateMachine.isOpen(req.getStatus())) {
                req.setStatus(PaperRequestStatus.CHANGES_REQUESTED);
                if (comment != null && !comment.isBlank()) {
                    req.setReviewComment(comment);
                }
                paperRequestRepository.save(req);
            }
        });
    }

    private VerifyHashResult buildVerifyResult(Exam exam) {
        VerifyHashResult res = new VerifyHashResult();
        res.examId = exam.getId();
        res.approvalStatus = exam.getApprovalStatus().name();
        res.recordedHash = exam.getContentHash();
        res.currentHash = computeCanonicalContentHash(exam);
        res.approvedByName = exam.getApprovedByName();
        res.approvedByDesignation = exam.getApprovedByDesignation();
        res.approvedAt = exam.getApprovedAt() != null ? exam.getApprovedAt().toString() : null;
        res.approvalFooter = formatApprovalFooter(exam);

        if (exam.getApprovalStatus() != ApprovalStatus.APPROVED || exam.getContentHash() == null) {
            res.matches = false;
            res.status = "NOT_APPROVED";
            res.message = "Paper has not been signed off by an HOD.";
        } else if (exam.getContentHash().equalsIgnoreCase(res.currentHash)) {
            res.matches = true;
            res.status = "MATCHES";
            res.message = "matches the approved version";
        } else {
            res.matches = false;
            res.status = "MODIFIED";
            res.message = "was modified after approval";
        }
        return res;
    }

    private void notifyDepartmentHods(Faculty submitter, Exam exam) {
        String col = callerIdentityService.collegeCode(submitter);
        String dept = callerIdentityService.departmentCode(submitter);
        for (Faculty f : facultyRepository.findAll()) {
            if (!f.isActive() || !callerIdentityService.isHod(f)) continue;
            if (col.equalsIgnoreCase(callerIdentityService.collegeCode(f))
                    && dept.equalsIgnoreCase(callerIdentityService.departmentCode(f))) {
                notificationService.notify(
                        f.getFacultyId(),
                        "EXAM_APPROVAL_REQUESTED",
                        "Approval requested: " + (exam.getPaperCode() != null ? exam.getPaperCode() : exam.getCourseId()),
                        submitter.getFullName() + " submitted a completed exam paper for review and sign-off.",
                        "/faculty?tab=approvals"
                );
            }
        }
    }

    private boolean isAuthor(Exam exam, Faculty caller) {
        if (exam.getFaculty() != null && Objects.equals(exam.getFaculty().getId(), caller.getId())) return true;
        return exam.getCreatedBy() != null && exam.getCreatedBy().equalsIgnoreCase(caller.getFacultyId());
    }

    private String resolveAuthorFacultyId(Exam exam) {
        if (exam.getCreatedBy() != null && !exam.getCreatedBy().isBlank()) return exam.getCreatedBy();
        return exam.getFaculty() != null ? exam.getFaculty().getFacultyId() : null;
    }

    private void assertAuthorOrAdmin(Exam exam, Faculty caller) {
        if (callerIdentityService.isAdmin(caller) || isAuthor(exam, caller)) return;
        throw new ForbiddenException("Only the paper author or Admin can submit this paper for approval.");
    }

    private void assertHodOrAdminOfExamDept(Exam exam, Faculty caller) {
        if (callerIdentityService.isAdmin(caller)) return;
        if (!callerIdentityService.isHod(caller)) {
            throw new ForbiddenException("Only HOD or Admin can perform this approval action.");
        }
        if (exam.getFaculty() != null && !callerIdentityService.sameDepartment(caller, exam.getFaculty())) {
            throw new ForbiddenException("HOD can review papers only within their department.");
        }
    }

    private void assertCanViewApproval(Exam exam, Faculty caller) {
        if (callerIdentityService.isAdmin(caller) || isAuthor(exam, caller)) return;
        if (callerIdentityService.isHod(caller)
                && (exam.getFaculty() == null || callerIdentityService.sameDepartment(caller, exam.getFaculty()))) {
            return;
        }
        throw new ForbiddenException("Access denied to this exam's approval record.");
    }

    private ApprovalStatus parseStatusFilter(String raw) {
        if (raw == null || raw.isBlank() || "ALL".equalsIgnoreCase(raw.trim())) return null;
        try {
            return ApprovalStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown approval status filter: " + raw);
        }
    }

    private Exam getExamOrThrow(Long id) {
        return examRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Exam not found: " + id));
    }

    private ApprovalSummaryDto toSummaryDto(Exam e) {
        ApprovalSummaryDto dto = new ApprovalSummaryDto();
        dto.examId = e.getId();
        dto.paperCode = e.getPaperCode();
        dto.courseId = e.getCourseId();
        dto.title = e.getTitle();
        dto.examDate = e.getExamDate() != null ? e.getExamDate().toString() : null;
        dto.session = e.getSession();
        dto.status = e.getStatus();
        dto.approvalStatus = e.getApprovalStatus().name();
        dto.authorId = resolveAuthorFacultyId(e);
        dto.authorName = e.getFaculty() != null ? e.getFaculty().getFullName() : dto.authorId;
        dto.approvedById = e.getApprovedById();
        dto.approvedByName = e.getApprovedByName();
        dto.approvedByDesignation = e.getApprovedByDesignation();
        dto.approvedAt = e.getApprovedAt() != null ? e.getApprovedAt().toString() : null;
        dto.contentHash = e.getContentHash();
        dto.approvalFooter = formatApprovalFooter(e);
        dto.unresolvedComments = reviewCommentRepository.countByExamIdAndResolvedFalse(e.getId());
        dto.updatedAt = e.getUpdatedAt() != null ? e.getUpdatedAt().toString() : null;
        return dto;
    }

    private ReviewCommentDto toCommentDto(ReviewComment c) {
        ReviewCommentDto dto = new ReviewCommentDto();
        dto.id = c.getId();
        dto.examId = c.getExamId();
        dto.slotId = c.getSlotId();
        dto.authorId = c.getAuthorId();
        dto.authorName = c.getAuthorName();
        dto.text = c.getText();
        dto.resolved = c.isResolved();
        dto.createdAt = c.getCreatedAt() != null ? c.getCreatedAt().toString() : null;
        return dto;
    }
}
