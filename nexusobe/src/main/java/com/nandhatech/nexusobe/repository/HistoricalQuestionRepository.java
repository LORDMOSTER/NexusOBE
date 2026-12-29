package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.HistoricalQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface HistoricalQuestionRepository extends JpaRepository<HistoricalQuestion, Long> {
    List<HistoricalQuestion> findByHistoricalExam_Id(Long examId);
    List<HistoricalQuestion> findByHistoricalExam_Course_CourseId(String courseId);
    long countByHistoricalExam_Course_CourseIdAndTagStatus(String courseId, String tagStatus);
}
