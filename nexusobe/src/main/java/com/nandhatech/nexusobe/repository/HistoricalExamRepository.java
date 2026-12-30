package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.HistoricalExam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

@Repository
public interface HistoricalExamRepository extends JpaRepository<HistoricalExam, Long> {

    interface CourseReadinessGroupedRow {
        String getCourseId();
        Long getExamId();
        OffsetDateTime getVisibleFrom();
        String getTagStatus();
        Boolean getNeedsReview();
        Long getQuestionCount();
    }

    List<HistoricalExam> findByCourse_CourseIdOrderByExamYearDescExamMonthDesc(String courseId);

    Optional<HistoricalExam> findBySourceExamId(Long sourceExamId);

    /**
     * All ACTIVE exams for a course (both visible and locked), excluding WITHDRAWN.
     */
    @Query("""
        SELECT e FROM HistoricalExam e
        WHERE e.course.courseId = :courseId
          AND (e.archiveStatus IS NULL OR e.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
        ORDER BY e.examYear DESC, e.examMonth DESC, e.id DESC
    """)
    List<HistoricalExam> findActiveByCourseOrdered(@Param("courseId") String courseId);

    /**
     * Human view: only ACTIVE exams whose visibleFrom <= now.
     */
    @Query("""
        SELECT e FROM HistoricalExam e
        WHERE e.course.courseId = :courseId
          AND (e.archiveStatus IS NULL OR e.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
          AND (e.visibleFrom IS NULL OR e.visibleFrom <= :now)
        ORDER BY e.examYear DESC, e.examMonth DESC, e.id DESC
    """)
    List<HistoricalExam> findVisibleActiveByCourse(@Param("courseId") String courseId, @Param("now") OffsetDateTime now);

    default List<HistoricalExam> findForHumanByCourse(String courseId) {
        return findVisibleActiveByCourse(courseId, OffsetDateTime.now(ZoneId.of("Asia/Kolkata")));
    }

    /**
     * Single grouped count query computing paper visibility and question tag-status/review counts per course.
     */
    @Query("""
        SELECT e.course.courseId AS courseId,
               e.id AS examId,
               e.visibleFrom AS visibleFrom,
               q.tagStatus AS tagStatus,
               q.needsReview AS needsReview,
               COUNT(q.id) AS questionCount
        FROM HistoricalExam e
        LEFT JOIN e.questions q
          ON (q.archiveStatus IS NULL OR q.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
        WHERE e.course.courseId = :courseId
          AND (e.archiveStatus IS NULL OR e.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
        GROUP BY e.course.courseId, e.id, e.visibleFrom, q.tagStatus, q.needsReview
    """)
    List<CourseReadinessGroupedRow> findGroupedReadinessRowsByCourse(@Param("courseId") String courseId);

    /**
     * Single grouped count query across all courses for Curriculum readiness chips.
     */
    @Query("""
        SELECT e.course.courseId AS courseId,
               e.id AS examId,
               e.visibleFrom AS visibleFrom,
               q.tagStatus AS tagStatus,
               q.needsReview AS needsReview,
               COUNT(q.id) AS questionCount
        FROM HistoricalExam e
        LEFT JOIN e.questions q
          ON (q.archiveStatus IS NULL OR q.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
        WHERE (e.archiveStatus IS NULL OR e.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
        GROUP BY e.course.courseId, e.id, e.visibleFrom, q.tagStatus, q.needsReview
    """)
    List<CourseReadinessGroupedRow> findGroupedReadinessRowsAllCourses();
}
