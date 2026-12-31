package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.config.ExamLockProperties;
import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.ExamEditLock;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.ExamEditLockRepository;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

/**
 * Manages dedicated review-session edit locks in {@code exam_edit_locks} so lock
 * heartbeats and takeovers never modify the {@code exams} row or increment its
 * optimistic locking {@code @Version}.
 */
@Service
public class ExamEditLockService {

    public static class LockOutcome {
        public boolean acquired;
        public boolean readOnly;
        public boolean sameUserOtherTab;
        public Long lockedByUserId;
        public String lockedByName;
        public String clientSessionId;
        public LocalDateTime lockExpiresAt;
        public String message;
    }

    private final ExamEditLockRepository lockRepository;
    private final ExamRepository examRepository;
    private final FacultyRepository facultyRepository;
    private final ExamLockProperties lockProperties;

    @Autowired
    public ExamEditLockService(ExamEditLockRepository lockRepository,
                               ExamRepository examRepository,
                               FacultyRepository facultyRepository,
                               @Autowired(required = false) ExamLockProperties lockProperties) {
        this.lockRepository = lockRepository;
        this.examRepository = examRepository;
        this.facultyRepository = facultyRepository;
        this.lockProperties = lockProperties != null ? lockProperties : new ExamLockProperties();
    }

    @Transactional
    public LockOutcome acquireOrRenew(Exam exam,
                                      Long callerUserId,
                                      String callerName,
                                      String clientSessionId,
                                      boolean forceTakeover) {
        LocalDateTime now = LocalDateTime.now();
        String cleanSession = normalizeSessionId(clientSessionId);

        ActiveHolder holder = resolveActiveHolder(exam, now);
        if (holder != null) {
            boolean differentUser = callerUserId != null && !Objects.equals(holder.userId, callerUserId);
            if (differentUser) {
                return blockedOutcome(holder, false, "Being edited by " + holder.displayName);
            }
            boolean sameUserOtherTab = callerUserId != null
                    && Objects.equals(holder.userId, callerUserId)
                    && holder.clientSessionId != null
                    && !holder.clientSessionId.isBlank()
                    && cleanSession != null
                    && !holder.clientSessionId.equals(cleanSession);
            if (sameUserOtherTab && !forceTakeover) {
                return blockedOutcome(holder, true, "Open in another tab");
            }
        }

        String displayName = (callerName != null && !callerName.isBlank())
                ? callerName.trim()
                : (callerUserId != null
                    ? facultyRepository.findById(callerUserId).map(Faculty::getFullName).orElse("User #" + callerUserId)
                    : "User");

        ExamEditLock lock = lockRepository.findById(exam.getId()).orElseGet(ExamEditLock::new);
        lock.setExamId(exam.getId());
        lock.setUserId(callerUserId != null ? callerUserId : 0L);
        lock.setUserName(displayName);
        lock.setClientSessionId(cleanSession);
        lock.setUpdatedAt(now);
        lock.setExpiresAt(now.plusSeconds(lockProperties.getTtlSeconds()));
        ExamEditLock saved = lockRepository.save(lock);

        if (exam.getLockedByUserId() != null) {
            examRepository.clearLegacyLockColumns(exam.getId());
        }

        LockOutcome ok = new LockOutcome();
        ok.acquired = true;
        ok.readOnly = false;
        ok.sameUserOtherTab = false;
        ok.lockedByUserId = saved.getUserId();
        ok.lockedByName = saved.getUserName();
        ok.clientSessionId = saved.getClientSessionId();
        ok.lockExpiresAt = saved.getExpiresAt();
        return ok;
    }

    @Transactional(readOnly = true)
    public Optional<LockOutcome> checkConflictForWrite(Exam exam,
                                                       Long callerUserId,
                                                       String clientSessionId,
                                                       boolean blockSameUserOtherTab) {
        if (exam == null || exam.getId() == null) {
            return Optional.empty();
        }
        LocalDateTime now = LocalDateTime.now();
        ActiveHolder holder = resolveActiveHolder(exam, now);
        if (holder == null) {
            return Optional.empty();
        }
        if (callerUserId != null && !Objects.equals(holder.userId, callerUserId)) {
            return Optional.of(blockedOutcome(holder, false, "Being edited by " + holder.displayName));
        }
        String cleanSession = normalizeSessionId(clientSessionId);
        if (blockSameUserOtherTab
                && callerUserId != null
                && Objects.equals(holder.userId, callerUserId)
                && holder.clientSessionId != null
                && !holder.clientSessionId.isBlank()
                && cleanSession != null
                && !holder.clientSessionId.equals(cleanSession)) {
            return Optional.of(blockedOutcome(holder, true, "Open in another tab"));
        }
        return Optional.empty();
    }

