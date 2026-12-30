package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.config.FeatureFlagsProperties;
import com.nandhatech.nexusobe.controller.ConfigController;
import com.nandhatech.nexusobe.controller.DashboardController;
import com.nandhatech.nexusobe.controller.ExamController;
import com.nandhatech.nexusobe.controller.FeatureFlaggedController;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.*;
import com.nandhatech.nexusobe.repository.ExamRepository.FacultyDashboardExamRow;
import com.nandhatech.nexusobe.service.*;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class DashboardFlagsConfirmAllUnitTest {

    @Test
    void testDraftCleanupDeletesOnlyOldEmptyDraftsIdempotently() {
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        DraftCleanupService cleanup = new DraftCleanupService(examRepo, 1, "Asia/Kolkata");

        Faculty f = new Faculty();
        f.setId(1L);

        // 1. Old empty draft (no course, no generated slots, updated 3 days ago) -> DELETE
        Exam staleEmpty = new Exam("Untitled Subject", "DRAFT", f);
        staleEmpty.setId(1L);
        staleEmpty.setCourseId(null);
        staleEmpty.setHtmlContent("");
        staleEmpty.setUpdatedAt(LocalDateTime.now(ZoneId.of("Asia/Kolkata")).minusDays(3));

        // 2. Recent empty draft (2 hours old) -> KEEP
        Exam freshEmpty = new Exam("Untitled", "DRAFT", f);
        freshEmpty.setId(2L);
        freshEmpty.setCourseId(null);
        freshEmpty.setUpdatedAt(LocalDateTime.now(ZoneId.of("Asia/Kolkata")).minusHours(2));

        // 3. Old draft WITH course configured -> KEEP
        Exam oldWithCourse = new Exam("CAT-1 - CS3351", "DRAFT", f);
        oldWithCourse.setId(3L);
        oldWithCourse.setCourseId("CS3351");
        oldWithCourse.setUpdatedAt(LocalDateTime.now(ZoneId.of("Asia/Kolkata")).minusDays(5));

        // 4. Old draft WITH generated slots -> KEEP
        Exam oldWithSlots = new Exam("Draft", "DRAFT", f);
        oldWithSlots.setId(4L);
        oldWithSlots.setHtmlContent("<table><tr data-slot=\"A1\"><td>1</td></tr></table>");
        oldWithSlots.setUpdatedAt(LocalDateTime.now(ZoneId.of("Asia/Kolkata")).minusDays(5));

        Mockito.when(examRepo.findAll()).thenReturn(List.of(staleEmpty, freshEmpty, oldWithCourse, oldWithSlots));
        int removed1 = cleanup.cleanupEmptyStaleDrafts();
        assertEquals(1, removed1);
        Mockito.verify(examRepo, Mockito.times(1)).delete(staleEmpty);
        Mockito.verify(examRepo, Mockito.never()).delete(freshEmpty);
        Mockito.verify(examRepo, Mockito.never()).delete(oldWithCourse);
        Mockito.verify(examRepo, Mockito.never()).delete(oldWithSlots);

        // Second invocation when DB no longer has staleEmpty -> 0 removed (idempotent)
        Mockito.when(examRepo.findAll()).thenReturn(List.of(freshEmpty, oldWithCourse, oldWithSlots));
        int removed2 = cleanup.cleanupEmptyStaleDrafts();
        assertEquals(0, removed2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void testDashboardProjectionAndDuplicateConfigOnly() {
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        FacultyRepository facRepo = Mockito.mock(FacultyRepository.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-29T06:00:00Z"), ZoneId.of("Asia/Kolkata"));
        ExamCodeService codeSvc = new ExamCodeService(examRepo, null, fixedClock, "Asia/Kolkata");

        FacultyDashboardExamRow rowStaleDue = new FacultyDashboardExamRow() {
            public Long getId() { return 11L; }
            public String getPaperCode() { return "CS3351-CAT1-DEC26-01"; }
            public String getTitle() { return "CAT-1 - CS3351"; }
            public String getCourseId() { return "CS3351"; }
            public String getCourseName() { return "Digital Principles"; }
            public LocalDate getExamDate() { return LocalDate.of(2026, 12, 31); } // within 3 days
            public String getSession() { return "FN"; }
            public String getStatus() { return "DRAFT"; }
            public String getStage() { return "REVIEW"; }
            public Boolean getNeedsReview() { return true; }
            public String getHtmlContent() { return "<table><tr data-slot=\"A1\"></tr><tr data-slot=\"B11a\"></tr></table>"; }
            public String getPlanJson() { return "{}"; }
            public LocalDateTime getCreatedAt() { return LocalDateTime.of(2026, 12, 10, 9, 0); }
            public LocalDateTime getUpdatedAt() { return LocalDateTime.of(2026, 12, 15, 9, 0); } // > 7 days untouched
        };

        FacultyDashboardExamRow rowCompleted = new FacultyDashboardExamRow() {
            public Long getId() { return 12L; }
            public String getPaperCode() { return "CS3352-ESE-JAN27-01"; }
            public String getTitle() { return "END_SEM - CS3352"; }
            public String getCourseId() { return "CS3352"; }
            public String getCourseName() { return "Foundations of Data Science"; }
            public LocalDate getExamDate() { return LocalDate.of(2027, 1, 15); }
            public String getSession() { return "AN"; }
            public String getStatus() { return "COMPLETED"; }
            public String getStage() { return "FINISHED"; }
            public Boolean getNeedsReview() { return false; }
            public String getHtmlContent() { return "<table><tr data-slot=\"A1\"></tr><tr data-slot=\"B11a\"></tr><tr data-slot=\"C16a\"></tr></table>"; }
            public String getPlanJson() { return "{}"; }
            public LocalDateTime getCreatedAt() { return LocalDateTime.of(2026, 12, 28, 10, 0); }
            public LocalDateTime getUpdatedAt() { return LocalDateTime.of(2026, 12, 29, 10, 0); }
        };

        Mockito.when(examRepo.findFacultyDashboardRows(7L)).thenReturn(List.of(rowStaleDue, rowCompleted));

        DashboardController dashCtrl = new DashboardController(examRepo, facRepo, codeSvc);
        ResponseEntity<?> resp = dashCtrl.getFacultyDashboard(7L, null, null, null, null, null, 0, 20, null, null, "ROLE_FACULTY");
        assertEquals(200, resp.getStatusCode().value());

        Map<String, Object> body = (Map<String, Object>) resp.getBody();
        Map<String, Object> kpis = (Map<String, Object>) body.get("kpis");
        assertEquals(1, kpis.get("drafts"));
        assertEquals(1, kpis.get("completed"));
        assertEquals(1, kpis.get("dueSoon"));
        assertEquals(1, kpis.get("needsReview"));

        List<Map<String, Object>> attention = (List<Map<String, Object>>) body.get("attention");
        assertEquals(2, attention.size()); // DUE_SOON + STALE_DRAFT on row 11

        // Test duplicate copies config only into a CONFIGURE draft with fresh paper code
        Faculty fac = new Faculty();
        fac.setId(7L);
        fac.setFacultyId("FAC7");
        Exam src = new Exam("CAT-1 - CS3351", "COMPLETED", fac);
        src.setId(12L);
        src.setCourseId("CS3351");
        src.setPaperCode("CS3351-CAT1-DEC26-01");
        src.setExamDate(LocalDate.of(2026, 12, 31));
        src.setSession("AN");
        src.setHtmlContent("<table>old</table>");
        src.setPlanJson("{\"slots\":[]}");

        Mockito.when(examRepo.findById(12L)).thenReturn(Optional.of(src));
        Mockito.when(examRepo.findByPaperCodeStartingWith("CS3351-CAT1-DEC26-")).thenReturn(List.of(src));
        Mockito.when(examRepo.save(Mockito.any(Exam.class))).thenAnswer(inv -> {
            Exam saved = inv.getArgument(0);
            saved.setId(99L);
            return saved;
        });

        ExamController examCtrl = new ExamController();
        ReflectionTestUtils.setField(examCtrl, "examRepository", examRepo);
        ReflectionTestUtils.setField(examCtrl, "examCodeService", codeSvc);

        ResponseEntity<?> dupResp = examCtrl.duplicateExamConfig(12L, 7L, "FAC7", "ROLE_FACULTY");
        assertEquals(201, dupResp.getStatusCode().value());
        Map<String, Object> dupBody = (Map<String, Object>) dupResp.getBody();
        assertEquals("DRAFT", dupBody.get("status"));
        assertEquals("CONFIGURE", dupBody.get("stage"));
        assertEquals("", dupBody.get("htmlContent"));
        assertNull(dupBody.get("planJson"));
        assertEquals("CS3351-CAT1-DEC26-02", dupBody.get("paperCode"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testFeatureFlagsDefaultOffAndReturn404() {
        FeatureFlagsProperties flags = new FeatureFlagsProperties();
        assertTrue(flags.isQuestionBank());
        assertTrue(flags.isCourseAllocation());

        ConfigController cfgCtrl = new ConfigController(flags);
        ResponseEntity<?> cfgResp = cfgCtrl.getFeatures("ROLE_FACULTY");
        assertEquals(200, cfgResp.getStatusCode().value());
        Map<String, Boolean> flagMap = (Map<String, Boolean>) cfgResp.getBody();
        assertEquals(true, flagMap.get("questionBank"));
        assertEquals(true, flagMap.get("courseAllocation"));

        FeatureFlaggedController gateCtrl = new FeatureFlaggedController(flags);
        assertEquals(200, gateCtrl.questionBankGate().getStatusCode().value());
        assertEquals(200, gateCtrl.courseAllocationGate().getStatusCode().value());

        flags.setQuestionBank(false);
        assertEquals(404, gateCtrl.questionBankGate().getStatusCode().value());

        flags.setCourseAllocation(false);
        assertEquals(404, gateCtrl.courseAllocationGate().getStatusCode().value());
    }

    @Test
    void testConfirmAllSuggestedHighConfidenceAndSkipsInOneTransaction() {
        HistoricalExamRepository examRepo = Mockito.mock(HistoricalExamRepository.class);
        ChromaService chroma = Mockito.mock(ChromaService.class);
        HistoricalExamService svc = new HistoricalExamService(
                Mockito.mock(CourseRepository.class),
                examRepo,
                Mockito.mock(HistoricalQuestionRepository.class),
                Mockito.mock(ImagePreprocessorService.class),
                new QuestionCropperService(),
                new QuestionTaggingService(new NemotronService()),
                Mockito.mock(NemotronService.class),
                chroma
        );

        HistoricalExam exam = new HistoricalExam();
        exam.setId(55L);
        Course c = new Course();
        c.setCourseId("CS3351");
        exam.setCourse(c);

        HistoricalQuestion qOk = new HistoricalQuestion("1", "Define latch.", "A", "CO1", "K1", 2);
        qOk.setId(101L);
        qOk.setTagStatus("SUGGESTED");
        qOk.setConfidence(0.88);

        HistoricalQuestion qLowConf = new HistoricalQuestion("2", "Discuss edge.", "A", "CO2", "K2", 2);
        qLowConf.setId(102L);
        qLowConf.setTagStatus("SUGGESTED");
        qLowConf.setConfidence(0.55);

        HistoricalQuestion qMissingMarks = new HistoricalQuestion("3", "Draw circuit.", "B", "CO3", "K3", 2);
        qMissingMarks.setId(103L);
        qMissingMarks.setMarks(null);
        qMissingMarks.setTagStatus("SUGGESTED");
        qMissingMarks.setConfidence(0.91);

        HistoricalQuestion qAlreadyConfirmed = new HistoricalQuestion("4", "State theorem.", "A", "CO1", "K1", 2);
        qAlreadyConfirmed.setId(104L);
        qAlreadyConfirmed.setTagStatus("CONFIRMED");
        qAlreadyConfirmed.setConfidence(0.95);

        exam.setQuestions(new ArrayList<>(List.of(qOk, qLowConf, qMissingMarks, qAlreadyConfirmed)));
        Mockito.when(examRepo.findById(55L)).thenReturn(Optional.of(exam));
        Mockito.when(examRepo.save(Mockito.any(HistoricalExam.class))).thenAnswer(inv -> inv.getArgument(0));

        HistoricalExamService.ConfirmAllResult res = svc.confirmAllSuggested(55L, true);
        assertEquals(1, res.confirmed);
        assertEquals(2, res.skipped.size());
        assertEquals("CONFIRMED", qOk.getTagStatus());
        assertEquals("SUGGESTED", qLowConf.getTagStatus());
        assertEquals("SUGGESTED", qMissingMarks.getTagStatus());
        assertEquals("CONFIRMED", qAlreadyConfirmed.getTagStatus());
    }
}
