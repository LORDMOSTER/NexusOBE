package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.ExamEditLock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ExamEditLockRepository extends JpaRepository<ExamEditLock, Long> {
    void deleteByExamId(Long examId);
}
