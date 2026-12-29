package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.repository.ExamRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

@Service
public class DraftCleanupService {

    private static final Logger logger = LoggerFactory.getLogger(DraftCleanupService.class);

    private final ExamRepository examRepository;

    @Value("${nexus.drafts.cleanup-days:1}")
    private int cleanupDays = 1;

    @Value("${app.timezone:Asia/Kolkata}")
    private String appTimezone = "Asia/Kolkata";

    @org.springframework.beans.factory.annotation.Autowired
    public DraftCleanupService(ExamRepository examRepository) {
        this.examRepository = examRepository;
    }

    public DraftCleanupService(ExamRepository examRepository, int cleanupDays, String appTimezone) {
        this.examRepository = examRepository;
        this.cleanupDays = cleanupDays;
        if (appTimezone != null && !appTimezone.isBlank()) {
            this.appTimezone = appTimezone;
        }
    }

    /**
     * Daily cleanup at 02:00 Asia/Kolkata: removes empty drafts (no generated slots and no course)
     * older than nexus.drafts.cleanup-days. Idempotent across repeated executions.
     */
    @Scheduled(cron = "0 0 2 * * *", zone = "Asia/Kolkata")
    @Transactional
    public int cleanupEmptyStaleDrafts() {
        ZoneId zone;
        try {
            zone = ZoneId.of(appTimezone != null && !appTimezone.isBlank() ? appTimezone.trim() : "Asia/Kolkata");
        } catch (Exception e) {
            zone = ZoneId.of("Asia/Kolkata");
        }
        LocalDateTime cutoff = LocalDateTime.now(zone).minusDays(Math.max(1, cleanupDays));

        List<Exam> candidates = examRepository.findAll();
        int removed = 0;
        for (Exam exam : candidates) {
            if (exam == null) continue;
            if (!"DRAFT".equalsIgnoreCase(exam.getStatus())) continue;

            LocalDateTime touched = exam.getUpdatedAt() != null ? exam.getUpdatedAt() : exam.getCreatedAt();
            if (touched == null || !touched.isBefore(cutoff)) continue;

            boolean noCourse = exam.getCourseId() == null || exam.getCourseId().isBlank();
            boolean noSlots = (exam.getHtmlContent() == null || !exam.getHtmlContent().toLowerCase(Locale.ROOT).contains("data-slot="))
                    && (exam.getPlanJson() == null || exam.getPlanJson().isBlank());

            if (noCourse && noSlots) {
                examRepository.delete(exam);
                removed++;
            }
        }
        logger.info("DraftCleanupService removed {} stale empty draft(s) older than {} day(s)", removed, Math.max(1, cleanupDays));
        return removed;
    }
}
