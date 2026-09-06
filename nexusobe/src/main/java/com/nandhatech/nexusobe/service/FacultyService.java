package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class FacultyService {

    private final FacultyRepository facultyRepository;

    public FacultyService(FacultyRepository facultyRepository) {
        this.facultyRepository = facultyRepository;
    }

    public Faculty createFaculty(Faculty faculty) {
        return facultyRepository.save(faculty);
    }

    public List<Faculty> getAllFaculties() {
        return facultyRepository.findAll();
    }

    public Faculty authenticate(String facultyId, String password) {
        Faculty faculty = facultyRepository.findById(facultyId).orElse(null);
        if (faculty != null && faculty.getPasswordHash().equals(password)) {
            return faculty;
        }
        return null;
    }
}
