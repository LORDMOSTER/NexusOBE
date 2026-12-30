package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.Assessment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AssessmentRepository extends JpaRepository<Assessment, Long> {

    List<Assessment> findByCourseIdOrderByCreatedAtDescIdDesc(String courseId);

    List<Assessment> findByCourseIdAndSemesterIgnoreCaseOrderByCreatedAtDescIdDesc(String courseId, String semester);
}
