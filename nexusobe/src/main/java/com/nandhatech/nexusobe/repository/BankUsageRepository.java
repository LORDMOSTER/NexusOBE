package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.BankUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface BankUsageRepository extends JpaRepository<BankUsage, Long> {

    boolean existsByBankQuestionIdAndExamId(Long bankQuestionId, Long examId);

    List<BankUsage> findByExamId(Long examId);

    List<BankUsage> findByCourseIdAndExamTypeOrderByUsedAtDescIdDesc(String courseId, String examType);

    List<BankUsage> findByCourseIdOrderByUsedAtDescIdDesc(String courseId);

    List<BankUsage> findByCourseIdAndExamIdIn(String courseId, Collection<Long> examIds);
}
