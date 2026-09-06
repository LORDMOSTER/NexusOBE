package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.College;
import com.nandhatech.nexusobe.repository.CollegeRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CollegeService {

    private final CollegeRepository collegeRepository;

    public CollegeService(CollegeRepository collegeRepository) {
        this.collegeRepository = collegeRepository;
    }

    public List<College> getAllColleges() {
        return collegeRepository.findAll();
    }

    public College updateCollege(String collegeCode, College updatedData) {
        College college = collegeRepository.findById(collegeCode).orElseThrow(() -> new RuntimeException("College not found"));
        college.setCollegeName(updatedData.getCollegeName());
        return collegeRepository.save(college);
    }
}
