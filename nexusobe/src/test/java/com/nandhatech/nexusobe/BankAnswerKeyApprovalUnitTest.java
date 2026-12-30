package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.config.ArchiveProperties;
import com.nandhatech.nexusobe.config.FeatureFlagsProperties;
import com.nandhatech.nexusobe.exception.ConflictException;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.model.BankQuestion.BankStatus;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus;
import com.nandhatech.nexusobe.repository.*;
import com.nandhatech.nexusobe.service.*;
import com.nandhatech.nexusobe.service.AnswerKeyService.AnswerKeyBundleDto;
import com.nandhatech.nexusobe.service.AnswerKeyService.AnswerKeyExportDto;
import com.nandhatech.nexusobe.service.AnswerKeyService.SchemePoint;
import com.nandhatech.nexusobe.service.ApprovalService.ApprovalDetailDto;
import com.nandhatech.nexusobe.service.ApprovalService.VerifyHashResult;
import com.nandhatech.nexusobe.service.QuestionBankService.BrowseResult;
import com.nandhatech.nexusobe.service.QuestionBankService.ManualCreateRequest;
import com.nandhatech.nexusobe.service.QuestionBankService.PromoteRequest;
import com.nandhatech.nexusobe.service.QuestionBankService.PromoteResult;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;

public class BankAnswerKeyApprovalUnitTest {

    private Faculty makeUser(Long id, String facultyId, String name, String role, String collegeCode, String deptCode) {
        College col = new College();
        col.setCollegeCode(collegeCode);
        col.setCollegeName("Test Institute");
        Department dept = new Department();
        dept.setDepartmentCode(deptCode);
        dept.setDepartmentName(deptCode + " Dept");
        dept.setCollege(col);
        Faculty f = new Faculty();
        f.setId(id);
        f.setFacultyId(facultyId);
        f.setFullName(name);
        f.setEmail(facultyId.toLowerCase(Locale.ROOT) + "@test.edu");
        f.setRole(role);
        f.setCollege(col);
        f.setDepartment(dept);
        f.setActive(true);
        return f;
    }

    private Course makeCourse(String id, String collegeCode) {
        College col = new College();
        col.setCollegeCode(collegeCode);
        Course c = new Course();
        c.setCourseId(id);
        c.setCourseName("Operating Systems");
        c.setCollege(col);
        return c;
    }

    @Test
    void testQuestionBankPromoteDedupeApprovalsCooldownAndUsage() {
        BankQuestionRepository bqRepo = Mockito.mock(BankQuestionRepository.class);
        BankUsageRepository usageRepo = Mockito.mock(BankUsageRepository.class);
        HistoricalQuestionRepository hqRepo = Mockito.mock(HistoricalQuestionRepository.class);
        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        FacultyRepository facRepo = Mockito.mock(FacultyRepository.class);
        NotificationRepository notifRepo = Mockito.mock(NotificationRepository.class);
        ActivityEventRepository actRepo = Mockito.mock(ActivityEventRepository.class);

        CallerIdentityService callerSvc = new CallerIdentityService(facRepo);
        NotificationService notifSvc = new NotificationService(notifRepo, callerSvc);
        ActivityLogger actLogger = new ActivityLogger(actRepo, Clock.systemUTC());
        FeatureFlagsProperties flags = new FeatureFlagsProperties();
        assertTrue(flags.isQuestionBank());

        Faculty hod = makeUser(1L, "HOD01", "Dr HOD", "ROLE_HOD", "NCT", "CSE");
        Faculty fac = makeUser(2L, "FAC01", "Prof A", "ROLE_FACULTY", "NCT", "CSE");
        Course course = makeCourse("CS3401", "NCT");

        Mockito.when(facRepo.findByFacultyId("HOD01")).thenReturn(Optional.of(hod));
        Mockito.when(facRepo.findByFacultyId("FAC01")).thenReturn(Optional.of(fac));
        Mockito.when(facRepo.findAll()).thenReturn(List.of(hod, fac));
        Mockito.when(courseRepo.findById("CS3401")).thenReturn(Optional.of(course));

        List<BankQuestion> bankStore = new ArrayList<>();
        Mockito.when(bqRepo.findByCourseIdAndTextHash(eq("CS3401"), anyString())).thenAnswer(inv -> {
            String h = inv.getArgument(1);
            return bankStore.stream().filter(b -> "CS3401".equals(b.getCourseId()) && h.equals(b.getTextHash())).findFirst();
        });
        Mockito.when(bqRepo.save(any(BankQuestion.class))).thenAnswer(inv -> {
            BankQuestion b = inv.getArgument(0);
            if (b.getId() == null) {
                b.setId((long) (bankStore.size() + 1));
                bankStore.add(b);
            }
            return b;
        });
        Mockito.when(bqRepo.findById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return bankStore.stream().filter(b -> Objects.equals(b.getId(), id)).findFirst();
        });
        Mockito.when(bqRepo.findAll(any(org.springframework.data.jpa.domain.Specification.class)))
                .thenAnswer(inv -> new ArrayList<>(bankStore));

