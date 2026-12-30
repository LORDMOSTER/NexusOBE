package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(
    name = "course_allocations",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_course_allocation_unique",
        columnNames = {"course_id", "faculty_id", "academic_year", "semester"}
    ),
    indexes = {
        @Index(name = "idx_course_alloc_faculty_active", columnList = "faculty_id, active"),
        @Index(name = "idx_course_alloc_course_active", columnList = "course_id, active")
    }
)
public class CourseAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "course_id", length = 20, nullable = false)
    private String courseId;

    @Column(name = "faculty_id", length = 30, nullable = false)
    private String facultyId;

    @Column(name = "academic_year", length = 20, nullable = false)
    private String academicYear;

    @Column(name = "semester", length = 40, nullable = false)
    private String semester;

    @Column(name = "assigned_by", length = 30, nullable = false)
    private String assignedBy;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public CourseAllocation() {
        this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCourseId() { return courseId; }
    public void setCourseId(String courseId) { this.courseId = courseId; }

    public String getFacultyId() { return facultyId; }
    public void setFacultyId(String facultyId) { this.facultyId = facultyId; }

    public String getAcademicYear() { return academicYear; }
    public void setAcademicYear(String academicYear) { this.academicYear = academicYear; }

    public String getSemester() { return semester; }
    public void setSemester(String semester) { this.semester = semester; }

    public String getAssignedBy() { return assignedBy; }
    public void setAssignedBy(String assignedBy) { this.assignedBy = assignedBy; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
