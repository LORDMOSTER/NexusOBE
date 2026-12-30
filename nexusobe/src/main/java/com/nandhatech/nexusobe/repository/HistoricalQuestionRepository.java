package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.HistoricalQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

@Repository
public interface HistoricalQuestionRepository extends JpaRepository<HistoricalQuestion, Long> {

    List<HistoricalQuestion> findByHistoricalExam_Id(Long examId);
    List<HistoricalQuestion> findByHistoricalExam_Course_CourseId(String courseId);
    long countByHistoricalExam_Course_CourseIdAndTagStatus(String courseId, String tagStatus);

    /**
     * Engine view: ALL ACTIVE questions for a course regardless of visibleFrom
     * (so ExamPlannerService, de-duplication, and avoid-lists skip even unpublished upcoming exams).
     */
    @Query("""
        SELECT q FROM HistoricalQuestion q
        JOIN FETCH q.historicalExam e
        WHERE e.course.courseId = :courseId
          AND (q.archiveStatus IS NULL OR q.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
          AND (e.archiveStatus IS NULL OR e.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
    """)
    List<HistoricalQuestion> findForEngineByCourse(@Param("courseId") String courseId);

    default List<HistoricalQuestion> findForEngine(String courseId) {
        return findForEngineByCourse(courseId);
    }

    /**
     * Human view: strictly visibleFrom <= now AND archiveStatus = ACTIVE.
     */
    @Query("""
        SELECT q FROM HistoricalQuestion q
        JOIN FETCH q.historicalExam e
        WHERE e.course.courseId = :courseId
          AND (q.archiveStatus IS NULL OR q.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
          AND (e.archiveStatus IS NULL OR e.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
          AND (COALESCE(q.visibleFrom, e.visibleFrom) IS NULL OR COALESCE(q.visibleFrom, e.visibleFrom) <= :now)
    """)
    List<HistoricalQuestion> findForHumanByCourse(@Param("courseId") String courseId, @Param("now") OffsetDateTime now);

    default List<HistoricalQuestion> findForHuman(String courseId) {
        return findForHumanByCourse(courseId, OffsetDateTime.now(ZoneId.of("Asia/Kolkata")));
    }

    @Query("""
        SELECT COUNT(q.id) FROM HistoricalQuestion q
        JOIN q.historicalExam e
        WHERE e.course.courseId = :courseId
          AND q.tagStatus = :tagStatus
          AND (q.archiveStatus IS NULL OR q.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
          AND (e.archiveStatus IS NULL OR e.archiveStatus = com.nandhatech.nexusobe.model.HistoricalExam$ArchiveStatus.ACTIVE)
          AND (COALESCE(q.visibleFrom, e.visibleFrom) IS NULL OR COALESCE(q.visibleFrom, e.visibleFrom) <= :now)
    """)
    long countVisibleByCourseAndTagStatus(@Param("courseId") String courseId,
                                        @Param("tagStatus") String tagStatus,
                                        @Param("now") OffsetDateTime now);
}
