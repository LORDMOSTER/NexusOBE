package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.config.FeatureFlagsProperties;
import com.nandhatech.nexusobe.exception.ConflictException;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.LockedException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.*;
import com.nandhatech.nexusobe.service.*;
import com.nandhatech.nexusobe.service.CourseAllocationService.AssignAllocationRequest;
import com.nandhatech.nexusobe.service.PaperRequestService.CreatePaperRequestDto;
import com.nandhatech.nexusobe.service.PaperRequestService.StartPaperRequestResult;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Method;
import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;

public class AllocationRequestsActivityUnitTest {

    private Faculty makeUser(Long id, String facultyId, String name, String role, String collegeCode, String deptCode) {
        College col = new College();
        col.setCollegeCode(collegeCode);
        col.setCollegeName("Test College");

        Department dept = new Department();
        dept.setDepartmentCode(deptCode);
        dept.setDepartmentName(deptCode + " Engineering");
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
        c.setCourseName("Distributed Systems");
        c.setCollege(col);
        return c;
    }

    @Test
    void testCourseAllocationEnforcementAndAuthorization() {
        CourseAllocationRepository allocRepo = Mockito.mock(CourseAllocationRepository.class);
        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        FacultyRepository facRepo = Mockito.mock(FacultyRepository.class);
        CallerIdentityService callerSvc = new CallerIdentityService(facRepo);
        FeatureFlagsProperties flags = new FeatureFlagsProperties();

        Faculty hodCse = makeUser(1L, "HOD01", "Dr HOD", "ROLE_HOD", "NCT", "CSE");
        Faculty facCse = makeUser(2L, "FAC01", "Prof A", "ROLE_FACULTY", "NCT", "CSE");
        Faculty facEce = makeUser(3L, "FAC02", "Prof E", "ROLE_FACULTY", "NCT", "ECE");
        Course course = makeCourse("CS3551", "NCT");

        Mockito.when(facRepo.findByFacultyId("HOD01")).thenReturn(Optional.of(hodCse));
        Mockito.when(facRepo.findByFacultyId("FAC01")).thenReturn(Optional.of(facCse));
        Mockito.when(facRepo.findByFacultyId("FAC02")).thenReturn(Optional.of(facEce));
        Mockito.when(courseRepo.findById("CS3551")).thenReturn(Optional.of(course));
        Mockito.when(allocRepo.save(any(CourseAllocation.class))).thenAnswer(inv -> {
            CourseAllocation a = inv.getArgument(0);
            if (a.getId() == null) a.setId(10L);
            return a;
        });

        CourseAllocationService svc = new CourseAllocationService(
                allocRepo, courseRepo, facRepo, callerSvc, flags, null);

        // Default flag should be enabled
        assertTrue(flags.isCourseAllocation());

        // HOD cannot allocate faculty from different department
        AssignAllocationRequest crossDeptReq = new AssignAllocationRequest();
        crossDeptReq.semester = "2026-27 ODD";
        crossDeptReq.facultyIds = List.of("FAC02");
        assertThrows(ForbiddenException.class, () -> svc.assignAllocations("CS3551", crossDeptReq, null, "HOD01"));

        // Faculty role cannot allocate courses
        assertThrows(ForbiddenException.class, () -> svc.assignAllocations("CS3551", crossDeptReq, null, "FAC01"));

        // HOD allocates same-department faculty
        AssignAllocationRequest okReq = new AssignAllocationRequest();
        okReq.semester = "2026-27 ODD";
        okReq.facultyIds = List.of("FAC01");
        List<CourseAllocationService.AllocationDto> saved = svc.assignAllocations("CS3551", okReq, null, "HOD01");
        assertEquals(1, saved.size());
        assertEquals("FAC01", saved.get(0).facultyId);
        assertEquals("2026-27", saved.get(0).academicYear);

        // Enforcement disabled by default
        assertDoesNotThrow(() -> svc.assertFacultyAllowedForCourse("CS9999", facCse));

        // When nexus.allocation.enforce=true: unallocated faculty blocked, HOD/Admin exempt
        svc.setAllocationEnforced(true);
        Mockito.when(allocRepo.existsByCourseIdAndFacultyIdAndActiveTrue("CS9999", "FAC01")).thenReturn(false);
        Mockito.when(allocRepo.existsByCourseIdAndFacultyIdAndActiveTrue("CS3551", "FAC01")).thenReturn(true);
        assertThrows(ForbiddenException.class, () -> svc.assertFacultyAllowedForCourse("CS9999", facCse));
        assertDoesNotThrow(() -> svc.assertFacultyAllowedForCourse("CS3551", facCse));
        assertDoesNotThrow(() -> svc.assertFacultyAllowedForCourse("CS9999", hodCse));
    }