        ArchiveIngestionService archiveSvc = new ArchiveIngestionService(
                examRepo, Mockito.mock(HistoricalExamRepository.class), hqRepo,
                courseRepo, Mockito.mock(ChromaService.class),
                new ExamCodeService(examRepo, null), new ArchiveProperties(), null);

        QuestionBankService qbSvc = new QuestionBankService(
                bqRepo, usageRepo, hqRepo, courseRepo, examRepo, facRepo,
                callerSvc, notifSvc, actLogger, flags, new ExamTemplateBuilder(),
                archiveSvc, new ExamCodeService(examRepo, null));

        // 1. Archive promote accepts only CONFIRMED + currently human-visible
        HistoricalExam visibleExam = new HistoricalExam();
        visibleExam.setId(10L);
        visibleExam.setCourse(course);
        visibleExam.setArchiveStatus(ArchiveStatus.ACTIVE);
        visibleExam.setVisibleFrom(OffsetDateTime.now().minusDays(2));

        HistoricalExam futureExam = new HistoricalExam();
        futureExam.setId(11L);
        futureExam.setCourse(course);
        futureExam.setArchiveStatus(ArchiveStatus.ACTIVE);
        futureExam.setVisibleFrom(OffsetDateTime.now().plusDays(5));

        HistoricalQuestion qVisibleConfirmed = new HistoricalQuestion("1", "Define process control block.", "A", "CO1", "K1", 2);
        qVisibleConfirmed.setId(101L);
        qVisibleConfirmed.setUnitNumber(1);
        qVisibleConfirmed.setTagStatus("CONFIRMED");
        qVisibleConfirmed.setHistoricalExam(visibleExam);

        HistoricalQuestion qDuplicateWhitespace = new HistoricalQuestion("2", "  DEFINE   process control   block. ", "A", "CO1", "K1", 2);
        qDuplicateWhitespace.setId(102L);
        qDuplicateWhitespace.setUnitNumber(1);
        qDuplicateWhitespace.setTagStatus("CONFIRMED");
        qDuplicateWhitespace.setHistoricalExam(visibleExam);

        HistoricalQuestion qUnconfirmed = new HistoricalQuestion("3", "Define semaphore.", "A", "CO2", "K1", 2);
        qUnconfirmed.setId(103L);
        qUnconfirmed.setTagStatus("SUGGESTED");
        qUnconfirmed.setHistoricalExam(visibleExam);

        HistoricalQuestion qFutureLocked = new HistoricalQuestion("4", "Explain deadlock avoidance.", "B", "CO3", "K2", 13);
        qFutureLocked.setId(104L);
        qFutureLocked.setTagStatus("CONFIRMED");
        qFutureLocked.setHistoricalExam(futureExam);

        Mockito.when(hqRepo.findAllById(anyIterable()))
                .thenReturn(List.of(qVisibleConfirmed, qDuplicateWhitespace, qUnconfirmed, qFutureLocked));

        PromoteRequest prReq = new PromoteRequest();
        prReq.historicalQuestionIds = List.of(101L, 102L, 103L, 104L);
        PromoteResult pRes = qbSvc.promoteFromArchive(prReq, null, "HOD01");
        assertEquals(1, pRes.added);
        assertEquals(1, pRes.skippedDuplicates);
        assertEquals(2, pRes.skippedNotEligible);

        // 2. Faculty manual add starts PENDING_APPROVAL; HOD approves; faculty cannot approve
        ManualCreateRequest manual = new ManualCreateRequest();
        manual.courseId = "CS3401";
        manual.part = "A";
        manual.unit = 2;
        manual.co = "CO2";
        manual.kLevel = "K2";
        manual.marks = 2;
        manual.stem = "Distinguish preemptive and non-preemptive scheduling.";
        QuestionBankService.BankQuestionDto submitted = qbSvc.createManual(manual, null, "FAC01");
        assertEquals("PENDING_APPROVAL", submitted.status);

