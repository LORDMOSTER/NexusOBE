package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.Exam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ExamRepository extends JpaRepository<Exam, Long> {
    long countByFaculty_Id(Long facultyId);
    List<Exam> findByFaculty_IdOrderByUpdatedAtDesc(Long facultyId);
}
