package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.PaperRequest;
import com.nandhatech.nexusobe.model.PaperRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaperRequestRepository extends JpaRepository<PaperRequest, Long> {

    List<PaperRequest> findByAssigneeIdOrderByUpdatedAtDesc(String assigneeId);

    List<PaperRequest> findByAssigneeIdAndStatusOrderByUpdatedAtDesc(String assigneeId, PaperRequestStatus status);

    List<PaperRequest> findByRequestedByOrderByUpdatedAtDesc(String requestedBy);

    List<PaperRequest> findByRequestedByAndStatusOrderByUpdatedAtDesc(String requestedBy, PaperRequestStatus status);

    List<PaperRequest> findByDepartmentCodeIgnoreCaseOrderByUpdatedAtDesc(String departmentCode);

    List<PaperRequest> findByDepartmentCodeIgnoreCaseAndStatusOrderByUpdatedAtDesc(
            String departmentCode, PaperRequestStatus status);

    boolean existsByCourseIdAndExamTypeAndExamDateAndStatusIn(
            String courseId, String examType, LocalDate examDate, Collection<PaperRequestStatus> statuses);

    Optional<PaperRequest> findByLinkedExamId(Long linkedExamId);

    List<PaperRequest> findByAssigneeIdAndStatusInOrderByDueDateAsc(
            String assigneeId, Collection<PaperRequestStatus> statuses);

    List<PaperRequest> findByRequestedByAndStatusInOrderByUpdatedAtDesc(
            String requestedBy, Collection<PaperRequestStatus> statuses);
}