        // Normalized duplicate conflict
        manual.stem = "  distinguish PREEMPTIVE and   non-preemptive scheduling. ";
        assertThrows(ConflictException.class, () -> qbSvc.createManual(manual, null, "HOD01"));

        assertThrows(ForbiddenException.class, () -> qbSvc.approveQuestion(submitted.id, null, "FAC01"));
        QuestionBankService.BankQuestionDto approvedDto = qbSvc.approveQuestion(submitted.id, null, "HOD01");
        assertEquals("APPROVED", approvedDto.status);

        // 3. Usage matching on completed exam & cooldown hiding (window = 2)
        Exam completed = new Exam();
        completed.setId(500L);
        completed.setCourseId("CS3401");
        completed.setStatus("COMPLETED");
        completed.setPaperCode("CS3401-CAT1-DEC26-01");
        completed.setHtmlContent("<table><tbody>"
                + "<tr data-slot=\"A1\"><td>1</td><td><p>Define process control block.</p></td><td>CO1</td><td>K1</td><td>2</td></tr>"
                + "</tbody></table>");

        List<BankUsage> usageStore = new ArrayList<>();
        Mockito.when(usageRepo.existsByBankQuestionIdAndExamId(anyLong(), eq(500L))).thenReturn(false);
        Mockito.when(usageRepo.save(any(BankUsage.class))).thenAnswer(inv -> {
            BankUsage u = inv.getArgument(0);
            u.setId((long) (usageStore.size() + 1));
            usageStore.add(u);
            return u;
        });
        int used = qbSvc.recordUsageForCompletedExam(completed);
        assertEquals(1, used);
        assertEquals(1, bankStore.get(0).getUsedCount());

        Mockito.when(usageRepo.findByCourseIdAndExamTypeOrderByUsedAtDescIdDesc("CS3401", "CAT1"))
                .thenReturn(usageStore);
        BrowseResult hiddenCooling = qbSvc.browse(
                null, "FAC01", "CS3401", null, null, null, null, null, null, null, null,
                "CAT1", false, "lru", 0, 20);
        assertEquals(1, hiddenCooling.coolingHiddenCount);
        assertEquals(1, hiddenCooling.total); // submitted item #2 still visible, item #1 cooling hidden

