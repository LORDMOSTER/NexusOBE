package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.CourseAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CourseAllocationRepository extends JpaRepository<CourseAllocation, Long> {

    List<CourseAllocation> findByCourseIdAndActiveTrueOrderByAcademicYearDescSemesterDescFacultyIdAsc(String courseId);

    List<CourseAllocation> findByFacultyIdAndActiveTrueOrderByAcademicYearDescSemesterDescCourseIdAsc(String facultyId);

    Optional<CourseAllocation> findByCourseIdAndFacultyIdAndAcademicYearAndSemester(
            String courseId, String facultyId, String academicYear, String semester);

    boolean existsByCourseIdAndFacultyIdAndActiveTrue(String courseId, String facultyId);
}
