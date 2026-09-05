package com.nandhatech.nexusobe.model;

import jakarta.persistence.*;

@Entity
@Table(name = "departments")
public class Department {

    @Id
    @Column(name = "department_code", length = 10, nullable = false, unique = true)
    private String departmentCode;

    @Column(name = "department_name", nullable = false)
    private String departmentName;

    @ManyToOne
    @JoinColumn(name = "college_code", nullable = false)
    private College college;

    public Department() {}

    public Department(String departmentCode, String departmentName, College college) {
        this.departmentCode = departmentCode;
        this.departmentName = departmentName;
        this.college = college;
    }

    public String getDepartmentCode() { return departmentCode; }
    public void setDepartmentCode(String departmentCode) { this.departmentCode = departmentCode; }

    public String getDepartmentName() { return departmentName; }
    public void setDepartmentName(String departmentName) { this.departmentName = departmentName; }

    public College getCollege() { return college; }
    public void setCollege(College college) { this.college = college; }
}