        BrowseResult withCooling = qbSvc.browse(
                null, "FAC01", "CS3401", null, null, null, null, null, null, null, null,
                "CAT1", true, "lru", 0, 20);
        assertEquals(2, withCooling.total);
    }

    @Test
    void testAnswerKeyValidationRetriesAndAccessControl() {
        AnswerKeyItemRepository akRepo = Mockito.mock(AnswerKeyItemRepository.class);
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        FacultyRepository facRepo = Mockito.mock(FacultyRepository.class);
        NemotronService ai = Mockito.mock(NemotronService.class);
        CallerIdentityService callerSvc = new CallerIdentityService(facRepo);

        Faculty author = makeUser(2L, "FAC01", "Prof Author", "ROLE_FACULTY", "NCT", "CSE");
        Faculty otherFac = makeUser(3L, "FAC02", "Prof Other", "ROLE_FACULTY", "NCT", "CSE");
        Mockito.when(facRepo.findByFacultyId("FAC01")).thenReturn(Optional.of(author));
        Mockito.when(facRepo.findByFacultyId("FAC02")).thenReturn(Optional.of(otherFac));

        Exam exam = new Exam();
        exam.setId(88L);
        exam.setFaculty(author);
        exam.setCreatedBy("FAC01");
        exam.setCourseId("CS3401");
        exam.setPaperCode("CS3401-CAT1-DEC26-01");
        exam.setTitle("CAT1 - CS3401 Operating Systems");
        exam.setHtmlContent("<table><tbody>"
                + "<tr data-slot=\"A1\"><td>1</td><td><p>Define thrashing.</p></td><td>CO1</td><td>K1</td><td>2</td></tr>"
                + "<tr data-slot=\"B11a\"><td>11. (a)</td><td><p>Draw the architecture diagram of UNIX kernel and explain system calls.</p></td><td rowspan=\"3\">CO2</td><td rowspan=\"3\">K2</td><td rowspan=\"3\">13</td></tr>"
                + "</tbody></table>");
        Mockito.when(examRepo.findById(88L)).thenReturn(Optional.of(exam));

        List<AnswerKeyItem> store = new ArrayList<>();
        Mockito.when(akRepo.findByExamIdAndSlotId(eq(88L), anyString())).thenAnswer(inv -> {
            String sid = inv.getArgument(1);
            return store.stream().filter(it -> sid.equals(it.getSlotId())).findFirst();
        });
        Mockito.when(akRepo.save(any(AnswerKeyItem.class))).thenAnswer(inv -> {
            AnswerKeyItem item = inv.getArgument(0);
            if (item.getId() == null) {
                item.setId((long) (store.size() + 1));
                store.add(item);
            }
            return item;
        });
        Mockito.when(akRepo.findByExamIdOrderByIdAsc(88L)).thenAnswer(inv -> store);

        AnswerKeyService svc = new AnswerKeyService(akRepo, examRepo, callerSvc, ai, null);

        // Sub-part marks & diagram validation rules
        List<String> splitErr = svc.validateAnswerAndScheme(
                "Short answer", List.of(new SchemePoint("Part i", 7), new SchemePoint("Part ii", 6)),
                13, List.of(7, 6), false, false);
        assertTrue(splitErr.isEmpty());

        List<String> diagMissingErr = svc.validateAnswerAndScheme(
                "Short answer", List.of(new SchemePoint("Explanation", 13)),
                13, Collections.emptyList(), true, false);
        assertFalse(diagMissingErr.isEmpty());

        // A1 passes on attempt 2 after wrong sum on attempt 1; B11a fails all 3 attempts -> needs manual entry
        Mockito.when(ai.generateStructuredJson(anyString(), contains("slot A1"), anyMap(), isNull(), anyDouble(), anyInt()))
                .thenReturn("{\"answer\":\"Excessive paging activity.\",\"scheme\":[{\"point\":\"Definition\",\"marks\":5}]}")
                .thenReturn("{\"answer\":\"Thrashing is excessive paging activity degrading throughput.\",\"scheme\":[{\"point\":\"Definition\",\"marks\":2}]}");

        Mockito.when(ai.generateStructuredJson(anyString(), contains("slot B11a"), anyMap(), isNull(), anyDouble(), anyInt()))
                .thenReturn("{\"answer\":\"Kernel explanation without diagram elements\",\"scheme\":[{\"point\":\"Text only\",\"marks\":10}]}");

        AnswerKeyBundleDto generated = svc.generateAnswerKey(88L, null, null, "FAC01");
        assertEquals(2, generated.items.size());
        AnswerKeyService.AnswerKeyItemDto a1 = generated.items.stream().filter(i -> "A1".equals(i.slotId)).findFirst().orElseThrow();
        AnswerKeyService.AnswerKeyItemDto b11a = generated.items.stream().filter(i -> "B11a".equals(i.slotId)).findFirst().orElseThrow();
        assertFalse(a1.needsManualEntry);
        assertTrue(b11a.needsManualEntry);

        // Unrelated faculty gets 403 on export; author gets CONFIDENTIAL header
        assertThrows(ForbiddenException.class, () -> svc.exportAnswerKey(88L, null, "FAC02"));
        AnswerKeyExportDto exported = svc.exportAnswerKey(88L, null, "FAC01");
        assertEquals("CONFIDENTIAL - FOR EVALUATORS ONLY", exported.headerLine);
    }

    @Test
    void testHodApprovalSignoffFreezeReopenHashVerifyAndRequestSync() {
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        ReviewCommentRepository commentRepo = Mockito.mock(ReviewCommentRepository.class);
        FacultyRepository facRepo = Mockito.mock(FacultyRepository.class);
        PaperRequestRepository prRepo = Mockito.mock(PaperRequestRepository.class);
        NotificationRepository notifRepo = Mockito.mock(NotificationRepository.class);

        CallerIdentityService callerSvc = new CallerIdentityService(facRepo);
        NotificationService notifSvc = new NotificationService(notifRepo, callerSvc);

        Faculty hod = makeUser(1L, "HOD01", "Dr HOD", "ROLE_HOD", "NCT", "CSE");
        Faculty author = makeUser(2L, "FAC01", "Prof Author", "ROLE_FACULTY", "NCT", "CSE");
        Mockito.when(facRepo.findByFacultyId("HOD01")).thenReturn(Optional.of(hod));
        Mockito.when(facRepo.findByFacultyId("FAC01")).thenReturn(Optional.of(author));
        Mockito.when(facRepo.findAll()).thenReturn(List.of(hod, author));

        Exam exam = new Exam();
        exam.setId(70L);
        exam.setFaculty(author);
        exam.setCreatedBy("FAC01");
        exam.setCourseId("CS3401");
        exam.setPaperCode("CS3401-CAT1-DEC26-01");
        exam.setExamDate(LocalDate.of(2026, 12, 30));
        exam.setSession("FN");
        exam.setTitle("CAT1 - CS3401 Operating Systems");
        exam.setStatus("COMPLETED");
        exam.setHtmlContent("<table><tbody><tr data-slot=\"A1\"><td>1</td><td><p>Define deadlock.</p></td><td>CO1</td><td>K1</td><td>2</td></tr></tbody></table>");

        PaperRequest linkedReq = new PaperRequest();
        linkedReq.setId(15L);
        linkedReq.setLinkedExamId(70L);
        linkedReq.setStatus(PaperRequestStatus.SUBMITTED);

        Mockito.when(examRepo.findById(70L)).thenReturn(Optional.of(exam));
        Mockito.when(examRepo.save(any(Exam.class))).thenAnswer(inv -> inv.getArgument(0));
        Mockito.when(prRepo.findByLinkedExamId(70L)).thenReturn(Optional.of(linkedReq));

        List<ReviewComment> commentStore = new ArrayList<>();
        Mockito.when(commentRepo.save(any(ReviewComment.class))).thenAnswer(inv -> {
            ReviewComment rc = inv.getArgument(0);
            if (rc.getId() == null) {
                rc.setId((long) (commentStore.size() + 1));
                commentStore.add(rc);
            }
            return rc;
        });
        Mockito.when(commentRepo.findByExamIdOrderByCreatedAtAscIdAsc(70L)).thenReturn(commentStore);
        Mockito.when(commentRepo.findByExamIdAndResolvedFalse(70L)).thenAnswer(inv ->
                commentStore.stream().filter(c -> !c.isResolved()).toList());

        ApprovalService svc = new ApprovalService(
                examRepo, commentRepo, facRepo, prRepo, callerSvc, notifSvc, null);

        // Author submits completed paper
        ApprovalService.ApprovalSummaryDto sub = svc.submitForApproval(70L, null, "FAC01");
        assertEquals("PENDING_APPROVAL", sub.approvalStatus);

        // Request changes requires >= 1 comment
        assertThrows(IllegalArgumentException.class, () -> svc.requestChanges(70L, " ", null, null, "HOD01"));

        // Request changes syncs PaperRequest -> CHANGES_REQUESTED
        svc.requestChanges(70L, "Clarify Q11(a)", "B11a", null, "HOD01");
        assertEquals(ApprovalStatus.CHANGES_REQUESTED, exam.getApprovalStatus());
        assertEquals(PaperRequestStatus.CHANGES_REQUESTED, linkedReq.getStatus());

        // Re-complete and re-submit -> approve
        exam.setStatus("COMPLETED");
        linkedReq.setStatus(PaperRequestStatus.SUBMITTED);
        svc.submitForApproval(70L, null, "FAC01");

        // Self-approval blocked when author is also HOD
        Faculty selfHod = makeUser(2L, "FAC01", "Prof Author", "ROLE_HOD", "NCT", "CSE");
        Mockito.when(facRepo.findByFacultyId("SELF")).thenReturn(Optional.of(selfHod));
        assertThrows(ForbiddenException.class, () -> svc.approveExam(70L, null, "SELF"));

        // HOD approves & computes SHA-256 hash + syncs PaperRequest -> APPROVED
        ApprovalDetailDto approved = svc.approveExam(70L, null, "HOD01");
        assertEquals("APPROVED", approved.approvalStatus);
        assertNotNull(approved.contentHash);
        assertEquals(PaperRequestStatus.APPROVED, linkedReq.getStatus());
        assertTrue(approved.approvalFooter.startsWith("Approved by Dr HOD"));

        VerifyHashResult matches = svc.verifyApprovalHash(70L);
        assertTrue(matches.matches);
        assertEquals("matches the approved version", matches.message);

        // Tamper detection
        exam.setHtmlContent("<table><tbody><tr data-slot=\"A1\"><td>1</td><td><p>Altered text.</p></td><td>CO1</td><td>K1</td><td>2</td></tr></tbody></table>");
        VerifyHashResult tampered = svc.verifyApprovalHash(70L);
        assertFalse(tampered.matches);
        assertEquals("was modified after approval", tampered.message);

        // Reopen clears approval & hash
        ApprovalDetailDto reopened = svc.reopenApprovedExam(70L, null, "HOD01");
        assertEquals("NOT_SUBMITTED", reopened.approvalStatus);
        assertNull(exam.getContentHash());
        assertNull(exam.getApprovedByName());
    }
}
