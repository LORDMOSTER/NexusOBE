package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.College;
import com.nandhatech.nexusobe.service.CollegeService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@CrossOrigin(origins = "http://localhost:5173")
@RestController
@RequestMapping("/api/college")
public class CollegeController {

    private final CollegeService collegeService;

    public CollegeController(CollegeService collegeService) {
        this.collegeService = collegeService;
    }

    @GetMapping("/all")
    public List<College> getAllColleges() {
        return collegeService.getAllColleges();
    }

    @PutMapping("/update/{collegeCode}")
    public College updateCollege(@PathVariable String collegeCode, @RequestBody College college) {
        return collegeService.updateCollege(collegeCode, college);
    }
}
