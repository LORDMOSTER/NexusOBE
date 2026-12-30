package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(
    name = "attainment_settings",
    uniqueConstraints = @UniqueConstraint(name = "uk_attainment_course", columnNames = {"course_id"})
)
public class AttainmentSettings {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "course_id", length = 20, nullable = false, unique = true)
    private String courseId;

    @Column(name = "target_percent", nullable = false)
    private double targetPercent = 60.0;

    @Column(name = "level3_threshold", nullable = false)
    private double level3Threshold = 70.0;

    @Column(name = "level2_threshold", nullable = false)
    private double level2Threshold = 60.0;

    @Column(name = "level1_threshold", nullable = false)
    private double level1Threshold = 50.0;

    @Column(name = "internal_weight", nullable = false)
    private double internalWeight = 40.0;

    @Column(name = "external_weight", nullable = false)
    private double externalWeight = 60.0;

    @Column(name = "updated_by", length = 40)
    private String updatedBy;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    public AttainmentSettings() {
        this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }

    public double getTargetPercent() { return targetPercent; }
    public void setTargetPercent(double targetPercent) { this.targetPercent = targetPercent; }

    public double getLevel3Threshold() { return level3Threshold; }
    public void setLevel3Threshold(double level3Threshold) { this.level3Threshold = level3Threshold; }

    public double getLevel2Threshold() { return level2Threshold; }
    public void setLevel2Threshold(double level2Threshold) { this.level2Threshold = level2Threshold; }

    public double getLevel1Threshold() { return level1Threshold; }
    public void setLevel1Threshold(double level1Threshold) { this.level1Threshold = level1Threshold; }

    public double getInternalWeight() { return internalWeight; }
    public void setInternalWeight(double internalWeight) { this.internalWeight = internalWeight; }

    public double getExternalWeight() { return externalWeight; }
    public void setExternalWeight(double externalWeight) { this.externalWeight = externalWeight; }

    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
