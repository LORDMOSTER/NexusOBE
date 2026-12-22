package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.model.InstitutionSettings;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.service.ExamCodeService;
import com.nandhatech.nexusobe.service.ExamTemplateBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

public class ExamCodeAndDateUnitTest {

    private List<Exam> store;
    private ExamRepository repo;
    private ExamCodeService codeService;

    @BeforeEach
    void setup() {
        store = new ArrayList<>();
        repo = mock(ExamRepository.class);

        when(repo.findByPaperCodeStartingWith(anyString())).thenAnswer(inv -> {
            String prefix = inv.getArgument(0);
            List<Exam> out = new ArrayList<>();
            for (Exam e : store) {
                if (e.getPaperCode() != null && e.getPaperCode().startsWith(prefix)) {
                    out.add(e);
                }
            }
            return out;
        });

        when(repo.existsByPaperCode(anyString())).thenAnswer(inv -> {
            String code = inv.getArgument(0);
            return store.stream().anyMatch(e -> code.equals(e.getPaperCode()));
        });

        when(repo.findAllByOrderByCreatedAtAscIdAsc()).thenAnswer(inv -> {
            List<Exam> copy = new ArrayList<>(store);
            copy.sort(Comparator.comparing(Exam::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(Exam::getId, Comparator.nullsLast(Comparator.naturalOrder())));
            return copy;
        });

        when(repo.saveAndFlush(any(Exam.class))).thenAnswer(inv -> {
            Exam e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId((long) (store.size() + 1));
            }
            store.removeIf(x -> Objects.equals(x.getId(), e.getId()));
            store.add(e);
            return e;
        });

        // Fixed clock: 2026-12-22 23:30:00 IST (18:00:00Z)
        Clock fixedIstClock = Clock.fixed(Instant.parse("2026-12-22T18:00:00Z"), ZoneId.of("Asia/Kolkata"));
        codeService = new ExamCodeService(repo, null, fixedIstClock, "Asia/Kolkata");
    }

    @Test
    void testSequentialGenerationAndWideningAfter99() {
        LocalDate dec26 = LocalDate.of(2026, 12, 25);
        Faculty f = new Faculty();

        Exam e1 = new Exam("CAT-1 - CS3551", "DRAFT", f);
        codeService.assignAndSaveWithRetry(e1, "cs 3551", "CAT-1", dec26);
        assertEquals("CS3551-CAT1-DEC26-01", e1.getPaperCode());

        Exam e2 = new Exam("CAT-1 - CS3551", "DRAFT", f);
        codeService.assignAndSaveWithRetry(e2, "CS3551", "CAT-1", dec26);
        assertEquals("CS3551-CAT1-DEC26-02", e2.getPaperCode());

        // Simulate existing -99
        Exam e99 = new Exam("CAT-1 - CS3551", "DRAFT", f);
        e99.setId(99L);
        e99.setPaperCode("CS3551-CAT1-DEC26-99");
        store.add(e99);

        Exam e100 = new Exam("CAT-1 - CS3551", "DRAFT", f);
        codeService.assignAndSaveWithRetry(e100, "CS3551", "CAT-1", dec26);
        assertEquals("CS3551-CAT1-DEC26-100", e100.getPaperCode());
        assertTrue(codeService.isValidPaperCode(e100.getPaperCode()));

        assertEquals("CS3551-ESE-DEC26-01", codeService.generate("CS3551", "END_SEM", dec26));
        assertEquals("CS3551-CAT2-DEC26-01", codeService.generate("CS3551", "CAT-2", dec26));
    }

    @Test
    void testUniqueConstraintRetryUpTo3Times() {
        LocalDate dec26 = LocalDate.of(2026, 12, 25);
        AtomicInteger calls = new AtomicInteger(0);
        when(repo.saveAndFlush(any(Exam.class))).thenAnswer(inv -> {
            Exam e = inv.getArgument(0);
            int c = calls.incrementAndGet();
            if (c < 3) {
                throw new DataIntegrityViolationException("Simulated unique constraint collision #" + c);
            }
            if (e.getId() == null) e.setId(1L);
            store.add(e);
            return e;
        });

        Exam e = new Exam("CAT-1 - CS3551", "DRAFT", new Faculty());
        codeService.assignAndSaveWithRetry(e, "CS3551", "CAT-1", dec26);
        assertEquals(3, calls.get());
        assertEquals("CS3551-CAT1-DEC26-03", e.getPaperCode());
    }

