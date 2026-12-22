package com.nandhatech.nexusobe.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "historical_exams")
public class HistoricalExam {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "exam_year", nullable = false)
    private Integer examYear;

    @Column(name = "exam_month", length = 50)
    private String examMonth; // e.g. "April/May", "Nov/Dec"

    @Column(name = "exam_date", length = 30)
    private String examDate;

    @Column(name = "qp_code", length = 50)
    private String qpCode;

    @Column(name = "paper_code", length = 40)
    private String paperCode;

    @Column(name = "title", length = 200)
    private String title;

    @Column(name = "pattern_type")
    private Integer patternType = 1; // 1 = 16-mark, 2 = 13-mark + 15-mark

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "raw_ocr_text", columnDefinition = "TEXT")
    private String rawOcrText;

    @Column(name = "page_count")
    private Integer pageCount = 0;

    @Column(name = "needs_review")
    private Boolean needsReview = false;

    @Column(name = "review_reason", columnDefinition = "TEXT")
    private String reviewReason;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "course_id", nullable = false)
    @JsonIgnoreProperties({"syllabusUnits", "college"})
    private Course course;

    @OneToMany(mappedBy = "historicalExam", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JsonManagedReference
    private List<HistoricalQuestion> questions = new ArrayList<>();

    public HistoricalExam() {}

    public HistoricalExam(Integer examYear, String examMonth, String qpCode, String title, Course course) {
        this.examYear = examYear;
        this.examMonth = examMonth;
        this.qpCode = qpCode;
        this.title = title;
        this.course = course;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Integer getExamYear() { return examYear; }
    public void setExamYear(Integer examYear) { this.examYear = examYear; }

    public String getExamMonth() { return examMonth; }
    public void setExamMonth(String examMonth) { this.examMonth = examMonth; }

    public String getExamDate() { return examDate; }
    public void setExamDate(String examDate) { this.examDate = examDate; }

    public String getQpCode() { return qpCode; }
    public void setQpCode(String qpCode) {
        this.qpCode = qpCode;
        if (this.paperCode == null || this.paperCode.isBlank()) {
            this.paperCode = qpCode;
        }
    }

    public String getPaperCode() {
        return (paperCode != null && !paperCode.isBlank()) ? paperCode : qpCode;
    }
    public void setPaperCode(String paperCode) {
        this.paperCode = paperCode;
        if (this.qpCode == null || this.qpCode.isBlank()) {
            this.qpCode = paperCode;
        }
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public Integer getPatternType() { return patternType; }
    public void setPatternType(Integer patternType) { this.patternType = patternType; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public String getRawOcrText() { return rawOcrText; }
    public void setRawOcrText(String rawOcrText) { this.rawOcrText = rawOcrText; }

    public Integer getPageCount() { return pageCount; }
    public void setPageCount(Integer pageCount) { this.pageCount = pageCount; }

    public Boolean getNeedsReview() { return Boolean.TRUE.equals(needsReview); }
    public void setNeedsReview(Boolean needsReview) { this.needsReview = needsReview; }

    public String getReviewReason() { return reviewReason; }
    public void setReviewReason(String reviewReason) { this.reviewReason = reviewReason; }

    public Course getCourse() { return course; }
    public void setCourse(Course course) { this.course = course; }

    public List<HistoricalQuestion> getQuestions() { return questions; }
    public void setQuestions(List<HistoricalQuestion> questions) {
        this.questions = questions;
        if (questions != null) {
            for (HistoricalQuestion q : questions) {
                q.setHistoricalExam(this);
            }
        }
    }

    public void addQuestion(HistoricalQuestion question) {
        questions.add(question);
        question.setHistoricalExam(this);
    }
}
