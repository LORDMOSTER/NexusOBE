package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.event.ExamCompletedEvent;
import com.nandhatech.nexusobe.exception.ConflictException;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import com.nandhatech.nexusobe.repository.PaperRequestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PaperRequestService {

    public static final List<String> LOCKED_FIELDS = List.of(
            "courseId", "examType", "examDate", "session", "dueDate"
    );

    private static final DateTimeFormatter BANNER_DATE_FMT = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);

    public static class CreatePaperRequestDto {
        public String courseId;
        public String assigneeId;
        public String examType;
        public String examDate;
        public String session;
        public String dueDate;
        public String note;
    }

    public static class PaperRequestDto {
        public Long id;
        public String courseId;
        public String courseName;
        public String requestedBy;
        public String requestedByName;
        public String assigneeId;
        public String assigneeName;
        public String departmentCode;
        public String examType;
        public String examDate;
        public String session;
        public String dueDate;
        public String note;
        public String status;
        public Long linkedExamId;
        public String linkedPaperCode;
        public String declineReason;
        public String reviewComment;
        public String createdAt;
        public String updatedAt;
        public Long version;
        public List<String> lockedFields;
        public String bannerText;
    }

    public static class StartPaperRequestResult {
        public PaperRequestDto request;
        public Long examId;
        public String paperCode;
        public List<String> lockedFields;
        public String bannerText;
    }

    private final PaperRequestRepository paperRequestRepository;
    private final CourseRepository courseRepository;
    private final FacultyRepository facultyRepository;
    private final ExamRepository examRepository;
    private final CourseAllocationService courseAllocationService;
    private final CallerIdentityService callerIdentityService;
    private final NotificationService notificationService;
    private final ExamCodeService examCodeService;
    private final ActivityLogger activityLogger;

    @Autowired
    public PaperRequestService(PaperRequestRepository paperRequestRepository,
                               CourseRepository courseRepository,
                               FacultyRepository facultyRepository,
                               ExamRepository examRepository,
                               CourseAllocationService courseAllocationService,
                               CallerIdentityService callerIdentityService,
                               NotificationService notificationService,
                               ExamCodeService examCodeService,
                               @Autowired(required = false) ActivityLogger activityLogger) {
        this.paperRequestRepository = paperRequestRepository;
        this.courseRepository = courseRepository;
        this.facultyRepository = facultyRepository;
        this.examRepository = examRepository;
        this.courseAllocationService = courseAllocationService;
        this.callerIdentityService = callerIdentityService;
        this.notificationService = notificationService;
        this.examCodeService = examCodeService;
        this.activityLogger = activityLogger;
    }

    @Transactional
    public PaperRequestDto createRequest(CreatePaperRequestDto dto, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        if (!callerIdentityService.isAdminOrHod(caller)) {
            throw new ForbiddenException("Only HOD or Admin can send paper requests.");
        }
        if (dto == null || dto.courseId == null || dto.courseId.isBlank()
                || dto.assigneeId == null || dto.assigneeId.isBlank()
                || dto.examType == null || dto.examType.isBlank()
                || dto.examDate == null || dto.examDate.isBlank()
                || dto.dueDate == null || dto.dueDate.isBlank()) {
            throw new IllegalArgumentException("Course, assignee, exam type, exam date, and due date are required.");
        }

        Course course = courseRepository.findById(dto.courseId.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Course not found: " + dto.courseId));

        Faculty assignee = resolveFacultyTarget(dto.assigneeId.trim());
        if (!assignee.isActive()) {
            throw new IllegalArgumentException("Assignee account is inactive.");
        }
        if (!callerIdentityService.sameDepartment(caller, assignee)) {
            throw new ForbiddenException("Only an HOD or Admin from the assignee's department can create this paper request.");
        }
        if (course.getCollege() != null && caller.getCollege() != null
                && !course.getCollege().getCollegeCode().equalsIgnoreCase(caller.getCollege().getCollegeCode())) {
            throw new ForbiddenException("Course does not belong to your college.");
        }

        if (!courseAllocationService.isActivelyAllocated(course.getCourseId(), assignee.getFacultyId())) {
            throw new IllegalArgumentException("Assignee " + assignee.getFullName()
                    + " must be allocated to " + course.getCourseId() + " first.");
        }

        LocalDate parsedExamDate = examCodeService.parseExamDate(dto.examDate.trim());
        LocalDate parsedDueDate = examCodeService.parseExamDate(dto.dueDate.trim());
        if (parsedExamDate == null || parsedDueDate == null) {
            throw new IllegalArgumentException("Exam date and due date are required.");
        }
        examCodeService.validateExamDateNotPast(parsedExamDate);
        if (parsedDueDate.isAfter(parsedExamDate)) {
            throw new IllegalArgumentException("Due date must be on or before the exam date.");
        }

        String normalizedType = normalizeRequestExamType(dto.examType);
        String normalizedSession = examCodeService.normalizeSession(dto.session);

        boolean duplicateOpen = paperRequestRepository.existsByCourseIdAndExamTypeAndExamDateAndStatusIn(
                course.getCourseId(), normalizedType, parsedExamDate, PaperRequestStateMachine.openStatuses());
        if (duplicateOpen) {
            throw new ConflictException("An open paper request already exists for "
                    + course.getCourseId() + " (" + normalizedType + ") on " + parsedExamDate + ".");
        }

        PaperRequest req = new PaperRequest();
        req.setCourseId(course.getCourseId());
        req.setRequestedBy(caller.getFacultyId());
        req.setAssigneeId(assignee.getFacultyId());
        req.setDepartmentCode(callerIdentityService.departmentCode(caller));
        req.setExamType(normalizedType);
        req.setExamDate(parsedExamDate);
        req.setSession(normalizedSession);
        req.setDueDate(parsedDueDate);
        req.setNote(dto.note != null ? dto.note.trim() : null);
        req.setStatus(PaperRequestStatus.REQUESTED);

        PaperRequest saved = paperRequestRepository.save(req);

        notificationService.notify(
                assignee.getFacultyId(),
                "PAPER_REQUEST_CREATED",
                "New paper request: " + course.getCourseId() + " (" + normalizedType + ")",
                "Requested by " + caller.getFullName() + ", due " + parsedDueDate.format(BANNER_DATE_FMT),
                "/faculty?tab=requests"
        );

        logActivity(caller, ActivityAction.PAPER_REQUEST_CREATED, "PAPER_REQUEST",
                String.valueOf(saved.getId()), course.getCourseId(),
                "Requested " + course.getCourseId() + " (" + normalizedType + ") from " + assignee.getFullName(),
                Map.of("requestId", saved.getId(), "assigneeId", assignee.getFacultyId(), "examType", normalizedType));

        return toDto(saved, course, caller, assignee, null);
    }

    @Transactional(readOnly = true)
    public List<PaperRequestDto> listRequests(String view, String statusParam, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        String mode = (view != null && !view.isBlank()) ? view.trim().toLowerCase(Locale.ROOT) : "assigned";
        PaperRequestStatus statusFilter = parseStatusFilter(statusParam);

        List<PaperRequest> rows;
        switch (mode) {
            case "assigned":
                rows = statusFilter != null
                        ? paperRequestRepository.findByAssigneeIdAndStatusOrderByUpdatedAtDesc(caller.getFacultyId(), statusFilter)
                        : paperRequestRepository.findByAssigneeIdOrderByUpdatedAtDesc(caller.getFacultyId());
                break;
            case "created":
                if (!callerIdentityService.isAdminOrHod(caller)) {
                    throw new ForbiddenException("Only HOD or Admin can view created requests.");
                }
                rows = statusFilter != null
                        ? paperRequestRepository.findByRequestedByAndStatusOrderByUpdatedAtDesc(caller.getFacultyId(), statusFilter)
                        : paperRequestRepository.findByRequestedByOrderByUpdatedAtDesc(caller.getFacultyId());
                break;
            case "department":
                if (!callerIdentityService.isAdminOrHod(caller)) {
                    throw new ForbiddenException("Only HOD or Admin can view department requests.");
                }
                String dept = callerIdentityService.departmentCode(caller);
                rows = statusFilter != null
                        ? paperRequestRepository.findByDepartmentCodeIgnoreCaseAndStatusOrderByUpdatedAtDesc(dept, statusFilter)
                        : paperRequestRepository.findByDepartmentCodeIgnoreCaseOrderByUpdatedAtDesc(dept);
                break;
            default:
                throw new IllegalArgumentException("Invalid view: " + view + ". Use assigned, created, or department.");
        }

        return enrichDtos(rows);
    }

    @Transactional
    public StartPaperRequestResult startRequest(Long id, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        PaperRequest req = getRequestOrThrow(id);
        if (!caller.getFacultyId().equals(req.getAssigneeId())) {
            throw new ForbiddenException("Only the assigned faculty member can start this paper request.");
        }

        PaperRequestStateMachine.assertTransitionAllowed(req.getStatus(), PaperRequestStatus.IN_PROGRESS);

        Course course = courseRepository.findById(req.getCourseId())
                .orElseThrow(() -> new ResourceNotFoundException("Course not found: " + req.getCourseId()));

        Exam linkedExam = null;
        boolean newlyCreated = false;
        if (req.getLinkedExamId() != null) {
            linkedExam = examRepository.findById(req.getLinkedExamId()).orElse(null);
        }

        if (linkedExam == null) {
            linkedExam = new Exam();
            linkedExam.setFaculty(caller);
            linkedExam.setCreatedBy(caller.getFacultyId());
            linkedExam.setCourseId(course.getCourseId());
            linkedExam.setExamDate(req.getExamDate());
            linkedExam.setSession(req.getSession());
            linkedExam.setTitle(req.getExamType() + " - " + course.getCourseId() + " " + course.getCourseName());
            linkedExam.setStatus("DRAFT");
            linkedExam.setStage("CONFIGURE");
            linkedExam.setCreatedAt(LocalDateTime.now());
            linkedExam.setUpdatedAt(LocalDateTime.now());
            linkedExam.setLastAutosaveAt(LocalDateTime.now());
            linkedExam.setHtmlContent("");
            linkedExam = examCodeService.saveExamWithCodePolicy(
                    linkedExam, null, course.getCourseId(), req.getExamType(), req.getExamDate(), false);
            req.setLinkedExamId(linkedExam.getId());
            newlyCreated = true;
        } else if ("COMPLETED".equalsIgnoreCase(linkedExam.getStatus()) || "FINISHED".equalsIgnoreCase(linkedExam.getStage())) {
            linkedExam.setStatus("DRAFT");
            linkedExam.setStage("REVIEW");
            linkedExam.setLastAutosaveAt(LocalDateTime.now());
            linkedExam = examRepository.save(linkedExam);
        }

        req.setStatus(PaperRequestStatus.IN_PROGRESS);
        PaperRequest saved = paperRequestRepository.save(req);

        notificationService.notify(
                req.getRequestedBy(),
                "PAPER_REQUEST_STARTED",
                "Work started: " + course.getCourseId() + " (" + req.getExamType() + ")",
                caller.getFullName() + " accepted and started the requested question paper.",
                "/faculty?tab=requests"
        );

        logActivity(caller, ActivityAction.PAPER_REQUEST_STARTED, "PAPER_REQUEST",
                String.valueOf(saved.getId()), course.getCourseId(),
                caller.getFullName() + " started requested paper " + course.getCourseId() + " (" + req.getExamType() + ")",
                Map.of("requestId", saved.getId(), "linkedExamId", linkedExam.getId()));
        if (newlyCreated) {
            logActivity(caller, ActivityAction.EXAM_CREATED, "EXAM",
                    String.valueOf(linkedExam.getId()), course.getCourseId(),
                    "Created linked draft " + linkedExam.getPaperCode() + " from request #" + saved.getId(),
                    Map.of("examId", linkedExam.getId(), "paperCode", linkedExam.getPaperCode()));
        }

        Faculty requester = facultyRepository.findByFacultyId(saved.getRequestedBy()).orElse(null);
        PaperRequestDto dto = toDto(saved, course, requester, caller, linkedExam);

        StartPaperRequestResult result = new StartPaperRequestResult();
        result.request = dto;
        result.examId = linkedExam.getId();
        result.paperCode = linkedExam.getPaperCode();
        result.lockedFields = dto.lockedFields;
        result.bannerText = dto.bannerText;
        return result;
    }

    @Transactional
    public PaperRequestDto declineRequest(Long id, String reason, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        PaperRequest req = getRequestOrThrow(id);
        if (!caller.getFacultyId().equals(req.getAssigneeId())) {
            throw new ForbiddenException("Only the assigned faculty member can decline this request.");
        }
        String cleanReason = reason != null ? reason.trim() : "";
        if (cleanReason.isEmpty()) {
            throw new IllegalArgumentException("A decline reason is required.");
        }
        PaperRequestStateMachine.assertTransitionAllowed(req.getStatus(), PaperRequestStatus.DECLINED);
        req.setStatus(PaperRequestStatus.DECLINED);
        req.setDeclineReason(cleanReason);
        PaperRequest saved = paperRequestRepository.save(req);

        notificationService.notify(
                req.getRequestedBy(),
                "PAPER_REQUEST_DECLINED",
                "Request declined: " + req.getCourseId() + " (" + req.getExamType() + ")",
                caller.getFullName() + " declined the request: " + cleanReason,
                "/faculty?tab=requests"
        );

        logActivity(caller, ActivityAction.PAPER_REQUEST_DECLINED, "PAPER_REQUEST",
                String.valueOf(saved.getId()), saved.getCourseId(),
                caller.getFullName() + " declined request for " + saved.getCourseId(),
                Map.of("requestId", saved.getId()));

        return enrichSingleDto(saved);
    }

    @Transactional
    public PaperRequestDto approveRequest(Long id, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        PaperRequest req = getRequestOrThrow(id);
        if (!caller.getFacultyId().equals(req.getRequestedBy())) {
            throw new ForbiddenException("Only the requester can approve this paper request.");
        }
        PaperRequestStateMachine.assertTransitionAllowed(req.getStatus(), PaperRequestStatus.APPROVED);
        req.setStatus(PaperRequestStatus.APPROVED);
        PaperRequest saved = paperRequestRepository.save(req);

        notificationService.notify(
                req.getAssigneeId(),
                "PAPER_REQUEST_APPROVED",
                "Paper approved: " + req.getCourseId() + " (" + req.getExamType() + ")",
                caller.getFullName() + " approved your submitted question paper.",
                "/faculty?tab=requests"
        );

        logActivity(caller, ActivityAction.PAPER_REQUEST_APPROVED, "PAPER_REQUEST",
                String.valueOf(saved.getId()), saved.getCourseId(),
                caller.getFullName() + " approved request for " + saved.getCourseId(),
                Map.of("requestId", saved.getId()));

        return enrichSingleDto(saved);
    }

    @Transactional
    public PaperRequestDto requestChanges(Long id, String comment, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        PaperRequest req = getRequestOrThrow(id);
        if (!caller.getFacultyId().equals(req.getRequestedBy())) {
            throw new ForbiddenException("Only the requester can request changes.");
        }
        String cleanComment = comment != null ? comment.trim() : "";
        if (cleanComment.isEmpty()) {
            throw new IllegalArgumentException("A comment describing requested changes is required.");
        }
        PaperRequestStateMachine.assertTransitionAllowed(req.getStatus(), PaperRequestStatus.CHANGES_REQUESTED);
        req.setStatus(PaperRequestStatus.CHANGES_REQUESTED);
        req.setReviewComment(cleanComment);
        PaperRequest saved = paperRequestRepository.save(req);

        notificationService.notify(
                req.getAssigneeId(),
                "PAPER_REQUEST_CHANGES_REQUESTED",
                "Changes requested: " + req.getCourseId() + " (" + req.getExamType() + ")",
                caller.getFullName() + " requested revisions: " + cleanComment,
                "/faculty?tab=requests"
        );

        logActivity(caller, ActivityAction.PAPER_REQUEST_CHANGES_REQUESTED, "PAPER_REQUEST",
                String.valueOf(saved.getId()), saved.getCourseId(),
                caller.getFullName() + " requested changes on " + saved.getCourseId(),
                Map.of("requestId", saved.getId()));

        return enrichSingleDto(saved);
    }

    @Transactional
    public PaperRequestDto cancelRequest(Long id, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        PaperRequest req = getRequestOrThrow(id);
        if (!caller.getFacultyId().equals(req.getRequestedBy())) {
            throw new ForbiddenException("Only the requester can cancel this paper request.");
        }
        PaperRequestStateMachine.assertTransitionAllowed(req.getStatus(), PaperRequestStatus.CANCELLED);
        req.setStatus(PaperRequestStatus.CANCELLED);
        PaperRequest saved = paperRequestRepository.save(req);

        notificationService.notify(
                req.getAssigneeId(),
                "PAPER_REQUEST_CANCELLED",
                "Request cancelled: " + req.getCourseId() + " (" + req.getExamType() + ")",
                caller.getFullName() + " cancelled this paper request.",
                "/faculty?tab=requests"
        );

        logActivity(caller, ActivityAction.PAPER_REQUEST_CANCELLED, "PAPER_REQUEST",
                String.valueOf(saved.getId()), saved.getCourseId(),
                caller.getFullName() + " cancelled request for " + saved.getCourseId(),
                Map.of("requestId", saved.getId()));

        return enrichSingleDto(saved);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onExamCompleted(ExamCompletedEvent event) {
        if (event == null || event.getExamId() == null) return;
        markLinkedRequestSubmitted(event.getExamId());
    }

    /**
     * Moves an IN_PROGRESS request linked to this exam into SUBMITTED when completed.
     * Callable directly in unit tests as well as from AFTER_COMMIT event listener.
     */
    @Transactional
    public void markLinkedRequestSubmitted(Long examId) {
        if (examId == null) return;
        Optional<PaperRequest> opt = paperRequestRepository.findByLinkedExamId(examId);
        if (opt.isEmpty()) return;
        PaperRequest req = opt.get();
        if (req.getStatus() != PaperRequestStatus.IN_PROGRESS) {
            return;
        }
        Optional<Exam> examOpt = examRepository.findById(examId);
        if (examOpt.isEmpty() || !"COMPLETED".equalsIgnoreCase(examOpt.get().getStatus())) {
            return;
        }
        PaperRequestStateMachine.assertTransitionAllowed(req.getStatus(), PaperRequestStatus.SUBMITTED);
        req.setStatus(PaperRequestStatus.SUBMITTED);
        PaperRequest saved = paperRequestRepository.save(req);

        Faculty assignee = facultyRepository.findByFacultyId(saved.getAssigneeId()).orElse(null);
        String assigneeName = assignee != null ? assignee.getFullName() : saved.getAssigneeId();
        Exam exam = examOpt.get();

        notificationService.notify(
                saved.getRequestedBy(),
                "PAPER_REQUEST_SUBMITTED",
                "Paper submitted: " + saved.getCourseId() + " (" + saved.getExamType() + ")",
                assigneeName + " completed and submitted "
                        + (exam.getPaperCode() != null ? exam.getPaperCode() : "the paper") + " for approval.",
                "/faculty?tab=requests"
        );

        logActivity(assignee, ActivityAction.PAPER_REQUEST_SUBMITTED, "PAPER_REQUEST",
                String.valueOf(saved.getId()), saved.getCourseId(),
                assigneeName + " submitted requested paper " + saved.getCourseId(),
                Map.of("requestId", saved.getId(), "examId", examId));
    }

    @Transactional(readOnly = true)
    public Optional<PaperRequestDto> findDtoByLinkedExamId(Long examId) {
        if (examId == null) return Optional.empty();
        return paperRequestRepository.findByLinkedExamId(examId).map(this::enrichSingleDto);
    }

    private PaperRequest getRequestOrThrow(Long id) {
        return paperRequestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Paper request not found: " + id));
    }

    private Faculty resolveFacultyTarget(String identifier) {
        Optional<Faculty> byFacId = facultyRepository.findByFacultyId(identifier);
        if (byFacId.isPresent()) return byFacId.get();
        try {
            long num = Long.parseLong(identifier);
            Optional<Faculty> byId = facultyRepository.findById(num);
            if (byId.isPresent()) return byId.get();
        } catch (NumberFormatException ignored) {}
        throw new ResourceNotFoundException("User not found: " + identifier);
    }

    private List<PaperRequestDto> enrichDtos(List<PaperRequest> rows) {
        if (rows == null || rows.isEmpty()) return Collections.emptyList();

        Set<String> courseIds = rows.stream().map(PaperRequest::getCourseId).collect(Collectors.toSet());
        Map<String, Course> courseMap = courseRepository.findAllById(courseIds).stream()
                .collect(Collectors.toMap(Course::getCourseId, Function.identity(), (a, b) -> a));

        Set<String> facIds = new HashSet<>();
        Set<Long> examIds = new HashSet<>();
        for (PaperRequest r : rows) {
            if (r.getRequestedBy() != null) facIds.add(r.getRequestedBy());
            if (r.getAssigneeId() != null) facIds.add(r.getAssigneeId());
            if (r.getLinkedExamId() != null) examIds.add(r.getLinkedExamId());
        }

        Map<String, Faculty> facultyMap = new HashMap<>();
        if (!facIds.isEmpty()) {
            for (Faculty f : facultyRepository.findAll()) {
                if (f.getFacultyId() != null && facIds.contains(f.getFacultyId())) {
                    facultyMap.put(f.getFacultyId(), f);
                }
            }
        }
        Map<Long, Exam> examMap = examIds.isEmpty() ? Collections.emptyMap()
                : examRepository.findAllById(examIds).stream()
                        .collect(Collectors.toMap(Exam::getId, Function.identity(), (a, b) -> a));

        List<PaperRequestDto> out = new ArrayList<>(rows.size());
        for (PaperRequest r : rows) {
            out.add(toDto(
                    r,
                    courseMap.get(r.getCourseId()),
                    facultyMap.get(r.getRequestedBy()),
                    facultyMap.get(r.getAssigneeId()),
                    r.getLinkedExamId() != null ? examMap.get(r.getLinkedExamId()) : null
            ));
        }
        return out;
    }

    private PaperRequestDto enrichSingleDto(PaperRequest r) {
        Course c = courseRepository.findById(r.getCourseId()).orElse(null);
        Faculty reqBy = facultyRepository.findByFacultyId(r.getRequestedBy()).orElse(null);
        Faculty assignee = facultyRepository.findByFacultyId(r.getAssigneeId()).orElse(null);
        Exam linked = r.getLinkedExamId() != null ? examRepository.findById(r.getLinkedExamId()).orElse(null) : null;
        return toDto(r, c, reqBy, assignee, linked);
    }

    private PaperRequestDto toDto(PaperRequest r, Course course, Faculty requester, Faculty assignee, Exam linkedExam) {
        PaperRequestDto dto = new PaperRequestDto();
        dto.id = r.getId();
        dto.courseId = r.getCourseId();
        dto.courseName = course != null ? course.getCourseName() : r.getCourseId();
        dto.requestedBy = r.getRequestedBy();
        dto.requestedByName = requester != null ? requester.getFullName() : r.getRequestedBy();
        dto.assigneeId = r.getAssigneeId();
        dto.assigneeName = assignee != null ? assignee.getFullName() : r.getAssigneeId();
        dto.departmentCode = r.getDepartmentCode();
        dto.examType = r.getExamType();
        dto.examDate = r.getExamDate() != null ? r.getExamDate().toString() : null;
        dto.session = r.getSession();
        dto.dueDate = r.getDueDate() != null ? r.getDueDate().toString() : null;
        dto.note = r.getNote();
        dto.status = r.getStatus() != null ? r.getStatus().name() : null;
        dto.linkedExamId = r.getLinkedExamId();
        dto.linkedPaperCode = linkedExam != null ? linkedExam.getPaperCode() : null;
        dto.declineReason = r.getDeclineReason();
        dto.reviewComment = r.getReviewComment();
        dto.createdAt = r.getCreatedAt() != null ? r.getCreatedAt().toString() : null;
        dto.updatedAt = r.getUpdatedAt() != null ? r.getUpdatedAt().toString() : null;
        dto.version = r.getVersion();
        dto.lockedFields = LOCKED_FIELDS;
        String dueFormatted = r.getDueDate() != null ? r.getDueDate().format(BANNER_DATE_FMT) : "";
        dto.bannerText = "Requested by " + dto.requestedByName + ", due " + dueFormatted;
        return dto;
    }

    private PaperRequestStatus parseStatusFilter(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status.trim())) {
            return null;
        }
        try {
            return PaperRequestStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown paper request status: " + status);
        }
    }

    static String normalizeRequestExamType(String raw) {
        if (raw == null) return "CAT1";
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if ("CAT-1".equals(upper) || "CAT1".equals(upper) || "CAT 1".equals(upper)) return "CAT1";
        if ("CAT-2".equals(upper) || "CAT2".equals(upper) || "CAT 2".equals(upper)) return "CAT2";
        if ("END_SEM".equals(upper) || "END SEMESTER".equals(upper) || "ESE".equals(upper)) return "ESE";
        return upper.replace("-", "").replace("_", "");
    }

    private void logActivity(Faculty actor,
                             ActivityAction action,
                             String entityType,
                             String entityId,
                             String courseId,
                             String summary,
                             Map<String, Object> details) {
        if (activityLogger != null) {
            activityLogger.log(actor, action, entityType, entityId, courseId, summary, details);
        }
    }
}
