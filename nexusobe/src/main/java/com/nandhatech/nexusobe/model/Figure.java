package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(
    name = "figures",
    indexes = {
        @Index(name = "idx_figures_course_status_unit", columnList = "course_id, status, unit"),
        @Index(name = "idx_figures_course_sha256", columnList = "course_id, sha256"),
        @Index(name = "idx_figures_course_created", columnList = "course_id, created_at"),
        @Index(name = "idx_figures_course_signature", columnList = "course_id, signature"),
        @Index(name = "idx_figures_course_generated", columnList = "course_id, generated, created_at")
    }
)
public class Figure {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "course_id", length = 32, nullable = false)
    private String courseId;

    @Column(name = "title", length = 200, nullable = false)
    private String title;

    @Column(name = "caption", length = 400)
    private String caption;

    @Column(name = "figure_type", length = 40, nullable = false)
    private String figureType = "OTHER";

    @Column(name = "source_type", length = 24, nullable = false)
    private String sourceType = "UPLOADED"; // UPLOADED | DRAWIO

    @Column(name = "file_ref", length = 500, nullable = false)
    private String fileRef;

    @Column(name = "mime_type", length = 64, nullable = false)
    private String mimeType = "image/png";

    @Column(name = "width_px")
    private Integer widthPx;

    @Column(name = "height_px")
    private Integer heightPx;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    @Column(name = "sha256", length = 64)
    private String sha256;

    @Column(name = "drawio_xml", columnDefinition = "TEXT")
    private String drawioXml;

    @Column(name = "facts_json", columnDefinition = "TEXT")
    private String factsJson;

    @Column(name = "facts_confirmed", nullable = false)
    private boolean factsConfirmed = false;

    @Column(name = "unit")
    private Integer unit;

    @Column(name = "co_codes_json", columnDefinition = "TEXT")
    private String coCodesJson;

    @Column(name = "po_codes_json", columnDefinition = "TEXT")
    private String poCodesJson;

    @Column(name = "k_levels_json", columnDefinition = "TEXT")
    private String kLevelsJson;

    @Column(name = "suggested_asks_json", columnDefinition = "TEXT")
    private String suggestedAsksJson;

    @Column(name = "status", length = 24, nullable = false)
    private String status = "DRAFT"; // DRAFT | READY | RETIRED

    @Column(name = "usable_manually", nullable = false)
    private boolean usableManually = true;

    @Column(name = "generated", nullable = false)
    private boolean generated = false;

    @Column(name = "generator_type", length = 32)
    private String generatorType;

    @Column(name = "generator_spec", columnDefinition = "TEXT")
    private String generatorSpec;

    @Column(name = "seed")
    private Long seed;

    @Column(name = "signature", length = 200)
    private String signature;

    @Column(name = "facts_source", length = 24)
    private String factsSource = "HUMAN"; // HUMAN | GENERATOR

    @Column(name = "edited_after_generation", nullable = false)
    private boolean editedAfterGeneration = false;

    @Column(name = "computed_json", columnDefinition = "TEXT")
    private String computedJson;

    @Column(name = "verified_by_faculty", nullable = false)
    private boolean verifiedByFaculty = false;

    @Column(name = "created_by", length = 80)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (this.createdAt == null) this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getCaption() { return caption; }
    public void setCaption(String caption) { this.caption = caption; }

    public String getFigureType() { return figureType; }
    public void setFigureType(String figureType) { this.figureType = figureType; }

    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }

    public String getFileRef() { return fileRef; }
    public void setFileRef(String fileRef) { this.fileRef = fileRef; }

    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }

    public Integer getWidthPx() { return widthPx; }
    public void setWidthPx(Integer widthPx) { this.widthPx = widthPx; }

    public Integer getHeightPx() { return heightPx; }
    public void setHeightPx(Integer heightPx) { this.heightPx = heightPx; }

    public Long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(Long sizeBytes) { this.sizeBytes = sizeBytes; }

    public String getSha256() { return sha256; }
    public void setSha256(String sha256) { this.sha256 = sha256; }

    public String getDrawioXml() { return drawioXml; }
    public void setDrawioXml(String drawioXml) { this.drawioXml = drawioXml; }

    public String getFactsJson() { return factsJson; }
    public void setFactsJson(String factsJson) { this.factsJson = factsJson; }

    public boolean isFactsConfirmed() { return factsConfirmed; }
    public void setFactsConfirmed(boolean factsConfirmed) { this.factsConfirmed = factsConfirmed; }

    public Integer getUnit() { return unit; }
    public void setUnit(Integer unit) { this.unit = unit; }

    public String getCoCodesJson() { return coCodesJson; }
    public void setCoCodesJson(String coCodesJson) { this.coCodesJson = coCodesJson; }

    public String getPoCodesJson() { return poCodesJson; }
    public void setPoCodesJson(String poCodesJson) { this.poCodesJson = poCodesJson; }

    public String getkLevelsJson() { return kLevelsJson; }
    public void setkLevelsJson(String kLevelsJson) { this.kLevelsJson = kLevelsJson; }

    public String getSuggestedAsksJson() { return suggestedAsksJson; }
    public void setSuggestedAsksJson(String suggestedAsksJson) { this.suggestedAsksJson = suggestedAsksJson; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public boolean isUsableManually() { return usableManually; }
    public void setUsableManually(boolean usableManually) { this.usableManually = usableManually; }

    public boolean isGenerated() { return generated; }
    public void setGenerated(boolean generated) { this.generated = generated; }

    public String getGeneratorType() { return generatorType; }
    public void setGeneratorType(String generatorType) { this.generatorType = generatorType; }

    public String getGeneratorSpec() { return generatorSpec; }
    public void setGeneratorSpec(String generatorSpec) { this.generatorSpec = generatorSpec; }

    public Long getSeed() { return seed; }
    public void setSeed(Long seed) { this.seed = seed; }

    public String getSignature() { return signature; }
    public void setSignature(String signature) { this.signature = signature; }

    public String getFactsSource() { return factsSource != null ? factsSource : "HUMAN"; }
    public void setFactsSource(String factsSource) { this.factsSource = factsSource; }

    public boolean isEditedAfterGeneration() { return editedAfterGeneration; }
    public void setEditedAfterGeneration(boolean editedAfterGeneration) { this.editedAfterGeneration = editedAfterGeneration; }

    public String getComputedJson() { return computedJson; }
    public void setComputedJson(String computedJson) { this.computedJson = computedJson; }

    public boolean isVerifiedByFaculty() { return verifiedByFaculty; }
    public void setVerifiedByFaculty(boolean verifiedByFaculty) { this.verifiedByFaculty = verifiedByFaculty; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
