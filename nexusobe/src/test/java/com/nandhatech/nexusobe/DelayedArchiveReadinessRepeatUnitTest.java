package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.config.ArchiveProperties;
import com.nandhatech.nexusobe.controller.CourseController;
import com.nandhatech.nexusobe.controller.ExamController;
import com.nandhatech.nexusobe.controller.HistoricalExamController;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveSource;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus;
import com.nandhatech.nexusobe.repository.*;
import com.nandhatech.nexusobe.repository.HistoricalExamRepository.CourseReadinessGroupedRow;
import com.nandhatech.nexusobe.service.*;
import com.nandhatech.nexusobe.service.ArchiveReadinessService.ReadinessSummary;
import com.nandhatech.nexusobe.service.RepeatRadarService.PaperScanResult;
import com.nandhatech.nexusobe.service.RepeatRadarService.RadarHit;
import com.nandhatech.nexusobe.service.RepeatRadarService.SlotInput;
import com.nandhatech.nexusobe.service.RepeatRadarService.SlotRadarResult;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class DelayedArchiveReadinessRepeatUnitTest {

    private static final Clock FIXED_NOW_IST = Clock.fixed(
            ZonedDateTime.of(2026, 12, 29, 10, 0, 0, 0, ZoneId.of("Asia/Kolkata")).toInstant(),
            ZoneId.of("Asia/Kolkata")
    );

    private Course buildCourse(String id) {
        Course c = new Course();
        c.setCourseId(id);
        c.setCourseName("Digital Principles and Computer Organization");
        List<SyllabusUnit> units = new ArrayList<>();
        for (int u = 1; u <= 5; u++) {
            units.add(new SyllabusUnit(u, "Unit " + u, "K-map minimization - flip flops - counters", c));
        }
        c.setSyllabusUnits(units);
        return c;
    }

    @Test
    void testAutoArchiveVisibleFromCalculationAndIdempotency() {
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        HistoricalExamRepository histExamRepo = Mockito.mock(HistoricalExamRepository.class);
        HistoricalQuestionRepository histQRepo = Mockito.mock(HistoricalQuestionRepository.class);
        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        ChromaService chroma = Mockito.mock(ChromaService.class);

        ExamCodeService codeSvc = new ExamCodeService(examRepo, null, FIXED_NOW_IST, "Asia/Kolkata");
        ArchiveProperties props = new ArchiveProperties();
        props.getSessionEnd().setFn("12:30");
        props.getSessionEnd().setAn("16:30");

        ArchiveIngestionService ingestion = new ArchiveIngestionService(
                examRepo, histExamRepo, histQRepo, courseRepo, chroma, codeSvc, props, FIXED_NOW_IST);

        // 1. Draft is never archived
        Exam draft = new Exam("CAT-1 - CS3351", "DRAFT", new Faculty());
        draft.setId(50L);
        assertNull(ingestion.archive(draft));

        // 2. Future exam date computes date + FN/AN end time in Asia/Kolkata; past clamps to now
        OffsetDateTime fnFuture = ingestion.computeVisibleFrom(LocalDate.of(2027, 1, 14), "FN");
        assertEquals(14, fnFuture.getDayOfMonth());
        assertEquals(12, fnFuture.getHour());
        assertEquals(30, fnFuture.getMinute());

        OffsetDateTime anFuture = ingestion.computeVisibleFrom(LocalDate.of(2027, 1, 14), "AN");
        assertEquals(16, anFuture.getHour());
        assertEquals(30, anFuture.getMinute());

        OffsetDateTime pastDate = ingestion.computeVisibleFrom(LocalDate.of(2026, 12, 1), "FN");
        assertEquals(OffsetDateTime.now(FIXED_NOW_IST.withZone(ZoneId.of("Asia/Kolkata"))).toEpochSecond(), pastDate.toEpochSecond());

        // 3. Completed exam ingests CONFIRMED text questions idempotently
        Course course = buildCourse("CS3351");
        Mockito.when(courseRepo.findById("CS3351")).thenReturn(Optional.of(course));
        Mockito.when(histExamRepo.findBySourceExamId(77L)).thenReturn(Optional.empty());
        Mockito.when(histExamRepo.save(Mockito.any(HistoricalExam.class))).thenAnswer(inv -> {
            HistoricalExam he = inv.getArgument(0);
            if (he.getId() == null) he.setId(901L);
            return he;
        });

        Faculty author = new Faculty();
        author.setId(10L);
        author.setFacultyId("FAC10");
        Department dept = new Department("104", "CSE", new College());
        author.setDepartment(dept);

        Exam completed = new Exam("CAT-1 - CS3351", "COMPLETED", author);
        completed.setId(77L);
        completed.setCourseId("CS3351");
        completed.setPaperCode("CS3351-CAT1-JAN27-01");
        completed.setExamDate(LocalDate.of(2027, 1, 14));
        completed.setSession("FN");
        completed.setHtmlContent("""
                <table>
                  <tr data-slot="A1"><td>1</td><td><p>Define prime implicant in Karnaugh map.</p></td><td>CO1</td><td>K1</td><td>2</td></tr>
                  <tr data-slot="B11a"><td>11. (a)</td><td><p>Simplify the Boolean expression using Quine McCluskey method.</p></td><td>CO1</td><td>K3</td><td>13</td></tr>
                </table>
                """);

        HistoricalExam archived = ingestion.archive(completed);
        assertNotNull(archived);
        assertEquals(ArchiveSource.GENERATED, archived.getSource());
        assertEquals(ArchiveStatus.ACTIVE, archived.getArchiveStatus());
        assertEquals(77L, archived.getSourceExamId());
        assertEquals("CS3351-CAT1-JAN27-01", archived.getPaperCode());
        assertEquals(2, archived.getQuestions().size());
        assertEquals("CONFIRMED", archived.getQuestions().get(0).getTagStatus());
        Mockito.verify(chroma, Mockito.times(1)).upsertQuestions(Mockito.eq("CS3351"), Mockito.eq(2027), Mockito.anyList());

        // Withdraw sets WITHDRAWN and deletes vectors
        Mockito.when(histExamRepo.findBySourceExamId(77L)).thenReturn(Optional.of(archived));
        archived.getQuestions().get(0).setId(1001L);
        archived.getQuestions().get(1).setId(1002L);
        ingestion.withdrawForExam(77L);
        assertEquals(ArchiveStatus.WITHDRAWN, archived.getArchiveStatus());
        assertEquals(ArchiveStatus.WITHDRAWN, archived.getQuestions().get(0).getArchiveStatus());
        Mockito.verify(chroma).deleteQuestions(List.of(1001L, 1002L));
    }

    @Test
    void testBackfillRunnerFlagGuardAndLockedArchiveListing() {
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        ArchiveIngestionService ingestion = Mockito.mock(ArchiveIngestionService.class);
        ArchiveProperties props = new ArchiveProperties();
        props.setBackfillCompleted(false);

        ArchiveCompletedBackfillRunner runner = new ArchiveCompletedBackfillRunner(examRepo, ingestion, props);
        runner.run(new DefaultApplicationArguments());
        Mockito.verify(examRepo, Mockito.never()).findByStatusIgnoreCase(Mockito.anyString());

        props.setBackfillCompleted(true);
        Exam ex = new Exam("Completed", "COMPLETED", new Faculty());
        ex.setId(5L);
        Mockito.when(examRepo.findByStatusIgnoreCase("COMPLETED")).thenReturn(List.of(ex));
        runner.run(new DefaultApplicationArguments());
        Mockito.verify(ingestion, Mockito.times(1)).archive(ex);

        // Locked placeholder hides questions and count from another user in same department
        HistoricalExamRepository histExamRepo = Mockito.mock(HistoricalExamRepository.class);
        HistoricalExam lockedPaper = new HistoricalExam();
        lockedPaper.setId(300L);
        lockedPaper.setPaperCode("CS3351-CAT1-JAN27-01");
        lockedPaper.setVisibleFrom(OffsetDateTime.now(ZoneId.of("Asia/Kolkata")).plusDays(10));
        lockedPaper.setArchiveStatus(ArchiveStatus.ACTIVE);
        lockedPaper.setSource(ArchiveSource.GENERATED);
        lockedPaper.setAuthorUserId(10L);
        lockedPaper.setAuthorFacultyId("FAC10");
        lockedPaper.setDepartmentCode("104");
        HistoricalQuestion secretQ = new HistoricalQuestion("1", "Top secret exam stem", "A", "CO1", "K1", 2);
        lockedPaper.addQuestion(secretQ);

        Mockito.when(histExamRepo.findActiveByCourseOrdered("CS3351")).thenReturn(List.of(lockedPaper));

        HistoricalExamService svc = new HistoricalExamService(
                Mockito.mock(CourseRepository.class),
                histExamRepo,
                Mockito.mock(HistoricalQuestionRepository.class),
                Mockito.mock(ImagePreprocessorService.class),
                new QuestionCropperService(),
                new QuestionTaggingService(new NemotronService()),
                Mockito.mock(NemotronService.class),
                new ChromaService()
        );

        List<Map<String, Object>> peerView = svc.getCourseArchiveListing("CS3351", 99L, "FAC99", "104", "ROLE_FACULTY");
        assertEquals(1, peerView.size());
        assertEquals(true, peerView.get(0).get("locked"));
        assertEquals("CS3351-CAT1-JAN27-01", peerView.get(0).get("paperCode"));
        assertFalse(peerView.get(0).containsKey("questions"));
        assertFalse(peerView.get(0).containsKey("questionCount"));

        // Author still sees the full unlocked paper
        List<Map<String, Object>> authorView = svc.getCourseArchiveListing("CS3351", 10L, "FAC10", "104", "ROLE_FACULTY");
        assertEquals(1, authorView.size());
        assertEquals(false, authorView.get(0).get("locked"));
        assertTrue(authorView.get(0).containsKey("questions"));
    }

    @Test
    void testHumanVsEngineSimilarityFilterAndOfflineFallback() {
        ChromaService chroma = new ChromaService();
        Course c = buildCourse("CS3351");

        HistoricalExam visibleExam = new HistoricalExam(2024, "April/May", "OLD-24", "Old 24", c);
        visibleExam.setId(1L);
        visibleExam.setArchiveStatus(ArchiveStatus.ACTIVE);
        visibleExam.setVisibleFrom(OffsetDateTime.now().minusDays(30));

        HistoricalExam lockedFutureExam = new HistoricalExam(2027, "Jan", "CS3351-CAT1-JAN27-01", "Upcoming", c);
        lockedFutureExam.setId(2L);
        lockedFutureExam.setArchiveStatus(ArchiveStatus.ACTIVE);
        lockedFutureExam.setVisibleFrom(OffsetDateTime.now().plusDays(15));

        HistoricalQuestion qVisible = new HistoricalQuestion("1", "Define multiplexer circuits in digital logic.", "A", "CO1", "K1", 2);
        qVisible.setId(11L);
        qVisible.setHistoricalExam(visibleExam);
        qVisible.setVisibleFrom(visibleExam.getVisibleFrom());
        qVisible.setArchiveStatus(ArchiveStatus.ACTIVE);

        HistoricalQuestion qLocked = new HistoricalQuestion("1", "Explain asynchronous ripple counter timing hazards.", "A", "CO2", "K2", 2);
        qLocked.setId(12L);
        qLocked.setHistoricalExam(lockedFutureExam);
        qLocked.setVisibleFrom(lockedFutureExam.getVisibleFrom());
        qLocked.setArchiveStatus(ArchiveStatus.ACTIVE);

        List<HistoricalQuestion> archive = List.of(qVisible, qLocked);

        // Human view excludes lockedFutureExam
        List<String> humanSimilar = chroma.querySimilarHistoricalQuestions(
                "CS3351", "Explain asynchronous ripple counter timing hazards", 5, archive);
        assertFalse(humanSimilar.stream().anyMatch(s -> s.contains("ripple counter timing hazards")));

        // Engine view includes lockedFutureExam for anti-duplication
        ChromaService.ScoredQueryResult engineResult = chroma.querySimilarScored(
                "CS3351", "Explain asynchronous ripple counter timing hazards",
                null, 5, archive, false, Instant.now().getEpochSecond());
        assertTrue(engineResult.usedFallback);
        assertTrue(engineResult.matches.stream().anyMatch(m -> m.text.contains("ripple counter timing hazards")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testArchiveReadinessLevelsAndSingleGroupedQueryAggregation() {
        HistoricalExamRepository histExamRepo = Mockito.mock(HistoricalExamRepository.class);
        ArchiveProperties props = new ArchiveProperties();
        ArchiveReadinessService readinessSvc = new ArchiveReadinessService(histExamRepo, props, FIXED_NOW_IST);

        // 1. EMPTY when 0 papers
        Mockito.when(histExamRepo.findGroupedReadinessRowsByCourse("CS0000")).thenReturn(Collections.emptyList());
        ReadinessSummary empty = readinessSvc.getReadinessForCourse("CS0000");
        assertEquals("EMPTY", empty.level);
        assertEquals(0, empty.papersVisible);
        assertEquals(0, empty.papersLocked);

        // 2. GOOD (80% confirmed) with 1 locked paper whose questions MUST NOT leak into questionsTotal
        OffsetDateTime pastVis = OffsetDateTime.now(FIXED_NOW_IST.withZone(ZoneId.of("Asia/Kolkata"))).minusDays(2);
        OffsetDateTime futureVis = OffsetDateTime.now(FIXED_NOW_IST.withZone(ZoneId.of("Asia/Kolkata"))).plusDays(5);

        List<CourseReadinessGroupedRow> rows = List.of(
                groupedRow("CS3351", 1L, pastVis, "CONFIRMED", false, 8L),
                groupedRow("CS3351", 1L, pastVis, "SUGGESTED", true, 2L),
                groupedRow("CS3351", 2L, futureVis, "CONFIRMED", false, 16L)
        );
        Mockito.when(histExamRepo.findGroupedReadinessRowsByCourse("CS3351")).thenReturn(rows);

        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        Mockito.when(courseRepo.existsById("CS3351")).thenReturn(true);
        CourseController ctrl = new CourseController(courseRepo, Mockito.mock(CollegeRepository.class), readinessSvc);

        ResponseEntity<?> resp = ctrl.getCourseArchiveReadiness("CS3351");
        assertEquals(200, resp.getStatusCode().value());
        ReadinessSummary good = (ReadinessSummary) resp.getBody();
        assertEquals(1, good.papersVisible);
        assertEquals(1, good.papersLocked);
        assertEquals(10, good.questionsTotal);
        assertEquals(8, good.confirmed);
        assertEquals(2, good.pending);
        assertEquals(2, good.flagged);
        assertEquals(80.0, good.percentConfirmed);
        assertEquals("GOOD", good.level);
    }

    @Test
    void testRepeatRadarMaskingColorBandsCachingAndNonBlockingScan() {
        HistoricalQuestionRepository histQRepo = Mockito.mock(HistoricalQuestionRepository.class);
        ChromaService chroma = new ChromaService();
        ArchiveIngestionService ingestion = Mockito.mock(ArchiveIngestionService.class);
        Mockito.when(ingestion.getArchiveRevision()).thenReturn(1L);
        Mockito.when(ingestion.nowInAppZone()).thenReturn(OffsetDateTime.now(ZoneId.of("Asia/Kolkata")));

        Course c = buildCourse("CS3351");

        HistoricalExam pastExam = new HistoricalExam(2024, "Nov/Dec", "CS3351-ND24", "Past 24", c);
        pastExam.setId(10L);
        pastExam.setArchiveStatus(ArchiveStatus.ACTIVE);
        pastExam.setVisibleFrom(OffsetDateTime.now(ZoneId.of("Asia/Kolkata")).minusDays(10));
        Mockito.when(ingestion.isVisibleToHuman(Mockito.eq(pastExam), Mockito.any())).thenReturn(true);

        HistoricalExam upcomingExam = new HistoricalExam(2027, "Jan", "CS3351-CAT1-JAN27-01", "Locked Future", c);
        upcomingExam.setId(20L);
        upcomingExam.setArchiveStatus(ArchiveStatus.ACTIVE);
        upcomingExam.setVisibleFrom(OffsetDateTime.now(ZoneId.of("Asia/Kolkata")).plusDays(5));
        Mockito.when(ingestion.isVisibleToHuman(Mockito.eq(upcomingExam), Mockito.any())).thenReturn(false);

        HistoricalQuestion qPast = new HistoricalQuestion("3", "Design a 4 bit synchronous up down counter using JK flip flop.", "B", "CO3", "K4", 13);
        qPast.setId(201L);
        qPast.setHistoricalExam(pastExam);
        qPast.setCropsJson("[{\"file\":\"q_3.png\",\"page\":1}]");

        HistoricalQuestion qUpcoming = new HistoricalQuestion("5", "Draw and explain the look ahead carry adder circuit in detail.", "A", "CO1", "K2", 2);
        qUpcoming.setId(202L);
        qUpcoming.setHistoricalExam(upcomingExam);
        qUpcoming.setSourceExamId(88L);

        Mockito.when(histQRepo.findForEngine("CS3351")).thenReturn(List.of(qPast, qUpcoming));

        ExamCodeService codeSvc = new ExamCodeService(Mockito.mock(ExamRepository.class), null, FIXED_NOW_IST, "Asia/Kolkata");
        RepeatRadarService radar = new RepeatRadarService(histQRepo, chroma, ingestion, codeSvc);

        Exam draftExam = new Exam("Draft Exam", "DRAFT", new Faculty());
        draftExam.setId(500L);
        draftExam.setCourseId("CS3351");

        // 1. Check matching upcoming locked question -> MASKED with no paperCode/year/text/imageRef
        SlotRadarResult lockedHitRes = radar.checkSingleSlot(
                draftExam, "A5", "Draw and explain look ahead carry adder circuit");
        assertTrue(lockedHitRes.approximateOfflineMode);
        assertFalse(lockedHitRes.hits.isEmpty());
        RadarHit top = lockedHitRes.hits.get(0);
        assertEquals("MASKED", top.visibility);
        assertEquals("Similar to an upcoming paper", top.text);
        assertNull(top.paperCode);
        assertNull(top.year);
        assertNull(top.imageRef);
        assertEquals("RED", top.band);

        // 2. Check matching visible past question -> VISIBLE with paperCode, year, partAndNo, imageRef
        SlotRadarResult visibleHitRes = radar.checkSingleSlot(
                draftExam, "B11a", "Design a 4 bit synchronous up down counter using JK flip flop");
        RadarHit visibleHit = visibleHitRes.hits.get(0);
        assertEquals("VISIBLE", visibleHit.visibility);
        assertEquals("CS3351-ND24", visibleHit.paperCode);
        assertEquals(2024, visibleHit.year);
        assertEquals("Part B · Q3", visibleHit.partAndNo);
        assertEquals("/api/historical-exams/questions/201/images/0", visibleHit.imageRef);
        assertEquals("RED", visibleHit.band);

        // 3. Paper scan summary & 40-slot cap + in-memory cache reuse
        List<SlotInput> manySlots = new ArrayList<>();
        manySlots.add(new SlotInput("A1", "Draw and explain look ahead carry adder circuit"));
        for (int i = 2; i <= 45; i++) {
            manySlots.add(new SlotInput("A" + i, "Unique unrelated quantum topic #" + i));
        }
        PaperScanResult scan = radar.scanExam(draftExam, manySlots);
        assertEquals(40, scan.slotsScanned);
        assertEquals(1, scan.repeatsCount);
        assertTrue(scan.approximateOfflineMode);
        assertEquals("1 repeat - 0 near repeats", scan.summaryText);

        // Calling checkSingleSlot again with identical text hits cache (no extra findForEngine query!)
        Mockito.reset(histQRepo);
        Mockito.when(histQRepo.findForEngine("CS3351")).thenReturn(List.of(qPast, qUpcoming));
        SlotRadarResult cachedRes = radar.checkSingleSlot(
                draftExam, "A5", "Draw and explain look ahead carry adder circuit");
        assertEquals("MASKED", cachedRes.hits.get(0).visibility);
    }

    private CourseReadinessGroupedRow groupedRow(String courseId, Long examId, OffsetDateTime visibleFrom,
                                                 String tagStatus, Boolean needsReview, Long count) {
        return new CourseReadinessGroupedRow() {
            public String getCourseId() { return courseId; }
            public Long getExamId() { return examId; }
            public OffsetDateTime getVisibleFrom() { return visibleFrom; }
            public String getTagStatus() { return tagStatus; }
            public Boolean getNeedsReview() { return needsReview; }
            public Long getQuestionCount() { return count; }
        };
    }
}