    @Test
    void testPaperRequestStateMachineAndWorkflowWithNotifications() {
        assertDoesNotThrow(() -> PaperRequestStateMachine.assertTransitionAllowed(
                PaperRequestStatus.REQUESTED, PaperRequestStatus.IN_PROGRESS));
        assertDoesNotThrow(() -> PaperRequestStateMachine.assertTransitionAllowed(
                PaperRequestStatus.SUBMITTED, PaperRequestStatus.CHANGES_REQUESTED));
        assertThrows(ConflictException.class, () -> PaperRequestStateMachine.assertTransitionAllowed(
                PaperRequestStatus.DECLINED, PaperRequestStatus.IN_PROGRESS));
        assertThrows(ConflictException.class, () -> PaperRequestStateMachine.assertTransitionAllowed(
                PaperRequestStatus.APPROVED, PaperRequestStatus.CANCELLED));

        PaperRequestRepository prRepo = Mockito.mock(PaperRequestRepository.class);
        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        FacultyRepository facRepo = Mockito.mock(FacultyRepository.class);
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        CourseAllocationRepository allocRepo = Mockito.mock(CourseAllocationRepository.class);
        NotificationRepository notifRepo = Mockito.mock(NotificationRepository.class);
        ExamCodeService codeSvc = Mockito.mock(ExamCodeService.class);
        ActivityEventRepository actRepo = Mockito.mock(ActivityEventRepository.class);

        CallerIdentityService callerSvc = new CallerIdentityService(facRepo);
        FeatureFlagsProperties flags = new FeatureFlagsProperties();
        CourseAllocationService allocSvc = new CourseAllocationService(
                allocRepo, courseRepo, facRepo, callerSvc, flags, null);
        NotificationService notifSvc = new NotificationService(notifRepo, callerSvc);
        ActivityLogger actLogger = new ActivityLogger(actRepo, Clock.systemUTC());

        Faculty hod = makeUser(1L, "HOD01", "Dr HOD", "ROLE_HOD", "NCT", "CSE");
        Faculty fac = makeUser(2L, "FAC01", "Prof A", "ROLE_FACULTY", "NCT", "CSE");
        Course course = makeCourse("CS3551", "NCT");
        LocalDate futureDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(10);

        Mockito.when(facRepo.findByFacultyId("HOD01")).thenReturn(Optional.of(hod));
        Mockito.when(facRepo.findByFacultyId("FAC01")).thenReturn(Optional.of(fac));
        Mockito.when(courseRepo.findById("CS3551")).thenReturn(Optional.of(course));
        Mockito.when(allocRepo.existsByCourseIdAndFacultyIdAndActiveTrue("CS3551", "FAC01")).thenReturn(true);
        Mockito.when(codeSvc.parseExamDate(anyString())).thenAnswer(inv -> LocalDate.parse(inv.getArgument(0)));
        Mockito.when(codeSvc.normalizeSession(any())).thenReturn("FN");
        Mockito.when(codeSvc.saveExamWithCodePolicy(any(Exam.class), any(), eq("CS3551"), anyString(), eq(futureDate), eq(false)))
                .thenAnswer(inv -> {
                    Exam ex = inv.getArgument(0);
                    if (ex.getId() == null) ex.setId(99L);
                    ex.setPaperCode("CS3551-CAT1-DEC26-01");
                    return ex;
                });
        Mockito.when(notifRepo.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            if (n.getId() == null) n.setId(50L);
            return n;
        });

