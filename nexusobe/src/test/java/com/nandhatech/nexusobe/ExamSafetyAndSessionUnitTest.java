package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.controller.ExamController;
import com.nandhatech.nexusobe.controller.ExamGenerationController;
import com.nandhatech.nexusobe.controller.ExamGenerationController.GeneratePaperRequest;
import com.nandhatech.nexusobe.dto.exam.ExamSessionDtos.AutosaveRequest;
import com.nandhatech.nexusobe.dto.exam.ExamSessionDtos.ChatPostRequest;
import com.nandhatech.nexusobe.dto.exam.ExamSessionDtos.LockRequest;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.*;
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

public class ExamSafetyAndSessionUnitTest {

    private Course buildValidCourse(String id) {
        Course c = new Course();
        c.setCourseId(id);
        c.setCourseName("Digital Principles and Computer Organization");
        List<SyllabusUnit> units = new ArrayList<>();
        for (int u = 1; u <= 5; u++) {
            units.add(new SyllabusUnit(u, "Unit " + u, "Topic " + u + "A - Topic " + u + "B", c));
        }
        c.setSyllabusUnits(units);
        return c;
    }

    @Test
    void testExamConfigValidatorRejectsIncompleteConfigAndAcceptsValidConfig() {
        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        BlueprintConfigService bpSvc = new BlueprintConfigService();
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-29T06:00:00Z"), ZoneId.of("Asia/Kolkata"));
        ExamCodeService codeSvc = new ExamCodeService(examRepo, null, fixedClock, "Asia/Kolkata");
        ExamConfigValidator validator = new ExamConfigValidator(courseRepo, bpSvc, codeSvc);

        Course incomplete = buildValidCourse("CS3351");
        incomplete.getSyllabusUnits().get(4).setContent("   "); // Unit 5 blank
        Mockito.when(courseRepo.findById("CS3351")).thenReturn(Optional.of(incomplete));

        // Bad course unit 5 + bad examType + bad maxMarks + past date + bad session
        ExamConfigValidator.ValidationOutcome bad = validator.validate(
                "CS3351", "CS3351 DPCO", "QUIZ", 1, "50", "2026-12-28", "NIGHT"
        );
        assertFalse(bad.isValid());
        List<String> codes = bad.errors.stream().map(e -> e.code).toList();
        assertTrue(codes.contains("UNIT_5_EMPTY"));
        assertTrue(codes.contains("INVALID_EXAM_TYPE"));
        assertTrue(codes.contains("TOTAL_MARKS_MISMATCH"));
        assertTrue(codes.contains("EXAM_DATE_PAST"));
        assertTrue(codes.contains("INVALID_SESSION"));

        // Valid config
        Course validCourse = buildValidCourse("CS3352");
        Mockito.when(courseRepo.findById("CS3352")).thenReturn(Optional.of(validCourse));
        ExamConfigValidator.ValidationOutcome ok = validator.validate(
                "CS3352", "CS3352 Digital Principles", "CAT1", 1, "100", "2026-12-29", "FN"
        );
        assertTrue(ok.isValid());
        assertEquals("CAT-1", ok.blueprintExamType);
        assertEquals(LocalDate.of(2026, 12, 29), ok.examDate);
        assertEquals("FN", ok.session);
    }

    @Test
    @SuppressWarnings("unchecked")
    void testGenerateEndpointReturns422AndSkipsAiWhenConfigInvalid() {
        ExamGenerationController ctrl = new ExamGenerationController();
        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        ExamGenerationJobService jobSvc = Mockito.mock(ExamGenerationJobService.class);
        ExamSlotGeneratorService slotSvc = Mockito.mock(ExamSlotGeneratorService.class);
        ExamCodeService codeSvc = new ExamCodeService(Mockito.mock(ExamRepository.class), null);
        ExamConfigValidator validator = new ExamConfigValidator(courseRepo, new BlueprintConfigService(), codeSvc);

        ReflectionTestUtils.setField(ctrl, "courseRepository", courseRepo);
        ReflectionTestUtils.setField(ctrl, "jobService", jobSvc);
        ReflectionTestUtils.setField(ctrl, "slotGeneratorService", slotSvc);
        ReflectionTestUtils.setField(ctrl, "examConfigValidator", validator);

        GeneratePaperRequest req = new GeneratePaperRequest();
        req.courseId = "";
        req.subject = "";
        req.examType = "CAT-1";
        req.pattern = 1;
        req.examDate = "";
        req.session = "";

        ResponseEntity<?> resp = ctrl.generatePaperAsync(req, "ROLE_FACULTY");
        assertEquals(422, resp.getStatusCode().value());
        Map<String, Object> body = (Map<String, Object>) resp.getBody();
        assertNotNull(body);
        assertEquals("CONFIG_INVALID", body.get("code"));
        assertFalse(((List<?>) body.get("details")).isEmpty());

        Mockito.verifyNoInteractions(jobSvc);
        Mockito.verifyNoInteractions(slotSvc);
    }

