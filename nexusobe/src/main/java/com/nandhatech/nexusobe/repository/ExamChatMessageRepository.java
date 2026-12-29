package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.ExamChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface ExamChatMessageRepository extends JpaRepository<ExamChatMessage, Long> {
    List<ExamChatMessage> findTop50ByExam_IdOrderByCreatedAtDescIdDesc(Long examId);

    @Transactional
    void deleteByExam_Id(Long examId);
}
