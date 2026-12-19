package com.nandhatech.nexusobe.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;

@Entity
@Table(name = "historical_questions")
public class HistoricalQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "historical_exam_id", nullable = false)
    @JsonBackReference
    private HistoricalExam historicalExam;

    @Column(name = "question_number", length = 30)
    private String questionNumber; // e.g. "1", "11.(a)", "11.(b)", "16"

    @Column(name = "text", nullable = false, columnDefinition = "TEXT")
    private String text;

    @Column(name = "part", nullable = false, length = 10)
    private String part; // "A", "B", or "C"

    @Column(name = "co", length = 20)
    private String co; // e.g. "CO1", "CO2", "CO3", "CO4", "CO5"

    @Column(name = "bloom_level", length = 20)
    private String bloomLevel; // e.g. "K1", "K2", "K3", "K4", "K5", "K6"

    @Column(name = "marks")
    private Integer marks; // Parsed from PART heading, e.g. 2, 13, 15, 16; null if unknown

    @Column(name = "sub_choice", length = 10)
    private String subChoice; // "a", "b", or null

    @Column(name = "crops_json", columnDefinition = "TEXT")
    private String cropsJson; // JSON array: [{"file":"...","page":1,"x":0,"y":0,"w":0,"h":0}]

    @Column(name = "needs_review")
    private Boolean needsReview = false;

    @Column(name = "review_reason", columnDefinition = "TEXT")
    private String reviewReason;

    @Column(name = "tag_status", length = 20)
    private String tagStatus = "SUGGESTED"; // "SUGGESTED" or "CONFIRMED"

    public HistoricalQuestion() {}

    public HistoricalQuestion(String questionNumber, String text, String part, String co, String bloomLevel, int marks) {
        this.questionNumber = questionNumber;
        this.text = text;
        this.part = part;
        this.co = co;
        this.bloomLevel = bloomLevel;
        this.marks = marks;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public HistoricalExam getHistoricalExam() { return historicalExam; }
    public void setHistoricalExam(HistoricalExam historicalExam) { this.historicalExam = historicalExam; }

    public String getQuestionNumber() { return questionNumber; }
    public void setQuestionNumber(String questionNumber) { this.questionNumber = questionNumber; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public String getPart() { return part; }
    public void setPart(String part) { this.part = part; }

    public String getCo() { return co; }
    public void setCo(String co) { this.co = co; }

    public String getBloomLevel() { return bloomLevel; }
    public void setBloomLevel(String bloomLevel) { this.bloomLevel = bloomLevel; }

    public Integer getMarks() { return marks; }
    public void setMarks(Integer marks) { this.marks = marks; }

    public String getSubChoice() { return subChoice; }
    public void setSubChoice(String subChoice) { this.subChoice = subChoice; }

    public String getCropsJson() { return cropsJson; }
    public void setCropsJson(String cropsJson) { this.cropsJson = cropsJson; }

    public Boolean getNeedsReview() { return Boolean.TRUE.equals(needsReview); }
    public void setNeedsReview(Boolean needsReview) { this.needsReview = needsReview; }

    public String getReviewReason() { return reviewReason; }
    public void setReviewReason(String reviewReason) { this.reviewReason = reviewReason; }

    public String getTagStatus() { return tagStatus != null ? tagStatus : "SUGGESTED"; }
    public void setTagStatus(String tagStatus) { this.tagStatus = tagStatus; }
}