    @Transactional
    public void release(Exam exam, Long callerUserId, String clientSessionId, boolean isAdminOrHod) {
        if (exam == null || exam.getId() == null) return;
        LocalDateTime now = LocalDateTime.now();
        String cleanSession = normalizeSessionId(clientSessionId);

        Optional<ExamEditLock> opt = lockRepository.findById(exam.getId());
        if (opt.isPresent()) {
            ExamEditLock lock = opt.get();
            boolean expired = lock.getExpiresAt() == null || !lock.getExpiresAt().isAfter(now);
            boolean sameUser = callerUserId == null || Objects.equals(lock.getUserId(), callerUserId);
            boolean sameTabOrUnset = cleanSession == null
                    || lock.getClientSessionId() == null
                    || lock.getClientSessionId().isBlank()
                    || lock.getClientSessionId().equals(cleanSession);
            if (isAdminOrHod || expired || (sameUser && sameTabOrUnset)) {
                lockRepository.deleteByExamId(exam.getId());
            }
        }
        if (exam.getLockedByUserId() != null) {
            boolean legacyExpired = exam.getLockExpiresAt() == null || !exam.getLockExpiresAt().isAfter(now);
            boolean legacySameUser = callerUserId == null || Objects.equals(exam.getLockedByUserId(), callerUserId);
            if (isAdminOrHod || legacyExpired || legacySameUser) {
                examRepository.clearLegacyLockColumns(exam.getId());
            }
        }
    }

    private ActiveHolder resolveActiveHolder(Exam exam, LocalDateTime now) {
        Optional<ExamEditLock> opt = lockRepository.findById(exam.getId());
        if (opt.isPresent()) {
            ExamEditLock lock = opt.get();
            if (lock.getExpiresAt() != null && lock.getExpiresAt().isAfter(now)) {
                ActiveHolder h = new ActiveHolder();
                h.userId = lock.getUserId();
                h.displayName = (lock.getUserName() != null && !lock.getUserName().isBlank())
                        ? lock.getUserName()
                        : ("User #" + lock.getUserId());
                h.clientSessionId = lock.getClientSessionId();
                h.expiresAt = lock.getExpiresAt();
                return h;
            }
            return null;
        }

        // Additive fallback: honor in-flight legacy lock columns if exam_edit_locks has no row yet
        if (exam.getLockedByUserId() != null
                && exam.getLockExpiresAt() != null
                && exam.getLockExpiresAt().isAfter(now)) {
            ActiveHolder h = new ActiveHolder();
            h.userId = exam.getLockedByUserId();
            h.displayName = (exam.getLockedByName() != null && !exam.getLockedByName().isBlank())
                    ? exam.getLockedByName()
                    : ("User #" + exam.getLockedByUserId());
            h.clientSessionId = null;
            h.expiresAt = exam.getLockExpiresAt();
            return h;
        }
        return null;
    }

    private LockOutcome blockedOutcome(ActiveHolder holder, boolean sameUserOtherTab, String msg) {
        LockOutcome out = new LockOutcome();
        out.acquired = false;
        out.readOnly = true;
        out.sameUserOtherTab = sameUserOtherTab;
        out.lockedByUserId = holder.userId;
        out.lockedByName = holder.displayName;
        out.clientSessionId = holder.clientSessionId;
        out.lockExpiresAt = holder.expiresAt;
        out.message = msg;
        return out;
    }

    private String normalizeSessionId(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String t = raw.trim();
        return t.length() > 80 ? t.substring(0, 80) : t;
    }

    private static class ActiveHolder {
        Long userId;
        String displayName;
        String clientSessionId;
        LocalDateTime expiresAt;
    }
}
