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

    public static class PartProgress {
        public int total;
        public int completed;
        public int failed;
        public int manual;
    }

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
        public Map<String, PartProgress> partProgress = new ConcurrentHashMap<>();
        public Set<String> manualFallbackSlots = ConcurrentHashMap.newKeySet();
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

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private QuestionBankService questionBankService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AnswerKeyService answerKeyService;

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
        return startPaperJob(course, examType, pattern, modelOverride, examId, paperCode, examDate, session, null);
    }

    public ExamGenerationJob startPaperJob(Course course,
                                           String examType,
                                           int pattern,
                                           String modelOverride,
                                           Long examId,
                                           String paperCode,
                                           java.time.LocalDate examDate,
                                           String session,
                                           String paperLanguage) {
        ExamPlan plan = plannerService.buildPlan(course, examType, pattern);
        plan.paperLanguage = com.nandhatech.nexusobe.model.PaperLanguage.parseOrDefault(paperLanguage).name();
        List<HistoricalQuestion> archive = new ArrayList<>();
        if (course != null && course.getCourseId() != null) {
            archive.addAll(historicalQuestionRepository.findForEngine(course.getCourseId()));
            if (questionBankService != null) {
                archive.addAll(questionBankService.getApprovedBankStyleExamples(course));
            }
        }

        ExamGenerationJob job = new ExamGenerationJob();
        job.jobId = UUID.randomUUID().toString();
        job.examId = examId;
        job.paperCode = paperCode;
        job.examDate = examDate;
        job.session = session;
        job.plan = plan;
        job.totalSlots = plan.slots.size();
        for (PlannedSlot ps : plan.slots) {
            if (ps.part == null) continue;
            String pKey = ps.part.toUpperCase(Locale.ROOT);
            job.partProgress.computeIfAbsent(pKey, k -> new PartProgress()).total++;
        }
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
                            String pKey = (slotRes.slot != null && slotRes.slot.part != null)
                                    ? slotRes.slot.part.toUpperCase(Locale.ROOT)
                                    : null;
                            if (pKey != null) {
                                PartProgress pp = job.partProgress.computeIfAbsent(pKey, k -> new PartProgress());
                                pp.completed++;
                                if (!slotRes.finalValid && slotRes.content == null) {
                                    pp.failed++;
                                }
                            }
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
                    if (answerKeyService != null) {
                        try {
                            answerKeyService.autoSaveMcqAnswerKeys(examId, plan, ordered);
                        } catch (Exception ex) {
                            logger.warn("Auto-saving MCQ answer keys failed for exam {}: {}", examId, ex.getMessage());
                        }
                    }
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

    public ExamGenerationJob markSlotManualFallback(String jobId, String slotId) {
        ExamGenerationJob job = jobs.get(jobId);
        if (job == null || slotId == null || slotId.isBlank()) return null;
        job.manualFallbackSlots.add(slotId.trim());
        if (job.plan != null && job.plan.slots != null) {
            for (PlannedSlot ps : job.plan.slots) {
                if (slotId.equalsIgnoreCase(ps.id) && ps.part != null) {
                    PartProgress pp = job.partProgress.get(ps.part.toUpperCase(Locale.ROOT));
                    if (pp != null) pp.manual++;
                }
            }
        }
        job.updatedAt = LocalDateTime.now();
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
                if (!"COMPLETED".equalsIgnoreCase(exam.getStatus())) {
                    exam.setStage("REVIEW");
                }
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
