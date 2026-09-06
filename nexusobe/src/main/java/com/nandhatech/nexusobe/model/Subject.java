package com.nandhatech.nexusobe.model;
import jakarta.persistence.*;

@Entity
@Table(name="subjects")
public class Subject {
    @Id
    @Column(name="subject_code", length=20, nullable=false, unique=true)
    private String subjectCode;

    @Column(name="subject_name", nullable=false)
    private String subjectName;

    @ManyToOne
    @JoinColumn(name="department_code", nullable=false)
    private Department department;

    public Subject() {}

    public Subject(String subjectCode, String subjectName, Department department) {
        this.subjectCode = subjectCode;
        this.subjectName = subjectName;
        this.department = department;
    }

    public String getSubjectCode() { return subjectCode; }
    public void setSubjectCode(String subjectCode) { this.subjectCode = subjectCode; }
    public String getSubjectName() { return subjectName; }
    public void setSubjectName(String subjectName) { this.subjectName = subjectName; }
    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }
}
