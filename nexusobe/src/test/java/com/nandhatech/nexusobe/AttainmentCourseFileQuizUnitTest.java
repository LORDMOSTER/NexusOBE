package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.BlueprintDef;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.McqOption;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.PlannedSlot;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.SlotContent;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.model.Assessment.AssessmentType;
import com.nandhatech.nexusobe.repository.*;
import com.nandhatech.nexusobe.service.*;
import com.nandhatech.nexusobe.service.AnswerKeyService.AnswerKeyItemDto;
import com.nandhatech.nexusobe.service.AttainmentService.AttainmentReportDto;
import com.nandhatech.nexusobe.service.CourseFileService.CourseFileManifestDto;
import com.nandhatech.nexusobe.service.CsvScoreParser.ParseResult;
import com.nandhatech.nexusobe.service.CsvScoreParser.QuestionColumnMeta;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService.ValidationResult;
import com.nandhatech.nexusobe.service.McqValidatorService.McqAggregateStats;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;

public class AttainmentCourseFileQuizUnitTest {

    private Faculty makeUser(Long id, String facultyId, String role, String collegeCode) {
        College col = new College();
        col.setCollegeCode(collegeCode);
        col.setCollegeName("Nandha College of Technology");
        Faculty f = new Faculty();
        f.setId(id);
        f.setFacultyId(facultyId);
        f.setFullName(facultyId);
        f.setEmail(facultyId.toLowerCase(Locale.ROOT) + "@test.edu");
        f.setRole(role);
        f.setCollege(col);
        f.setActive(true);
        return f;
    }

    private Course makeCourse(String code, String name, String collegeCode) {
        College col = new College();
        col.setCollegeCode(collegeCode);
        col.setCollegeName("Nandha College of Technology");
        Course c = new Course();
        c.setCourseId(code);
        c.setCourseName(name);
        c.setCollege(col);
        List<SyllabusUnit> units = new ArrayList<>();
        for (int u = 1; u <= 5; u++) {
            SyllabusUnit su = new SyllabusUnit();
            su.setUnitNumber(u);
            su.setUnitTitle("Unit " + u);
            su.setContent("Topic A" + u + ", Topic B" + u);
            su.setCourse(c);
            units.add(su);
        }
        c.setSyllabusUnits(units);
        return c;
    }

