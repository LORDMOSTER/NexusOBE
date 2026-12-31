package com.nandhatech.nexusobe.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import org.hibernate.annotations.OptimisticLock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

@Entity
@Table(
    name = "exams",
    indexes = {
        @Index(name = "idx_exams_paper_code", columnList = "paper_code"),
        @Index(name = "idx_exams_createdby_status_upd", columnList = "created_by, status, updated_at"),
        @Index(name = "idx_exams_faculty_status_upd", columnList = "faculty_ref_id, status, updated_at")
    }
)
public class Exam {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "paper_code", length = 40, unique = true)
    private String paperCode;

    @Column(name = "exam_date")
    private LocalDate examDate;

    @Column(name = "session", length = 4)
    private String session;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String status;

    @Column(name = "course_id", length = 32)
    private String courseId;

    @Column(name = "html_content", columnDefinition = "TEXT")
    private String htmlContent;

    @Column(name = "plan_json", columnDefinition = "TEXT")
    private String planJson;

    @Column(name = "generation_report_json", columnDefinition = "TEXT")
    private String generationReportJson;

    @Column(name = "needs_review")
    private Boolean needsReview = false;

    @Column(name = "review_reason", columnDefinition = "TEXT")
    private String reviewReason;

    @Column(name = "stage", length = 24)
    private String stage = "CONFIGURE"; // CONFIGURE | GENERATING | REVIEW | FINISHED

    @OptimisticLock(excluded = true)
    @Column(name = "last_autosave_at")
    private LocalDateTime lastAutosaveAt;

    @OptimisticLock(excluded = true)
    @Column(name = "last_saved_by_user_id")
    private Long lastSavedByUserId;

    @OptimisticLock(excluded = true)
    @Column(name = "last_saved_by_name", length = 150)
    private String lastSavedByName;

    @OptimisticLock(excluded = true)
    @Column(name = "last_saved_client_session_id", length = 80)
    private String lastSavedClientSessionId;

    @OptimisticLock(excluded = true)
    @Column(name = "locked_by_user_id")
    private Long lockedByUserId;

    @OptimisticLock(excluded = true)
    @Column(name = "locked_by_name", length = 150)
    private String lockedByName;

    @OptimisticLock(excluded = true)
    @Column(name = "lock_expires_at")
    private LocalDateTime lockExpiresAt;

    @Version
    @Column(name = "version", columnDefinition = "bigint default 0")
    private Long version = 0L;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @OptimisticLock(excluded = true)
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @ManyToOne
    @JoinColumn(name = "faculty_ref_id", referencedColumnName = "id", nullable = false)
    @JsonIgnoreProperties({"password", "exams"})
    private Faculty faculty;

    @Column(name = "created_by", length = 80)
    private String createdBy;

    @OptimisticLock(excluded = true)
    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", length = 30)
    private ApprovalStatus approvalStatus = ApprovalStatus.NOT_SUBMITTED;

    @OptimisticLock(excluded = true)
    @Column(name = "approved_by_id", length = 40)
    private String approvedById;

    @OptimisticLock(excluded = true)
    @Column(name = "approved_by_name", length = 120)
    private String approvedByName;

    @OptimisticLock(excluded = true)
    @Column(name = "approved_by_designation", length = 80)
    private String approvedByDesignation;

    @OptimisticLock(excluded = true)
    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;

    @OptimisticLock(excluded = true)
    @Column(name = "content_hash", length = 64)
    private String contentHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "paper_language", length = 16)
    private PaperLanguage paperLanguage = PaperLanguage.EN;

    @Column(name = "layout_density", length = 16)
    private String layoutDensity = "NORMAL";

    @OptimisticLock(excluded = true)
    @Enumerated(EnumType.STRING)
    @Column(name = "vault_state", length = 16)
    private VaultState vaultState = VaultState.OPEN;

    @OptimisticLock(excluded = true)
    @Column(name = "release_at")
    private OffsetDateTime releaseAt;

    @OptimisticLock(excluded = true)
    @Column(name = "encrypted_html_content", columnDefinition = "TEXT")
    private String encryptedHtmlContent;

    @OptimisticLock(excluded = true)
    @Column(name = "encrypted_plan_json", columnDefinition = "TEXT")
    private String encryptedPlanJson;

    @OptimisticLock(excluded = true)
    @Column(name = "encryption_iv", length = 64)
    private String encryptionIv;

    @OptimisticLock(excluded = true)
    @Column(name = "key_version", length = 32)
    private String keyVersion;

    @OptimisticLock(excluded = true)
    @Column(name = "content_sha256", length = 64)
    private String contentSha256;

    @OptimisticLock(excluded = true)
    @Column(name = "sealed_by", length = 80)
    private String sealedBy;

    @OptimisticLock(excluded = true)
    @Column(name = "sealed_at")
    private OffsetDateTime sealedAt;

    public Exam() {}

    public Exam(String title, String status, Faculty faculty) {
        this.title = title;
        this.status = status;
        this.faculty = faculty;
        if (faculty != null && faculty.getFacultyId() != null) {
            this.createdBy = faculty.getFacultyId();
        }
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) this.createdAt = now;
        this.updatedAt = now;
        syncCreatedBy();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
        syncCreatedBy();
    }

    private void syncCreatedBy() {
        if ((this.createdBy == null || this.createdBy.isBlank()) && this.faculty != null) {
            this.createdBy = (this.faculty.getFacultyId() != null && !this.faculty.getFacultyId().isBlank())
                    ? this.faculty.getFacultyId()
                    : (this.faculty.getId() != null ? String.valueOf(this.faculty.getId()) : null);
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPaperCode() { return paperCode; }
    public void setPaperCode(String paperCode) { this.paperCode = paperCode; }
    public LocalDate getExamDate() { return examDate; }
    public void setExamDate(LocalDate examDate) { this.examDate = examDate; }
    public String getSession() { return session; }
    public void setSession(String session) { this.session = session; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }
    public String getHtmlContent() { return htmlContent; }
    public void setHtmlContent(String htmlContent) { this.htmlContent = htmlContent; }
    public String getPlanJson() { return planJson; }
    public void setPlanJson(String planJson) { this.planJson = planJson; }
    public String getGenerationReportJson() { return generationReportJson; }
    public void setGenerationReportJson(String generationReportJson) { this.generationReportJson = generationReportJson; }
    public Boolean getNeedsReview() { return Boolean.TRUE.equals(needsReview); }
    public void setNeedsReview(Boolean needsReview) { this.needsReview = needsReview; }
    public String getReviewReason() { return reviewReason; }
    public void setReviewReason(String reviewReason) { this.reviewReason = reviewReason; }
    public String getStage() { return stage != null ? stage : "CONFIGURE"; }
    public void setStage(String stage) { this.stage = stage; }
    public LocalDateTime getLastAutosaveAt() { return lastAutosaveAt; }
    public void setLastAutosaveAt(LocalDateTime lastAutosaveAt) { this.lastAutosaveAt = lastAutosaveAt; }
    public Long getLastSavedByUserId() { return lastSavedByUserId; }
    public void setLastSavedByUserId(Long lastSavedByUserId) { this.lastSavedByUserId = lastSavedByUserId; }
    public String getLastSavedByName() { return lastSavedByName; }
    public void setLastSavedByName(String lastSavedByName) { this.lastSavedByName = lastSavedByName; }
    public String getLastSavedClientSessionId() { return lastSavedClientSessionId; }
    public void setLastSavedClientSessionId(String lastSavedClientSessionId) { this.lastSavedClientSessionId = lastSavedClientSessionId; }
    public void recordSavedBy(Long userId, String userName, String clientSessionId, LocalDateTime savedAt) {
        if (userId != null) this.lastSavedByUserId = userId;
        if (userName != null && !userName.isBlank()) this.lastSavedByName = userName.trim();
        if (clientSessionId != null && !clientSessionId.isBlank()) {
            String t = clientSessionId.trim();
            this.lastSavedClientSessionId = t.length() > 80 ? t.substring(0, 80) : t;
        }
        if (savedAt != null) this.lastAutosaveAt = savedAt;
    }
    public Long getLockedByUserId() { return lockedByUserId; }
    public void setLockedByUserId(Long lockedByUserId) { this.lockedByUserId = lockedByUserId; }
    public String getLockedByName() { return lockedByName; }
    public void setLockedByName(String lockedByName) { this.lockedByName = lockedByName; }
    public LocalDateTime getLockExpiresAt() { return lockExpiresAt; }
    public void setLockExpiresAt(LocalDateTime lockExpiresAt) { this.lockExpiresAt = lockExpiresAt; }
    public Long getVersion() { return version != null ? version : 0L; }
    public void setVersion(Long version) { this.version = version; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public Faculty getFaculty() { return faculty; }
    public void setFaculty(Faculty faculty) {
        this.faculty = faculty;
        syncCreatedBy();
    }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public ApprovalStatus getApprovalStatus() {
        return approvalStatus != null ? approvalStatus : ApprovalStatus.NOT_SUBMITTED;
    }
    public void setApprovalStatus(ApprovalStatus approvalStatus) {
        this.approvalStatus = approvalStatus != null ? approvalStatus : ApprovalStatus.NOT_SUBMITTED;
    }

    public String getApprovedById() { return approvedById; }
    public void setApprovedById(String approvedById) { this.approvedById = approvedById; }

    public String getApprovedByName() { return approvedByName; }
    public void setApprovedByName(String approvedByName) { this.approvedByName = approvedByName; }

    public String getApprovedByDesignation() { return approvedByDesignation; }
    public void setApprovedByDesignation(String approvedByDesignation) { this.approvedByDesignation = approvedByDesignation; }

    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(OffsetDateTime approvedAt) { this.approvedAt = approvedAt; }

    public String getContentHash() { return contentHash; }
    public void setContentHash(String contentHash) { this.contentHash = contentHash; }

    public PaperLanguage getPaperLanguage() {
        return paperLanguage != null ? paperLanguage : PaperLanguage.EN;
    }
    public void setPaperLanguage(PaperLanguage paperLanguage) {
        this.paperLanguage = paperLanguage != null ? paperLanguage : PaperLanguage.EN;
    }

    public String getLayoutDensity() {
        return normalizeLayoutDensity(layoutDensity);
    }
    public void setLayoutDensity(String layoutDensity) {
        this.layoutDensity = normalizeLayoutDensity(layoutDensity);
    }
    public static String normalizeLayoutDensity(String raw) {
        if (raw == null || raw.isBlank()) return "NORMAL";
        String up = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if ("COMPACT".equals(up) || "TIGHT".equals(up)) return up;
        return "NORMAL";
    }

    public VaultState getVaultState() {
        return vaultState != null ? vaultState : VaultState.OPEN;
    }
    public void setVaultState(VaultState vaultState) {
        this.vaultState = vaultState != null ? vaultState : VaultState.OPEN;
    }

    public OffsetDateTime getReleaseAt() { return releaseAt; }
    public void setReleaseAt(OffsetDateTime releaseAt) { this.releaseAt = releaseAt; }

    public String getEncryptedHtmlContent() { return encryptedHtmlContent; }
    public void setEncryptedHtmlContent(String encryptedHtmlContent) { this.encryptedHtmlContent = encryptedHtmlContent; }

    public String getEncryptedPlanJson() { return encryptedPlanJson; }
    public void setEncryptedPlanJson(String encryptedPlanJson) { this.encryptedPlanJson = encryptedPlanJson; }

    public String getEncryptionIv() { return encryptionIv; }
    public void setEncryptionIv(String encryptionIv) { this.encryptionIv = encryptionIv; }

    public String getKeyVersion() { return keyVersion; }
    public void setKeyVersion(String keyVersion) { this.keyVersion = keyVersion; }

    public String getContentSha256() { return contentSha256; }
    public void setContentSha256(String contentSha256) { this.contentSha256 = contentSha256; }

    public String getSealedBy() { return sealedBy; }
    public void setSealedBy(String sealedBy) { this.sealedBy = sealedBy; }

    public OffsetDateTime getSealedAt() { return sealedAt; }
    public void setSealedAt(OffsetDateTime sealedAt) { this.sealedAt = sealedAt; }
}
