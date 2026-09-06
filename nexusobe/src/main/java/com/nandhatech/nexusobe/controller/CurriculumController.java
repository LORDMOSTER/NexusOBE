package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.Subject;
import com.nandhatech.nexusobe.model.Syllabus;
import com.nandhatech.nexusobe.repository.SubjectRepository;
import com.nandhatech.nexusobe.repository.SyllabusRepository;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@CrossOrigin(origins = "http://localhost:5173")
@RestController
@RequestMapping("/api/curriculum")
public class CurriculumController {

    private final SubjectRepository subjectRepository;
    private final SyllabusRepository syllabusRepository;

    public CurriculumController(SubjectRepository subjectRepository, SyllabusRepository syllabusRepository) {
        this.subjectRepository = subjectRepository;
        this.syllabusRepository = syllabusRepository;
    }

    @PostMapping("/subject/add")
    public Subject addSubject(@RequestBody Subject subject) {
        return subjectRepository.save(subject);
    }

    @GetMapping("/subject/all")
    public List<Subject> getAllSubjects() {
        return subjectRepository.findAll();
    }

    @PostMapping("/syllabus/add")
    public Syllabus addSyllabus(@RequestBody Syllabus syllabus) {
        return syllabusRepository.save(syllabus);
    }
}
