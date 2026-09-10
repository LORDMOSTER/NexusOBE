package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.service.FacultyService;
import com.nandhatech.nexusobe.repository.QuestionRepository;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.dto.FacultyStatsDTO;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@CrossOrigin(origins = "http://localhost:5173")
@RestController
@RequestMapping("/api/faculty")
public class FacultyController {

    private final FacultyService facultyService;
    private final QuestionRepository questionRepository;
    private final ExamRepository examRepository;

    public FacultyController(FacultyService facultyService, QuestionRepository questionRepository, ExamRepository examRepository) {
        this.facultyService = facultyService;
        this.questionRepository = questionRepository;
        this.examRepository = examRepository;
    }

    @PostMapping("/login")
    public Faculty login(@RequestBody java.util.Map<String, String> credentials) {
        String facultyId = credentials.get("facultyId");
        String password = credentials.get("password");
        Faculty faculty = facultyService.authenticate(facultyId, password);
        if (faculty == null) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        return faculty;
    }

    public static class AddFacultyDTO {
        public String fullName;
        public String email;
        public String role;
        public com.nandhatech.nexusobe.model.College college;
        public com.nandhatech.nexusobe.model.Department department;
    }

    @PostMapping("/add")
    public Faculty addFaculty(@RequestBody AddFacultyDTO dto) {
        Faculty faculty = new Faculty();
        faculty.setFullName(dto.fullName);
        faculty.setEmail(dto.email);
        faculty.setRole(dto.role);
        faculty.setCollege(dto.college);
        faculty.setDepartment(dto.department);
        return facultyService.createFaculty(faculty);
    }

    @GetMapping("/all")
    public List<Faculty> getAll() {
        return facultyService.getAllFaculties();
    }

    @PutMapping("/updateRole/{facultyId}")
    public Faculty updateRole(@PathVariable String facultyId, @RequestBody java.util.Map<String, String> payload) {
        return facultyService.updateRole(facultyId, payload.get("role"));
    }

    @PutMapping("/update/{facultyId}")
    public Faculty updateFaculty(@PathVariable String facultyId, @RequestBody java.util.Map<String, String> payload) {
        return facultyService.updateFaculty(facultyId, payload.get("fullName"), payload.get("email"));
    }

    @PutMapping("/resetPassword/{facultyId}")
    public Faculty resetPassword(@PathVariable String facultyId) {
        return facultyService.resetPassword(facultyId);
    }

    @DeleteMapping("/delete/{facultyId}")
    public void deleteFaculty(@PathVariable String facultyId) {
        facultyService.deleteFaculty(facultyId);
    }

    @PutMapping("/{id}/transfer")
    public Faculty transferDepartment(@PathVariable Long id, @RequestParam String newDeptCode) {
        return facultyService.transferDepartment(id, newDeptCode);
    }

    @GetMapping("/{id}/stats")
    public FacultyStatsDTO getStats(@PathVariable Long id) {
        long questionsCount = questionRepository.countByFaculty_Id(id);
        long examsCount = examRepository.countByFaculty_Id(id);
        return new FacultyStatsDTO(0, questionsCount, examsCount);
    }
}
