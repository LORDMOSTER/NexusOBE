package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.Department;
import com.nandhatech.nexusobe.repository.DepartmentRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class DepartmentService {

    private final DepartmentRepository departmentRepository;

    public DepartmentService(DepartmentRepository departmentRepository) {
        this.departmentRepository = departmentRepository;
    }

    public List<Department> getAllDepartments() {
        return departmentRepository.findAll();
    }

    public Department createDepartment(Department department) {
        if (departmentRepository.existsById(department.getDepartmentCode())) {
            throw new RuntimeException("Department code already exists!");
        }
        return departmentRepository.save(department);
    }

    public void deleteDepartment(String departmentCode) {
        departmentRepository.deleteById(departmentCode);
    }

    public Department updateDepartmentName(String departmentCode, String newName) {
        Department department = departmentRepository.findById(departmentCode)
                .orElseThrow(() -> new RuntimeException("Department not found"));
        department.setDepartmentName(newName);
        return departmentRepository.save(department);
    }
}
