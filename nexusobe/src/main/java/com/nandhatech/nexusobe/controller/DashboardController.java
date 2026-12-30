package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.model.PaperLanguage;
import com.nandhatech.nexusobe.model.PaperRequest;
import com.nandhatech.nexusobe.model.PaperRequestStatus;
import com.nandhatech.nexusobe.model.VaultState;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.ExamRepository.FacultyDashboardExamRow;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import com.nandhatech.nexusobe.repository.PaperRequestRepository;
import com.nandhatech.nexusobe.service.ExamCodeService;
import com.nandhatech.nexusobe.service.VaultService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@RestController
@RequestMapping("/api/dashboard")
@CrossOrigin(origins = "*")
public class DashboardController {

    private final ExamRepository examRepository;
    private final FacultyRepository facultyRepository;
    private final ExamCodeService examCodeService;
    private final PaperRequestRepository paperRequestRepository;
    private final VaultService vaultService;

    @Autowired
    public DashboardController(ExamRepository examRepository,
                               FacultyRepository facultyRepository,
                               ExamCodeService examCodeService,
                               @Autowired(required = false) PaperRequestRepository paperRequestRepository,
                               @Autowired(required = false) VaultService vaultService) {
        this.examRepository = examRepository;
        this.facultyRepository = facultyRepository;
        this.examCodeService = examCodeService;
        this.paperRequestRepository = paperRequestRepository;
        this.vaultService = vaultService;
    }

    public DashboardController(ExamRepository examRepository,
                               FacultyRepository facultyRepository,
                               ExamCodeService examCodeService) {
        this(examRepository, facultyRepository, examCodeService, null, null);
    }

