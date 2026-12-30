package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.config.ArchiveProperties;
import com.nandhatech.nexusobe.repository.HistoricalExamRepository;
import com.nandhatech.nexusobe.repository.HistoricalExamRepository.CourseReadinessGroupedRow;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

/**
 * Computes Archive Readiness per course using ONE grouped count query and
 * configurable thresholds in `nexus.archive.readiness`.
 */
@Service
public class ArchiveReadinessService {

    public static class ReadinessSummary {
        public String courseId;
        public long papersVisible;
        public long papersLocked;
        public long questionsTotal;
        public long confirmed;
        public long pending;
        public long flagged;
        public double percentConfirmed;
        public String level; // EMPTY | LOW | GOOD | READY
    }

    private final HistoricalExamRepository historicalExamRepository;
    private final ArchiveProperties archiveProperties;
    private final ZoneId zoneId = ZoneId.of("Asia/Kolkata");
    private Clock clock = Clock.systemUTC();

    @Autowired
    public ArchiveReadinessService(HistoricalExamRepository historicalExamRepository,
                                   ArchiveProperties archiveProperties) {
        this.historicalExamRepository = historicalExamRepository;
        this.archiveProperties = archiveProperties != null ? archiveProperties : new ArchiveProperties();
    }

    public ArchiveReadinessService(HistoricalExamRepository historicalExamRepository,
                                   ArchiveProperties archiveProperties,
                                   Clock clock) {
        this(historicalExamRepository, archiveProperties);
        if (clock != null) this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ReadinessSummary getReadinessForCourse(String courseId) {
        List<CourseReadinessGroupedRow> rows = historicalExamRepository.findGroupedReadinessRowsByCourse(courseId);
        return aggregateRows(courseId, rows);
    }

    @Transactional(readOnly = true)
    public Map<String, ReadinessSummary> getReadinessAllCourses() {
        List<CourseReadinessGroupedRow> rows = historicalExamRepository.findGroupedReadinessRowsAllCourses();
        Map<String, List<CourseReadinessGroupedRow>> byCourse = new LinkedHashMap<>();
        if (rows != null) {
            for (CourseReadinessGroupedRow r : rows) {
                if (r == null || r.getCourseId() == null) continue;
                byCourse.computeIfAbsent(r.getCourseId(), k -> new ArrayList<>()).add(r);
            }
        }
        Map<String, ReadinessSummary> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<CourseReadinessGroupedRow>> entry : byCourse.entrySet()) {
            out.put(entry.getKey(), aggregateRows(entry.getKey(), entry.getValue()));
        }
        return out;
    }

    public ReadinessSummary aggregateRows(String courseId, List<CourseReadinessGroupedRow> rows) {
        OffsetDateTime now = OffsetDateTime.now(clock.withZone(zoneId));
        Set<Long> visibleExamIds = new HashSet<>();
        Set<Long> lockedExamIds = new HashSet<>();
        long confirmed = 0;
        long pending = 0;
        long flagged = 0;

        if (rows != null) {
            for (CourseReadinessGroupedRow r : rows) {
                if (r == null || r.getExamId() == null) continue;
                boolean visible = r.getVisibleFrom() == null || !r.getVisibleFrom().isAfter(now);
                if (visible) {
                    visibleExamIds.add(r.getExamId());
                    long cnt = r.getQuestionCount() != null ? r.getQuestionCount() : 0L;
                    if (cnt > 0) {
                        if ("CONFIRMED".equalsIgnoreCase(r.getTagStatus())) {
                            confirmed += cnt;
                        } else {
                            pending += cnt;
                        }
                        if (Boolean.TRUE.equals(r.getNeedsReview())) {
                            flagged += cnt;
                        }
                    }
                } else {
                    // Never expose question counts from locked upcoming papers
                    lockedExamIds.add(r.getExamId());
                }
            }
        }

        ReadinessSummary summary = new ReadinessSummary();
        summary.courseId = courseId;
        summary.papersVisible = visibleExamIds.size();
        summary.papersLocked = lockedExamIds.size();
        summary.confirmed = confirmed;
        summary.pending = pending;
        summary.flagged = flagged;
        summary.questionsTotal = confirmed + pending;

        if (summary.questionsTotal > 0) {
            summary.percentConfirmed = Math.round((confirmed * 1000.0) / summary.questionsTotal) / 10.0;
        } else {
            summary.percentConfirmed = 0.0;
        }

        double lowThresh = archiveProperties.getReadiness().getLowThreshold();
        double readyThresh = archiveProperties.getReadiness().getReadyThreshold();

        if (summary.papersVisible == 0 && summary.papersLocked == 0) {
            summary.level = "EMPTY";
        } else if (summary.questionsTotal == 0 || summary.percentConfirmed < lowThresh) {
            summary.level = "LOW";
        } else if (summary.percentConfirmed >= readyThresh) {
            summary.level = "READY";
        } else {
            summary.level = "GOOD";
        }
        return summary;
    }
}
