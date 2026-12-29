package com.nandhatech.nexusobe.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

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

    @Column(name = "last_autosave_at")
    private LocalDateTime lastAutosaveAt;

    @Column(name = "locked_by_user_id")
    private Long lockedByUserId;

    @Column(name = "locked_by_name", length = 150)
    private String lockedByName;

    @Column(name = "lock_expires_at")
    private LocalDateTime lockExpiresAt;

    @Version
    @Column(name = "version", columnDefinition = "bigint default 0")
    private Long version = 0L;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @ManyToOne
    @JoinColumn(name = "faculty_ref_id", referencedColumnName = "id", nullable = false)
    @JsonIgnoreProperties({"password", "exams"})
    private Faculty faculty;

    @Column(name = "created_by", length = 80)
    private String createdBy;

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
}
