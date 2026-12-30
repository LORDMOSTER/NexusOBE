package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.ExamSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ExamSnapshotRepository extends JpaRepository<ExamSnapshot, Long> {

    List<ExamSnapshot> findByExamIdOrderByVersionNoDesc(Long examId);

    Optional<ExamSnapshot> findByExamIdAndVersionNo(Long examId, int versionNo);

    Optional<ExamSnapshot> findTopByExamIdOrderByVersionNoDesc(Long examId);
}
