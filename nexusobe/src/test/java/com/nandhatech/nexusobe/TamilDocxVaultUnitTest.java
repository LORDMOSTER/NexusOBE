package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.config.VaultProperties;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.PaperSealedException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.*;
import com.nandhatech.nexusobe.service.*;
import com.nandhatech.nexusobe.service.DocxMathConverter.ConversionResult;
import com.nandhatech.nexusobe.service.DocxMathConverter.ScriptMode;
import com.nandhatech.nexusobe.service.TamilTranslationService.TamilValidationResult;
import com.nandhatech.nexusobe.service.VaultService.SealResultDto;
import com.nandhatech.nexusobe.service.VaultService.VaultAccessResult;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;

public class TamilDocxVaultUnitTest {

    private Faculty makeUser(Long id, String facultyId, String role, String deptCode) {
        College col = new College("NCT", "Nandha College of Technology");
        Department dept = new Department();
        dept.setDepartmentCode(deptCode);
        dept.setDepartmentName(deptCode);
        dept.setCollege(col);

        Faculty f = new Faculty();
        f.setId(id);
        f.setFacultyId(facultyId);
        f.setFullName(facultyId);
        f.setRole(role);
        f.setCollege(col);
        f.setDepartment(dept);
        f.setActive(true);
        return f;
    }

    @Test
    void testTamilTranslationQualityGateAndRetries() {
        // 1. Direct script gate checks
        TamilValidationResult validTa = TamilValidationResult.ok(0.8);
        assertTrue(validTa.valid);

        TamilValidationResult goodCheck = TamilTranslationService.validateTamilQuality(
                "Explain Deadlock with $x^2 + y^2$.",
                "பகிர்ந்த அமைப்பில் டெட்லாக் (Deadlock) நிலையை $x^2 + y^2$ கொண்டு விளக்குக.");
        assertTrue(goodCheck.valid, () -> "Expected valid Tamil: " + goodCheck.reason);
        assertTrue(goodCheck.tamilRatio >= 0.60);

        assertFalse(TamilTranslationService.validateTamilQuality("Explain Clock", "").valid);
        assertFalse(TamilTranslationService.validateTamilQuality("Explain Clock", "Explain Clock").valid);
        assertFalse(TamilTranslationService.validateTamilQuality("Use $x^2$", "கணினி அறிவியல்").valid); // dropped math
        assertFalse(TamilTranslationService.validateTamilQuality(
                "Explain Distributed Deadlock",
                "டெட்லாக் explained here with lots of English text").valid); // < 60% Tamil letters

        // 2. Retries up to 3 times and flags manual review while preserving English text
        NemotronService mockAi = Mockito.mock(NemotronService.class);
        Mockito.when(mockAi.getActiveModelName()).thenReturn("phi3:mini");
        Mockito.when(mockAi.generateStructuredJson(anyString(), anyString(), any(), eq("phi3:mini"), anyDouble(), anyInt()))
                .thenReturn("{\"stemTa\":\"Still English only\",\"subpartsTa\":[],\"headersTa\":[],\"optionsTa\":[]}");

        TamilTranslationService svc = new TamilTranslationService(mockAi);
        assertEquals("phi3:mini", svc.resolveTranslationModel());

        PlannedSlot ps = new PlannedSlot();
        ps.id = "A1";
        SlotContent sc = new SlotContent();
        sc.stem = "Define logical clock.";
        GeneratedSlotResult res = new GeneratedSlotResult();
        res.slot = ps;
        res.content = sc;

        svc.translateResultIfNeeded(res, PaperLanguage.BILINGUAL);
        assertTrue(res.translationNeedsReview);
        assertTrue(res.needsReview);
        assertEquals(3, res.translationAttempts);
        assertEquals("Define logical clock.", res.content.stem); // English strictly preserved
    }

