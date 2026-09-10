package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class FacultyService {

    private final FacultyRepository facultyRepository;
    private final FacultyIdGeneratorService facultyIdGeneratorService;
    private final com.nandhatech.nexusobe.repository.DepartmentRepository departmentRepository;

    public FacultyService(FacultyRepository facultyRepository, FacultyIdGeneratorService facultyIdGeneratorService, com.nandhatech.nexusobe.repository.DepartmentRepository departmentRepository) {
        this.facultyRepository = facultyRepository;
        this.facultyIdGeneratorService = facultyIdGeneratorService;
        this.departmentRepository = departmentRepository;
    }

    public Faculty createFaculty(Faculty faculty) {
        String deptCode = faculty.getDepartment().getDepartmentCode();
        String deptAbbrev = switch (deptCode) {
            case "104" -> "CSE";
            case "103" -> "EEE";
            case "106" -> "ECE";
            case "107" -> "IT";
            case "105" -> "AID";
            case "108" -> "SNH";
            default -> deptCode.length() > 3 ? deptCode.substring(0, 3).toUpperCase() : deptCode.toUpperCase();
        };
        
        String newId = facultyIdGeneratorService.generateNextFacultyId(
            faculty.getCollege().getCollegeCode(), 
            deptCode, 
            deptAbbrev
        );
        faculty.setFacultyId(newId);
        faculty.setPasswordHash(deptCode + newId);
        return facultyRepository.save(faculty);
    }

    public List<Faculty> getAllFaculties() {
        return facultyRepository.findAll();
    }

    public Faculty authenticate(String facultyId, String password) {
        Faculty faculty = facultyRepository.findByFacultyId(facultyId).orElse(null);
        if (faculty != null && faculty.getPasswordHash().equals(password)) {
            return faculty;
        }
        return null;
    }

    public Faculty updateRole(String facultyId, String role) {
        Faculty faculty = facultyRepository.findByFacultyId(facultyId).orElseThrow(() -> new RuntimeException("Faculty not found"));
        faculty.setRole(role);
        return facultyRepository.save(faculty);
    }

    public Faculty updateFaculty(String facultyId, String fullName, String email) {
        Faculty faculty = facultyRepository.findByFacultyId(facultyId).orElseThrow(() -> new RuntimeException("Faculty not found"));
        if (fullName != null && !fullName.trim().isEmpty()) {
            faculty.setFullName(fullName);
        }
        if (email != null && !email.trim().isEmpty()) {
            faculty.setEmail(email);
        }
        return facultyRepository.save(faculty);
    }

    public Faculty resetPassword(String facultyId) {
        Faculty faculty = facultyRepository.findByFacultyId(facultyId).orElseThrow(() -> new RuntimeException("Faculty not found"));
        String defaultPassword = faculty.getDepartment().getDepartmentCode() + facultyId;
        faculty.setPasswordHash(defaultPassword);
        return facultyRepository.save(faculty);
    }

    public void deleteFaculty(String facultyId) {
        Faculty faculty = facultyRepository.findByFacultyId(facultyId).orElseThrow(() -> new RuntimeException("Faculty not found"));
        facultyRepository.delete(faculty);
    }

    public Faculty transferDepartment(Long id, String newDeptCode) {
        Faculty faculty = facultyRepository.findById(id).orElseThrow(() -> new RuntimeException("Faculty not found"));
        com.nandhatech.nexusobe.model.Department newDept = departmentRepository.findById(newDeptCode).orElseThrow(() -> new RuntimeException("Department not found"));
        
        faculty.setDepartment(newDept);
        String deptAbbrev = newDeptCode.length() > 3 ? newDeptCode.substring(0, 3).toUpperCase() : newDeptCode.toUpperCase();
        String newId = facultyIdGeneratorService.generateNextFacultyId(
            faculty.getCollege().getCollegeCode(), 
            newDeptCode, 
            deptAbbrev
        );
        faculty.setFacultyId(newId);
        faculty.setPasswordHash(newDeptCode + newId);
        return facultyRepository.save(faculty);
    }
}
