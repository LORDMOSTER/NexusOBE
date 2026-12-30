package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.BankQuestion;
import com.nandhatech.nexusobe.model.BankQuestion.BankStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BankQuestionRepository extends JpaRepository<BankQuestion, Long>, JpaSpecificationExecutor<BankQuestion> {

    Optional<BankQuestion> findByCourseIdAndTextHash(String courseId, String textHash);

    List<BankQuestion> findByCourseIdAndStatusOrderByLastUsedAtAscUsedCountAscIdAsc(
            String courseId, BankStatus status);
}
