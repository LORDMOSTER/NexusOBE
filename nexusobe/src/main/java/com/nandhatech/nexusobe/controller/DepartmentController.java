package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.Department;
import com.nandhatech.nexusobe.service.DepartmentService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@CrossOrigin(origins = "http://localhost:5173")
@RestController
@RequestMapping("/api/department")
public class DepartmentController {

    private final DepartmentService departmentService;

    public DepartmentController(DepartmentService departmentService) {
        this.departmentService = departmentService;
    }

    @GetMapping("/all")
    public List<Department> getAllDepartments() {
        return departmentService.getAllDepartments();
    }

    @PostMapping("/add")
    public Department addDepartment(@RequestBody Department department) {
        return departmentService.createDepartment(department);
    }

    @DeleteMapping("/delete/{departmentCode}")
    public void deleteDepartment(@PathVariable String departmentCode) {
        departmentService.deleteDepartment(departmentCode);
    }

    @PutMapping("/update/{departmentCode}")
    public Department updateDepartment(@PathVariable String departmentCode, @RequestBody java.util.Map<String, String> payload) {
        return departmentService.updateDepartmentName(departmentCode, payload.get("departmentName"));
    }
}
