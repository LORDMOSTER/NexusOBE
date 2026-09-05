package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.service.FacultyService;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/faculty")
public class FacultyController {

    private final FacultyService facultyService;

    public FacultyController(FacultyService facultyService) {
        this.facultyService = facultyService;
    }

    @PostMapping("/add")
    public Faculty addFaculty(@RequestBody Faculty faculty) {
        return facultyService.createFaculty(faculty);
    }

    @GetMapping("/all")
    public List<Faculty> getAll() {
        return facultyService.getAllFaculties();
    }
}
