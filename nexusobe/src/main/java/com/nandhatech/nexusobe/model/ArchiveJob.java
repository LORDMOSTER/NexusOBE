package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "archive_jobs",
    indexes = {
        @Index(name = "idx_archive_jobs_user_status_upd", columnList = "created_by, status, updated_at")
    }
)
public class ArchiveJob {

    public enum ArchiveJobStatus {
        QUEUED,
        ANALYZING,
        AWAITING_CONFIRMATION,
        PROCESSING,
        NEEDS_REVIEW,
        DONE,
        FAILED,
        CANCELLED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "course_id", length = 32, nullable = false)
    private String courseId;

    @Column(name = "file_name", length = 255, nullable = false)
    private String fileName;

    @Column(name = "stored_file_ref", length = 512)
    private String storedFileRef;

    @Column(name = "input_year")
    private Integer inputYear;

    @Column(name = "input_month", length = 50)
    private String inputMonth;

    @Column(name = "input_qp_code", length = 50)
    private String inputQpCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private ArchiveJobStatus status = ArchiveJobStatus.QUEUED;

    @Column(name = "progress_percent")
    private Integer progressPercent = 0;

    @Column(name = "current_step", length = 255)
    private String currentStep;

    @Column(name = "pages_total")
    private Integer pagesTotal = 0;

    @Column(name = "pages_done")
    private Integer pagesDone = 0;

    @Column(name = "structure_proposal", columnDefinition = "TEXT")
    private String structureProposal;

    @Column(name = "confirmed_structure", columnDefinition = "TEXT")
    private String confirmedStructure;

    @Column(name = "exam_id")
    private Long examId;

    @Column(name = "created_by", length = 80, nullable = false)
    private String createdBy = "admin";

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "stage_timings_ms", columnDefinition = "TEXT")
    private String stageTimingsMs;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getStoredFileRef() { return storedFileRef; }
    public void setStoredFileRef(String storedFileRef) { this.storedFileRef = storedFileRef; }

    public Integer getInputYear() { return inputYear; }
    public void setInputYear(Integer inputYear) { this.inputYear = inputYear; }

    public String getInputMonth() { return inputMonth; }
    public void setInputMonth(String inputMonth) { this.inputMonth = inputMonth; }

    public String getInputQpCode() { return inputQpCode; }
    public void setInputQpCode(String inputQpCode) { this.inputQpCode = inputQpCode; }

    public ArchiveJobStatus getStatus() { return status; }
    public void setStatus(ArchiveJobStatus status) { this.status = status; }

    public Integer getProgressPercent() { return progressPercent != null ? progressPercent : 0; }
    public void setProgressPercent(Integer progressPercent) { this.progressPercent = progressPercent; }

    public String getCurrentStep() { return currentStep; }
    public void setCurrentStep(String currentStep) { this.currentStep = currentStep; }

    public Integer getPagesTotal() { return pagesTotal != null ? pagesTotal : 0; }
    public void setPagesTotal(Integer pagesTotal) { this.pagesTotal = pagesTotal; }

    public Integer getPagesDone() { return pagesDone != null ? pagesDone : 0; }
    public void setPagesDone(Integer pagesDone) { this.pagesDone = pagesDone; }

    public String getStructureProposal() { return structureProposal; }
    public void setStructureProposal(String structureProposal) { this.structureProposal = structureProposal; }

    public String getConfirmedStructure() { return confirmedStructure; }
    public void setConfirmedStructure(String confirmedStructure) { this.confirmedStructure = confirmedStructure; }

    public Long getExamId() { return examId; }
    public void setExamId(Long examId) { this.examId = examId; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public String getStageTimingsMs() { return stageTimingsMs; }
    public void setStageTimingsMs(String stageTimingsMs) { this.stageTimingsMs = stageTimingsMs; }
}
