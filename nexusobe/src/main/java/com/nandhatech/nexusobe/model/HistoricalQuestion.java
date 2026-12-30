package com.nandhatech.nexusobe.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveSource;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus;
import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

@Entity
@Table(
    name = "historical_questions",
    indexes = {
        @Index(name = "idx_hist_q_source_exam", columnList = "source_exam_id"),
        @Index(name = "idx_hist_q_vis_status", columnList = "archive_status, visible_from")
    }
)
public class HistoricalQuestion {

    public enum MarksSource {
        HEADING,
        TOTAL_LINE,
        INLINE,
        MANUAL,
        MISSING
    }

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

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

    @Column(name = "marks", nullable = true)
    private Integer marks; // Parsed from PART heading, total line, inline, or null if MISSING

    @Enumerated(EnumType.STRING)
    @Column(name = "marks_source", length = 20)
    private MarksSource marksSource;

    @Column(name = "sub_choice", length = 10)
    private String subChoice; // "a", "b", or null

    @Column(name = "crops_json", columnDefinition = "TEXT")
    private String cropsJson; // JSON array: [{"file":"...","page":1,"x":0,"y":0,"w":0,"h":0}]

    @Column(name = "needs_review")
    private Boolean needsReview = false;

    @Column(name = "review_reason", columnDefinition = "TEXT")
    private String reviewReason;

    @Column(name = "review_reasons_json", columnDefinition = "TEXT")
    private String reviewReasonsJson; // JSON array of short codes e.g. ["MARKS_MISSING","NUMBER_GAP"]

    @Column(name = "tag_status", length = 20)
    private String tagStatus = "SUGGESTED"; // "SUGGESTED" or "CONFIRMED"

    @Column(name = "confidence")
    private Double confidence; // 0..1 CO confidence from AI/keyword tagging

    @Enumerated(EnumType.STRING)
    @Column(name = "source", length = 20)
    private ArchiveSource source = ArchiveSource.UPLOADED;

    @Column(name = "source_exam_id")
    private Long sourceExamId;

    @Column(name = "visible_from")
    private OffsetDateTime visibleFrom;

    @Enumerated(EnumType.STRING)
    @Column(name = "archive_status", length = 20)
    private ArchiveStatus archiveStatus = ArchiveStatus.ACTIVE;

    @Column(name = "unit_number")
    private Integer unitNumber;

    @Column(name = "subparts_json", columnDefinition = "TEXT")
    private String subpartsJson;

    @Column(name = "table_json", columnDefinition = "TEXT")
    private String tableJson;

    @Column(name = "problem_type", length = 40)
    private String problemType;

    @Column(name = "group_crops_json", columnDefinition = "TEXT")
    private String groupCropsJson;

    @Column(name = "template_id", length = 80)
    private String templateId;

    @Column(name = "template_signature", length = 160)
    private String templateSignature;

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

    public MarksSource getMarksSource() {
        return marksSource != null ? marksSource : (marks != null ? MarksSource.HEADING : MarksSource.MISSING);
    }
    public void setMarksSource(MarksSource marksSource) { this.marksSource = marksSource; }

    public String getSubChoice() { return subChoice; }
    public void setSubChoice(String subChoice) { this.subChoice = subChoice; }

    public String getCropsJson() { return cropsJson; }
    public void setCropsJson(String cropsJson) { this.cropsJson = cropsJson; }

    public Boolean getNeedsReview() { return Boolean.TRUE.equals(needsReview); }
    public void setNeedsReview(Boolean needsReview) { this.needsReview = needsReview; }

    public String getReviewReason() { return reviewReason; }
    public void setReviewReason(String reviewReason) { this.reviewReason = reviewReason; }

    @JsonProperty("reviewReasons")
    public List<String> getReviewReasons() {
        if (reviewReasonsJson == null || reviewReasonsJson.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<String> list = JSON_MAPPER.readValue(reviewReasonsJson, new TypeReference<List<String>>() {});
            return list != null ? new ArrayList<>(list) : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    @JsonProperty("reviewReasons")
    public void setReviewReasons(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            this.reviewReasonsJson = null;
            return;
        }
        LinkedHashSet<String> clean = new LinkedHashSet<>();
        for (String c : codes) {
            if (c != null && !c.isBlank()) clean.add(c.trim().toUpperCase());
        }
        try {
            this.reviewReasonsJson = clean.isEmpty() ? null : JSON_MAPPER.writeValueAsString(new ArrayList<>(clean));
        } catch (Exception e) {
            this.reviewReasonsJson = null;
        }
    }

    public void addReviewReasonCode(String code) {
        if (code == null || code.isBlank()) return;
        List<String> current = getReviewReasons();
        String norm = code.trim().toUpperCase();
        if (!current.contains(norm)) {
            current.add(norm);
            setReviewReasons(current);
        }
    }

    public void removeReviewReasonCode(String code) {
        if (code == null || code.isBlank()) return;
        List<String> current = getReviewReasons();
        String norm = code.trim().toUpperCase();
        if (current.removeIf(c -> c.equalsIgnoreCase(norm))) {
            setReviewReasons(current);
        }
    }

    public String getTagStatus() { return tagStatus != null ? tagStatus : "SUGGESTED"; }
    public void setTagStatus(String tagStatus) { this.tagStatus = tagStatus; }

    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }

    public ArchiveSource getSource() { return source != null ? source : ArchiveSource.UPLOADED; }
    public void setSource(ArchiveSource source) { this.source = source; }

    public Long getSourceExamId() { return sourceExamId; }
    public void setSourceExamId(Long sourceExamId) { this.sourceExamId = sourceExamId; }

    public OffsetDateTime getVisibleFrom() { return visibleFrom; }
    public void setVisibleFrom(OffsetDateTime visibleFrom) { this.visibleFrom = visibleFrom; }

    public ArchiveStatus getArchiveStatus() { return archiveStatus != null ? archiveStatus : ArchiveStatus.ACTIVE; }
    public void setArchiveStatus(ArchiveStatus archiveStatus) { this.archiveStatus = archiveStatus; }

    public Integer getUnitNumber() { return unitNumber; }
    public void setUnitNumber(Integer unitNumber) { this.unitNumber = unitNumber; }

    public String getSubpartsJson() { return subpartsJson; }
    public void setSubpartsJson(String subpartsJson) { this.subpartsJson = subpartsJson; }

    public String getTableJson() { return tableJson; }
    public void setTableJson(String tableJson) { this.tableJson = tableJson; }

    public String getProblemType() { return problemType; }
    public void setProblemType(String problemType) { this.problemType = problemType; }

    public String getGroupCropsJson() { return groupCropsJson; }
    public void setGroupCropsJson(String groupCropsJson) { this.groupCropsJson = groupCropsJson; }

    public String getTemplateId() { return templateId; }
    public void setTemplateId(String templateId) { this.templateId = templateId; }

    public String getTemplateSignature() { return templateSignature; }
    public void setTemplateSignature(String templateSignature) { this.templateSignature = templateSignature; }
}
