package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(
    name = "bank_questions",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_bank_question_course_hash",
        columnNames = {"course_id", "text_hash"}
    ),
    indexes = {
        @Index(name = "idx_bank_q_course_status", columnList = "course_id, status"),
        @Index(name = "idx_bank_q_filter", columnList = "course_id, part, unit, co, k_level, marks"),
        @Index(name = "idx_bank_q_lru", columnList = "last_used_at, used_count")
    }
)
public class BankQuestion {

    public enum BankSource {
        ARCHIVE, GENERATED_PAPER, MANUAL
    }

    public enum BankStatus {
        DRAFT, PENDING_APPROVAL, APPROVED, RETIRED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "course_id", length = 20, nullable = false)
    private String courseId;

    @Column(name = "stem", columnDefinition = "TEXT")
    private String stem;

    @Column(name = "subparts_json", columnDefinition = "TEXT")
    private String subpartsJson;

    @Column(name = "table_json", columnDefinition = "TEXT")
    private String tableJson;

    @Column(name = "image_ref", length = 500)
    private String imageRef;

    @Column(name = "marks", nullable = false)
    private Integer marks;

    @Column(name = "part", length = 8, nullable = false)
    private String part;

    @Column(name = "unit")
    private Integer unit;

    @Column(name = "co", length = 12)
    private String co;

    @Column(name = "bloom", length = 30)
    private String bloom;

    @Column(name = "k_level", length = 10)
    private String kLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", length = 30, nullable = false)
    private BankSource source = BankSource.MANUAL;

    @Column(name = "source_ref_id", length = 60)
    private String sourceRefId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 30, nullable = false)
    private BankStatus status = BankStatus.PENDING_APPROVAL;

    @Column(name = "created_by", length = 40, nullable = false)
    private String createdBy;

    @Column(name = "approved_by", length = 40)
    private String approvedBy;

    @Column(name = "used_count", nullable = false)
    private int usedCount = 0;

    @Column(name = "last_used_at")
    private OffsetDateTime lastUsedAt;

    @Column(name = "last_used_paper_code", length = 50)
    private String lastUsedPaperCode;

    @Column(name = "text_hash", length = 64, nullable = false)
    private String textHash;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public BankQuestion() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }

    public String getStem() { return stem; }
    public void setStem(String stem) { this.stem = stem; }

    public String getSubpartsJson() { return subpartsJson; }
    public void setSubpartsJson(String subpartsJson) { this.subpartsJson = subpartsJson; }

    public String getTableJson() { return tableJson; }
    public void setTableJson(String tableJson) { this.tableJson = tableJson; }

    public String getImageRef() { return imageRef; }
    public void setImageRef(String imageRef) { this.imageRef = imageRef; }

    public Integer getMarks() { return marks; }
    public void setMarks(Integer marks) { this.marks = marks; }

    public String getPart() { return part; }
    public void setPart(String part) { this.part = part; }

    public Integer getUnit() { return unit; }
    public void setUnit(Integer unit) { this.unit = unit; }

    public String getCo() { return co; }
    public void setCo(String co) { this.co = co; }

    public String getBloom() { return bloom; }
    public void setBloom(String bloom) { this.bloom = bloom; }

    public String getkLevel() { return kLevel; }
    public void setkLevel(String kLevel) { this.kLevel = kLevel; }

    public BankSource getSource() { return source; }
    public void setSource(BankSource source) { this.source = source; }

    public String getSourceRefId() { return sourceRefId; }
    public void setSourceRefId(String sourceRefId) { this.sourceRefId = sourceRefId; }

    public BankStatus getStatus() { return status; }
    public void setStatus(BankStatus status) { this.status = status; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public String getApprovedBy() { return approvedBy; }
    public void setApprovedBy(String approvedBy) { this.approvedBy = approvedBy; }

    public int getUsedCount() { return usedCount; }
    public void setUsedCount(int usedCount) { this.usedCount = usedCount; }

    public OffsetDateTime getLastUsedAt() { return lastUsedAt; }
    public void setLastUsedAt(OffsetDateTime lastUsedAt) { this.lastUsedAt = lastUsedAt; }

    public String getLastUsedPaperCode() { return lastUsedPaperCode; }
    public void setLastUsedPaperCode(String lastUsedPaperCode) { this.lastUsedPaperCode = lastUsedPaperCode; }

    public String getTextHash() { return textHash; }
    public void setTextHash(String textHash) { this.textHash = textHash; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
