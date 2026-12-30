package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.VaultAccessLog;
import com.nandhatech.nexusobe.model.VaultAction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface VaultAccessLogRepository extends JpaRepository<VaultAccessLog, Long> {

    @Query("""
        SELECT l FROM VaultAccessLog l
        WHERE (:examId IS NULL OR l.examId = :examId)
          AND (:action IS NULL OR l.action = :action)
          AND (:success IS NULL OR l.success = :success)
          AND (:q = '' OR LOWER(COALESCE(l.paperCode, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                       OR LOWER(COALESCE(l.courseId, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                       OR LOWER(COALESCE(l.facultyId, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                       OR LOWER(COALESCE(l.userName, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                       OR LOWER(COALESCE(l.reasonText, '')) LIKE LOWER(CONCAT('%', :q, '%')))
        ORDER BY l.occurredAt DESC, l.id DESC
    """)
    Page<VaultAccessLog> searchLogs(
            @Param("examId") Long examId,
            @Param("action") VaultAction action,
            @Param("success") Boolean success,
            @Param("q") String q,
            Pageable pageable);
}
