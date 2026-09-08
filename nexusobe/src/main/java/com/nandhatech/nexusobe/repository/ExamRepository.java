package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.Exam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ExamRepository extends JpaRepository<Exam, Long> {
    long countByFaculty_Id(Long facultyId);
}