    @Test
    void testDocxMathConversionAndOoxmlZipPackage() throws Exception {
        // 1. Simple math conversion + unsupported fallback collection
        ConversionResult cr = DocxMathConverter.convertTextWithMath(
                "Compute $\\frac{x^2 + \\alpha_1}{\\Delta}$ and evaluate $\\int_0^1 f(x) dx$.");
        assertTrue(cr.runs.stream().anyMatch(r -> r.script == ScriptMode.SUPERSCRIPT && "2".equals(r.text)));
        assertTrue(cr.runs.stream().anyMatch(r -> r.script == ScriptMode.SUBSCRIPT && "1".equals(r.text)));
        assertTrue(cr.runs.stream().anyMatch(r -> r.text.contains("α") && r.text.contains("/")));
        assertEquals(List.of("$\\int_0^1 f(x) dx$"), cr.unconvertedFormulas);

        // 2. Render exam HTML (including header, 1x1 PNG data URL logo, bilingual Tamil, Or merge, and subpart marks)
        // Minimal 1x1 transparent PNG Base64
        String tinyPngB64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";
        String sampleHtml = "<div class=\"nx-paper-header\">"
                + "<div class=\"nx-hdr-logo-corner\"><img class=\"nx-hdr-logo\" src=\"data:image/png;base64," + tinyPngB64 + "\" /></div>"
                + "<div class=\"nx-hdr-inst\">NANDHA COLLEGE OF TECHNOLOGY</div>"
                + "<div class=\"nx-hdr-exam\">B.E. DEGREE EXAMINATIONS, CAT-1</div>"
                + "<div class=\"nx-hdr-qp-box\">CS3551-CAT1-DEC26-01</div>"
                + "<div class=\"nx-hdr-meta-left\">Date : 14-01-2027 (FN)</div>"
                + "<div class=\"nx-hdr-meta-center\">Time : 3 Hours</div>"
                + "<div class=\"nx-hdr-meta-right\">Maximum : 100 Marks</div>"
                + "</div>"
                + "<table class=\"nx-exam-table\"><tbody>"
                + "<tr data-row-kind=\"col-header\"><th>Q.No</th><th>Question</th><th>CO</th><th>K</th><th>Marks</th></tr>"
                + "<tr data-row-kind=\"part-heading\"><td colspan=\"5\">PART B - (5 x 16 = 80 marks)</td></tr>"
                + "<tr data-slot=\"B11a\" data-slot-role=\"a\">"
                + "<td>11. (a)</td>"
                + "<td><div class=\"nx-subpart-row\" data-subpart=\"true\" data-marks=\"8\"><span class=\"nx-subpart-label\">(i)</span><span class=\"nx-subpart-text\">Derive $x^2 + \\beta$.</span><span class=\"nx-subpart-marks\">(8)</span></div>"
                + "<p class=\"nx-ta-line\" lang=\"ta\">(i) சூத்திரத்தை நிரூபிக்கவும்.</p></td>"
                + "<td rowspan=\"3\">CO1</td><td rowspan=\"3\">K3</td><td rowspan=\"3\">16</td>"
                + "</tr>"
                + "<tr data-slot=\"B11-or\" data-slot-role=\"or\"><td colspan=\"2\">Or</td></tr>"
                + "<tr data-slot=\"B11b\" data-slot-role=\"b\"><td>(b)</td><td><p>Explain deadlock detection.</p></td></tr>"
                + "</tbody></table>";

        Exam exam = new Exam();
        exam.setId(9L);
        exam.setPaperCode("CS3551-CAT1-DEC26-01");
        exam.setApprovalStatus(ApprovalStatus.APPROVED);
        exam.setApprovedByName("Dr. HOD");
        exam.setApprovedByDesignation("HOD");
        exam.setApprovedAt(OffsetDateTime.now(ZoneOffset.UTC));

        DocxExportService exportService = new DocxExportService(null, null, null, null);
        DocxWriter writer = exportService.buildDocxFromExamHtml(exam, sampleHtml, "CONFIDENTIAL until 14 Jan, 09:30");
        byte[] docxBytes = writer.toByteArray();

        Map<String, String> xmlEntries = new LinkedHashMap<>();
        Set<String> allEntries = new HashSet<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(docxBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                allEntries.add(entry.getName());
                if (entry.getName().endsWith(".xml") || entry.getName().endsWith(".rels")) {
                    xmlEntries.put(entry.getName(), new String(zis.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        assertTrue(allEntries.contains("[Content_Types].xml"));
        assertTrue(allEntries.contains("_rels/.rels"));
        assertTrue(allEntries.contains("word/_rels/document.xml.rels"));
        assertTrue(allEntries.contains("word/styles.xml"));
        assertTrue(allEntries.contains("word/document.xml"));
        assertTrue(allEntries.contains("word/media/logo.png"));

        String docXml = xmlEntries.get("word/document.xml");
        assertTrue(docXml.contains("w:w=\"11906\" w:h=\"16838\"")); // A4 geometry
        assertTrue(docXml.contains("CONFIDENTIAL until 14 Jan, 09:30"));
        assertTrue(docXml.contains("w:vMerge w:val=\"restart\""));
        assertTrue(docXml.contains("w:tab w:val=\"right\""));
        assertTrue(docXml.contains("Nirmala UI")); // Tamil font run
        assertTrue(docXml.contains("w:vertAlign w:val=\"superscript\""));
    }

    @Test
    void testVaultEncryptionSealReadTimeReleaseAndEmergencyUnseal() {
        // Vault disabled safely without key
        VaultCryptoService disabledCrypto = new VaultCryptoService("");
        assertFalse(disabledCrypto.isVaultEnabled());

        // Valid random 32-byte key in memory only
        byte[] keyBytes = new byte[32];
        new SecureRandom().nextBytes(keyBytes);
        String testKeyB64 = Base64.getEncoder().encodeToString(keyBytes);
        VaultCryptoService crypto = new VaultCryptoService(testKeyB64);
        assertTrue(crypto.isVaultEnabled());

        ExamRepository examRepo = Mockito.mock(ExamRepository.class);
        CourseRepository courseRepo = Mockito.mock(CourseRepository.class);
        FacultyRepository facultyRepo = Mockito.mock(FacultyRepository.class);
        VaultAccessLogRepository logRepo = Mockito.mock(VaultAccessLogRepository.class);
        NotificationService notifySvc = Mockito.mock(NotificationService.class);

        Faculty author = makeUser(10L, "FAC1", "ROLE_FACULTY", "CSE");
        Faculty outsider = makeUser(11L, "FAC2", "ROLE_FACULTY", "CSE");
        Faculty hod = makeUser(12L, "HOD1", "ROLE_HOD", "CSE");
        Faculty admin = makeUser(1L, "ADM1", "ROLE_ADMIN", "CSE");

        Mockito.when(facultyRepo.findByFacultyId("FAC1")).thenReturn(Optional.of(author));
        Mockito.when(facultyRepo.findByFacultyId("FAC2")).thenReturn(Optional.of(outsider));
        Mockito.when(facultyRepo.findByFacultyId("HOD1")).thenReturn(Optional.of(hod));
        Mockito.when(facultyRepo.findByFacultyId("ADM1")).thenReturn(Optional.of(admin));
        Mockito.when(facultyRepo.findFacultyIdsByCollegeAndDept("NCT", "CSE")).thenReturn(List.of("FAC1", "HOD1"));

        Exam exam = new Exam("CAT-1", "COMPLETED", author);
        exam.setId(44L);
        exam.setCourseId("CS3551");
        exam.setPaperCode("CS3551-CAT1-JAN27-01");
        exam.setExamDate(LocalDate.of(2027, 1, 14));
        exam.setSession("FN"); // releaseAt -> 2027-01-14 09:30 IST (04:00 UTC)
        exam.setHtmlContent("<table><tr><td>Secret Q1</td></tr></table>");
        exam.setPlanJson("{\"examType\":\"CAT-1\"}");

        Mockito.when(examRepo.findById(44L)).thenReturn(Optional.of(exam));
        Mockito.when(examRepo.save(any(Exam.class))).thenAnswer(inv -> inv.getArgument(0));
        List<VaultAccessLog> capturedLogs = new ArrayList<>();
        Mockito.when(logRepo.save(any(VaultAccessLog.class))).thenAnswer(inv -> {
            VaultAccessLog l = inv.getArgument(0);
            capturedLogs.add(l);
            return l;
        });

        // Clock BEFORE release: 14 Jan 2027 08:00 IST (02:30 UTC)
        Clock beforeRelease = Clock.fixed(Instant.parse("2027-01-14T02:30:00Z"), ZoneOffset.UTC);
        CallerIdentityService identity = new CallerIdentityService(facultyRepo);
        VaultService vaultBefore = new VaultService(
                examRepo, courseRepo, facultyRepo, logRepo, crypto,
                new VaultProperties(), identity, notifySvc, null, beforeRelease);

        SealResultDto sealRes = vaultBefore.sealExam(44L, 10L, "FAC1", "127.0.0.1", "JUnit");
        assertEquals("SEALED", sealRes.vaultState);
        assertEquals("14 Jan, 09:30", sealRes.releaseAtDisplay);
        // Plaintext wiped from exam row while sealed
        assertNull(exam.getHtmlContent());
        assertNull(exam.getPlanJson());
        assertNotNull(exam.getEncryptedHtmlContent());
        assertNotNull(exam.getEncryptionIv());

        // Unauthorized user -> HTTP 423 PaperSealedException + audit log failed
        assertThrows(PaperSealedException.class, () ->
                vaultBefore.resolveContentForAccess(44L, VaultAction.VIEW, "PRINTING", "Need copy", 11L, "FAC2", "10.0.0.2", "Chrome"));
        assertFalse(capturedLogs.get(capturedLogs.size() - 1).isSuccess());

        // Author WITHOUT reason -> HTTP 423 PaperSealedException
        assertThrows(PaperSealedException.class, () ->
                vaultBefore.resolveContentForAccess(44L, VaultAction.VIEW, null, null, 10L, "FAC1", "10.0.0.1", "Chrome"));

        // Author WITH reason -> decrypted + CONFIDENTIAL header
        VaultAccessResult unlocked = vaultBefore.resolveContentForAccess(
                44L, VaultAction.EXPORT_PDF, "PRINTING", "Exam cell print run", 10L, "FAC1", "10.0.0.1", "Chrome");
        assertEquals("<table><tr><td>Secret Q1</td></tr></table>", unlocked.htmlContent);
        assertEquals("CONFIDENTIAL until 14 Jan, 09:30", unlocked.sealedConfidentialHeader);
        assertTrue(capturedLogs.get(capturedLogs.size() - 1).isSuccess());

        // Non-admin emergency unseal rejected
        assertThrows(ForbiddenException.class, () ->
                vaultBefore.emergencyUnseal(44L, "Printing press urgent request", 10L, "FAC1", "10.0.0.1", "Chrome"));

        // Admin emergency unseal with short reason rejected
        assertThrows(IllegalArgumentException.class, () ->
                vaultBefore.emergencyUnseal(44L, "short", 1L, "ADM1", "10.0.0.1", "Chrome"));

        // Admin emergency unseal succeeds & notifies HOD
        vaultBefore.emergencyUnseal(44L, "Exam venue shifted early morning print", 1L, "ADM1", "10.0.0.1", "Chrome");
        assertEquals(VaultState.RELEASED, exam.getVaultState());
        assertEquals("<table><tr><td>Secret Q1</td></tr></table>", exam.getHtmlContent());
        Mockito.verify(notifySvc, Mockito.times(1)).notify(eq("HOD1"), eq("VAULT_EMERGENCY_UNSEAL"), anyString(), anyString(), anyString());

        // Test read-time auto release when clock moves past releaseAt (09:31 IST = 04:01 UTC)
        exam.setVaultState(VaultState.SEALED);
        exam.setHtmlContent(null);
        exam.setPlanJson(null);
        Clock afterRelease = Clock.fixed(Instant.parse("2027-01-14T04:01:00Z"), ZoneOffset.UTC);
        VaultService vaultAfter = new VaultService(
                examRepo, courseRepo, facultyRepo, logRepo, crypto,
                new VaultProperties(), identity, notifySvc, null, afterRelease);

        VaultAccessResult postRelease = vaultAfter.resolveContentForAccess(
                44L, VaultAction.VIEW, null, null, 11L, "FAC2", "10.0.0.2", "Chrome");
        assertEquals(VaultState.RELEASED, postRelease.effectiveVaultState);
        assertNull(postRelease.sealedConfidentialHeader);
        assertEquals("<table><tr><td>Secret Q1</td></tr></table>", postRelease.htmlContent);
    }
}
