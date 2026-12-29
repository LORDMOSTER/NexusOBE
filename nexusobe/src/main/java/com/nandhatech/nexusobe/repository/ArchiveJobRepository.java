package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.ArchiveJob;
import com.nandhatech.nexusobe.model.ArchiveJob.ArchiveJobStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface ArchiveJobRepository extends JpaRepository<ArchiveJob, Long> {
    Page<ArchiveJob> findByCreatedByOrderByUpdatedAtDesc(String createdBy, Pageable pageable);
    Page<ArchiveJob> findAllByOrderByUpdatedAtDesc(Pageable pageable);
    Page<ArchiveJob> findByCreatedByAndStatusInOrderByUpdatedAtDesc(String createdBy, Collection<ArchiveJobStatus> statuses, Pageable pageable);
    Page<ArchiveJob> findAllByStatusInOrderByUpdatedAtDesc(Collection<ArchiveJobStatus> statuses, Pageable pageable);
    List<ArchiveJob> findByStatusIn(Collection<ArchiveJobStatus> statuses);
    List<ArchiveJob> findByCreatedByAndStatusIn(String createdBy, Collection<ArchiveJobStatus> statuses);
    List<ArchiveJob> findByExamId(Long examId);
}
