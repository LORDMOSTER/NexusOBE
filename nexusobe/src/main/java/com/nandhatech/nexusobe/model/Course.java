package com.nandhatech.nexusobe.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import java.util.List;

@Entity
@Table(name = "courses")
public class Course {

    @Id
    @Column(name = "course_id", length = 20, nullable = false, unique = true)
    private String courseId;

    @Column(name = "course_name", nullable = false)
    private String courseName;

    @ManyToOne
    @JoinColumn(name = "college_code", nullable = false)
    private College college;

    @Column(name = "part_a_max_bloom_level", length = 8)
    private String partAMaxBloomLevel = "K2";

    @Column(name = "figure_policy", length = 32)
    private String figurePolicy = "ALLOW";

    @Column(name = "figure_max_per_paper")
    private Integer figureMaxPerPaper;

    @OneToMany(mappedBy = "course", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JsonIgnoreProperties("course")
    private List<SyllabusUnit> syllabusUnits;

    public Course() {}

    public Course(String courseId, String courseName, College college) {
        this.courseId = courseId;
        this.courseName = courseName;
        this.college = college;
    }

    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }

    public String getCourseName() { return courseName; }
    public void setCourseName(String courseName) { this.courseName = courseName; }

    public College getCollege() { return college; }
    public void setCollege(College college) { this.college = college; }

    public List<SyllabusUnit> getSyllabusUnits() { return syllabusUnits; }
    public void setSyllabusUnits(List<SyllabusUnit> syllabusUnits) { this.syllabusUnits = syllabusUnits; }

    public String getPartAMaxBloomLevel() { return partAMaxBloomLevel != null ? partAMaxBloomLevel : "K2"; }
    public void setPartAMaxBloomLevel(String partAMaxBloomLevel) { this.partAMaxBloomLevel = partAMaxBloomLevel; }

    public String getFigurePolicy() { return figurePolicy != null ? figurePolicy : "ALLOW"; }
    public void setFigurePolicy(String figurePolicy) { this.figurePolicy = figurePolicy; }

    public Integer getFigureMaxPerPaper() { return figureMaxPerPaper; }
    public void setFigureMaxPerPaper(Integer figureMaxPerPaper) { this.figureMaxPerPaper = figureMaxPerPaper; }
}