    private byte[] createSimplePdfBytes(String text) throws Exception {
        try (PDDocument doc = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 720);
                cs.showText(text);
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void testCsvScoreParserHandlesQuotesAndRejectsInvalidRows() {
        Map<Integer, QuestionColumnMeta> meta = new LinkedHashMap<>();
        meta.put(1, new QuestionColumnMeta("A1", "A1", "1", "CO1", 2.0));
        meta.put(2, new QuestionColumnMeta("A2", "A2", "2", "CO2", 2.0));

        String validCsv = "\uFEFF\"roll_no\", \"A1\" , \"A2\"\r\n"
                + "\" 21CS001 \", \"2\", \"1.5\"\r\n"
                + "21CS002, 1, 2\r\n";

        ParseResult okRes = CsvScoreParser.parse(validCsv, meta);
        assertFalse(okRes.hasErrors(), () -> "Unexpected errors: " + okRes.errors);
        assertEquals(2, okRes.rows.size());
        assertEquals("21CS001", okRes.rows.get(0).rollNo);
        assertEquals(2.0, okRes.rows.get(0).marksByColIndex.get(1));
        assertEquals(1.5, okRes.rows.get(0).marksByColIndex.get(2));

        String badCsv = "roll_no,A1,A2\n"
                + "21CS001,abc,2\n"
                + "21CS002,5,1\n"
                + "21CS001,1,1\n";

        ParseResult badRes = CsvScoreParser.parse(badCsv, meta);
        assertTrue(badRes.hasErrors());
        assertTrue(badRes.errors.stream().anyMatch(e -> e.contains("Non-numeric")));
        assertTrue(badRes.errors.stream().anyMatch(e -> e.contains("exceeds column max")));
        assertTrue(badRes.errors.stream().anyMatch(e -> e.contains("Duplicate roll_no")));
    }

    @Test
    void testAttainmentComputationWeightedLevelsAndRoleScope() {
        CoPoMappingRepository mapRepo = Mockito.mock(CoPoMappingRepository.class);
        AssessmentRepository assRepo = Mockito.mock(AssessmentRepository.class);
        AssessmentScoreRepository scoreRepo = Mockito.mock(AssessmentScoreRepository.class);
        AttainmentSettingsRepository settingsRepo = Mockito.mock(AttainmentSettingsRepository.class);
        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        CourseAllocationRepository allocRepo = Mockito.mock(CourseAllocationRepository.class);
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        FacultyRepository facultyRepo = Mockito.mock(FacultyRepository.class);

        Faculty fac = makeUser(10L, "FAC1", "ROLE_FACULTY", "NCT");
        Course course = makeCourse("CS3551", "Distributed Computing", "NCT");

        Mockito.when(facultyRepo.findByFacultyId("FAC1")).thenReturn(Optional.of(fac));
        Mockito.when(courseRepo.findById("CS3551")).thenReturn(Optional.of(course));
        Mockito.when(allocRepo.existsByCourseIdAndFacultyIdAndActiveTrue("CS3551", "FAC1")).thenReturn(true);
        Mockito.when(allocRepo.existsByCourseIdAndFacultyIdAndActiveTrue("OTHER", "FAC1")).thenReturn(false);
        Course otherCourse = makeCourse("OTHER", "Unassigned Course", "NCT");
        Mockito.when(courseRepo.findById("OTHER")).thenReturn(Optional.of(otherCourse));

        AttainmentSettings settings = new AttainmentSettings();
        settings.setCourseId("CS3551");
        settings.setTargetPercent(60.0);
        settings.setLevel3Threshold(70.0);
        settings.setLevel2Threshold(60.0);
        settings.setLevel1Threshold(50.0);
        settings.setInternalWeight(40.0);
        settings.setExternalWeight(60.0);
        Mockito.when(settingsRepo.findByCourseId("CS3551")).thenReturn(Optional.of(settings));

        Assessment cat1 = new Assessment();
        cat1.setId(1L);
        cat1.setCourseId("CS3551");
        cat1.setName("CAT-1");
        cat1.setType(AssessmentType.CAT1);
        cat1.setMaxMarks(20);
        cat1.setSemester("2026-27 ODD");

        Assessment ese = new Assessment();
        ese.setId(2L);
        ese.setCourseId("CS3551");
        ese.setName("End Sem");
        ese.setType(AssessmentType.ESE);
        ese.setMaxMarks(100);
        ese.setSemester("2026-27 ODD");

        Mockito.when(assRepo.findByCourseIdOrderByCreatedAtDescIdDesc("CS3551")).thenReturn(List.of(cat1, ese));

        // 4 students for CAT-1 CO1: 3 reach >= 60% (75% -> Level 3)
        List<AssessmentScore> catScores = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            AssessmentScore sc = new AssessmentScore();
            sc.setAssessmentId(1L);
            sc.setStudentRoll("21CS00" + i);
            sc.setSlotId("A1");
            sc.setQuestionNo("1");
            sc.setCoCode("CO1");
            sc.setMaxMarks(10.0);
            sc.setMarksObtained(i <= 3 ? 8.0 : 3.0);
            catScores.add(sc);
        }
        // 4 students for ESE CO1: 2 reach >= 60% (50% -> Level 1)
        List<AssessmentScore> eseScores = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            AssessmentScore sc = new AssessmentScore();
            sc.setAssessmentId(2L);
            sc.setStudentRoll("21CS00" + i);
            sc.setSlotId("B11a");
            sc.setQuestionNo("11a");
            sc.setCoCode("CO1");
            sc.setMaxMarks(10.0);
            sc.setMarksObtained(i <= 2 ? 7.0 : 4.0);
            eseScores.add(sc);
        }
        Mockito.when(scoreRepo.findByAssessmentIdIn(List.of(1L, 2L))).thenAnswer(inv -> {
            List<AssessmentScore> all = new ArrayList<>(catScores);
            all.addAll(eseScores);
            return all;
        });

