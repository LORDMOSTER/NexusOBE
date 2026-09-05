package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;

@Entity
@Table(name = "colleges")
public class College {

    @Id
    @Column(name = "college_code", length = 10, nullable = false, unique = true)
    private String collegeCode;

    @Column(name = "college_name", nullable = false)
    private String collegeName;

    public College() {}

    public College(String collegeCode, String collegeName) {
        this.collegeCode = collegeCode;
        this.collegeName = collegeName;
    }

    public String getCollegeCode() { return collegeCode; }
    public void setCollegeCode(String collegeCode) { this.collegeCode = collegeCode; }
    
    public String getCollegeName() { return collegeName; }
    public void setCollegeName(String collegeName) { this.collegeName = collegeName; }
}
