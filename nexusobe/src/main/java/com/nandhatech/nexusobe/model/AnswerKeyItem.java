package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(
    name = "answer_key_items",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_answer_key_exam_slot",
        columnNames = {"exam_id", "slot_id"}
    ),
    indexes = {
        @Index(name = "idx_answer_key_exam", columnList = "exam_id")
    }
)
public class AnswerKeyItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "exam_id", nullable = false)
    private Long examId;

    @Column(name = "slot_id", length = 20, nullable = false)
    private String slotId;

    @Column(name = "part", length = 8)
    private String part;

    @Column(name = "marks", nullable = false)
    private int marks;

    @Column(name = "answer_text", columnDefinition = "TEXT")
    private String answerText;

    @Column(name = "scheme_json", columnDefinition = "TEXT")
    private String schemeJson;

    @Column(name = "verified", nullable = false)
    private boolean verified = false;

    @Column(name = "needs_manual_entry", nullable = false)
    private boolean needsManualEntry = false;

    @Column(name = "validation_error", columnDefinition = "TEXT")
    private String validationError;

    @Column(name = "generated_by", length = 20, nullable = false)
    private String generatedBy = "AI"; // AI | MANUAL

    @Column(name = "updated_by", length = 40)
    private String updatedBy;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public AnswerKeyItem() {
        this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getExamId() { return examId; }
    public void setExamId(Long examId) { this.examId = examId; }

    public String getSlotId() { return slotId; }
    public void setSlotId(String slotId) { this.slotId = slotId; }

    public String getPart() { return part; }
    public void setPart(String part) { this.part = part; }

    public int getMarks() { return marks; }
    public void setMarks(int marks) { this.marks = marks; }

    public String getAnswerText() { return answerText; }
    public void setAnswerText(String answerText) { this.answerText = answerText; }

    public String getSchemeJson() { return schemeJson; }
    public void setSchemeJson(String schemeJson) { this.schemeJson = schemeJson; }

    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }

    public boolean isNeedsManualEntry() { return needsManualEntry; }
    public void setNeedsManualEntry(boolean needsManualEntry) { this.needsManualEntry = needsManualEntry; }

    public String getValidationError() { return validationError; }
    public void setValidationError(String validationError) { this.validationError = validationError; }

    public String getGeneratedBy() { return generatedBy; }
    public void setGeneratedBy(String generatedBy) { this.generatedBy = generatedBy; }

    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