        CoPoMapping m1 = new CoPoMapping();
        m1.setCourseId("CS3551");
        m1.setCoCode("CO1");
        m1.setPoCode("PO1");
        m1.setLevel(3);
        Mockito.when(mapRepo.findByCourseIdOrderByCoCodeAscPoCodeAsc("CS3551")).thenReturn(List.of(m1));

        CallerIdentityService identity = new CallerIdentityService(facultyRepo);
        AttainmentService svc = new AttainmentService(
                mapRepo, assRepo, scoreRepo, settingsRepo, courseRepo, allocRepo, examRepo, identity, null);

        // Role check: unallocated course blocked
        assertThrows(ForbiddenException.class, () -> svc.computeReport("OTHER", null, 10L, "FAC1"));

        AttainmentReportDto report = svc.computeReport("CS3551", null, 10L, "FAC1");
        assertEquals(3.0, report.coTable.get(0).internalLevel);
        assertEquals(1.0, report.coTable.get(0).externalLevel);
        // Combined = 3.0*0.40 + 1.0*0.60 = 1.80
        assertEquals(1.80, report.coTable.get(0).finalLevel);
        // PO1 = (1.80 * 3) / 3 = 1.80
        assertEquals(1.80, report.poTable.get(0).attainment);
    }

    @Test
    void testCourseFileManifestAndMergeWithPdfBoxValidation() throws Exception {
        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        CoPoMappingRepository mapRepo = Mockito.mock(CoPoMappingRepository.class);
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        AnswerKeyItemRepository akRepo = Mockito.mock(AnswerKeyItemRepository.class);
        AssessmentRepository assRepo = Mockito.mock(AssessmentRepository.class);
        AssessmentScoreRepository scoreRepo = Mockito.mock(AssessmentScoreRepository.class);
        AttainmentSettingsRepository settingsRepo = Mockito.mock(AttainmentSettingsRepository.class);
        CourseAllocationRepository allocRepo = Mockito.mock(CourseAllocationRepository.class);
        FacultyRepository facultyRepo = Mockito.mock(FacultyRepository.class);

        Faculty hod = makeUser(1L, "HOD1", "ROLE_HOD", "NCT");
        Course course = makeCourse("CS3551", "Distributed Computing", "NCT");

        Mockito.when(facultyRepo.findByFacultyId("HOD1")).thenReturn(Optional.of(hod));
        Mockito.when(courseRepo.findById("CS3551")).thenReturn(Optional.of(course));
        Mockito.when(mapRepo.countByCourseIdAndLevelGreaterThan("CS3551", 0)).thenReturn(5L);

        Exam completedPaper = new Exam();
        completedPaper.setId(55L);
        completedPaper.setCourseId("CS3551");
        completedPaper.setPaperCode("CS3551-CAT1-DEC26-01");
        completedPaper.setTitle("CAT-1");
        completedPaper.setStatus("COMPLETED");
        completedPaper.setApprovalStatus(ApprovalStatus.APPROVED);
        completedPaper.setApprovedByName("Dr. HOD");
        Mockito.when(examRepo.findAllByOrderByUpdatedAtDesc()).thenReturn(List.of(completedPaper));
        Mockito.when(akRepo.findByExamIdOrderByIdAsc(55L)).thenReturn(Collections.emptyList());

        CallerIdentityService identity = new CallerIdentityService(facultyRepo);
        AttainmentService attSvc = new AttainmentService(
                mapRepo, assRepo, scoreRepo, settingsRepo, courseRepo, allocRepo, examRepo, identity, null);
        CourseFileService cfService = new CourseFileService(
                courseRepo, mapRepo, examRepo, akRepo, assRepo, scoreRepo, attSvc, identity);

        CourseFileManifestDto manifest = cfService.buildManifest("CS3551", "2026-27 ODD", 1L, "HOD1");
        assertEquals(6, manifest.sections.size());
        assertEquals(4, manifest.requiredCompleteCount); // Cover, Syllabus, CO-PO Matrix, Question Papers ready (Attainment has 0 scores)
        assertEquals(5, manifest.requiredTotalCount);

        byte[] p1 = createSimplePdfBytes("Cover Page Section");
        byte[] p2 = createSimplePdfBytes("Syllabus Section");
        List<MultipartFile> validFiles = List.of(
                new MockMultipartFile("files", "01.pdf", "application/pdf", p1),
                new MockMultipartFile("files", "02.pdf", "application/pdf", p2)
        );
        byte[] merged = cfService.mergeSectionPdfs("CS3551", validFiles, List.of("Cover", "Syllabus"), 1L, "HOD1");
        assertTrue(merged.length > 100);
        try (PDDocument mergedDoc = Loader.loadPDF(merged)) {
            assertEquals(2, mergedDoc.getNumberOfPages());
            assertNotNull(mergedDoc.getDocumentCatalog().getDocumentOutline());
            assertNotNull(mergedDoc.getDocumentCatalog().getDocumentOutline().getFirstChild());
        }

        // Reject invalid non-PDF payload
        List<MultipartFile> badFiles = List.of(
                new MockMultipartFile("files", "bad.pdf", "application/pdf", "not-a-pdf-bytes".getBytes())
        );
        assertThrows(IllegalArgumentException.class,
                () -> cfService.mergeSectionPdfs("CS3551", badFiles, List.of("Bad"), 1L, "HOD1"));
    }

    @Test
    void testQuizBlueprintPaperCodeShuffleValidationAndCompactKey() {
        BlueprintConfigService bpService = new BlueprintConfigService();
        bpService.loadConfig();

        BlueprintDef quiz10 = bpService.getBlueprint("QUIZ", 1);
        assertEquals(10, quiz10.totalMarks);
        assertEquals(10, quiz10.slots.size());
        BlueprintDef quiz20 = bpService.getBlueprint("QUIZ", 2);
        assertEquals(20, quiz20.totalMarks);
        assertEquals(20, quiz20.slots.size());

        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        Mockito.when(examRepo.findByPaperCodeStartingWith(anyString())).thenReturn(Collections.emptyList());
        Mockito.when(examRepo.existsByPaperCode(anyString())).thenReturn(false);
        ExamCodeService codeService = new ExamCodeService(examRepo, null);
        String code = codeService.generate("CS3551", "QUIZ", LocalDate.of(2026, 12, 18));
        assertEquals("CS3551-QUIZ-DEC26-01", code);
        assertTrue(codeService.isValidPaperCode(code));

        // Verify seeded shuffling distributes A, B, C, D evenly
        ExamSlotValidatorService baseVal = new ExamSlotValidatorService(bpService, null);
        McqValidatorService mcqVal = new McqValidatorService(baseVal);
        McqAggregateStats stats = new McqAggregateStats(20);
        Map<String, Integer> dist = new HashMap<>();

        for (int i = 0; i < 20; i++) {
            SlotContent sc = new SlotContent();
            sc.stem = "Which protocol coordinates logical timestamps for task " + i + " across processes?";
            boolean useShorterCorrect = (i % 2 == 1);
            sc.options = new ArrayList<>(List.of(
                    new McqOption("A", useShorterCorrect ? "Scalar clock sync" : "Scalar clock ordering"),
                    new McqOption("B", "Two phase commit"),
                    new McqOption("C", useShorterCorrect ? "Distributed token ring" : "Token ring scheme"),
                    new McqOption("D", "Quorum gossip sync")
            ));
            sc.correctLabel = "A";
            mcqVal.shuffleOptionsSeeded(sc, 12345L, i);
            dist.merge(sc.correctLabel, 1, Integer::sum);

            PlannedSlot slot = new PlannedSlot();
            slot.id = "Q" + (i + 1);
            slot.part = "Q";
            slot.unit = (i / 4) + 1;
            slot.bloomLevel = "K2";
            ValidationResult vr = mcqVal.validateMcq(sc, slot, Collections.emptyList(), Collections.emptyList(), stats, 0.85);
            assertTrue(vr.valid, () -> "Unexpected MCQ failure: " + vr.violations);
            stats.record(sc);
        }
        assertEquals(5, dist.getOrDefault("A", 0));
        assertEquals(5, dist.getOrDefault("B", 0));
        assertEquals(5, dist.getOrDefault("C", 0));
        assertEquals(5, dist.getOrDefault("D", 0));
        assertTrue(stats.longestCorrectCount <= 8);

        // Verify >40% longest-option bias triggers violation on next longest-correct question
        stats.longestCorrectCount = 8; // already at 40% of 20
        SlotContent longestBiasMcq = new SlotContent();
        longestBiasMcq.stem = "Which mechanism guarantees causal message ordering?";
        longestBiasMcq.options = new ArrayList<>(List.of(
                new McqOption("A", "Vector clock ordering"),
                new McqOption("B", "Static polling mode"),
                new McqOption("C", "Token ring pass"),
                new McqOption("D", "Clock drift check")
        ));
        longestBiasMcq.correctLabel = "A";
        PlannedSlot biasSlot = new PlannedSlot();
        biasSlot.id = "Q19";
        biasSlot.part = "Q";
        ValidationResult biasRes = mcqVal.validateMcq(longestBiasMcq, biasSlot, Collections.emptyList(), Collections.emptyList(), stats, 0.85);
        assertFalse(biasRes.valid);
        assertTrue(biasRes.violations.stream().anyMatch(v -> v.contains("40%")));

        // Verify validator catches answer leak, long stem, and duplicate options
        SlotContent badMcq = new SlotContent();
        badMcq.stem = "In distributed shared memory systems why is Lamport logical timestamp scalar clock ordering guaranteed across every asynchronous network node during crash recovery?";
        badMcq.options = new ArrayList<>(List.of(
                new McqOption("A", "Scalar clock ordering"),
                new McqOption("B", "Scalar clock ordering"),
                new McqOption("C", "Token pass"),
                new McqOption("D", "All of the above")
        ));
        badMcq.correctLabel = "A";
        PlannedSlot qSlot = new PlannedSlot();
        qSlot.id = "Q1";
        qSlot.part = "Q";
        McqAggregateStats smallStats = new McqAggregateStats(5); // 10% cap -> 0 all/none allowed
        ValidationResult badRes = mcqVal.validateMcq(badMcq, qSlot, Collections.emptyList(), Collections.emptyList(), smallStats, 0.85);
        assertFalse(badRes.valid);
        assertTrue(badRes.violations.stream().anyMatch(v -> v.contains("25 words")));
        assertTrue(badRes.violations.stream().anyMatch(v -> v.contains("too similar")));
        assertTrue(badRes.violations.stream().anyMatch(v -> v.contains("leaks")));
        assertTrue(badRes.violations.stream().anyMatch(v -> v.contains("All/None of the above")));

        // Verify compact quiz key format "1-B, 2-D, ..."
        AnswerKeyItemDto ak1 = new AnswerKeyItemDto();
        ak1.slotId = "Q1";
        ak1.answerText = "B (Scalar clock ordering)";
        AnswerKeyItemDto ak2 = new AnswerKeyItemDto();
        ak2.slotId = "Q2";
        ak2.answerText = "D (Two phase commit)";
        assertEquals("1-B, 2-D", AnswerKeyService.buildCompactQuizKey(List.of(ak1, ak2)));
    }
}
