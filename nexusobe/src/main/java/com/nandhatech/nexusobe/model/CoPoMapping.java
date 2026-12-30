package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;

@Entity
@Table(
    name = "co_po_mappings",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_co_po_mapping",
        columnNames = {"course_id", "co_code", "po_code"}
    ),
    indexes = {
        @Index(name = "idx_copo_course", columnList = "course_id")
    }
)
public class CoPoMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "course_id", length = 20, nullable = false)
    private String courseId;

    @Column(name = "co_code", length = 10, nullable = false)
    private String coCode; // CO1..CO5

    @Column(name = "po_code", length = 10, nullable = false)
    private String poCode; // PO1..PO12, PSO1..PSO3

    @Column(name = "level", nullable = false)
    private int level = 0; // 0..3

    public CoPoMapping() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }

    public String getCoCode() { return coCode; }
    public void setCoCode(String coCode) { this.coCode = coCode; }

    public String getPoCode() { return poCode; }
    public void setPoCode(String poCode) { this.poCode = poCode; }

    public int getLevel() { return level; }
    public void setLevel(int level) { this.level = level; }
}
