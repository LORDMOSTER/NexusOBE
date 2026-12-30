package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(
    name = "bank_usages",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_bank_usage_question_exam",
        columnNames = {"bank_question_id", "exam_id"}
    ),
    indexes = {
        @Index(name = "idx_bank_usage_course_type_time", columnList = "course_id, exam_type, used_at"),
        @Index(name = "idx_bank_usage_question", columnList = "bank_question_id")
    }
)
public class BankUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "bank_question_id", nullable = false)
    private Long bankQuestionId;

    @Column(name = "exam_id", nullable = false)
    private Long examId;

    @Column(name = "course_id", length = 20, nullable = false)
    private String courseId;

    @Column(name = "exam_type", length = 20, nullable = false)
    private String examType;

    @Column(name = "paper_code", length = 50)
    private String paperCode;

    @Column(name = "used_at", nullable = false)
    private OffsetDateTime usedAt;

    public BankUsage() {
        this.usedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getBankQuestionId() { return bankQuestionId; }
    public void setBankQuestionId(Long bankQuestionId) { this.bankQuestionId = bankQuestionId; }

    public Long getExamId() { return examId; }
    public void setExamId(Long examId) { this.examId = examId; }

    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }

    public String getExamType() { return examType; }
    public void setExamType(String examType) { this.examType = examType; }

    public String getPaperCode() { return paperCode; }
    public void setPaperCode(String paperCode) { this.paperCode = paperCode; }

    public OffsetDateTime getUsedAt() { return usedAt; }
    public void setUsedAt(OffsetDateTime usedAt) { this.usedAt = usedAt; }
}
