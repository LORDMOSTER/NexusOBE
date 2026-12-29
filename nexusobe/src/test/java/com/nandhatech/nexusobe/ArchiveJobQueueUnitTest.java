package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.config.ArchiveAsyncConfig;
import com.nandhatech.nexusobe.config.ArchiveProperties;
import com.nandhatech.nexusobe.dto.StructureProposal;
import com.nandhatech.nexusobe.model.ArchiveJob;
import com.nandhatech.nexusobe.model.ArchiveJob.ArchiveJobStatus;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.repository.ArchiveJobRepository;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.HistoricalExamRepository;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import com.nandhatech.nexusobe.service.ArchiveJobService;
import com.nandhatech.nexusobe.service.ChromaService;
import com.nandhatech.nexusobe.service.HistoricalExamService;
import com.nandhatech.nexusobe.service.ImagePreprocessorService;
import com.nandhatech.nexusobe.service.NemotronService;
import com.nandhatech.nexusobe.service.PaperStructureParser;
import com.nandhatech.nexusobe.service.PaperStructureParser.PaperStructure;
import com.nandhatech.nexusobe.service.QuestionCropperService;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropResult;
import com.nandhatech.nexusobe.service.QuestionCropperService.LineToken;
import com.nandhatech.nexusobe.service.QuestionTaggingService;
import com.nandhatech.nexusobe.service.QuestionTaggingService.BatchQuestionInput;
import com.nandhatech.nexusobe.service.QuestionTaggingService.TagOutcome;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public class ArchiveJobQueueUnitTest {

    @Test
    void testStructureProposalBuildAndAuthoritativeConversion() {
        PaperStructureParser parser = new PaperStructureParser();
        List<List<String>> pages = List.of(
                List.of(
                        "B.E. / B.Tech. DEGREE EXAMINATIONS",
                        "CS3352 - FOUNDATIONS OF DATA SCIENCE",
                        "PART A (10 x 2 = 20 Marks)",
                        "PART B (5 x 16 = 80 Marks)"
                )
        );
        StructureProposal prop = parser.buildProposal(pages, "CS3352");
        assertEquals("CS3352", prop.courseCodeGuess);
        assertEquals("END_SEM", prop.examTypeGuess);
        assertEquals(2, prop.sections.size());
        assertEquals(10, prop.sections.get(0).expectedCount);
        assertEquals(2, prop.sections.get(0).marksEach);
        assertEquals(20, prop.sections.get(0).totalMarks);
        assertFalse(prop.sections.get(0).hasAlternatives);
        assertTrue(prop.sections.get(1).hasAlternatives);
        assertTrue(prop.summaryHeadline.contains("10 questions in Part A"));

        // Edit structure: 5 questions x 20 marks, alternatives disabled
        prop.sections = List.of(new StructureProposal.SectionProposal("MAIN", 5, 20, 100, false));
        PaperStructure ps = parser.toPaperStructure(prop);
        assertEquals(1, ps.sections.size());
        assertEquals(5, ps.sections.get(0).expectedCount);
        assertEquals(20, ps.sections.get(0).marksEach);
        assertFalse(ps.sections.get(0).hasAlternatives);
    }

    @Test
    void testAuthoritativeHasAlternativesFalseKeepsSubItemsMerged() {
        PaperStructureParser parser = new PaperStructureParser();
        QuestionCropperService cropper = new QuestionCropperService(parser);

        StructureProposal edited = new StructureProposal();
        edited.sections = List.of(new StructureProposal.SectionProposal("MAIN", 1, 20, 20, false));
        PaperStructure authoritative = parser.toPaperStructure(edited);

        BufferedImage img = new BufferedImage(800, 600, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 600);
        g.setColor(Color.BLACK);
        g.fillRect(60, 100, 500, 20);
        g.fillRect(380, 160, 40, 20);
        g.fillRect(80, 220, 500, 20);
        g.dispose();

        List<LineToken> lines = List.of(
                new LineToken("1. (a) First sub-item", new Rectangle(60, 100, 300, 20)),
                new LineToken("OR", new Rectangle(380, 160, 40, 20)),
                new LineToken("(b) Second sub-item", new Rectangle(80, 220, 300, 20))
        );

        CropResult res = cropper.detectAndCropFromLines(
                List.of(img), List.of(lines), region -> Collections.emptyList(), authoritative
        );
        assertEquals(1, res.questions.size(), "When hasAlternatives=false, (b) after OR must NOT split out");
        assertEquals("1", res.questions.get(0).questionNumber);
        assertEquals(20, res.questions.get(0).marks);
    }

    @Test
    void testBatchedOllamaTaggingSingleCallAndPerQuestionFallback() {
        Course course = new Course();
        course.setCourseId("CS3352");
        course.setCourseName("Foundations of Data Science");
        course.setSyllabusUnits(List.of(
                new SyllabusUnit(1, "Data Science Intro", "data cleaning missing values outliers", course),
                new SyllabusUnit(2, "Statistics", "correlation regression variance", course)
        ));

        AtomicInteger calls = new AtomicInteger(0);
        NemotronService batchMock = new NemotronService() {
            @Override
            public String generateExamContent(String prompt) {
                calls.incrementAndGet();
                return "[{\"idx\":0,\"unit\":1,\"confidence\":0.92,\"bloomLevel\":\"K1\"},"
                        + "{\"idx\":1,\"unit\":2,\"confidence\":0.88,\"bloomLevel\":\"K3\"}]";
            }
        };
        QuestionTaggingService svc = new QuestionTaggingService(batchMock);
        List<TagOutcome> outcomes = svc.tagQuestionsBatch(course, List.of(
                new BatchQuestionInput("1", "Define outliers and data cleaning.", 2),
                new BatchQuestionInput("2", "Calculate Pearson correlation coefficient.", 16)
        ));
        assertEquals(1, calls.get(), "Whole paper must be tagged in ONE batched Ollama call");
        assertEquals("CO1", outcomes.get(0).co);
        assertEquals("K1", outcomes.get(0).bloomLevel);
        assertEquals("CO2", outcomes.get(1).co);
        assertEquals("K3", outcomes.get(1).bloomLevel);

        // Fallback when batch returns unparseable text -> keyword CO + English verb / K2 default for 2 marks
        NemotronService brokenLlm = new NemotronService() {
            @Override
            public String generateExamContent(String prompt) {
                return "not valid json";
            }
        };
        QuestionTaggingService fallbackSvc = new QuestionTaggingService(brokenLlm);
        List<TagOutcome> fb = fallbackSvc.tagQuestionsBatch(course, List.of(
                new BatchQuestionInput("1", "Provide appropriate words for blanks in statistics regression.", 2)
        ));
        assertEquals("CO2", fb.get(0).co);
        assertEquals("K2", fb.get(0).bloomLevel);
        assertTrue(fb.get(0).flagged);
    }

    @Test
    void testBoundedArchiveExecutorRejectsWhenQueueFull() throws Exception {
        ArchiveProperties props = new ArchiveProperties();
        props.setWorkers(1);
        props.setQueueCapacity(1);

        ThreadPoolTaskExecutor exec = new ArchiveAsyncConfig().archiveExecutor(props);
        CountDownLatch blocker = new CountDownLatch(1);
        try {
            // Task 1 occupies the single worker thread
            exec.execute(() -> {
                try { blocker.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            });
            // Task 2 occupies the queue (capacity = 1)
            exec.execute(() -> {});
            // Task 3 must throw RejectedExecutionException("queue full")
            RejectedExecutionException rex = assertThrows(RejectedExecutionException.class, () -> exec.execute(() -> {}));
            assertTrue(rex.getMessage().contains("queue full"));
        } finally {
            blocker.countDown();
            exec.shutdown();
        }
    }

    @Test
    void testArchiveJobDefaultLifecycleFields() {
        ArchiveJob j = new ArchiveJob();
        assertEquals(ArchiveJobStatus.QUEUED, j.getStatus());
        assertEquals(0, j.getProgressPercent());
        assertEquals("admin", j.getCreatedBy());
    }

    @Test
    void testFailInterruptedJobsOnStartupAndStructureConfirmation() {
        ArchiveJobRepository jobRepo = Mockito.mock(ArchiveJobRepository.class);
        ThreadPoolTaskExecutor exec = Mockito.mock(ThreadPoolTaskExecutor.class);
        HistoricalExamService histSvc = Mockito.mock(HistoricalExamService.class);
        Mockito.when(histSvc.runInNewTransaction(Mockito.any())).thenAnswer(inv -> {
            java.util.function.Supplier<?> s = inv.getArgument(0);
            return s.get();
        });

        ArchiveJobService svc = new ArchiveJobService(
                jobRepo,
                Mockito.mock(CourseRepository.class),
                Mockito.mock(HistoricalExamRepository.class),
                Mockito.mock(HistoricalQuestionRepository.class),
                histSvc,
                Mockito.mock(ImagePreprocessorService.class),
                new QuestionCropperService(),
                new PaperStructureParser(),
                Mockito.mock(QuestionTaggingService.class),
                Mockito.mock(ChromaService.class),
                new ArchiveProperties(),
                exec
        );

        ArchiveJob analyzingJob = new ArchiveJob();
        analyzingJob.setStatus(ArchiveJobStatus.ANALYZING);
        ArchiveJob processingJob = new ArchiveJob();
        processingJob.setStatus(ArchiveJobStatus.PROCESSING);
        Mockito.when(jobRepo.findByStatusIn(List.of(ArchiveJobStatus.ANALYZING, ArchiveJobStatus.PROCESSING)))
                .thenReturn(List.of(analyzingJob, processingJob));

        svc.failInterruptedJobsOnStartup();
        assertEquals(ArchiveJobStatus.FAILED, analyzingJob.getStatus());
        assertEquals("Interrupted by restart - retry", analyzingJob.getErrorMessage());
        assertEquals(ArchiveJobStatus.FAILED, processingJob.getStatus());
        assertEquals("Interrupted by restart - retry", processingJob.getErrorMessage());

        ArchiveJob awaitingJob = new ArchiveJob();
        awaitingJob.setId(42L);
        awaitingJob.setStatus(ArchiveJobStatus.AWAITING_CONFIRMATION);
        awaitingJob.setStructureProposal("{\"sections\":[{\"name\":\"A\",\"expectedCount\":10,\"marksEach\":2,\"totalMarks\":20,\"hasAlternatives\":false}]}");
        Mockito.when(jobRepo.findById(42L)).thenReturn(java.util.Optional.of(awaitingJob));
        Mockito.when(jobRepo.save(Mockito.any(ArchiveJob.class))).thenAnswer(inv -> inv.getArgument(0));

        // Positive integer validation on confirmStructure
        StructureProposal invalid = new StructureProposal();
        invalid.sections = List.of(new StructureProposal.SectionProposal("A", 0, 2, 0, false));
        assertThrows(IllegalArgumentException.class, () -> svc.confirmStructure(42L, invalid));

        StructureProposal valid = new StructureProposal();
        valid.sections = List.of(new StructureProposal.SectionProposal("MAIN", 5, 20, 999, false));
        ArchiveJob confirmed = svc.confirmStructure(42L, valid);
        assertEquals(ArchiveJobStatus.PROCESSING, confirmed.getStatus());
        assertEquals(28, confirmed.getProgressPercent());
        assertTrue(confirmed.getConfirmedStructure().contains("\"totalMarks\":100"));

        // skipConfirmation on an awaiting job copies automatic proposal
        ArchiveJob awaitingSkip = new ArchiveJob();
        awaitingSkip.setId(43L);
        awaitingSkip.setStatus(ArchiveJobStatus.AWAITING_CONFIRMATION);
        awaitingSkip.setStructureProposal("{\"sections\":[{\"name\":\"A\",\"expectedCount\":10,\"marksEach\":2,\"totalMarks\":20,\"hasAlternatives\":false}]}");
        Mockito.when(jobRepo.findById(43L)).thenReturn(java.util.Optional.of(awaitingSkip));

        ArchiveJob skipped = svc.skipConfirmation(43L);
        assertEquals(ArchiveJobStatus.PROCESSING, skipped.getStatus());
        assertEquals(awaitingSkip.getStructureProposal(), skipped.getConfirmedStructure());
    }

    @Test
    void testPartBAndCIndentedAlternativeBAndGarbledOrFallback() {
        PaperStructureParser parser = new PaperStructureParser();
        QuestionCropperService cropper = new QuestionCropperService(parser);

        BufferedImage img = new BufferedImage(1000, 900, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 1000, 900);
        g.setColor(Color.BLACK);
        g.fillRect(350, 60, 300, 22);  // PART B
        g.fillRect(60, 130, 600, 22);  // 11. (a) Explain ...
        g.fillRect(460, 200, 40, 18);  // Or
        g.fillRect(260, 260, 600, 22); // (b) Indented at x=0.26w (previously dropped by 0.21w limit!)
        g.fillRect(350, 360, 300, 22); // PART C
        g.fillRect(60, 430, 600, 22);  // 16. Split line without inline (a)
        g.fillRect(460, 500, 40, 18);  // Or
        g.fillRect(240, 560, 600, 22); // Garbled (b) prefix -> "6) Design 8x1 MUX..."
        g.dispose();

        List<LineToken> lines = List.of(
                new LineToken("PART B (1 x 13 = 13 Marks)", new Rectangle(350, 60, 300, 22)),
                new LineToken("11. (a) With neat diagram, explain 4-bit adder.", new Rectangle(60, 130, 600, 22)),
                new LineToken("Or", new Rectangle(460, 200, 40, 18)),
                new LineToken("(b) Describe S-R and T flip flops.", new Rectangle(260, 260, 600, 22)),
                new LineToken("PART C (1 x 15 = 15 Marks)", new Rectangle(350, 360, 300, 22)),
                new LineToken("16. Design 8 x 1 MUX.", new Rectangle(60, 430, 600, 22)),
                new LineToken("Or", new Rectangle(460, 500, 40, 18)),
                new LineToken("6) Implement full adder using decoder.", new Rectangle(240, 560, 600, 22))
        );

        CropResult res = cropper.detectAndCropFromLines(List.of(img), List.of(lines), region -> Collections.emptyList());
        assertEquals(4, res.questions.size(), "Must crop both (a) and (b) in Part B and Part C");
        assertEquals("11(a)", res.questions.get(0).questionNumber);
        assertEquals("a", res.questions.get(0).subChoice);
        assertEquals("11(b)", res.questions.get(1).questionNumber);
        assertEquals("b", res.questions.get(1).subChoice);
        assertEquals("16(a)", res.questions.get(2).questionNumber);
        assertEquals("a", res.questions.get(2).subChoice);
        assertEquals("16(b)", res.questions.get(3).questionNumber);
        assertEquals("b", res.questions.get(3).subChoice);
    }
}
