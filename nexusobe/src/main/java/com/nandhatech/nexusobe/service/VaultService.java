package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.config.VaultProperties;
import com.nandhatech.nexusobe.exception.ConflictException;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.PaperSealedException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.CourseAllocationRepository;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import com.nandhatech.nexusobe.repository.VaultAccessLogRepository;
import com.nandhatech.nexusobe.service.VaultCryptoService.DecryptedEnvelope;
import com.nandhatech.nexusobe.service.VaultCryptoService.EncryptedEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Coordinates paper sealing, AES-256-GCM at-rest encryption, read-time & minute-scheduled
 * release at session start (Asia/Kolkata), authorised reason-based access, emergency unseal,
 * and append-only VaultAccessLog auditing. Never logs paper content or encryption keys.
 */
@Service
public class VaultService {

    private static final Logger logger = LoggerFactory.getLogger(VaultService.class);
    private static final ZoneId APP_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DISPLAY_FMT = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH);
    private static final Set<String> VALID_REASONS = Set.of("PRINTING", "REVIEW", "OTHER");

    public static class VaultAccessResult {
        public Long examId;
        public String paperCode;
        public String courseId;
        public String title;
        public VaultState effectiveVaultState;
        public OffsetDateTime releaseAt;
        public String releaseAtDisplay;
        public String sealedConfidentialHeader;
        public String htmlContent;
        public String planJson;
    }

    public static class VaultStatusDto {
        public boolean vaultEnabled;
        public String keyVersion;
        public String sessionStartFn;
        public String sessionStartAn;
    }

    public static class SealResultDto {
        public Long examId;
        public String paperCode;
        public String vaultState;
        public String releaseAt;
        public String releaseAtDisplay;
        public String keyVersion;
        public String contentSha256;
    }

    private final ExamRepository examRepository;
    private final CourseRepository courseRepository;
    private final FacultyRepository facultyRepository;
    private final VaultAccessLogRepository accessLogRepository;
    private final VaultCryptoService cryptoService;
    private final VaultProperties vaultProperties;
    private final CallerIdentityService callerIdentityService;
    private final NotificationService notificationService;
    private final ActivityLogger activityLogger;
    private final PlatformTransactionManager transactionManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CourseAllocationRepository courseAllocationRepository;

    private Clock clock = Clock.systemUTC();

    @Autowired
    public VaultService(ExamRepository examRepository,
                        CourseRepository courseRepository,
                        FacultyRepository facultyRepository,
                        VaultAccessLogRepository accessLogRepository,
                        VaultCryptoService cryptoService,
                        VaultProperties vaultProperties,
                        CallerIdentityService callerIdentityService,
                        @Autowired(required = false) NotificationService notificationService,
                        @Autowired(required = false) ActivityLogger activityLogger,
                        @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.examRepository = examRepository;
        this.courseRepository = courseRepository;
        this.facultyRepository = facultyRepository;
        this.accessLogRepository = accessLogRepository;
        this.cryptoService = cryptoService;
        this.vaultProperties = vaultProperties != null ? vaultProperties : new VaultProperties();
        this.callerIdentityService = callerIdentityService;
        this.notificationService = notificationService;
        this.activityLogger = activityLogger;
        this.transactionManager = transactionManager;
    }

    /** Constructor for deterministic unit testing with a fixed Clock. */
    public VaultService(ExamRepository examRepository,
                        CourseRepository courseRepository,
                        FacultyRepository facultyRepository,
                        VaultAccessLogRepository accessLogRepository,
                        VaultCryptoService cryptoService,
                        VaultProperties vaultProperties,
                        CallerIdentityService callerIdentityService,
                        NotificationService notificationService,
                        ActivityLogger activityLogger,
                        Clock clock) {
        this(examRepository, courseRepository, facultyRepository, accessLogRepository, cryptoService,
                vaultProperties, callerIdentityService, notificationService, activityLogger, (PlatformTransactionManager) null);
        if (clock != null) this.clock = clock;
    }

    public OffsetDateTime nowInstant() {
        return OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
    }

    public OffsetDateTime computeReleaseAt(LocalDate examDate, String session) {
        LocalDate effectiveDate = examDate != null
                ? examDate
                : nowInstant().atZoneSameInstant(APP_ZONE).toLocalDate();
        LocalTime startTime = vaultProperties.getSessionStart().resolveStartTime(session);
        ZonedDateTime istMoment = ZonedDateTime.of(effectiveDate, startTime, APP_ZONE);
        return istMoment.toOffsetDateTime().withOffsetSameInstant(ZoneOffset.UTC);
    }

    public String formatDisplayIst(OffsetDateTime dt) {
        if (dt == null) return "";
        return dt.atZoneSameInstant(APP_ZONE).format(DISPLAY_FMT);
    }

    public VaultStatusDto getVaultStatus() {
        VaultStatusDto dto = new VaultStatusDto();
        dto.vaultEnabled = cryptoService.isVaultEnabled();
        dto.keyVersion = VaultCryptoService.CURRENT_KEY_VERSION;
        dto.sessionStartFn = vaultProperties.getSessionStart().getFn();
        dto.sessionStartAn = vaultProperties.getSessionStart().getAn();
        return dto;
    }

    @Transactional
    public SealResultDto sealExam(Long examId,
                                  Long callerUserId,
                                  String callerFacultyId,
                                  String ip,
                                  String userAgent) {
        if (!cryptoService.isVaultEnabled()) {
            throw new IllegalStateException("Paper Vault is disabled because NEXUS_VAULT_KEY is not configured.");
        }
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);

        if (!isAuthorizedForSealedAccess(exam, caller)) {
            writeAccessLogNewTx(exam, caller, VaultAction.SEAL, "OTHER", "Unauthorized seal attempt", ip, userAgent, false, "FORBIDDEN");
            throw new ForbiddenException("Only the paper author, department HOD, or Admin can seal this paper.");
        }
        boolean completedOrApproved = "COMPLETED".equalsIgnoreCase(exam.getStatus())
                || exam.getApprovalStatus() == ApprovalStatus.APPROVED;
        if (!completedOrApproved) {
            throw new IllegalArgumentException("Complete (or approve) the paper before sealing it into the vault.");
        }
        if (exam.getVaultState() == VaultState.SEALED) {
            throw new ConflictException("Exam paper is already sealed until " + formatDisplayIst(exam.getReleaseAt()) + ".");
        }

        OffsetDateTime now = nowInstant();
        OffsetDateTime releaseAt = computeReleaseAt(exam.getExamDate(), exam.getSession());
        if (!now.isBefore(releaseAt)) {
            throw new IllegalArgumentException("Cannot seal paper because exam session start (" + formatDisplayIst(releaseAt) + " IST) has already passed.");
        }

        EncryptedEnvelope env = cryptoService.encrypt(exam.getHtmlContent(), exam.getPlanJson());
        exam.setEncryptedHtmlContent(env.encryptedHtml);
        exam.setEncryptedPlanJson(env.encryptedPlan);
        exam.setEncryptionIv(env.combinedIv);
        exam.setKeyVersion(env.keyVersion);
        exam.setContentSha256(env.contentSha256);
        // Remove plaintext from exam row while sealed
        exam.setHtmlContent(null);
        exam.setPlanJson(null);
        exam.setVaultState(VaultState.SEALED);
        exam.setReleaseAt(releaseAt);
        exam.setSealedBy(caller.getFacultyId());
        exam.setSealedAt(now);
        Exam saved = examRepository.save(exam);

        writeAccessLogNewTx(saved, caller, VaultAction.SEAL, "SYSTEM", "Sealed until " + formatDisplayIst(releaseAt) + " IST", ip, userAgent, true, null);
        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.VAULT_SEALED,
                    "EXAM",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    "Sealed " + (saved.getPaperCode() != null ? saved.getPaperCode() : saved.getTitle())
                            + " until " + formatDisplayIst(releaseAt) + " IST",
                    Map.of("examId", saved.getId(), "releaseAt", releaseAt.toString())
            );
        }

        SealResultDto res = new SealResultDto();
        res.examId = saved.getId();
        res.paperCode = saved.getPaperCode();
        res.vaultState = saved.getVaultState().name();
        res.releaseAt = releaseAt.toString();
        res.releaseAtDisplay = formatDisplayIst(releaseAt);
        res.keyVersion = saved.getKeyVersion();
        res.contentSha256 = saved.getContentSha256();
        return res;
    }

    /**
     * Authoritative read-time & gated access resolution for content / PDF / Word endpoints.
     * Applies read-time releaseAt check first so correctness never depends on the scheduler.
     */
    @Transactional
    public VaultAccessResult resolveContentForAccess(Long examId,
                                                     VaultAction action,
                                                     String reason,
                                                     String reasonText,
                                                     Long callerUserId,
                                                     String callerFacultyId,
                                                     String ip,
                                                     String userAgent) {
        Exam exam = getExamOrThrow(examId);

        // Apply read-time release if sealed period has elapsed
        if (exam.getVaultState() == VaultState.SEALED) {
            OffsetDateTime now = nowInstant();
            if (exam.getReleaseAt() == null || !now.isBefore(exam.getReleaseAt())) {
                releaseSingleExamInternal(exam, "AUTO_RELEASE", "Session start reached (read-time check)", null, ip, userAgent);
                exam = getExamOrThrow(examId);
            }
        }

        VaultAccessResult out = new VaultAccessResult();
        out.examId = exam.getId();
        out.paperCode = exam.getPaperCode();
        out.courseId = exam.getCourseId();
        out.title = exam.getTitle();
        out.effectiveVaultState = exam.getVaultState();
        out.releaseAt = exam.getReleaseAt();
        out.releaseAtDisplay = formatDisplayIst(exam.getReleaseAt());

        if (exam.getVaultState() != VaultState.SEALED) {
            out.htmlContent = exam.getHtmlContent();
            out.planJson = exam.getPlanJson();
            out.sealedConfidentialHeader = null;
            return out;
        }

        // Paper is SEALED and now < releaseAt
        Faculty caller = callerIdentityService.resolveOptionalCaller(callerUserId, callerFacultyId);
        boolean authorized = caller != null && caller.isActive() && isAuthorizedForSealedAccess(exam, caller);
        String cleanReason = reason != null ? reason.trim().toUpperCase(Locale.ROOT) : "";
        String cleanNote = reasonText != null ? reasonText.trim() : "";
        boolean hasValidReason = VALID_REASONS.contains(cleanReason) && cleanNote.length() >= 3;

        if (!authorized || !hasValidReason) {
            String failure = !authorized ? "PAPER_SEALED_UNAUTHORIZED" : "PAPER_SEALED_REASON_REQUIRED";
            writeAccessLogNewTx(exam, caller, action,
                    cleanReason.isEmpty() ? null : cleanReason,
                    cleanNote.isEmpty() ? null : cleanNote,
                    ip, userAgent, false, failure);
            String msg = "Locked until " + out.releaseAtDisplay;
            throw new PaperSealedException(msg, exam.getReleaseAt(), out.releaseAtDisplay, authorized);
        }

        DecryptedEnvelope dec = cryptoService.decryptAndVerify(
                exam.getEncryptedHtmlContent(),
                exam.getEncryptedPlanJson(),
                exam.getEncryptionIv(),
                exam.getContentSha256()
        );
        writeAccessLogNewTx(exam, caller, action, cleanReason, cleanNote, ip, userAgent, true, null);

        out.htmlContent = dec.htmlContent;
        out.planJson = dec.planJson;
        out.sealedConfidentialHeader = "CONFIDENTIAL until " + out.releaseAtDisplay;
        return out;
    }

    @Transactional
    public Map<String, Object> emergencyUnseal(Long examId,
                                               String reasonText,
                                               Long callerUserId,
                                               String callerFacultyId,
                                               String ip,
                                               String userAgent) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = getExamOrThrow(examId);

        if (!callerIdentityService.isAdmin(caller)) {
            writeAccessLogNewTx(exam, caller, VaultAction.EMERGENCY_UNSEAL, "OTHER", reasonText, ip, userAgent, false, "ADMIN_ONLY");
            throw new ForbiddenException("Emergency unseal is restricted to administrators only.");
        }
        String cleanReason = reasonText != null ? reasonText.trim() : "";
        if (cleanReason.length() < 10) {
            writeAccessLogNewTx(exam, caller, VaultAction.EMERGENCY_UNSEAL, "OTHER", cleanReason, ip, userAgent, false, "REASON_TOO_SHORT");
            throw new IllegalArgumentException("Emergency unseal requires a written reason of at least 10 characters.");
        }
        if (exam.getVaultState() != VaultState.SEALED) {
            throw new ConflictException("Exam paper is not currently sealed.");
        }

        releaseSingleExamInternal(exam, "OTHER", cleanReason, caller, ip, userAgent, VaultAction.EMERGENCY_UNSEAL);
        notifyDepartmentHodsOnEmergencyUnseal(exam, caller, cleanReason);

        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.VAULT_EMERGENCY_UNSEALED,
                    "EXAM",
                    String.valueOf(exam.getId()),
                    exam.getCourseId(),
                    "Emergency unseal executed for " + (exam.getPaperCode() != null ? exam.getPaperCode() : exam.getTitle()),
                    Map.of("examId", exam.getId())
            );
        }

        return Map.of(
                "examId", exam.getId(),
                "paperCode", String.valueOf(exam.getPaperCode()),
                "vaultState", VaultState.RELEASED.name(),
                "released", true
        );
    }

    /** Runs every minute in the background to move due SEALED exams to RELEASED. */
    @Scheduled(fixedRate = 60000L)
    @Transactional
    public int releaseDuePapersScheduled() {
        List<Exam> sealedList = examRepository.findByVaultState(VaultState.SEALED);
        if (sealedList.isEmpty()) return 0;
        OffsetDateTime now = nowInstant();
        int released = 0;
        for (Exam exam : sealedList) {
            if (exam.getReleaseAt() == null || !now.isBefore(exam.getReleaseAt())) {
                try {
                    releaseSingleExamInternal(exam, "AUTO_RELEASE", "Scheduled exam start reached", null, "127.0.0.1", "VaultScheduler");
                    released++;
                } catch (Exception ex) {
                    logger.warn("Failed scheduled release for exam {}: {}", exam.getId(), ex.getMessage());
                }
            }
        }
        return released;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> searchAccessLogs(Long examId,
                                                String actionStr,
                                                Boolean success,
                                                String q,
                                                int page,
                                                int size,
                                                Long callerUserId,
                                                String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        if (!callerIdentityService.isAdminOrHod(caller)) {
            throw new ForbiddenException("Only HOD or Admin can view the Vault Access Log.");
        }
        VaultAction action = null;
        if (actionStr != null && !actionStr.isBlank() && !"ALL".equalsIgnoreCase(actionStr.trim())) {
            try {
                action = VaultAction.valueOf(actionStr.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                throw new IllegalArgumentException("Unknown action filter: " + actionStr);
            }
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        Page<VaultAccessLog> resultPage = accessLogRepository.searchLogs(
                examId, action, success, q != null ? q.trim() : "", PageRequest.of(safePage, safeSize));

        List<Map<String, Object>> items = resultPage.getContent().stream().map(l -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", l.getId());
            m.put("examId", l.getExamId());
            m.put("paperCode", l.getPaperCode());
            m.put("courseId", l.getCourseId());
            m.put("userId", l.getUserId());
            m.put("facultyId", l.getFacultyId());
            m.put("userName", l.getUserName());
            m.put("role", l.getRole());
            m.put("action", l.getAction().name());
            m.put("reason", l.getReason());
            m.put("reasonText", l.getReasonText());
            m.put("ip", l.getIpAddress());
            m.put("userAgent", l.getUserAgent());
            m.put("success", l.isSuccess());
            m.put("failureCode", l.getFailureCode());
            m.put("occurredAt", l.getOccurredAt() != null ? l.getOccurredAt().toString() : null);
            return m;
        }).toList();

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("items", items);
        resp.put("page", resultPage.getNumber());
        resp.put("size", resultPage.getSize());
        resp.put("total", resultPage.getTotalElements());
        resp.put("totalPages", resultPage.getTotalPages());
        return resp;
    }

    private void releaseSingleExamInternal(Exam exam,
                                           String reason,
                                           String reasonText,
                                           Faculty actor,
                                           String ip,
                                           String ua) {
        releaseSingleExamInternal(exam, reason, reasonText, actor, ip, ua, VaultAction.RELEASE);
    }

    private void releaseSingleExamInternal(Exam exam,
                                           String reason,
                                           String reasonText,
                                           Faculty actor,
                                           String ip,
                                           String ua,
                                           VaultAction action) {
        if ((exam.getHtmlContent() == null || exam.getHtmlContent().isBlank())
                && exam.getEncryptedHtmlContent() != null && cryptoService.isVaultEnabled()) {
            DecryptedEnvelope dec = cryptoService.decryptAndVerify(
                    exam.getEncryptedHtmlContent(),
                    exam.getEncryptedPlanJson(),
                    exam.getEncryptionIv(),
                    exam.getContentSha256()
            );
            exam.setHtmlContent(dec.htmlContent);
            exam.setPlanJson(dec.planJson);
        }
        exam.setVaultState(VaultState.RELEASED);
        examRepository.save(exam);
        writeAccessLogNewTx(exam, actor, action, reason, reasonText, ip, ua, true, null);
        if (activityLogger != null && action == VaultAction.RELEASE) {
            activityLogger.log(
                    actor,
                    ActivityAction.VAULT_RELEASED,
                    "EXAM",
                    String.valueOf(exam.getId()),
                    exam.getCourseId(),
                    "Vault released " + (exam.getPaperCode() != null ? exam.getPaperCode() : exam.getTitle()),
                    Map.of("examId", exam.getId())
            );
        }
    }

    public boolean isAuthorizedForSealedAccess(Exam exam, Faculty caller) {
        if (caller == null) return false;
        if (callerIdentityService.isAdmin(caller)) return true;
        if (isAuthor(exam, caller)) return true;
        if (callerIdentityService.isHod(caller)) {
            if (exam.getFaculty() != null && callerIdentityService.sameDepartment(caller, exam.getFaculty())) {
                return true;
            }
            if (exam.getFaculty() == null && exam.getCourseId() != null) {
                String callerDept = callerIdentityService.departmentCode(caller);
                if (!callerDept.isEmpty()) {
                    return hasCourseAllocationInDepartment(exam.getCourseId(), callerDept);
                }
            }
        }
        return false;
    }

    private boolean isAuthor(Exam exam, Faculty caller) {
        if (caller == null || exam == null) return false;
        if (exam.getFaculty() != null && Objects.equals(exam.getFaculty().getId(), caller.getId())) {
            return true;
        }
        String createdBy = exam.getCreatedBy();
        return createdBy != null && caller.getFacultyId() != null && createdBy.equalsIgnoreCase(caller.getFacultyId());
    }

    private boolean hasCourseAllocationInDepartment(String courseId, String callerDept) {
        if (courseAllocationRepository == null || courseId == null || callerDept == null || callerDept.isEmpty()) {
            return false;
        }
        for (CourseAllocation alloc : courseAllocationRepository
                .findByCourseIdAndActiveTrueOrderByAcademicYearDescSemesterDescFacultyIdAsc(courseId)) {
            if (alloc.getFacultyId() == null) continue;
            Optional<Faculty> facOpt = facultyRepository.findByFacultyId(alloc.getFacultyId());
            if (facOpt.isPresent()) {
                String facDept = callerIdentityService.departmentCode(facOpt.get());
                if (facDept != null && !facDept.isEmpty() && callerDept.equalsIgnoreCase(facDept)) {
                    return true;
                }
            }
        }
        return false;
    }

    private String resolveCourseDepartmentCode(String courseId) {
        if (courseAllocationRepository == null || courseId == null) return "";
        for (CourseAllocation alloc : courseAllocationRepository
                .findByCourseIdAndActiveTrueOrderByAcademicYearDescSemesterDescFacultyIdAsc(courseId)) {
            if (alloc.getFacultyId() == null) continue;
            Optional<Faculty> facOpt = facultyRepository.findByFacultyId(alloc.getFacultyId());
            if (facOpt.isPresent()) {
                String facDept = callerIdentityService.departmentCode(facOpt.get());
                if (facDept != null && !facDept.isEmpty()) {
                    return facDept.trim().toUpperCase(Locale.ROOT);
                }
            }
        }
        return "";
    }

    private void notifyDepartmentHodsOnEmergencyUnseal(Exam exam, Faculty adminActor, String reasonText) {
        if (notificationService == null) return;
        String collegeCode = exam.getFaculty() != null ? callerIdentityService.collegeCode(exam.getFaculty()) : "";
        String deptCode = exam.getFaculty() != null ? callerIdentityService.departmentCode(exam.getFaculty()) : "";
        if ((collegeCode.isEmpty() || deptCode.isEmpty()) && exam.getCourseId() != null) {
            if (collegeCode.isEmpty()) {
                Optional<Course> cOpt = courseRepository.findById(exam.getCourseId());
                if (cOpt.isPresent() && cOpt.get().getCollege() != null && cOpt.get().getCollege().getCollegeCode() != null) {
                    collegeCode = cOpt.get().getCollege().getCollegeCode();
                }
            }
            if (deptCode.isEmpty()) {
                deptCode = resolveCourseDepartmentCode(exam.getCourseId());
            }
        }
        if (collegeCode.isEmpty() || deptCode.isEmpty()) return;

        List<String> deptMembers = facultyRepository.findFacultyIdsByCollegeAndDept(collegeCode, deptCode);
        String paperLabel = exam.getPaperCode() != null ? exam.getPaperCode() : exam.getTitle();
        for (String fid : deptMembers) {
            facultyRepository.findByFacultyId(fid).ifPresent(f -> {
                if (callerIdentityService.isHod(f)) {
                    notificationService.notify(
                            f.getFacultyId(),
                            "VAULT_EMERGENCY_UNSEAL",
                            "Emergency Unseal: " + paperLabel,
                            "Admin " + adminActor.getFullName() + " unsealed " + paperLabel + ". Reason: " + reasonText,
                            "/faculty?tab=vaultLogs"
                    );
                }
            });
        }
    }

    private void writeAccessLogNewTx(Exam exam,
                                     Faculty actor,
                                     VaultAction action,
                                     String reason,
                                     String reasonText,
                                     String ip,
                                     String userAgent,
                                     boolean success,
                                     String failureCode) {
        Runnable saveAction = () -> {
            VaultAccessLog log = new VaultAccessLog();
            log.setExamId(exam.getId());
            log.setPaperCode(exam.getPaperCode());
            log.setCourseId(exam.getCourseId());
            if (actor != null) {
                log.setUserId(actor.getId());
                log.setFacultyId(actor.getFacultyId());
                log.setUserName(actor.getFullName());
                log.setRole(actor.getRole());
            } else {
                log.setRole("SYSTEM");
                log.setUserName("System");
            }
            log.setAction(action);
            log.setReason(reason);
            log.setReasonText(reasonText != null && reasonText.length() > 490 ? reasonText.substring(0, 490) : reasonText);
            log.setIpAddress(ip != null && ip.length() > 64 ? ip.substring(0, 64) : ip);
            log.setUserAgent(userAgent != null && userAgent.length() > 290 ? userAgent.substring(0, 290) : userAgent);
            log.setSuccess(success);
            log.setFailureCode(failureCode);
            log.setOccurredAt(nowInstant());
            accessLogRepository.save(log);
        };

        if (transactionManager != null) {
            TransactionTemplate tt = new TransactionTemplate(transactionManager);
            tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            tt.executeWithoutResult(status -> saveAction.run());
        } else {
            saveAction.run();
        }
    }

    private Exam getExamOrThrow(Long id) {
        return examRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Exam not found: " + id));
    }
}
