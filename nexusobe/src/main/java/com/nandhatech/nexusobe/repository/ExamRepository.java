package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.Exam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ExamRepository extends JpaRepository<Exam, Long> {
    long countByFaculty_Id(Long facultyId);
    List<Exam> findByFaculty_IdOrderByUpdatedAtDesc(Long facultyId);
    List<Exam> findAllByOrderByUpdatedAtDesc();
    List<Exam> findAllByOrderByCreatedAtAscIdAsc();
    List<Exam> findByPaperCodeStartingWith(String prefix);
    boolean existsByPaperCode(String paperCode);
    List<Exam> findByFaculty_IdAndPaperCodeContainingIgnoreCaseOrderByUpdatedAtDesc(Long facultyId, String paperCode);
}
