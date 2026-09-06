package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.service.FacultyService;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@CrossOrigin(origins = "http://localhost:5173")
@RestController
@RequestMapping("/api/faculty")
public class FacultyController {

    private final FacultyService facultyService;

    public FacultyController(FacultyService facultyService) {
        this.facultyService = facultyService;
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

    @PostMapping("/add")
    public Faculty addFaculty(@RequestBody Faculty faculty) {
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

    @PutMapping("/resetPassword/{facultyId}")
    public Faculty resetPassword(@PathVariable String facultyId) {
        return facultyService.resetPassword(facultyId);
    }

    @DeleteMapping("/delete/{facultyId}")
    public void deleteFaculty(@PathVariable String facultyId) {
        facultyService.deleteFaculty(facultyId);
    }
}
