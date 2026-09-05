package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;

@Entity
@Table(name = "faculties")
public class Faculty {

    // Primary Key: e.g., "7321CSE001"
    @Id
    @Column(name = "faculty_id", length = 30, nullable = false, unique = true)
    private String facultyId;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "email", nullable = false, unique = true)
    private String email;

    @Column(name = "college_code", length = 10, nullable = false)
    private String collegeCode;

    @Column(name = "department_code", length = 10, nullable = false)
    private String departmentCode;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    // Default constructor (required by JPA)
    public Faculty() {
    }

    // Parameterized constructor
    public Faculty(String facultyId, String fullName, String email, String collegeCode, String departmentCode, String passwordHash) {
        this.facultyId = facultyId;
        this.fullName = fullName;
        this.email = email;
        this.collegeCode = collegeCode;
        this.departmentCode = departmentCode;
        this.passwordHash = passwordHash;
    }

    // Getters and Setters
    public String getFacultyId() {
        return facultyId;
    }

    public void setFacultyId(String facultyId) {
        this.facultyId = facultyId;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getCollegeCode() {
        return collegeCode;
    }

    public void setCollegeCode(String collegeCode) {
        this.collegeCode = collegeCode;
    }

    public String getDepartmentCode() {
        return departmentCode;
    }

    public void setDepartmentCode(String departmentCode) {
        this.departmentCode = departmentCode;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }
}
