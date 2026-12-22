package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

@Service
public class ExamGenerationJobService {

    private static final Logger logger = LoggerFactory.getLogger(ExamGenerationJobService.class);

    public static class ExamGenerationJob {
        public String jobId;
        public Long examId;
        public String paperCode;
        public java.time.LocalDate examDate;
        public String session;
        public String status = "RUNNING"; // RUNNING | COMPLETED | FAILED
        public int totalSlots;
        public int completedSlots;
        public ExamPlan plan;
        public List<GeneratedSlotResult> finishedSlots = new CopyOnWriteArrayList<>();
        public String html;
        public ComplianceReport complianceReport;
        public String error;
        public LocalDateTime createdAt = LocalDateTime.now();
        public LocalDateTime updatedAt = LocalDateTime.now();
    }

    private final Map<String, ExamGenerationJob> jobs = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final ExamPlannerService plannerService;
    private final ExamSlotGeneratorService slotGeneratorService;
    private final ExamTemplateBuilder templateBuilder;
    private final ComplianceReportService complianceReportService;
    private final HistoricalQuestionRepository historicalQuestionRepository;
    private final ExamRepository examRepository;

    @Value("${exam.duplicate.threshold:0.82}")
    private double duplicateThreshold;

    public ExamGenerationJobService(ExamPlannerService plannerService,
                                    ExamSlotGeneratorService slotGeneratorService,
                                    ExamTemplateBuilder templateBuilder,
                                    ComplianceReportService complianceReportService,
                                    HistoricalQuestionRepository historicalQuestionRepository,
                                    ExamRepository examRepository) {
        this.plannerService = plannerService;
        this.slotGeneratorService = slotGeneratorService;
        this.templateBuilder = templateBuilder;
        this.complianceReportService = complianceReportService;
        this.historicalQuestionRepository = historicalQuestionRepository;
        this.examRepository = examRepository;
    }

    public ExamGenerationJob startPaperJob(Course course,
                                           String examType,
                                           int pattern,
                                           String modelOverride,
                                           Long examId) {
        return startPaperJob(course, examType, pattern, modelOverride, examId, null, null, null);
    }

    public ExamGenerationJob startPaperJob(Course course,
                                           String examType,
                                           int pattern,
                                           String modelOverride,
                                           Long examId,
                                           String paperCode,
                                           java.time.LocalDate examDate,
                                           String session) {
        ExamPlan plan = plannerService.buildPlan(course, examType, pattern);
        List<HistoricalQuestion> archive = (course != null && course.getCourseId() != null)
                ? historicalQuestionRepository.findByHistoricalExam_Course_CourseId(course.getCourseId())
                : Collections.emptyList();

        ExamGenerationJob job = new ExamGenerationJob();
        job.jobId = UUID.randomUUID().toString();
        job.examId = examId;
        job.paperCode = paperCode;
        job.examDate = examDate;
        job.session = session;
        job.plan = plan;
        job.totalSlots = plan.slots.size();
        jobs.put(job.jobId, job);

        CompletableFuture.runAsync(() -> {
            try {
                List<GeneratedSlotResult> all = slotGeneratorService.generateSlots(
                        plan,
                        null,
                        archive,
                        modelOverride,
                        slotRes -> {
                            job.finishedSlots.add(slotRes);
                            job.completedSlots = job.finishedSlots.size();
                            job.updatedAt = LocalDateTime.now();
                        }
                );

                List<GeneratedSlotResult> ordered = new ArrayList<>(all);
                job.html = templateBuilder.renderPaperHtmlFromSlots(plan, ordered);
                job.complianceReport = complianceReportService.buildReport(examId, plan, ordered, duplicateThreshold);
                job.status = "COMPLETED";
                job.updatedAt = LocalDateTime.now();

                if (examId != null) {
                    persistReportToExam(examId, plan, job.complianceReport, job.html);
                }
            } catch (Exception e) {
                logger.error("Exam generation job {} failed", job.jobId, e);
                job.status = "FAILED";
                job.error = e.getMessage();
                job.updatedAt = LocalDateTime.now();
            }
        }, executor);

        return job;
    }

    public ExamGenerationJob getJob(String jobId) {
        return jobs.get(jobId);
    }

    private void persistReportToExam(Long examId, ExamPlan plan, ComplianceReport report, String html) {
        examRepository.findById(examId).ifPresent(exam -> {
            try {
                exam.setPlanJson(objectMapper.writeValueAsString(plan));
                exam.setGenerationReportJson(objectMapper.writeValueAsString(report));
                exam.setNeedsReview(report.overallNeedsReview);
                if (report.overallNeedsReview) {
                    exam.setReviewReason(report.needsReviewCount + " slot(s) flagged for review after retries.");
                } else {
                    exam.setReviewReason(null);
                }
                if (exam.getHtmlContent() == null || exam.getHtmlContent().isBlank()) {
                    exam.setHtmlContent(html);
                }
                examRepository.save(exam);
            } catch (Exception e) {
                logger.warn("Could not persist plan/compliance to exam {}: {}", examId, e.getMessage());
            }
        });
    }
}
