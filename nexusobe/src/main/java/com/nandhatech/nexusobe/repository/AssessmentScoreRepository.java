package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.AssessmentScore;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface AssessmentScoreRepository extends JpaRepository<AssessmentScore, Long> {

    List<AssessmentScore> findByAssessmentIdOrderByIdAsc(Long assessmentId);

    List<AssessmentScore> findByAssessmentIdIn(Collection<Long> assessmentIds);

    long countByAssessmentId(Long assessmentId);

    void deleteByAssessmentId(Long assessmentId);
}