    @GetMapping("/faculty")
    public ResponseEntity<?> getFacultyDashboard(
            @RequestParam(value = "teacherId", required = false) Long teacherIdParam,
            @RequestParam(value = "userId", required = false) Long userIdParam,
            @RequestParam(value = "status", required = false) String statusFilter,
            @RequestParam(value = "course", required = false) String courseFilter,
            @RequestParam(value = "examType", required = false) String examTypeFilter,
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String headerFacultyId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole) {

        Long resolvedUserId = teacherIdParam != null ? teacherIdParam
                : (userIdParam != null ? userIdParam : headerUserId);
        if (resolvedUserId == null && headerFacultyId != null && !headerFacultyId.isBlank()) {
            resolvedUserId = facultyRepository.findByFacultyId(headerFacultyId.trim())
                    .map(Faculty::getId)
                    .orElse(null);
        }
        if (resolvedUserId == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Signed-in faculty ID is required."));
        }
        Optional<Faculty> callerOpt = facultyRepository.findById(resolvedUserId);

        // Single projection query scoped to the logged-in user (no N+1 across courses or exams)
        List<FacultyDashboardExamRow> rows = examRepository.findFacultyDashboardRows(resolvedUserId);

        LocalDate today = examCodeService.todayInAppZone();
        LocalDateTime now = LocalDateTime.now(examCodeService.getZoneId());
        LocalDateTime staleCutoff = now.minusDays(7);

        int draftsCount = 0;
        int completedCount = 0;
        int dueSoonCount = 0;
        int needsReviewCount = 0;
        List<Map<String, Object>> attention = new ArrayList<>();
        List<Map<String, Object>> allMapped = new ArrayList<>(rows.size());

        for (FacultyDashboardExamRow row : rows) {
            String rawStatus = row.getStatus() != null ? row.getStatus().trim().toUpperCase(Locale.ROOT) : "DRAFT";
            boolean isCompleted = "COMPLETED".equals(rawStatus);
            boolean isNeedsReview = Boolean.TRUE.equals(row.getNeedsReview());

            if (isCompleted) {
                completedCount++;
            } else {
                draftsCount++;
            }
            if (isNeedsReview) {
                needsReviewCount++;
            }

            LocalDate examDate = row.getExamDate();
            long daysUntil = examDate != null ? ChronoUnit.DAYS.between(today, examDate) : Long.MAX_VALUE;
            boolean isDueSoon = !isCompleted && examDate != null && daysUntil >= 0 && daysUntil <= 3;
            if (isDueSoon) {
                dueSoonCount++;
                String when = daysUntil == 0 ? "today" : (daysUntil == 1 ? "tomorrow" : "in " + daysUntil + " days");
                attention.add(Map.of(
                        "type", "DUE_SOON",
                        "title", (row.getPaperCode() != null ? row.getPaperCode() + " · " : "") + (row.getTitle() != null ? row.getTitle() : "Exam") + " is due " + when,
                        "link", "/faculty?examId=" + row.getId(),
                        "examId", row.getId()
                ));
            }

            LocalDateTime touched = row.getUpdatedAt() != null ? row.getUpdatedAt() : row.getCreatedAt();
            if (!isCompleted && touched != null && !touched.isAfter(staleCutoff)) {
                attention.add(Map.of(
                        "type", "STALE_DRAFT",
                        "title", "Draft untouched for 7+ days: " + (row.getTitle() != null ? row.getTitle() : row.getPaperCode()),
                        "link", "/faculty?examId=" + row.getId(),
                        "examId", row.getId()
                ));
            }

            String inferredType = inferExamTypeCode(row.getPaperCode(), row.getTitle());
            String html = row.getHtmlContent() != null ? row.getHtmlContent() : "";
            String htmlLower = html.toLowerCase(Locale.ROOT);
            boolean hasConfig = row.getCourseId() != null && !row.getCourseId().isBlank() && row.getExamDate() != null;
            boolean hasPartA = htmlLower.contains("part a") || htmlLower.contains("data-slot=\"a");
            boolean hasPartB = htmlLower.contains("part b") || htmlLower.contains("data-slot=\"b");
            boolean hasPartC = htmlLower.contains("part c") || htmlLower.contains("data-slot=\"c");
            boolean reviewDone = isCompleted || "FINISHED".equalsIgnoreCase(row.getStage());

            Map<String, Boolean> progress = new LinkedHashMap<>();
            progress.put("config", hasConfig);
            progress.put("partA", hasPartA);
            progress.put("partB", hasPartB);
            progress.put("partC", hasPartC);
            progress.put("review", reviewDone);

            Map<String, Object> card = new LinkedHashMap<>();
            card.put("id", row.getId());
            card.put("code", row.getPaperCode());
            card.put("paperCode", row.getPaperCode());
            card.put("title", row.getTitle());
            card.put("courseCode", row.getCourseId());
            card.put("courseName", row.getCourseName());
            card.put("examType", inferredType);
            card.put("examDate", examDate != null ? examDate.toString() : null);
            card.put("session", row.getSession());
            card.put("status", rawStatus);
            card.put("stage", row.getStage());
            card.put("needsReview", isNeedsReview);
            card.put("paperLanguage", (row.getPaperLanguage() != null ? row.getPaperLanguage() : PaperLanguage.EN).name());
            VaultState effectiveVault = row.getVaultState() != null ? row.getVaultState() : VaultState.OPEN;
            if (effectiveVault == VaultState.SEALED && row.getReleaseAt() != null
                    && !java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC).isBefore(row.getReleaseAt())) {
                effectiveVault = VaultState.RELEASED;
            }
            card.put("vaultState", effectiveVault.name());
            card.put("releaseAt", row.getReleaseAt() != null ? row.getReleaseAt().toString() : null);
            card.put("releaseAtDisplay", (vaultService != null && row.getReleaseAt() != null)
                    ? vaultService.formatDisplayIst(row.getReleaseAt())
                    : null);
            card.put("hasHtml", !html.isBlank() || effectiveVault == VaultState.SEALED);
            card.put("progress", progress);
            card.put("updatedAt", touched);
            allMapped.add(card);
        }

        if (paperRequestRepository != null && callerOpt.isPresent()) {
            String facId = callerOpt.get().getFacultyId();
            List<PaperRequest> assignedOpen = paperRequestRepository.findByAssigneeIdAndStatusInOrderByDueDateAsc(
                    facId,
                    List.of(PaperRequestStatus.REQUESTED, PaperRequestStatus.CHANGES_REQUESTED, PaperRequestStatus.IN_PROGRESS));
            for (PaperRequest pr : assignedOpen) {
                long dueDays = pr.getDueDate() != null ? ChronoUnit.DAYS.between(today, pr.getDueDate()) : 99;
                if (pr.getStatus() == PaperRequestStatus.CHANGES_REQUESTED) {
                    attention.add(Map.of(
                            "type", "REQUEST_CHANGES",
                            "title", "Changes requested on " + pr.getCourseId() + " (" + pr.getExamType() + ")",
                            "link", "/faculty?tab=requests",
                            "requestId", pr.getId()
                    ));
                } else if (pr.getStatus() == PaperRequestStatus.REQUESTED || dueDays <= 3) {
                    String dueTxt = pr.getDueDate() != null ? ("due " + pr.getDueDate()) : "action required";
                    attention.add(Map.of(
                            "type", "PAPER_REQUEST",
                            "title", "Paper request: " + pr.getCourseId() + " (" + pr.getExamType() + ") · " + dueTxt,
                            "link", "/faculty?tab=requests",
                            "requestId", pr.getId()
                    ));
                }
            }
            List<PaperRequest> pendingReview = paperRequestRepository.findByRequestedByAndStatusInOrderByUpdatedAtDesc(
                    facId, List.of(PaperRequestStatus.SUBMITTED));
            for (PaperRequest pr : pendingReview) {
                attention.add(Map.of(
                        "type", "REQUEST_REVIEW",
                        "title", "Awaiting your approval: " + pr.getCourseId() + " (" + pr.getExamType() + ")",
                        "link", "/faculty?tab=requests",
                        "requestId", pr.getId()
                ));
            }
        }

