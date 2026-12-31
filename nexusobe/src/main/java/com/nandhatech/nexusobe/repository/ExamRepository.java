package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.PaperLanguage;
import com.nandhatech.nexusobe.model.VaultState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

@Repository
public interface ExamRepository extends JpaRepository<Exam, Long> {

    interface FacultyDashboardExamRow {
        Long getId();
        String getPaperCode();
        String getTitle();
        String getCourseId();
        String getCourseName();
        LocalDate getExamDate();
        String getSession();
        String getStatus();
        String getStage();
        Boolean getNeedsReview();
        String getHtmlContent();
        String getPlanJson();
        PaperLanguage getPaperLanguage();
        VaultState getVaultState();
        OffsetDateTime getReleaseAt();
        LocalDateTime getCreatedAt();
        LocalDateTime getUpdatedAt();
    }

    @Query("""
        SELECT e.id AS id,
               e.paperCode AS paperCode,
               e.title AS title,
               e.courseId AS courseId,
               c.courseName AS courseName,
               e.examDate AS examDate,
               e.session AS session,
               e.status AS status,
               e.stage AS stage,
               e.needsReview AS needsReview,
               e.htmlContent AS htmlContent,
               e.planJson AS planJson,
               e.paperLanguage AS paperLanguage,
               e.vaultState AS vaultState,
               e.releaseAt AS releaseAt,
               e.createdAt AS createdAt,
               e.updatedAt AS updatedAt
        FROM Exam e
        LEFT JOIN Course c ON c.courseId = e.courseId
        WHERE e.faculty.id = :facultyId
        ORDER BY COALESCE(e.updatedAt, e.createdAt) DESC, e.id DESC
    """)
    List<FacultyDashboardExamRow> findFacultyDashboardRows(@Param("facultyId") Long facultyId);

    long countByFaculty_Id(Long facultyId);
    List<Exam> findByFaculty_IdOrderByUpdatedAtDesc(Long facultyId);
    List<Exam> findByCourseIdOrderByUpdatedAtDesc(String courseId);
    List<Exam> findAllByOrderByUpdatedAtDesc();
    List<Exam> findAllByOrderByCreatedAtAscIdAsc();
    List<Exam> findByPaperCodeStartingWith(String prefix);
    boolean existsByPaperCode(String paperCode);
    List<Exam> findByStatusIgnoreCase(String status);
    List<Exam> findByVaultState(VaultState vaultState);
    List<Exam> findByFaculty_IdAndPaperCodeContainingIgnoreCaseOrderByUpdatedAtDesc(Long facultyId, String paperCode);

    @Modifying
    @Transactional
    @Query("UPDATE Exam e SET e.lockedByUserId = null, e.lockedByName = null, e.lockExpiresAt = null WHERE e.id = :examId AND e.lockedByUserId IS NOT NULL")
    int clearLegacyLockColumns(@Param("examId") Long examId);
}
