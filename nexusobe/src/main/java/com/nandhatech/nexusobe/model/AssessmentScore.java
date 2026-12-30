package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;

/**
 * Stores student roll numbers and marks only — never student names.
 */
@Entity
@Table(
    name = "assessment_scores",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_assessment_score_roll_slot",
        columnNames = {"assessment_id", "student_roll", "question_no"}
    ),
    indexes = {
        @Index(name = "idx_score_assessment", columnList = "assessment_id"),
        @Index(name = "idx_score_assessment_co", columnList = "assessment_id, co_code")
    }
)
public class AssessmentScore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "assessment_id", nullable = false)
    private Long assessmentId;

    @Column(name = "student_roll", length = 40, nullable = false)
    private String studentRoll;

    @Column(name = "slot_id", length = 20)
    private String slotId;

    @Column(name = "question_no", length = 30, nullable = false)
    private String questionNo;

    @Column(name = "co_code", length = 10, nullable = false)
    private String coCode;

    @Column(name = "max_marks", nullable = false)
    private double maxMarks;

    @Column(name = "marks_obtained", nullable = false)
    private double marksObtained;

    public AssessmentScore() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getAssessmentId() { return assessmentId; }
    public void setAssessmentId(Long assessmentId) { this.assessmentId = assessmentId; }

    public String getStudentRoll() { return studentRoll; }
    public void setStudentRoll(String studentRoll) { this.studentRoll = studentRoll; }

    public String getSlotId() { return slotId; }
    public void setSlotId(String slotId) { this.slotId = slotId; }

    public String getQuestionNo() { return questionNo; }
    public void setQuestionNo(String questionNo) { this.questionNo = questionNo; }

    public String getCoCode() { return coCode; }
    public void setCoCode(String coCode) { this.coCode = coCode; }

    public double getMaxMarks() { return maxMarks; }
    public void setMaxMarks(double maxMarks) { this.maxMarks = maxMarks; }

    public double getMarksObtained() { return marksObtained; }
    public void setMarksObtained(double marksObtained) { this.marksObtained = marksObtained; }
}