        // Apply filters for papers list
        String stNeedle = statusFilter != null ? statusFilter.trim().toUpperCase(Locale.ROOT) : "";
        String crsNeedle = courseFilter != null ? courseFilter.trim().toLowerCase(Locale.ROOT) : "";
        String typeNeedle = examTypeFilter != null ? normalizeFilterType(examTypeFilter) : "";
        String qNeedle = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";

        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> item : allMapped) {
            if (!stNeedle.isEmpty() && !"ALL".equals(stNeedle) && !stNeedle.equals(item.get("status"))) continue;
            if (!crsNeedle.isEmpty() && !"all".equals(crsNeedle)) {
                String cc = String.valueOf(item.getOrDefault("courseCode", "")).toLowerCase(Locale.ROOT);
                if (!cc.equals(crsNeedle)) continue;
            }
            if (!typeNeedle.isEmpty() && !"ALL".equals(typeNeedle) && !typeNeedle.equals(item.get("examType"))) continue;
            if (!qNeedle.isEmpty()) {
                String code = String.valueOf(item.getOrDefault("code", "")).toLowerCase(Locale.ROOT);
                String cc = String.valueOf(item.getOrDefault("courseCode", "")).toLowerCase(Locale.ROOT);
                String cn = String.valueOf(item.getOrDefault("courseName", "")).toLowerCase(Locale.ROOT);
                String ttl = String.valueOf(item.getOrDefault("title", "")).toLowerCase(Locale.ROOT);
                if (!code.contains(qNeedle) && !cc.contains(qNeedle) && !cn.contains(qNeedle) && !ttl.contains(qNeedle)) {
                    continue;
                }
            }
            filtered.add(item);
        }

        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));
        int from = Math.min(filtered.size(), safePage * safeSize);
        int to = Math.min(filtered.size(), from + safeSize);

        Map<String, Object> kpis = new LinkedHashMap<>();
        kpis.put("drafts", draftsCount);
        kpis.put("completed", completedCount);
        kpis.put("dueSoon", dueSoonCount);
        kpis.put("needsReview", needsReviewCount);

        Map<String, Object> papersBlock = new LinkedHashMap<>();
        papersBlock.put("items", filtered.subList(from, to));
        papersBlock.put("page", safePage);
        papersBlock.put("size", safeSize);
        papersBlock.put("total", filtered.size());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kpis", kpis);
        out.put("attention", attention);
        out.put("papers", papersBlock);
        return ResponseEntity.ok(out);
    }

    private String inferExamTypeCode(String paperCode, String title) {
        if (paperCode != null) {
            String upper = paperCode.toUpperCase(Locale.ROOT);
            if (upper.contains("-CAT2-")) return "CAT2";
            if (upper.contains("-CAT1-")) return "CAT1";
            if (upper.contains("-ESE-")) return "ESE";
        }
        String t = title != null ? title.toUpperCase(Locale.ROOT) : "";
        if (t.contains("CAT-2") || t.contains("CAT 2") || t.contains("CAT2")) return "CAT2";
        if (t.contains("END") || t.contains("ESE") || t.contains("SEM")) return "ESE";
        return "CAT1";
    }

    private String normalizeFilterType(String raw) {
        String c = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s_-]+", "");
        if ("ALL".equals(c)) return "ALL";
        if ("CAT1".equals(c)) return "CAT1";
        if ("CAT2".equals(c)) return "CAT2";
        if ("ESE".equals(c) || "ENDSEM".equals(c)) return "ESE";
        return c;
    }
}
