package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.HistoricalExam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface HistoricalExamRepository extends JpaRepository<HistoricalExam, Long> {
    List<HistoricalExam> findByCourse_CourseIdOrderByExamYearDescExamMonthDesc(String courseId);
}
