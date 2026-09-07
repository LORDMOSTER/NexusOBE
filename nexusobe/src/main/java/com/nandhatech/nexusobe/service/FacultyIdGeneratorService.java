package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.repository.FacultyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class FacultyIdGeneratorService {

    @Autowired
    private FacultyRepository facultyRepository;

    public synchronized String generateNextFacultyId(String collegeCode, String deptCode, String deptAbbreviation) {
        // 1. Call facultyRepository
        List<String> existingIds = facultyRepository.findFacultyIdsByCollegeAndDept(collegeCode, deptCode);

        // 2. Extract numeric suffix (last 3 digits) and sort
        List<Integer> suffixes = existingIds.stream()
                .filter(id -> id != null && id.length() >= 3)
                .map(id -> {
                    try {
                        return Integer.parseInt(id.substring(id.length() - 3));
                    } catch (NumberFormatException e) {
                        return -1;
                    }
                })
                .filter(num -> num >= 1)
                .sorted()
                .collect(Collectors.toList());

        // 3. Loop from i = 1 upwards to find missing integer
        int nextId = 1;
        for (Integer suffix : suffixes) {
            if (suffix == nextId) {
                nextId++;
            } else if (suffix > nextId) {
                break;
            }
        }

        // 4. Format with zero-padding
        String formattedNumber = String.format("%03d", nextId);

        // 5. Return assembled ID
        return collegeCode + deptAbbreviation + formattedNumber;
    }
}
