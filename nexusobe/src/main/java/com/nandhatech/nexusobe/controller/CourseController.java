package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.College;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.repository.CollegeRepository;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.service.ArchiveReadinessService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

@CrossOrigin(origins = "http://localhost:5173")
@RestController
@RequestMapping("/api/courses")
public class CourseController {

    private final CourseRepository courseRepository;
    private final CollegeRepository collegeRepository;
    private final ArchiveReadinessService archiveReadinessService;

    @Autowired
    public CourseController(CourseRepository courseRepository,
                            CollegeRepository collegeRepository,
                            ArchiveReadinessService archiveReadinessService) {
        this.courseRepository = courseRepository;
        this.collegeRepository = collegeRepository;
        this.archiveReadinessService = archiveReadinessService;
    }

    public CourseController(CourseRepository courseRepository, CollegeRepository collegeRepository) {
        this(courseRepository, collegeRepository, null);
    }

    @PostMapping("/add")
    public ResponseEntity<?> addCourse(@RequestBody CourseRequest payload) {
        try {
            if (payload.getUnits() == null || payload.getUnits().size() != 5) {
                throw new IllegalArgumentException("A course must have exactly 5 units.");
            }

            College college = collegeRepository.findById(payload.getCollegeCode())
                    .orElseThrow(() -> new RuntimeException("College not found"));

            Course course = new Course(payload.getCourseId(), payload.getCourseName(), college);
            
            List<SyllabusUnit> units = new ArrayList<>();
            for (UnitRequest u : payload.getUnits()) {
                SyllabusUnit unit = new SyllabusUnit();
                unit.setUnitNumber(u.getUnitNumber());
                unit.setUnitTitle(u.getUnitTitle());
                unit.setContent(u.getContent());
                unit.setCourse(course);
                units.add(unit);
            }
            
            course.setSyllabusUnits(units);
            
            Course savedCourse = courseRepository.save(course);
            return ResponseEntity.ok(savedCourse);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error adding course: " + e.getMessage());
        }
    }
    @GetMapping("/all")
    public ResponseEntity<List<Course>> getAllCourses() {
        return ResponseEntity.ok(courseRepository.findAll());
    }

    @GetMapping("/archive/readiness")
    public ResponseEntity<?> getAllArchiveReadiness() {
        if (archiveReadinessService == null) {
            return ResponseEntity.ok(java.util.Collections.emptyMap());
        }
        return ResponseEntity.ok(archiveReadinessService.getReadinessAllCourses());
    }

    @GetMapping("/{courseId}/archive/readiness")
    public ResponseEntity<?> getCourseArchiveReadiness(@PathVariable String courseId) {
        if (!courseRepository.existsById(courseId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(java.util.Map.of("error", "Course not found"));
        }
        return ResponseEntity.ok(archiveReadinessService.getReadinessForCourse(courseId));
    }

    @GetMapping("/{courseId}")
    public ResponseEntity<?> getCourse(@PathVariable String courseId) {
        return courseRepository.findById(courseId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body("Course not found"));
    }

    @PutMapping("/update/{courseId}")
    public ResponseEntity<?> updateCourse(@PathVariable String courseId, @RequestBody CourseRequest payload) {
        try {
            if (payload.getUnits() == null || payload.getUnits().size() != 5) {
                throw new IllegalArgumentException("A course must have exactly 5 units.");
            }

            Course course = courseRepository.findById(courseId)
                    .orElseThrow(() -> new RuntimeException("Course not found"));

            course.setCourseName(payload.getCourseName());

            course.getSyllabusUnits().clear();
            List<SyllabusUnit> newUnits = new ArrayList<>();
            for (UnitRequest u : payload.getUnits()) {
                SyllabusUnit unit = new SyllabusUnit();
                unit.setUnitNumber(u.getUnitNumber());
                unit.setUnitTitle(u.getUnitTitle());
                unit.setContent(u.getContent());
                unit.setCourse(course);
                newUnits.add(unit);
            }
            course.getSyllabusUnits().addAll(newUnits);

            Course updatedCourse = courseRepository.save(course);
            return ResponseEntity.ok(updatedCourse);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error updating course: " + e.getMessage());
        }
    }

    @DeleteMapping("/delete/{courseId}")
    public ResponseEntity<?> deleteCourse(@PathVariable String courseId) {
        try {
            if (!courseRepository.existsById(courseId)) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Course not found");
            }
            courseRepository.deleteById(courseId);
            return ResponseEntity.ok("Course deleted successfully");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error deleting course: " + e.getMessage());
        }
    }
    // DTO Classes
    public static class CourseRequest {
        private String courseId;
        private String courseName;
        private String collegeCode;
        private List<UnitRequest> units;

        public String getCourseId() { return courseId; }
        public void setCourseId(String courseId) { this.courseId = courseId; }

        public String getCourseName() { return courseName; }
        public void setCourseName(String courseName) { this.courseName = courseName; }

        public String getCollegeCode() { return collegeCode; }
        public void setCollegeCode(String collegeCode) { this.collegeCode = collegeCode; }

        public List<UnitRequest> getUnits() { return units; }
        public void setUnits(List<UnitRequest> units) { this.units = units; }
    }

    public static class UnitRequest {
        private Integer unitNumber;
        private String unitTitle;
        private String content;

        public Integer getUnitNumber() { return unitNumber; }
        public void setUnitNumber(Integer unitNumber) { this.unitNumber = unitNumber; }

        public String getUnitTitle() { return unitTitle; }
        public void setUnitTitle(String unitTitle) { this.unitTitle = unitTitle; }

        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
    }
}