    @Test
    void testDraftDateMonthMoveRecomputesWhileCompletedRemainsFrozen() {
        LocalDate dec26 = LocalDate.of(2026, 12, 25);
        LocalDate jan27 = LocalDate.of(2027, 1, 10);

        Exam draft = new Exam("CAT-1 - CS3551", "DRAFT", new Faculty());
        draft.setCourseId("CS3551");
        draft.setExamDate(dec26);
        codeService.saveExamWithCodePolicy(draft, null, "CS3551", "CAT-1", dec26, false);
        assertEquals("CS3551-CAT1-DEC26-01", draft.getPaperCode());

        // Move draft date to Jan 2027 -> recomputes prefix & NN
        draft.setExamDate(jan27);
        codeService.saveExamWithCodePolicy(draft, "DRAFT", "CS3551", "CAT-1", jan27, false);
        assertEquals("CS3551-CAT1-JAN27-01", draft.getPaperCode());

        // Mark completed, then try saving with a different date -> code stays frozen
        draft.setStatus("COMPLETED");
        codeService.saveExamWithCodePolicy(draft, "COMPLETED", "CS3551", "CAT-1", dec26, false);
        assertEquals("CS3551-CAT1-JAN27-01", draft.getPaperCode());
    }

    @Test
    void testStartupBackfillOrdersByCreatedAtAndReplacesInvalidCodes() {
        Faculty f = new Faculty();
        Exam old1 = new Exam("CAT-1 - CS3551 Distributed Computing", "DRAFT", f);
        old1.setId(1L);
        old1.setCourseId("CS3551");
        old1.setCreatedAt(LocalDateTime.of(2026, 12, 10, 9, 0));
        old1.setPaperCode("C1ALL26"); // invalid legacy code

        Exam old2 = new Exam("CAT-1 - CS3551 Distributed Computing", "COMPLETED", f);
        old2.setId(2L);
        old2.setCourseId("CS3551");
        old2.setCreatedAt(LocalDateTime.of(2026, 12, 11, 9, 0));
        old2.setPaperCode(null);

        store.add(old2);
        store.add(old1);

        codeService.backfillLegacyExams();

        assertEquals("CS3551-CAT1-DEC26-01", old1.getPaperCode());
        assertEquals("CS3551-CAT1-DEC26-02", old2.getPaperCode());
        assertTrue(codeService.isValidPaperCode(old1.getPaperCode()));
        assertTrue(codeService.isValidPaperCode(old2.getPaperCode()));
    }

    @Test
    void testExamDateValidationAt1130PmIst() {
        // At 2026-12-22 23:30 IST (= 18:00 UTC), "today" in Asia/Kolkata MUST be 2026-12-22
        assertEquals(LocalDate.of(2026, 12, 22), codeService.todayInAppZone());
        assertDoesNotThrow(() -> codeService.validateExamDateNotPast(LocalDate.of(2026, 12, 22)));
        assertThrows(IllegalArgumentException.class,
                () -> codeService.validateExamDateNotPast(LocalDate.of(2026, 12, 21)));
    }

    @Test
    void testHeaderBuilderThreeColumnMetaAndCleanTitleLine() {
        ExamTemplateBuilder builder = new ExamTemplateBuilder();
        InstitutionSettings st = new InstitutionSettings();
        st.setInstitutionName("NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)");
        st.setLogoUrl("data:image/png;base64,iVBORw0KGgo=");
        st.setRollNoBoxes(13);
        st.setQpCodeBoxes(5);

        String html = builder.buildExamHeaderHtml(
                st,
                "B.E. / B.Tech. DEGREE EXAMINATIONS",
                "CAT-1",
                "CSE",
                "CS3551 - Distributed Computing",
                "2026-2027",
                "2026-12-25",
                "CS3551-CAT1-DEC26-01",
                "III / V",
                "100",
                "3 Hours",
                "FN"
        );

        assertTrue(html.contains("nx-hdr-brand-grid"));
        assertTrue(html.contains("nx-hdr-logo-spacer"));
        assertTrue(html.contains("nx-hdr-qp-box"));
        assertTrue(html.contains("B.E. / B.Tech. DEGREE EXAMINATIONS, CAT-1"));
        assertTrue(html.contains("Date : 25-12-2026 (FN)"));
        assertTrue(html.contains("Time : 3 Hours"));
        assertTrue(html.contains("Maximum : 100 Marks"));
        assertTrue(html.contains("CS3551-CAT1-DEC26-01"));
        assertFalse(html.contains("(2026-12-25)"));
        assertFalse(html.contains("null"));
        assertFalse(html.contains("undefined"));
        assertFalse(html.contains("()"));

        // When paperCode is unavailable, hide the Question Paper Code row completely
        String noCodeHtml = builder.buildExamHeaderHtml(
                st, "B.E. / B.Tech. DEGREE EXAMINATIONS", "CAT-1", "CSE",
                "CS3551 - Distributed Computing", "2026-2027", "2026-12-25",
                "", "III / V", "100", "3 Hours", "FN"
        );
        assertFalse(noCodeHtml.contains("Question Paper Code"));
        assertFalse(noCodeHtml.contains("nx-char-box-sm"));
    }
}
