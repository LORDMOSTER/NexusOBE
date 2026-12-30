package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.ReviewComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReviewCommentRepository extends JpaRepository<ReviewComment, Long> {

    List<ReviewComment> findByExamIdOrderByCreatedAtAscIdAsc(Long examId);

    long countByExamIdAndResolvedFalse(Long examId);

    List<ReviewComment> findByExamIdAndResolvedFalse(Long examId);
}
