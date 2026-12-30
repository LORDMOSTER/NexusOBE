package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.config.ArchiveProperties;
import com.nandhatech.nexusobe.dto.StructureProposal;
import com.nandhatech.nexusobe.dto.StructureProposal.SectionProposal;
import com.nandhatech.nexusobe.model.ArchiveJob;
import com.nandhatech.nexusobe.model.ArchiveJob.ArchiveJobStatus;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveSource;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.model.HistoricalQuestion.MarksSource;
import com.nandhatech.nexusobe.repository.ArchiveJobRepository;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.HistoricalExamRepository;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import com.nandhatech.nexusobe.service.PaperStructureParser.PaperStructure;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropBox;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropResult;
import com.nandhatech.nexusobe.service.QuestionCropperService.CroppedQuestion;
import com.nandhatech.nexusobe.service.QuestionCropperService.LineToken;
import com.nandhatech.nexusobe.service.QuestionTaggingService.BatchQuestionInput;
import com.nandhatech.nexusobe.service.QuestionTaggingService.TagOutcome;
import net.sourceforge.tess4j.Tesseract;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class ArchiveJobService {

    private static final Logger logger = LoggerFactory.getLogger(ArchiveJobService.class);
    private static final String DEFAULT_TESSDATA = "src/main/resources/tessdata";

    private final ArchiveJobRepository archiveJobRepository;
    private final CourseRepository courseRepository;
    private final HistoricalExamRepository historicalExamRepository;
    private final HistoricalQuestionRepository historicalQuestionRepository;
    private final HistoricalExamService historicalExamService;
    private final ImagePreprocessorService imagePreprocessorService;
    private final QuestionCropperService questionCropperService;
    private final PaperStructureParser paperStructureParser;
    private final QuestionTaggingService questionTaggingService;
    private final ChromaService chromaService;
    private final ArchiveProperties archiveProperties;
    private final ThreadPoolTaskExecutor archiveExecutor;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<Long, AtomicBoolean> cancelFlags = new ConcurrentHashMap<>();
    private final Map<Long, ExecutorService> activePagePools = new ConcurrentHashMap<>();
    private final Map<Long, Thread> activeJobThreads = new ConcurrentHashMap<>();

    public ArchiveJobService(ArchiveJobRepository archiveJobRepository,
                             CourseRepository courseRepository,
                             HistoricalExamRepository historicalExamRepository,
                             HistoricalQuestionRepository historicalQuestionRepository,
                             HistoricalExamService historicalExamService,
                             ImagePreprocessorService imagePreprocessorService,
                             QuestionCropperService questionCropperService,
                             PaperStructureParser paperStructureParser,
                             QuestionTaggingService questionTaggingService,
                             ChromaService chromaService,
                             ArchiveProperties archiveProperties,
                             @Qualifier("archiveExecutor") ThreadPoolTaskExecutor archiveExecutor) {
        this.archiveJobRepository = archiveJobRepository;
        this.courseRepository = courseRepository;
        this.historicalExamRepository = historicalExamRepository;
        this.historicalQuestionRepository = historicalQuestionRepository;
        this.historicalExamService = historicalExamService;
        this.imagePreprocessorService = imagePreprocessorService;
        this.questionCropperService = questionCropperService;
        this.paperStructureParser = paperStructureParser;
        this.questionTaggingService = questionTaggingService;
        this.chromaService = chromaService;
        this.archiveProperties = archiveProperties;
        this.archiveExecutor = archiveExecutor;
    }

    private static final EnumSet<ArchiveJobStatus> ACTIVE_QUEUE_STATUSES = EnumSet.of(
            ArchiveJobStatus.QUEUED,
            ArchiveJobStatus.ANALYZING,
            ArchiveJobStatus.AWAITING_CONFIRMATION,
            ArchiveJobStatus.PROCESSING
    );

    private static final EnumSet<ArchiveJobStatus> TERMINAL_QUEUE_STATUSES = EnumSet.of(
            ArchiveJobStatus.DONE,
            ArchiveJobStatus.NEEDS_REVIEW,
            ArchiveJobStatus.FAILED,
            ArchiveJobStatus.CANCELLED
    );

    /**
     * Restart safety: on application startup, any job left mid-flight in ANALYZING or PROCESSING
     * is marked FAILED so admins can click Retry. Also prunes orphan completed jobs whose exam was deleted.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void failInterruptedJobsOnStartup() {
        List<ArchiveJob> interrupted = archiveJobRepository.findByStatusIn(
                List.of(ArchiveJobStatus.ANALYZING, ArchiveJobStatus.PROCESSING)
        );
        if (!interrupted.isEmpty()) {
            for (ArchiveJob job : interrupted) {
                job.setStatus(ArchiveJobStatus.FAILED);
                job.setErrorMessage("Interrupted by restart - retry");
                job.setCurrentStep("Failed: Interrupted by restart - retry");
                archiveJobRepository.save(job);
            }
            logger.info("Marked {} interrupted ArchiveJob(s) as FAILED on startup", interrupted.size());
        }

        List<ArchiveJob> doneOrReview = archiveJobRepository.findByStatusIn(
                List.of(ArchiveJobStatus.DONE, ArchiveJobStatus.NEEDS_REVIEW)
        );
        List<ArchiveJob> orphans = new ArrayList<>();
        for (ArchiveJob job : doneOrReview) {
            if (job.getExamId() == null) {
                orphans.add(job);
            }
        }
        if (!orphans.isEmpty()) {
            for (ArchiveJob job : orphans) {
                cleanupJobFilesQuietly(job.getId());
            }
            archiveJobRepository.deleteAll(orphans);
            logger.info("Cleaned up {} orphan finished ArchiveJob(s) on startup", orphans.size());
        }
    }

    /**
     * Stores uploaded files safely inside uploads/historical-exams/jobs/job_{id}/,
     * creates ArchiveJob rows in QUEUED state, and enqueues fast Phase 1 analysis.
     */
    public List<ArchiveJob> enqueueUploads(List<MultipartFile> files,
                                           String courseId,
                                           Integer inputYear,
                                           String inputMonth,
                                           String inputQpCode,
                                           String createdBy) throws IOException {
        if (courseId == null || courseId.isBlank() || !courseRepository.existsById(courseId.trim())) {
            throw new IllegalArgumentException("Course not found with ID: " + courseId);
        }
        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("Please provide at least one PDF or image file.");
        }

        String owner = (createdBy != null && !createdBy.isBlank()) ? createdBy.trim() : "admin";
        List<ArchiveJob> created = new ArrayList<>();
        int queueTotal = 0;
        for (MultipartFile mf : files) {
            if (mf != null && !mf.isEmpty()) queueTotal++;
        }
        int queueIndex = 0;

        for (MultipartFile mf : files) {
            if (mf == null || mf.isEmpty()) continue;
            queueIndex++;
            String origName = mf.getOriginalFilename() != null ? mf.getOriginalFilename() : "upload.pdf";

            final ArchiveJob initialJob = new ArchiveJob();
            initialJob.setCourseId(courseId.trim());
            initialJob.setFileName(origName.length() > 250 ? origName.substring(0, 250) : origName);
            initialJob.setInputYear(inputYear);
            initialJob.setInputMonth(inputMonth != null && !inputMonth.isBlank() ? inputMonth.trim() : null);
            initialJob.setInputQpCode(inputQpCode != null && !inputQpCode.isBlank() ? inputQpCode.trim().toUpperCase() : null);
            initialJob.setStatus(ArchiveJobStatus.QUEUED);
            initialJob.setProgressPercent(2);
            initialJob.setCurrentStep(queueTotal > 1
                    ? "Queued (" + queueIndex + " of " + queueTotal + ") · waiting in queue..."
                    : "Queued for heading analysis");
            initialJob.setCreatedBy(owner);

            ArchiveJob job = historicalExamService.runInNewTransaction(() -> archiveJobRepository.save(initialJob));
            cancelFlags.computeIfAbsent(job.getId(), k -> new AtomicBoolean(false)).set(false);

            String ext = origName.toLowerCase(Locale.ROOT).endsWith(".pdf") ? ".pdf"
                    : (origName.contains(".") ? origName.substring(origName.lastIndexOf('.')).replaceAll("[^a-zA-Z0-9.]", "") : ".png");
            Path jobDir = getJobDir(job.getId());
            Files.createDirectories(jobDir);
            Path storedFile = historicalExamService.resolveSafe(jobDir, "source" + ext);
            Files.write(storedFile, mf.getBytes());

            final Long jobId = job.getId();
            final String ref = storedFile.toAbsolutePath().toString();
            ArchiveJob updatedJob = updateJobFields(jobId, j -> j.setStoredFileRef(ref));

            submitAnalyzeTask(updatedJob != null ? updatedJob : job);
            created.add(archiveJobRepository.findById(jobId).orElse(updatedJob != null ? updatedJob : job));
        }

        if (created.isEmpty()) {
            throw new IllegalArgumentException("Uploaded files were empty.");
        }
        return created;
    }

    public Page<ArchiveJob> listJobs(String createdBy, int page, int size) {
        return listJobs(createdBy, page, size, false);
    }

    public Page<ArchiveJob> listJobs(String createdBy, int page, int size, boolean activeOnly) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));
        PageRequest pr = PageRequest.of(safePage, safeSize);
        if (activeOnly) {
            if (createdBy != null && !createdBy.isBlank()) {
                return archiveJobRepository.findByCreatedByAndStatusInOrderByUpdatedAtDesc(
                        createdBy.trim(), ACTIVE_QUEUE_STATUSES, pr);
            }
            return archiveJobRepository.findAllByStatusInOrderByUpdatedAtDesc(ACTIVE_QUEUE_STATUSES, pr);
        }
        if (createdBy != null && !createdBy.isBlank()) {
            return archiveJobRepository.findByCreatedByOrderByUpdatedAtDesc(createdBy.trim(), pr);
        }
        return archiveJobRepository.findAllByOrderByUpdatedAtDesc(pr);
    }

    public void dismissJob(Long jobId) {
        ArchiveJob job = getJob(jobId);
        if (ACTIVE_QUEUE_STATUSES.contains(job.getStatus())) {
            throw new IllegalArgumentException("Active job #" + jobId + " must be cancelled before dismissing.");
        }
        cancelFlags.remove(jobId);
        cleanupJobFilesQuietly(jobId);
        archiveJobRepository.delete(job);
    }

    public int clearFinishedJobs(String createdBy) {
        List<ArchiveJob> finished = (createdBy != null && !createdBy.isBlank())
                ? archiveJobRepository.findByCreatedByAndStatusIn(createdBy.trim(), TERMINAL_QUEUE_STATUSES)
                : archiveJobRepository.findByStatusIn(TERMINAL_QUEUE_STATUSES);
        if (finished.isEmpty()) {
            return 0;
        }
        for (ArchiveJob job : finished) {
            cancelFlags.remove(job.getId());
            cleanupJobFilesQuietly(job.getId());
        }
        archiveJobRepository.deleteAll(finished);
        return finished.size();
    }

    private void cleanupJobFilesQuietly(Long jobId) {
        if (jobId == null) return;
        try {
            historicalExamService.deleteDirectoryQuietly(getJobDir(jobId));
        } catch (Exception e) {
            logger.warn("Could not clean job directory for job {}: {}", jobId, e.getMessage());
        }
    }

    public ArchiveJob getJob(Long id) {
        return archiveJobRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Archive job not found: " + id));
    }

    public ArchiveJob confirmStructure(Long jobId, StructureProposal edited) {
        ArchiveJob job = getJob(jobId);
        if (job.getStatus() != ArchiveJobStatus.AWAITING_CONFIRMATION && job.getStatus() != ArchiveJobStatus.FAILED) {
            throw new IllegalArgumentException("Job #" + jobId + " is not awaiting structure confirmation.");
        }
        if (edited == null || edited.sections == null || edited.sections.isEmpty()) {
            throw new IllegalArgumentException("At least one paper section is required.");
        }
        for (SectionProposal s : edited.sections) {
            if (s.name == null || s.name.isBlank()) {
                throw new IllegalArgumentException("Every section must have a name (e.g. A, B, C, MAIN).");
            }
            if (s.expectedCount == null || s.expectedCount <= 0) {
                throw new IllegalArgumentException("Number of questions in section " + s.name + " must be a positive integer.");
            }
            if (s.marksEach == null || s.marksEach <= 0) {
                throw new IllegalArgumentException("Marks each in section " + s.name + " must be a positive integer.");
            }
            s.totalMarks = s.expectedCount * s.marksEach;
        }
        String confirmedJson;
        try {
            confirmedJson = objectMapper.writeValueAsString(edited);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid structure payload.");
        }

        cancelFlags.computeIfAbsent(jobId, k -> new AtomicBoolean(false)).set(false);
        ArchiveJob updated = updateJobFields(jobId, j -> {
            j.setConfirmedStructure(confirmedJson);
            j.setErrorMessage(null);
            j.setStatus(ArchiveJobStatus.QUEUED);
            j.setProgressPercent(28);
            j.setCurrentStep("Waiting in processing queue...");
        });
        submitProcessingTask(updated);
        return getJob(jobId);
    }

    public ArchiveJob skipConfirmation(Long jobId) {
        ArchiveJob job = getJob(jobId);
        if (job.getStatus() != ArchiveJobStatus.AWAITING_CONFIRMATION) {
            throw new IllegalArgumentException("Job #" + jobId + " is not awaiting confirmation.");
        }
        String autoJson = job.getStructureProposal();
        cancelFlags.computeIfAbsent(jobId, k -> new AtomicBoolean(false)).set(false);
        ArchiveJob updated = updateJobFields(jobId, j -> {
            j.setConfirmedStructure(autoJson);
            j.setErrorMessage(null);
            j.setStatus(ArchiveJobStatus.QUEUED);
            j.setProgressPercent(28);
            j.setCurrentStep("Waiting in processing queue...");
        });
        submitProcessingTask(updated);
        return getJob(jobId);
    }

    public ArchiveJob cancelJob(Long jobId) {
        ArchiveJob job = getJob(jobId);
        cancelFlags.computeIfAbsent(jobId, k -> new AtomicBoolean(false)).set(true);
        if (job.getStatus() == ArchiveJobStatus.DONE || job.getStatus() == ArchiveJobStatus.NEEDS_REVIEW) {
            return job;
        }
        ExecutorService runningPool = activePagePools.remove(jobId);
        if (runningPool != null) {
            runningPool.shutdownNow();
        }
        Thread runningThread = activeJobThreads.get(jobId);
        if (runningThread != null) {
            runningThread.interrupt();
        }
        return historicalExamService.runInNewTransaction(() -> {
            ArchiveJob fresh = archiveJobRepository.findById(jobId).orElse(null);
            if (fresh == null) return job;
            if (fresh.getStatus() == ArchiveJobStatus.DONE || fresh.getStatus() == ArchiveJobStatus.NEEDS_REVIEW) {
                return fresh;
            }
            fresh.setStatus(ArchiveJobStatus.CANCELLED);
            fresh.setCurrentStep("Stopped by user");
            return archiveJobRepository.save(fresh);
        });
    }

    public ArchiveJob retryJob(Long jobId) {
        ArchiveJob job = getJob(jobId);
        if (job.getStoredFileRef() == null || !Files.exists(Path.of(job.getStoredFileRef()))) {
            throw new IllegalArgumentException("Original uploaded file for job #" + jobId + " is no longer available on disk.");
        }
        cancelFlags.computeIfAbsent(jobId, k -> new AtomicBoolean(false)).set(false);

        boolean hasConfirmed = job.getConfirmedStructure() != null && !job.getConfirmedStructure().isBlank();
        if (hasConfirmed) {
            ArchiveJob reset = resetJobForRetry(jobId, j -> {
                j.setExamId(null);
                j.setStatus(ArchiveJobStatus.QUEUED);
                j.setErrorMessage(null);
                j.setProgressPercent(28);
                j.setPagesDone(0);
                j.setCurrentStep("Re-queued for high-DPI processing...");
            });
            submitProcessingTask(reset);
        } else {
            ArchiveJob reset = resetJobForRetry(jobId, j -> {
                j.setExamId(null);
                j.setStatus(ArchiveJobStatus.QUEUED);
                j.setErrorMessage(null);
                j.setProgressPercent(2);
                j.setPagesDone(0);
                j.setCurrentStep("Re-queued for structure analysis");
            });
            submitAnalyzeTask(reset);
        }
        return getJob(jobId);
    }

    private void submitAnalyzeTask(ArchiveJob job) {
        final Long jobId = job.getId();
        submitTask(jobId, () -> runAnalyzeStage(jobId));
    }

    private void submitProcessingTask(ArchiveJob job) {
        final Long jobId = job.getId();
        submitTask(jobId, () -> runProcessingStage(jobId));
    }

    private void submitTask(Long jobId, Runnable task) {
        try {
            archiveExecutor.execute(task);
        } catch (RejectedExecutionException ex) {
            markFailed(jobId, "queue full");
        }
    }

    /**
     * Phase 1 (ANALYZING): Low-DPI render + heading detection -> AWAITING_CONFIRMATION.
     */
    protected void runAnalyzeStage(Long jobId) {
        if (isCancelled(jobId)) return;
        activeJobThreads.put(jobId, Thread.currentThread());
        long t0 = System.nanoTime();
        try {
            ArchiveJob job = updateJobFields(jobId, j -> {
                j.setStatus(ArchiveJobStatus.ANALYZING);
                j.setProgressPercent(8);
                j.setCurrentStep("Rendering pages at low DPI for structure detection...");
            });
            if (isCancelled(jobId) || job == null) return;

            File sourceFile = new File(job.getStoredFileRef());
            List<BufferedImage> lowPages = imagePreprocessorService.renderRawPages(sourceFile, archiveProperties.getLowDpi());
            if (lowPages.isEmpty()) {
                markFailed(jobId, "Could not render pages from uploaded file.");
                return;
            }
            if (isCancelled(jobId)) return;

            final int pageCount = lowPages.size();
            updateJobFields(jobId, j -> {
                j.setPagesTotal(pageCount);
                j.setPagesDone(0);
                j.setProgressPercent(15);
                j.setCurrentStep("Scanning headings across " + pageCount + " page(s)...");
            });

            List<List<String>> pageTexts = runParallelTextLines(lowPages, jobId, 15, 22);
            if (isCancelled(jobId)) return;

            StructureProposal proposal = paperStructureParser.buildProposal(pageTexts, job.getCourseId());
            String proposalJson = objectMapper.writeValueAsString(proposal);
            long analyzeMs = (System.nanoTime() - t0) / 1_000_000;
            String timingsJson = objectMapper.writeValueAsString(Map.of("analyze", analyzeMs));

            updateJobFields(jobId, j -> {
                j.setStructureProposal(proposalJson);
                j.setStageTimingsMs(timingsJson);
                j.setStatus(ArchiveJobStatus.AWAITING_CONFIRMATION);
                j.setProgressPercent(25);
                j.setPagesDone(pageCount);
                j.setCurrentStep("Waiting for structure confirmation");
            });

            logger.info("ArchiveJob {} ANALYZING completed in {} ms ({} pages)", jobId, analyzeMs, pageCount);
        } catch (Exception ex) {
            if (!isCancelled(jobId)) {
                markFailed(jobId, toHumanError(ex));
            }
        } finally {
            activeJobThreads.remove(jobId);
            Thread.interrupted(); // clear interrupt flag before returning worker to pool
        }
    }

    /**
     * Phase 2 (PROCESSING): High-DPI parallel page preprocess/OCR -> Authoritative cropping
     * -> Per-crop OCR -> Single batched Ollama tagging -> PostgreSQL & ChromaDB -> DONE / NEEDS_REVIEW.
     */
    protected void runProcessingStage(Long jobId) {
        if (isCancelled(jobId)) return;
        activeJobThreads.put(jobId, Thread.currentThread());
        long totalStart = System.nanoTime();
        AtomicLong preprocessMs = new AtomicLong(0);
        AtomicLong ocrMs = new AtomicLong(0);
        long cropMs = 0;
        long tagMs = 0;

        ExecutorService pagePool = Executors.newFixedThreadPool(archiveProperties.getPageParallelism());
        activePagePools.put(jobId, pagePool);
        try {
            ArchiveJob job = getJob(jobId);
            Course course = courseRepository.findById(job.getCourseId())
                    .orElseThrow(() -> new IllegalArgumentException("Course not found: " + job.getCourseId()));

            StructureProposal confirmedProp = parseProposalJson(
                    job.getConfirmedStructure() != null ? job.getConfirmedStructure() : job.getStructureProposal());
            PaperStructure authStructure = paperStructureParser.toPaperStructure(confirmedProp);

            File sourceFile = new File(job.getStoredFileRef());
            updateJobFields(jobId, j -> {
                j.setStatus(ArchiveJobStatus.PROCESSING);
                j.setProgressPercent(30);
                j.setPagesDone(0);
                j.setCurrentStep("Rendering 200 DPI pages...");
            });

            long tRender = System.nanoTime();
            List<BufferedImage> rawPages = imagePreprocessorService.renderRawPages(sourceFile, ImagePreprocessorService.RENDER_DPI);
            preprocessMs.addAndGet((System.nanoTime() - tRender) / 1_000_000);
            if (rawPages.isEmpty()) {
                markFailed(jobId, "Could not render pages from uploaded file.");
                return;
            }
            if (isCancelled(jobId)) return;

            final int pageCount = rawPages.size();
            updateJobFields(jobId, j -> {
                j.setPagesTotal(pageCount);
                j.setCurrentStep("Preprocessing & reading lines across " + pageCount + " pages...");
            });

            // Parallel page preprocessing + fresh per-thread Tesseract PSM-4 line extraction
            List<BufferedImage> cleanedPages = new ArrayList<>(Collections.nCopies(pageCount, null));
            List<List<LineToken>> linesPerPage = new ArrayList<>(Collections.nCopies(pageCount, null));
            AtomicInteger pagesCompleted = new AtomicInteger(0);
            List<Future<?>> pageFutures = new ArrayList<>(pageCount);

            for (int p = 0; p < pageCount; p++) {
                final int pageIdx = p;
                pageFutures.add(pagePool.submit(() -> {
                    if (isCancelled(jobId)) return;
                    long tp0 = System.nanoTime();
                    BufferedImage clean = imagePreprocessorService.preprocessSinglePage(rawPages.get(pageIdx), pageIdx + 1);
                    preprocessMs.addAndGet((System.nanoTime() - tp0) / 1_000_000);

                    if (isCancelled(jobId)) return;
                    long to0 = System.nanoTime();
                    List<LineToken> tokens = questionCropperService.extractLinesOnPage(clean, DEFAULT_TESSDATA);
                    ocrMs.addAndGet((System.nanoTime() - to0) / 1_000_000);

                    cleanedPages.set(pageIdx, clean);
                    linesPerPage.set(pageIdx, tokens);

                    int done = pagesCompleted.incrementAndGet();
                    int pct = 30 + (int) Math.round((done * 32.0) / Math.max(1, pageCount));
                    updateJobFields(jobId, j -> {
                        j.setPagesDone(done);
                        j.setProgressPercent(Math.min(62, pct));
                        j.setCurrentStep("Processed page " + done + " of " + pageCount);
                    });
                }));
            }
            for (Future<?> f : pageFutures) {
                f.get();
            }
            if (isCancelled(jobId)) return;

            // Authoritative structural cropping
            updateJobFields(jobId, j -> {
                j.setProgressPercent(65);
                j.setCurrentStep("Cropping question regions...");
            });
            long tc0 = System.nanoTime();
            CropResult cropResult = questionCropperService.detectAndCropFromLines(
                    cleanedPages,
                    linesPerPage,
                    questionCropperService.buildRecoveryRunner(DEFAULT_TESSDATA),
                    authStructure
            );
            cropMs = (System.nanoTime() - tc0) / 1_000_000;
            if (isCancelled(jobId)) return;

            // Per-crop cropping + parallel PSM-6 OCR in memory (exam row & disk files created AFTER AI finishes)
            int totalQ = cropResult.questions.size();
            updateJobFields(jobId, j -> {
                j.setProgressPercent(68);
                j.setCurrentStep("Running OCR on " + totalQ + " question crops...");
            });

            List<List<BufferedImage>> croppedImagesPerQ = new ArrayList<>(Collections.nCopies(totalQ, null));
            List<List<CropBox>> rawBoxesPerQ = new ArrayList<>(Collections.nCopies(totalQ, null));
            List<String> ocrTextsPerQ = new ArrayList<>(Collections.nCopies(totalQ, ""));
            List<Integer> resolvedMarksPerQ = new ArrayList<>(Collections.nCopies(totalQ, null));
            List<MarksSource> resolvedSourcesPerQ = new ArrayList<>(Collections.nCopies(totalQ, MarksSource.MISSING));

            List<Future<Void>> cropFutures = new ArrayList<>(totalQ);
            for (int qi = 0; qi < totalQ; qi++) {
                final int idx = qi;
                cropFutures.add(pagePool.submit((Callable<Void>) () -> {
                    if (isCancelled(jobId)) return null;
                    CroppedQuestion cq = cropResult.questions.get(idx);
                    List<BufferedImage> qImgs = new ArrayList<>();
                    List<CropBox> qBoxes = new ArrayList<>();
                    StringBuilder qText = new StringBuilder();
                    long to0 = System.nanoTime();
                    Tesseract cropTess = new Tesseract();
                    cropTess.setDatapath(DEFAULT_TESSDATA);
                    cropTess.setLanguage("eng");
                    cropTess.setPageSegMode(6);

                    for (int ci = 0; ci < cq.crops.size(); ci++) {
                        CropBox box = cq.crops.get(ci);
                        int pIdx = box.page - 1;
                        if (pIdx < 0 || pIdx >= cleanedPages.size()) continue;
                        BufferedImage subImg = questionCropperService.cropImage(cleanedPages.get(pIdx), box);
                        qImgs.add(subImg);
                        qBoxes.add(box);
                        try {
                            String txt = cropTess.doOCR(subImg);
                            if (txt != null && !txt.isBlank()) {
                                if (qText.length() > 0) qText.append("\n");
                                qText.append(txt.trim());
                            }
                        } catch (Exception e) {
                            logger.warn("Crop OCR failed on job {} Q{}", jobId, cq.questionNumber);
                        }
                    }
                    ocrMs.addAndGet((System.nanoTime() - to0) / 1_000_000);

                    String finalText = qText.toString().trim();
                    Integer m = cq.marks;
                    MarksSource ms = cq.marksSource != null ? cq.marksSource : MarksSource.MISSING;
                    if (m == null) {
                        Integer inline = paperStructureParser.extractInlineMarks(finalText);
                        if (inline != null) {
                            m = inline;
                            ms = MarksSource.INLINE;
                        } else {
                            ms = MarksSource.MISSING;
                        }
                    }
                    croppedImagesPerQ.set(idx, qImgs);
                    rawBoxesPerQ.set(idx, qBoxes);
                    ocrTextsPerQ.set(idx, finalText);
                    resolvedMarksPerQ.set(idx, m);
                    resolvedSourcesPerQ.set(idx, ms);
                    return null;
                }));
            }
            for (Future<Void> f : cropFutures) {
                f.get();
            }
            if (isCancelled(jobId)) return;

            // ONE batched Ollama call for the entire paper (with per-question -> keyword fallback)
            updateJobFields(jobId, j -> {
                j.setProgressPercent(78);
                j.setCurrentStep("Tagging whole paper (Bloom + CO) via AI batch...");
            });
            long tt0 = System.nanoTime();
            List<BatchQuestionInput> batchInputs = new ArrayList<>(totalQ);
            for (int i = 0; i < totalQ; i++) {
                CroppedQuestion cq = cropResult.questions.get(i);
                batchInputs.add(new BatchQuestionInput(
                        cq.questionNumber,
                        ocrTextsPerQ.get(i),
                        resolvedMarksPerQ.get(i),
                        cq.part,
                        "MAIN".equalsIgnoreCase(cq.part) ? cq.groupNumber : null
                ));
            }
            List<TagOutcome> tagOutcomes = questionTaggingService.tagQuestionsBatch(course, batchInputs);
            tagMs = (System.nanoTime() - tt0) / 1_000_000;
            if (isCancelled(jobId)) return;

            // Create HistoricalExam record AFTER cropping & AI finish so no partial row ever races or hangs
            updateJobFields(jobId, j -> {
                j.setProgressPercent(90);
                j.setCurrentStep("Saving " + totalQ + " cropped questions & images...");
            });

            HistoricalExamService.HeaderInfo headerInfo = historicalExamService.extractHeaderFromOcr(cropResult.headerText);
            int finalYear = (job.getInputYear() != null && job.getInputYear() > 1900) ? job.getInputYear()
                    : (headerInfo.examYear != null && headerInfo.examYear > 1900 ? headerInfo.examYear : LocalDate.now().getYear());
            String finalMonth = (job.getInputMonth() != null && !job.getInputMonth().isBlank()) ? job.getInputMonth()
                    : (headerInfo.examMonth != null && !headerInfo.examMonth.isBlank() ? headerInfo.examMonth : "April/May");
            String finalQpCode = (job.getInputQpCode() != null && !job.getInputQpCode().isBlank()) ? job.getInputQpCode()
                    : (headerInfo.qpCode != null && !headerInfo.qpCode.isBlank() ? headerInfo.qpCode : course.getCourseId() + "-" + finalYear);

            final String targetCourseId = course.getCourseId();
            final OffsetDateTime visibleNow = OffsetDateTime.now(ZoneId.of("Asia/Kolkata"));
            HistoricalExam savedExam = historicalExamService.runInNewTransaction(() -> {
                Course managedCourse = courseRepository.findById(targetCourseId)
                        .orElseThrow(() -> new IllegalArgumentException("Course not found: " + targetCourseId));
                HistoricalExam examSeed = new HistoricalExam();
                examSeed.setCourse(managedCourse);
                examSeed.setExamYear(finalYear);
                examSeed.setExamMonth(finalMonth);
                examSeed.setQpCode(finalQpCode);
                examSeed.setPaperCode(finalQpCode);
                examSeed.setTitle(finalMonth + " " + finalYear + " (" + managedCourse.getCourseId() + ")");
                examSeed.setRawOcrText(cropResult.headerText);
                examSeed.setPageCount(cleanedPages.size());
                examSeed.setNeedsReview(cropResult.needsReview);
                examSeed.setReviewReason(cropResult.reviewReasons.isEmpty() ? null : String.join("; ", cropResult.reviewReasons));
                examSeed.setSource(ArchiveSource.UPLOADED);
                examSeed.setArchiveStatus(ArchiveStatus.ACTIVE);
                examSeed.setVisibleFrom(visibleNow);
                examSeed.setAuthorFacultyId(job.getCreatedBy());
                return historicalExamRepository.save(examSeed);
            });
            final Long examId = savedExam.getId();
            updateJobFields(jobId, j -> j.setExamId(examId));

            Path examDir = historicalExamService.getExamDir(examId);
            Files.createDirectories(examDir);
            for (int p = 0; p < cleanedPages.size(); p++) {
                Path pagePath = historicalExamService.resolveSafe(examDir, "page_" + (p + 1) + ".png");
                imagePreprocessorService.savePng(cleanedPages.get(p), pagePath);
            }

            List<HistoricalQuestion> persistedQuestions = new ArrayList<>();
            int flaggedCount = 0;
            List<String> examReasons = new ArrayList<>(cropResult.reviewReasons);
            StringBuilder fullOcr = new StringBuilder();
            if (cropResult.headerText != null && !cropResult.headerText.isEmpty()) {
                fullOcr.append(cropResult.headerText).append("\n\n");
            }

            Map<Integer, String> savedGroupJsonCache = new HashMap<>();

            for (int qi = 0; qi < totalQ; qi++) {
                CroppedQuestion cq = cropResult.questions.get(qi);
                String qText = ocrTextsPerQ.get(qi);
                if (!qText.isEmpty()) {
                    fullOcr.append(cq.questionNumber).append(": ").append(qText).append("\n");
                }

                List<BufferedImage> qImgs = croppedImagesPerQ.get(qi);
                List<CropBox> qBoxes = rawBoxesPerQ.get(qi);
                List<CropBox> persistedBoxes = new ArrayList<>();
                if (qImgs != null && qBoxes != null) {
                    for (int ci = 0; ci < qImgs.size(); ci++) {
                        CropBox box = qBoxes.get(ci);
                        String fileName = "q_" + qi + "_" + ci + "_" + System.nanoTime() + ".png";
                        Path cropPath = historicalExamService.resolveSafe(examDir, fileName);
                        imagePreprocessorService.savePng(qImgs.get(ci), cropPath);
                        persistedBoxes.add(new CropBox(fileName, box.page, box.x, box.y, box.w, box.h));
                    }
                }

                String groupCropsJsonStr = null;
                if (cq.groupCrops != null && !cq.groupCrops.isEmpty()) {
                    int grpHash = System.identityHashCode(cq.groupCrops);
                    groupCropsJsonStr = savedGroupJsonCache.get(grpHash);
                    if (groupCropsJsonStr == null) {
                        List<CropBox> persistedGroupBoxes = new ArrayList<>();
                        for (int gi = 0; gi < cq.groupCrops.size(); gi++) {
                            CropBox gBox = cq.groupCrops.get(gi);
                            int pIdx = gBox.page - 1;
                            if (pIdx < 0 || pIdx >= cleanedPages.size()) continue;
                            BufferedImage gImg = questionCropperService.cropImage(cleanedPages.get(pIdx), gBox);
                            String gFile = "q_group_" + (cq.groupNumber != null ? cq.groupNumber : qi) + "_" + gi + "_" + System.nanoTime() + ".png";
                            Path gPath = historicalExamService.resolveSafe(examDir, gFile);
                            imagePreprocessorService.savePng(gImg, gPath);
                            persistedGroupBoxes.add(new CropBox(gFile, gBox.page, gBox.x, gBox.y, gBox.w, gBox.h));
                        }
                        if (!persistedGroupBoxes.isEmpty()) {
                            groupCropsJsonStr = objectMapper.writeValueAsString(persistedGroupBoxes);
                            savedGroupJsonCache.put(grpHash, groupCropsJsonStr);
                        }
                    }
                }

                Integer rMarks = resolvedMarksPerQ.get(qi);
                MarksSource rSrc = resolvedSourcesPerQ.get(qi);
                TagOutcome outcome = tagOutcomes.get(qi);

                List<String> codes = new ArrayList<>(cq.reviewReasonCodes);
                List<String> reasons = new ArrayList<>(cq.reviewReasons);
                if (rMarks == null) {
                    if (!codes.contains("MARKS_MISSING")) codes.add("MARKS_MISSING");
                    if (reasons.stream().noneMatch(r -> r.toLowerCase().contains("marks missing"))) {
                        reasons.add("Marks missing - enter manually.");
                    }
                }
                if (outcome != null) {
                    for (String fc : outcome.flagCodes) {
                        if (!codes.contains(fc)) codes.add(fc);
                    }
                    reasons.addAll(outcome.flagReasons);
                }

                boolean qRev = cq.needsReview || (outcome != null && outcome.flagged) || rMarks == null || !codes.isEmpty();

                final String cropsJsonStr = objectMapper.writeValueAsString(persistedBoxes);
                final String finalGroupCropsJson = groupCropsJsonStr;
                final String reasonJoined = reasons.isEmpty() ? null : String.join("; ", reasons);

                try {
                    HistoricalQuestion savedQ = historicalExamService.runInNewTransaction(() -> {
                        HistoricalQuestion hq = new HistoricalQuestion();
                        hq.setHistoricalExam(historicalExamRepository.getReferenceById(examId));
                        hq.setQuestionNumber(cq.questionNumber);
                        hq.setText(qText);
                        hq.setPart(cq.part != null ? cq.part : "MAIN");
                        hq.setSubChoice(cq.subChoice);
                        hq.setMarks(rMarks);
                        hq.setMarksSource(rSrc);
                        hq.setCo(outcome != null ? outcome.co : null);
                        hq.setBloomLevel(outcome != null ? outcome.bloomLevel : null);
                        hq.setUnitNumber(outcome != null && outcome.suggestedUnit != null
                                ? outcome.suggestedUnit
                                : ("MAIN".equalsIgnoreCase(cq.part) ? cq.groupNumber : null));
                        hq.setProblemType(outcome != null ? outcome.problemType : null);
                        hq.setGroupCropsJson(finalGroupCropsJson);
                        hq.setTagStatus("SUGGESTED");
                        hq.setSource(ArchiveSource.UPLOADED);
                        hq.setArchiveStatus(ArchiveStatus.ACTIVE);
                        hq.setVisibleFrom(visibleNow);
                        if (outcome != null) {
                            hq.setConfidence(outcome.coConfidence != null
                                    ? outcome.coConfidence
                                    : (outcome.flagged ? 0.5 : 0.85));
                        }
                        hq.setCropsJson(cropsJsonStr);
                        hq.setNeedsReview(qRev);
                        hq.setReviewReasons(codes);
                        hq.setReviewReason(reasonJoined);
                        return historicalQuestionRepository.save(hq);
                    });
                    persistedQuestions.add(savedQ);
                    if (qRev) flaggedCount++;
                } catch (Exception qEx) {
                    flaggedCount++;
                    examReasons.add("Q" + cq.questionNumber + ": could not persist automatically.");
                }
            }

            final boolean anyFlagged = cropResult.needsReview || flaggedCount > 0;
            final String examReasonJoined = examReasons.isEmpty() ? null : String.join(" | ", new LinkedHashSet<>(examReasons));
            final String rawOcrFull = fullOcr.toString().trim();

            historicalExamService.runInNewTransaction(() -> {
                historicalExamRepository.findById(examId).ifPresent(ex -> {
                    ex.setRawOcrText(rawOcrFull);
                    ex.setNeedsReview(anyFlagged);
                    ex.setReviewReason(examReasonJoined);
                });
                return null;
            });

            try {
                chromaService.upsertQuestions(course.getCourseId(), finalYear, persistedQuestions);
            } catch (Exception ex) {
                logger.warn("ChromaDB push skipped for job {}: {}", jobId, ex.getMessage());
            }

            long totalMs = (System.nanoTime() - totalStart) / 1_000_000;
            Map<String, Long> timings = new LinkedHashMap<>();
            timings.put("preprocess", preprocessMs.get());
            timings.put("ocr", ocrMs.get());
            timings.put("crop", cropMs);
            timings.put("tag", tagMs);
            timings.put("total", totalMs);
            String timingsJson = objectMapper.writeValueAsString(timings);

            ArchiveJobStatus finalStatus = anyFlagged ? ArchiveJobStatus.NEEDS_REVIEW : ArchiveJobStatus.DONE;
            final String finalStep = anyFlagged
                    ? "Ready to review (" + flaggedCount + " flagged)"
                    : "Ready (" + persistedQuestions.size() + " questions saved)";

            updateJobFields(jobId, j -> {
                j.setStatus(finalStatus);
                j.setProgressPercent(100);
                j.setPagesDone(pageCount);
                j.setStageTimingsMs(timingsJson);
                j.setCurrentStep(finalStep);
            });

            logger.info("ArchiveJob {} timings (ms): preprocess={}, ocr={}, crop={}, tag={}, total={} | status={}, saved={}, flagged={}",
                    jobId, preprocessMs.get(), ocrMs.get(), cropMs, tagMs, totalMs, finalStatus, persistedQuestions.size(), flaggedCount);

        } catch (Exception ex) {
            if (!isCancelled(jobId)) {
                markFailed(jobId, toHumanError(ex));
            }
        } finally {
            activePagePools.remove(jobId, pagePool);
            activeJobThreads.remove(jobId);
            pagePool.shutdownNow();
            Thread.interrupted(); // clear interrupt flag before returning worker to pool
        }
    }

    private List<List<String>> runParallelTextLines(List<BufferedImage> pages, Long jobId, int startPct, int endPct) {
        int n = pages.size();
        List<List<String>> out = new ArrayList<>(Collections.nCopies(n, Collections.emptyList()));
        ExecutorService pool = Executors.newFixedThreadPool(archiveProperties.getPageParallelism());
        activePagePools.put(jobId, pool);
        try {
            AtomicInteger done = new AtomicInteger(0);
            List<Future<?>> futures = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                final int pIdx = i;
                futures.add(pool.submit(() -> {
                    if (isCancelled(jobId)) return;
                    List<LineToken> tokens = questionCropperService.extractLinesOnPage(pages.get(pIdx), DEFAULT_TESSDATA);
                    List<String> strings = new ArrayList<>(tokens.size());
                    for (LineToken t : tokens) strings.add(t.text);
                    out.set(pIdx, strings);
                    int d = done.incrementAndGet();
                    int pct = startPct + (int) Math.round((d * (double) (endPct - startPct)) / Math.max(1, n));
                    updateJobFields(jobId, j -> {
                        j.setPagesDone(d);
                        j.setProgressPercent(Math.min(endPct, pct));
                    });
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        } catch (Exception e) {
            logger.warn("Low-DPI line scan interrupted on job {}: {}", jobId, e.getMessage());
        } finally {
            activePagePools.remove(jobId, pool);
            pool.shutdownNow();
        }
        return out;
    }

    private StructureProposal parseProposalJson(String json) {
        if (json == null || json.isBlank()) return new StructureProposal();
        try {
            return objectMapper.readValue(json, StructureProposal.class);
        } catch (Exception e) {
            return new StructureProposal();
        }
    }

    private ArchiveJob updateJobFields(Long jobId, java.util.function.Consumer<ArchiveJob> updater) {
        return historicalExamService.runInNewTransaction(() -> {
            ArchiveJob j = archiveJobRepository.findById(jobId).orElse(null);
            if (j == null || j.getStatus() == ArchiveJobStatus.CANCELLED || isCancelled(jobId)) {
                return j;
            }
            updater.accept(j);
            return archiveJobRepository.save(j);
        });
    }

    private ArchiveJob resetJobForRetry(Long jobId, java.util.function.Consumer<ArchiveJob> updater) {
        return historicalExamService.runInNewTransaction(() -> {
            ArchiveJob j = archiveJobRepository.findById(jobId).orElse(null);
            if (j == null) return null;
            updater.accept(j);
            return archiveJobRepository.save(j);
        });
    }

    private void markFailed(Long jobId, String message) {
        String safeMsg = (message != null && !message.isBlank()) ? message : "Processing failed";
        if (safeMsg.length() > 300) safeMsg = safeMsg.substring(0, 300);
        final String finalMsg = safeMsg;
        updateJobFields(jobId, j -> {
            j.setStatus(ArchiveJobStatus.FAILED);
            j.setErrorMessage(finalMsg);
            j.setCurrentStep("Failed: " + finalMsg);
        });
    }

    private boolean isCancelled(Long jobId) {
        AtomicBoolean f = cancelFlags.get(jobId);
        return f != null && f.get();
    }

    private String toHumanError(Throwable t) {
        if (t == null || t.getMessage() == null || t.getMessage().isBlank()) {
            return "Unable to process uploaded PDF. Please check the scan quality and retry.";
        }
        String msg = t.getMessage();
        String lower = msg.toLowerCase(Locale.ROOT);
        if (lower.contains("constraint") || lower.contains("sql") || lower.contains("hibernate")
                || lower.contains("jdbc") || lower.contains("violates")) {
            return "Data persistence error. Please retry or check question fields.";
        }
        return msg;
    }

    private Path getJobDir(Long jobId) {
        Path root = historicalExamService.getUploadsRoot().resolve("jobs").normalize();
        Path dir = root.resolve("job_" + jobId).normalize();
        if (!dir.startsWith(root)) {
            throw new SecurityException("Invalid job directory path.");
        }
        return dir;
    }
}