    @Test
    @SuppressWarnings("unchecked")
    void testAutosaveOptimisticLockAndEditLockAcquireExpireRelease() {
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        ExamChatMessageRepository chatRepo = Mockito.mock(ExamChatMessageRepository.class);
        FacultyRepository facRepo = Mockito.mock(FacultyRepository.class);

        ExamController ctrl = new ExamController();
        ReflectionTestUtils.setField(ctrl, "examRepository", examRepo);
        ReflectionTestUtils.setField(ctrl, "examChatMessageRepository", chatRepo);
        ReflectionTestUtils.setField(ctrl, "facultyRepository", facRepo);

        Faculty owner = new Faculty();
        owner.setId(10L);
        owner.setFacultyId("FAC10");
        owner.setFullName("Dr. Alpha");

        Exam exam = new Exam("CAT-1 - CS3351", "DRAFT", owner);
        exam.setId(5L);
        exam.setVersion(3L);
        Mockito.when(examRepo.findById(5L)).thenReturn(Optional.of(exam));
        Mockito.when(examRepo.save(Mockito.any(Exam.class))).thenAnswer(inv -> inv.getArgument(0));
        Mockito.when(examRepo.saveAndFlush(Mockito.any(Exam.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. Acquire lock as user 10
        LockRequest lock10 = new LockRequest();
        lock10.userId = 10L;
        lock10.userName = "Dr. Alpha";
        ResponseEntity<?> r1 = ctrl.acquireOrRenewLock(5L, lock10, 10L, "FAC10", "ROLE_ADMIN");
        assertEquals(200, r1.getStatusCode().value());
        assertEquals(10L, exam.getLockedByUserId());

        // 2. Another user (user 20, admin/HOD) tries to lock while unexpired -> 423 read-only
        LockRequest lock20 = new LockRequest();
        lock20.userId = 20L;
        lock20.userName = "Dr. Beta";
        ResponseEntity<?> r2 = ctrl.acquireOrRenewLock(5L, lock20, 20L, "FAC20", "ROLE_ADMIN");
        assertEquals(423, r2.getStatusCode().value());
        Map<String, Object> b2 = (Map<String, Object>) r2.getBody();
        assertEquals(true, b2.get("readOnly"));
        assertTrue(String.valueOf(b2.get("message")).contains("Dr. Alpha"));

        // 3. Stale version on autosave -> 409 conflict
        AutosaveRequest staleSave = new AutosaveRequest();
        staleSave.version = 2L;
        staleSave.htmlContent = "<table></table>";
        staleSave.userId = 10L;
        ResponseEntity<?> r3 = ctrl.autosaveDraft(5L, staleSave, 10L, "FAC10", "ROLE_FACULTY");
        assertEquals(409, r3.getStatusCode().value());
        assertEquals("VERSION_CONFLICT", ((Map<String, Object>) r3.getBody()).get("code"));

        // 4. Matching version on autosave succeeds
        AutosaveRequest freshSave = new AutosaveRequest();
        freshSave.version = 3L;
        freshSave.htmlContent = "<table>updated</table>";
        freshSave.userId = 10L;
        ResponseEntity<?> r4 = ctrl.autosaveDraft(5L, freshSave, 10L, "FAC10", "ROLE_FACULTY");
        assertEquals(200, r4.getStatusCode().value());
        assertNotNull(exam.getLastAutosaveAt());

        // 5. Expired lock can be taken over by user 20
        exam.setLockExpiresAt(LocalDateTime.now().minusSeconds(10));
        ResponseEntity<?> r5 = ctrl.acquireOrRenewLock(5L, lock20, 20L, "FAC20", "ROLE_ADMIN");
        assertEquals(200, r5.getStatusCode().value());
        assertEquals(20L, exam.getLockedByUserId());

        // 6. Release clears lock
        ResponseEntity<?> r6 = ctrl.releaseLock(5L, 20L, 20L, "FAC20", "ROLE_ADMIN");
        assertEquals(200, r6.getStatusCode().value());
        assertNull(exam.getLockedByUserId());
    }

    @Test
    void testChatPerPaperAuthorizationAndClear() {
        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        ExamChatMessageRepository chatRepo = Mockito.mock(ExamChatMessageRepository.class);

        ExamController ctrl = new ExamController();
        ReflectionTestUtils.setField(ctrl, "examRepository", examRepo);
        ReflectionTestUtils.setField(ctrl, "examChatMessageRepository", chatRepo);

        Faculty owner = new Faculty();
        owner.setId(10L);
        owner.setFacultyId("FAC10");

        Exam exam1 = new Exam("Exam 1", "DRAFT", owner);
        exam1.setId(101L);
        Mockito.when(examRepo.findById(101L)).thenReturn(Optional.of(exam1));
        Mockito.when(chatRepo.save(Mockito.any(ExamChatMessage.class))).thenAnswer(inv -> {
            ExamChatMessage m = inv.getArgument(0);
            m.setId(1L);
            return m;
        });

        // Different ROLE_FACULTY caller cannot access/post/clear exam 101 chat
        ChatPostRequest post = new ChatPostRequest();
        post.role = "USER";
        post.content = "Rephrase Q1";
        post.userId = 99L;
        assertThrows(SecurityException.class, () ->
                ctrl.appendChatMessage(101L, post, 99L, "FAC99", "ROLE_FACULTY"));

        // Owner posts & clears cleanly
        post.userId = 10L;
        ResponseEntity<?> created = ctrl.appendChatMessage(101L, post, 10L, "FAC10", "ROLE_FACULTY");
        assertEquals(201, created.getStatusCode().value());

        ResponseEntity<?> cleared = ctrl.clearChatHistory(101L, 10L, 10L, "FAC10", "ROLE_FACULTY");
        assertEquals(200, cleared.getStatusCode().value());
        Mockito.verify(chatRepo).deleteByExam_Id(101L);
    }
}
