package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.config.ArchiveProperties;
import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.repository.ExamRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Optional startup backfill runner guarded by `nexus.archive.backfill-completed=false` (default off).
 * Archives already-COMPLETED exams idempotently into the historical archive.
 */
@Component
@ConditionalOnProperty(name = "nexus.archive.backfill-completed", havingValue = "true")
public class ArchiveCompletedBackfillRunner implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(ArchiveCompletedBackfillRunner.class);

    private final ExamRepository examRepository;
    private final ArchiveIngestionService archiveIngestionService;
    private final ArchiveProperties archiveProperties;

    public ArchiveCompletedBackfillRunner(ExamRepository examRepository,
                                          ArchiveIngestionService archiveIngestionService,
                                          ArchiveProperties archiveProperties) {
        this.examRepository = examRepository;
        this.archiveIngestionService = archiveIngestionService;
        this.archiveProperties = archiveProperties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (archiveProperties != null && !archiveProperties.isBackfillCompleted()) {
            return;
        }
        List<Exam> completed = examRepository.findByStatusIgnoreCase("COMPLETED");
        int count = 0;
        for (Exam exam : completed) {
            try {
                if (archiveIngestionService.archive(exam) != null) {
                    count++;
                }
            } catch (Exception e) {
                logger.warn("Backfill archive skipped for exam {}: {}", exam.getId(), e.getMessage());
            }
        }
        logger.info("ArchiveCompletedBackfillRunner processed {} completed exam(s).", count);
    }
}
