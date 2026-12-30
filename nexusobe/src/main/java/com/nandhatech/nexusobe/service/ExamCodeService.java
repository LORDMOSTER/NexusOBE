package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.repository.ExamRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ExamCodeService {

    private static final Logger logger = LoggerFactory.getLogger(ExamCodeService.class);
    private static final int MAX_RETRIES = 3;
    private static final Pattern PAPER_CODE_PATTERN =
            Pattern.compile("^[A-Z0-9]+-(CAT1|CAT2|ESE|QUIZ)-[A-Z]{3}\\d{2}-\\d{2,3}$");
    private static final DateTimeFormatter MON_YY_FMT =
            DateTimeFormatter.ofPattern("MMMyy", Locale.ENGLISH);

    private final ExamRepository examRepository;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.timezone:Asia/Kolkata}")
    private String appTimezone = "Asia/Kolkata";

    private Clock clock = Clock.systemDefaultZone();

    @Autowired
    public ExamCodeService(ExamRepository examRepository,
                           @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.examRepository = examRepository;
        this.transactionManager = transactionManager;
    }

    /** Constructor for deterministic unit testing with a fixed Clock and timezone. */
    public ExamCodeService(ExamRepository examRepository,
                           PlatformTransactionManager transactionManager,
                           Clock clock,
                           String appTimezone) {
        this.examRepository = examRepository;
        this.transactionManager = transactionManager;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
        if (appTimezone != null && !appTimezone.isBlank()) {
            this.appTimezone = appTimezone;
        }
    }

    public ZoneId getZoneId() {
        try {
            return ZoneId.of(appTimezone != null && !appTimezone.isBlank() ? appTimezone.trim() : "Asia/Kolkata");
        } catch (Exception e) {
            return ZoneId.of("Asia/Kolkata");
        }
    }

    public LocalDate todayInAppZone() {
        return LocalDate.now(clock.withZone(getZoneId()));
    }

    public LocalDate parseExamDate(String rawDate) {
        if (rawDate == null || rawDate.isBlank()) {
            return null;
        }
        String trimmed = rawDate.trim();
        try {
            return LocalDate.parse(trimmed, DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (DateTimeParseException e) {
            try {
                return LocalDate.parse(trimmed, DateTimeFormatter.ofPattern("dd-MM-yyyy"));
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException("Invalid examDate format (expected YYYY-MM-DD): " + rawDate);
            }
        }
    }

    public void validateExamDateNotPast(LocalDate examDate) {
        LocalDate today = todayInAppZone();
        if (examDate == null || examDate.isBefore(today)) {
            throw new IllegalArgumentException(
                    "Exam date must be today or a future date (" + today + " or later in " + getZoneId().getId() + ")."
            );
        }
    }

    public String normalizeSession(String rawSession) {
        if (rawSession != null && "AN".equalsIgnoreCase(rawSession.trim())) {
            return "AN";
        }
        return "FN";
    }

    public boolean isValidPaperCode(String code) {
        return code != null && PAPER_CODE_PATTERN.matcher(code.trim()).matches();
    }

    public String normalizeCourseCode(String courseCode) {
        if (courseCode == null || courseCode.isBlank()) {
            return "COURSE";
        }
        String cleaned = courseCode.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (cleaned.isEmpty()) {
            return "COURSE";
        }
        return cleaned.length() > 20 ? cleaned.substring(0, 20) : cleaned;
    }

    public String normalizeExamType(String examType) {
        if (examType == null || examType.isBlank()) {
            return "CAT1";
        }
        String compact = examType.toUpperCase(Locale.ROOT).replaceAll("[\\s_\\-]+", "");
        if (compact.contains("CAT2") || compact.equals("C2")) {
            return "CAT2";
        }
        if (compact.contains("CAT1") || compact.equals("C1")) {
            return "CAT1";
        }
        if (compact.contains("QUIZ")) {
            return "QUIZ";
        }
        if (compact.contains("END") || compact.contains("ESE") || compact.contains("SEM")) {
            return "ESE";
        }
        return "CAT1";
    }

    public String buildPrefix(String courseCode, String examType, LocalDate examDate) {
        LocalDate effectiveDate = examDate != null ? examDate : todayInAppZone();
        String course = normalizeCourseCode(courseCode);
        String type = normalizeExamType(examType);
        String monYy = effectiveDate.format(MON_YY_FMT).toUpperCase(Locale.ROOT);
        return course + "-" + type + "-" + monYy + "-";
    }

    /**
     * Computes the next unique paper code for (courseCode, examType, examDate) inside a transaction.
     */
    @Transactional(readOnly = true)
    public String generate(String courseCode, String examType, LocalDate examDate) {
        return generate(courseCode, examType, examDate, java.util.Collections.emptySet());
    }

    private String generate(String courseCode, String examType, LocalDate examDate, java.util.Set<String> skipCodes) {
        String prefix = buildPrefix(courseCode, examType, examDate);
        List<Exam> existing = examRepository.findByPaperCodeStartingWith(prefix);
        int maxSuffix = 0;
        for (Exam ex : existing) {
            int n = extractTrailingNumber(ex.getPaperCode(), prefix);
            if (n > maxSuffix) {
                maxSuffix = n;
            }
        }
        int next = maxSuffix + 1;
        String candidate = formatCode(prefix, next);
        while (skipCodes.contains(candidate) || examRepository.existsByPaperCode(candidate)) {
            next++;
            candidate = formatCode(prefix, next);
        }
        return candidate;
    }

    /**
     * Assigns a generated paperCode to `exam` and persists inside a transaction,
     * retrying up to 3 times on unique-constraint violations.
     */
    public Exam assignAndSaveWithRetry(Exam exam, String courseCode, String examType, LocalDate examDate) {
        LocalDate effectiveDate = examDate != null ? examDate : todayInAppZone();
        DataIntegrityViolationException lastError = null;
        java.util.Set<String> triedCodes = new java.util.HashSet<>();
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            String code = generate(courseCode, examType, effectiveDate, triedCodes);
            triedCodes.add(code);
            exam.setPaperCode(code);
            try {
                return saveExamTransactional(exam);
            } catch (DataIntegrityViolationException ex) {
                lastError = ex;
                logger.warn("Paper code collision for {} on attempt {}/{}: {}", code, attempt, MAX_RETRIES, ex.getMessage());
            }
        }
        throw lastError != null ? lastError : new IllegalStateException("Could not assign unique paper code.");
    }

    /**
     * Updates or assigns paperCode on save/update:
     * - Completed exams keep their existing valid code frozen.
     * - Save-as-copy always receives a fresh code.
     * - Drafts recompute prefix and sequence if examDate moved to another month/year or course/type changed.
     */
    public Exam saveExamWithCodePolicy(Exam exam,
                                       String previousStatus,
                                       String courseCode,
                                       String examType,
                                       LocalDate examDate,
                                       boolean forceNewCopy) {
        boolean wasCompleted = !forceNewCopy
                && "COMPLETED".equalsIgnoreCase(previousStatus)
                && isValidPaperCode(exam.getPaperCode());

        if (wasCompleted) {
            return saveExamTransactional(exam);
        }

        LocalDate effectiveDate = examDate != null
                ? examDate
                : (exam.getExamDate() != null ? exam.getExamDate() : todayInAppZone());
        String expectedPrefix = buildPrefix(courseCode, examType, effectiveDate);

        boolean needsNewCode = forceNewCopy
                || !isValidPaperCode(exam.getPaperCode())
                || !exam.getPaperCode().startsWith(expectedPrefix);

        if (needsNewCode) {
            return assignAndSaveWithRetry(exam, courseCode, examType, effectiveDate);
        }
        return saveExamTransactional(exam);
    }

    /**
     * Startup backfill: assigns valid codes in `createdAt` ascending order to any existing
     * exams whose paperCode is null or does not match the canonical pattern.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void backfillLegacyExams() {
        List<Exam> ordered = examRepository.findAllByOrderByCreatedAtAscIdAsc();
        int updated = 0;
        for (Exam exam : ordered) {
            if (isValidPaperCode(exam.getPaperCode())) {
                continue;
            }
            String courseCode = inferCourseCode(exam);
            String examType = inferExamType(exam);
            LocalDate examDate = exam.getExamDate() != null
                    ? exam.getExamDate()
                    : (exam.getCreatedAt() != null ? exam.getCreatedAt().toLocalDate() : todayInAppZone());
            if (exam.getExamDate() == null) {
                exam.setExamDate(examDate);
            }
            if (exam.getSession() == null || exam.getSession().isBlank()) {
                exam.setSession("FN");
            }
            assignAndSaveWithRetry(exam, courseCode, examType, examDate);
            updated++;
        }
        if (updated > 0) {
            logger.info("Backfilled canonical paperCode for {} existing exam(s).", updated);
        }
    }

    public String inferCourseCode(Exam exam) {
        if (exam.getCourseId() != null && !exam.getCourseId().isBlank()) {
            return exam.getCourseId().trim();
        }
        if (exam.getPlanJson() != null && !exam.getPlanJson().isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(exam.getPlanJson());
                if (root.hasNonNull("courseId") && !root.get("courseId").asText().isBlank()) {
                    return root.get("courseId").asText().trim();
                }
            } catch (Exception ignored) {}
        }
        if (exam.getTitle() != null && !exam.getTitle().isBlank()) {
            String title = exam.getTitle().trim();
            int dash = title.indexOf(" - ");
            String afterDash = dash >= 0 ? title.substring(dash + 3).trim() : title;
            Matcher m = Pattern.compile("\\b([A-Za-z]{2,6}\\s*\\d{3,5})\\b").matcher(afterDash);
            if (m.find()) {
                return m.group(1);
            }
            String first = afterDash.split("\\s+")[0];
            if (!first.isBlank()) {
                return first;
            }
        }
        return "COURSE";
    }

    public String inferExamType(Exam exam) {
        if (exam.getPlanJson() != null && !exam.getPlanJson().isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(exam.getPlanJson());
                if (root.hasNonNull("examType") && !root.get("examType").asText().isBlank()) {
                    return root.get("examType").asText().trim();
                }
            } catch (Exception ignored) {}
        }
        if (exam.getTitle() != null && !exam.getTitle().isBlank()) {
            return exam.getTitle().trim();
        }
        return "CAT-1";
    }

    private Exam saveExamTransactional(Exam exam) {
        if (transactionManager == null) {
            return examRepository.saveAndFlush(exam);
        }
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> examRepository.saveAndFlush(exam));
    }

    private int extractTrailingNumber(String paperCode, String prefix) {
        if (paperCode == null || !paperCode.startsWith(prefix)) {
            return 0;
        }
        String suffix = paperCode.substring(prefix.length()).trim();
        try {
            return Integer.parseInt(suffix);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String formatCode(String prefix, int number) {
        return prefix + String.format("%02d", number);
    }
}
