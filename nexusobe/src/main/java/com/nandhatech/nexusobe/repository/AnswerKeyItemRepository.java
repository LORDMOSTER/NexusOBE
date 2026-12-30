package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.AnswerKeyItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AnswerKeyItemRepository extends JpaRepository<AnswerKeyItem, Long> {

    List<AnswerKeyItem> findByExamIdOrderByIdAsc(Long examId);

    Optional<AnswerKeyItem> findByExamIdAndSlotId(Long examId, String slotId);

    void deleteByExamId(Long examId);
}