        List<Notification> savedNotifs = new ArrayList<>();
        Mockito.when(notifRepo.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId((long) (savedNotifs.size() + 1));
            savedNotifs.add(n);
            return n;
        });

        PaperRequestService svc = new PaperRequestService(
                prRepo, courseRepo, facRepo, examRepo, allocSvc, callerSvc, notifSvc, codeSvc, actLogger);

        CreatePaperRequestDto createDto = new CreatePaperRequestDto();
        createDto.courseId = "CS3551";
        createDto.assigneeId = "FAC01";
        createDto.examType = "CAT1";
        createDto.examDate = futureDate.toString();
        createDto.session = "FN";
        createDto.dueDate = futureDate.minusDays(2).toString();
        createDto.note = "Cover Units 1-3";

        Mockito.when(prRepo.save(any(PaperRequest.class))).thenAnswer(inv -> {
            PaperRequest pr = inv.getArgument(0);
            if (pr.getId() == null) pr.setId(77L);
            return pr;
        });

        PaperRequestService.PaperRequestDto created = svc.createRequest(createDto, null, "HOD01");
        assertEquals("REQUESTED", created.status);
        assertEquals(1, savedNotifs.size());
        assertEquals("PAPER_REQUEST_CREATED", savedNotifs.get(0).getType());

        // Duplicate open request returns 409 ConflictException
        Mockito.when(prRepo.existsByCourseIdAndExamTypeAndExamDateAndStatusIn(
                eq("CS3551"), eq("CAT1"), eq(futureDate), anyCollection())).thenReturn(true);
        assertThrows(ConflictException.class, () -> svc.createRequest(createDto, null, "HOD01"));

        // Start request creates pre-filled draft and notifies requester
        PaperRequest storedPr = new PaperRequest();
        storedPr.setId(77L);
        storedPr.setCourseId("CS3551");
        storedPr.setRequestedBy("HOD01");
        storedPr.setAssigneeId("FAC01");
        storedPr.setExamType("CAT1");
        storedPr.setExamDate(futureDate);
        storedPr.setSession("FN");
        storedPr.setDueDate(futureDate.minusDays(2));
        storedPr.setStatus(PaperRequestStatus.REQUESTED);

        Mockito.when(prRepo.findById(77L)).thenReturn(Optional.of(storedPr));
        Mockito.when(examRepo.save(any(Exam.class))).thenAnswer(inv -> {
            Exam ex = inv.getArgument(0);
            if (ex.getId() == null) ex.setId(99L);
            return ex;
        });

        StartPaperRequestResult started = svc.startRequest(77L, null, "FAC01");
        assertEquals(99L, started.examId);
        assertEquals("CS3551-CAT1-DEC26-01", started.paperCode);
        assertEquals(PaperRequestStatus.IN_PROGRESS, storedPr.getStatus());
        assertTrue(started.lockedFields.contains("courseId"));
        assertTrue(started.bannerText.startsWith("Requested by Dr HOD"));

        // Completion event listener transitions IN_PROGRESS -> SUBMITTED
        Exam completedExam = new Exam();
        completedExam.setId(99L);
        completedExam.setStatus("COMPLETED");
        completedExam.setPaperCode("CS3551-CAT1-DEC26-01");
        Mockito.when(prRepo.findByLinkedExamId(99L)).thenReturn(Optional.of(storedPr));
        Mockito.when(examRepo.findById(99L)).thenReturn(Optional.of(completedExam));

        svc.markLinkedRequestSubmitted(99L);
        assertEquals(PaperRequestStatus.SUBMITTED, storedPr.getStatus());
        assertEquals("PAPER_REQUEST_SUBMITTED", savedNotifs.get(savedNotifs.size() - 1).getType());

        // Requester approves
        PaperRequestService.PaperRequestDto approved = svc.approveRequest(77L, null, "HOD01");
        assertEquals("APPROVED", approved.status);
    }

    @Test
    void testActivityBurstMergeCsvSanitizationAndExamSnapshots() {
        // Verify ActivityEventRepository exposes zero delete methods
        for (Method m : ActivityEventRepository.class.getMethods()) {
            assertFalse(m.getName().toLowerCase(Locale.ROOT).startsWith("delete"),
                    "Append-only repository must not declare delete methods: " + m.getName());
        }

        // CSV formula-injection defense
        assertEquals("\"'=CMD|'/C calc'!A0\"", ActivityService.csvCell("=CMD|'/C calc'!A0"));
        assertEquals("\"'+1+1\"", ActivityService.csvCell("+1+1"));
        assertEquals("\"'-2\"", ActivityService.csvCell("-2"));
        assertEquals("\"'@SUM(A1)\"", ActivityService.csvCell("@SUM(A1)"));
        assertEquals("\"Normal \"\"text\"\"\"", ActivityService.csvCell("Normal \"text\""));

        // Burst merge within 2 minutes increments count
        ActivityEventRepository actRepo = Mockito.mock(ActivityEventRepository.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-29T10:00:00Z"), ZoneOffset.UTC);
        ActivityLogger logger = new ActivityLogger(actRepo, fixedClock);

        List<ActivityEvent> persisted = new ArrayList<>();
        Mockito.when(actRepo.save(any(ActivityEvent.class))).thenAnswer(inv -> {
            ActivityEvent ev = inv.getArgument(0);
            if (ev.getId() == null) {
                ev.setId((long) (persisted.size() + 1));
                persisted.add(ev);
            }
            return ev;
        });

        Faculty actor = makeUser(2L, "FAC01", "Prof A", "ROLE_FACULTY", "NCT", "CSE");
        Mockito.when(actRepo.findTopByActorIdAndEntityTypeAndEntityIdAndActionAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
                eq("FAC01"), eq("EXAM"), eq("12"), eq(ActivityAction.EXAM_EDITED_AI), any()))
                .thenReturn(Optional.empty());
        logger.log(actor, ActivityAction.EXAM_EDITED_AI, "EXAM", "12", "CS3551", "Edit 1", Map.of("slotId", "B11a"));
        assertEquals(1, persisted.size());
        assertEquals(1, persisted.get(0).getCount());

        Mockito.when(actRepo.findTopByActorIdAndEntityTypeAndEntityIdAndActionAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
                eq("FAC01"), eq("EXAM"), eq("12"), eq(ActivityAction.EXAM_EDITED_AI), any()))
                .thenReturn(Optional.of(persisted.get(0)));
        logger.log(actor, ActivityAction.EXAM_EDITED_AI, "EXAM", "12", "CS3551", "Edit 2", Map.of("slotId", "B11b"));
        assertEquals(1, persisted.size());
        assertEquals(2, persisted.get(0).getCount());

        // ExamSnapshot retention (max 20) & restore BEFORE_RESTORE + 423 lock enforcement
        ExamSnapshotRepository snapRepo = Mockito.mock(ExamSnapshotRepository.class);
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        FacultyRepository facRepo = Mockito.mock(FacultyRepository.class);
        Mockito.when(facRepo.findByFacultyId("FAC01")).thenReturn(Optional.of(actor));

        ExamSnapshotService snapSvc = new ExamSnapshotService(
                snapRepo, examRepo, new CallerIdentityService(facRepo), logger);

        List<ExamSnapshot> snapStore = new ArrayList<>();
        Mockito.when(snapRepo.findTopByExamIdOrderByVersionNoDesc(12L)).thenAnswer(inv -> snapStore.stream()
                .max(Comparator.comparingInt(ExamSnapshot::getVersionNo)));
        Mockito.when(snapRepo.findByExamIdOrderByVersionNoDesc(12L)).thenAnswer(inv -> snapStore.stream()
                .sorted(Comparator.comparingInt(ExamSnapshot::getVersionNo).reversed())
                .toList());
        Mockito.when(snapRepo.save(any(ExamSnapshot.class))).thenAnswer(inv -> {
            ExamSnapshot s = inv.getArgument(0);
            if (s.getId() == null) s.setId((long) (snapStore.size() + 1));
            snapStore.add(s);
            return s;
        });
        Mockito.doAnswer(inv -> {
            Iterable<ExamSnapshot> removed = inv.getArgument(0);
            removed.forEach(snapStore::remove);
            return null;
        }).when(snapRepo).deleteAll(anyIterable());

        Exam ex = new Exam();
        ex.setId(12L);
        ex.setFaculty(actor);
        ex.setCreatedBy("FAC01");
        ex.setCourseId("CS3551");
        ex.setTitle("CAT1 - CS3551");
        ex.setStatus("DRAFT");
        ex.setHtmlContent("<table><tr><td>v1 html</td></tr></table>");

        for (int i = 1; i <= 22; i++) {
            ex.setHtmlContent("<table><tr><td>content v" + i + "</td></tr></table>");
            snapSvc.createSnapshot(ex, actor, "MANUAL_SAVE");
        }
        assertEquals(20, snapStore.size());
        assertEquals(22, snapStore.get(snapStore.size() - 1).getVersionNo());

        // Foreign lock triggers 423 LockedException
        ex.setLockedByUserId(999L);
        ex.setLockExpiresAt(LocalDateTime.now().plusMinutes(5));
        Mockito.when(examRepo.findById(12L)).thenReturn(Optional.of(ex));
        assertThrows(LockedException.class, () -> snapSvc.restoreVersion(12L, 5, null, "FAC01"));

        // Clear foreign lock -> restore creates BEFORE_RESTORE snapshot & restores target HTML
        ex.setLockedByUserId(null);
        ex.setLockExpiresAt(null);
        Mockito.when(examRepo.save(any(Exam.class))).thenAnswer(inv -> inv.getArgument(0));
        Mockito.when(snapRepo.findByExamIdAndVersionNo(12L, 5)).thenAnswer(inv -> snapStore.stream()
                .filter(s -> s.getVersionNo() == 5).findFirst());

        Map<String, Object> restored = snapSvc.restoreVersion(12L, 5, null, "FAC01");
        assertEquals(5, restored.get("restoredVersion"));
        assertEquals("<table><tr><td>content v5</td></tr></table>", ex.getHtmlContent());
        assertTrue(snapStore.stream().anyMatch(s -> "BEFORE_RESTORE".equals(s.getReason())));
    }
}
