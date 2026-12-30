package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.config.ArchiveProperties;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.event.ExamCompletedEvent;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveSource;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus;
import com.nandhatech.nexusobe.model.HistoricalQuestion.MarksSource;
import com.nandhatech.nexusobe.repository.*;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Auto-archives COMPLETED generated exams into HistoricalExam/HistoricalQuestion
 * with delayed visibility (visibleFrom = examDate + session end in Asia/Kolkata),
 * idempotent sourceExamId deduplication, status/schedule synchronization, and ChromaDB indexing.
 */
@Service
public class ArchiveIngestionService {

    private static final Logger logger = LoggerFactory.getLogger(ArchiveIngestionService.class);
    private static final Pattern SLOT_TR_PATTERN = Pattern.compile("(?is)<tr\\b([^>]*)>(.*?)</tr>");
    private static final Pattern TD_PATTERN = Pattern.compile("(?is)<t[dh]\\b([^>]*)>(.*?)</t[dh]>");
    private static final Pattern SUBPART_DIV_PATTERN = Pattern.compile("(?is)<div\\b[^>]*data-subpart=\"true\"[^>]*>(.*?)</div>");
    private static final Pattern SUBPART_TEXT_PATTERN = Pattern.compile("(?is)<span\\b[^>]*data-subpart-text=\"true\"[^>]*>(.*?)</span>");
    private static final Pattern P_PATTERN = Pattern.compile("(?is)<p\\b[^>]*>(.*?)</p>");
    private static final Pattern DATA_TABLE_JSON_PATTERN = Pattern.compile("(?is)data-table-json=\"([^\"]*)\"");
    private static final Pattern SUBTABLE_PATTERN = Pattern.compile("(?is)<table\\b[^>]*class=\"[^\"]*nx-slot-subtable[^\"]*\"[^>]*>(.*?)</table>");

    private final ExamRepository examRepository;
    private final HistoricalExamRepository historicalExamRepository;
    private final HistoricalQuestionRepository historicalQuestionRepository;
    private final CourseRepository courseRepository;
    private final ChromaService chromaService;
    private final ExamCodeService examCodeService;
    private final ArchiveProperties archiveProperties;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicLong archiveRevision = new AtomicLong(1L);

    private Clock clock = Clock.systemUTC();

    @Autowired
    public ArchiveIngestionService(ExamRepository examRepository,
                                   HistoricalExamRepository historicalExamRepository,
                                   HistoricalQuestionRepository historicalQuestionRepository,
                                   CourseRepository courseRepository,
                                   ChromaService chromaService,
                                   ExamCodeService examCodeService,
                                   ArchiveProperties archiveProperties,
                                   @Autowired(required = false) JdbcTemplate jdbcTemplate) {
        this.examRepository = examRepository;
        this.historicalExamRepository = historicalExamRepository;
        this.historicalQuestionRepository = historicalQuestionRepository;
        this.courseRepository = courseRepository;
        this.chromaService = chromaService;
        this.examCodeService = examCodeService;
        this.archiveProperties = archiveProperties != null ? archiveProperties : new ArchiveProperties();
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Constructor for deterministic unit testing with a fixed Clock. */
    public ArchiveIngestionService(ExamRepository examRepository,
                                   HistoricalExamRepository historicalExamRepository,
                                   HistoricalQuestionRepository historicalQuestionRepository,
                                   CourseRepository courseRepository,
                                   ChromaService chromaService,
                                   ExamCodeService examCodeService,
                                   ArchiveProperties archiveProperties,
                                   Clock clock) {
        this(examRepository, historicalExamRepository, historicalQuestionRepository, courseRepository,
                chromaService, examCodeService, archiveProperties, (JdbcTemplate) null);
        if (clock != null) this.clock = clock;
    }

    public long getArchiveRevision() {
        return archiveRevision.get();
    }

    public void bumpArchiveRevision() {
        archiveRevision.incrementAndGet();
    }

    @PostConstruct
    public void backfillLegacyVisibilityDefaults() {
        if (jdbcTemplate == null) return;
        try {
            jdbcTemplate.execute("UPDATE historical_exams SET source = 'UPLOADED' WHERE source IS NULL");
        } catch (Exception ignored) {}
        try {
            jdbcTemplate.execute("UPDATE historical_exams SET archive_status = 'ACTIVE' WHERE archive_status IS NULL");
        } catch (Exception ignored) {}
        try {
            jdbcTemplate.execute("UPDATE historical_exams SET visible_from = COALESCE(created_at AT TIME ZONE 'Asia/Kolkata', NOW()) WHERE visible_from IS NULL AND COALESCE(source, 'UPLOADED') = 'UPLOADED'");
        } catch (Exception ignored) {}
        try {
            jdbcTemplate.execute("UPDATE historical_questions SET source = 'UPLOADED' WHERE source IS NULL");
        } catch (Exception ignored) {}
        try {
            jdbcTemplate.execute("UPDATE historical_questions SET archive_status = 'ACTIVE' WHERE archive_status IS NULL");
        } catch (Exception ignored) {}
        try {
            jdbcTemplate.execute("UPDATE historical_questions q SET visible_from = (SELECT e.visible_from FROM historical_exams e WHERE e.id = q.historical_exam_id) WHERE q.visible_from IS NULL");
        } catch (Exception ignored) {}
    }

    /**
     * Triggered after exam completion commits; ingests cleanly in its own transaction.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onExamCompleted(ExamCompletedEvent event) {
        if (event == null || event.getExamId() == null) return;
        examRepository.findById(event.getExamId()).ifPresent(this::archive);
    }

    /**
     * Computes visibility instant: examDate + configured session-end time in Asia/Kolkata,
     * clamped to now if already in the past.
     */
    public OffsetDateTime computeVisibleFrom(LocalDate examDate, String session) {
        ZoneId zone = examCodeService != null ? examCodeService.getZoneId() : ZoneId.of("Asia/Kolkata");
        OffsetDateTime now = OffsetDateTime.now(clock.withZone(zone));
        if (examDate == null) {
            return now;
        }
        LocalTime endTime = archiveProperties.getSessionEnd().resolveEndTime(session);
        ZonedDateTime endZoned = ZonedDateTime.of(examDate, endTime, zone);
        OffsetDateTime endOffset = endZoned.toOffsetDateTime();
        return endOffset.isBefore(now) ? now : endOffset;
    }

    public OffsetDateTime nowInAppZone() {
        ZoneId zone = examCodeService != null ? examCodeService.getZoneId() : ZoneId.of("Asia/Kolkata");
        return OffsetDateTime.now(clock.withZone(zone));
    }

    public boolean isVisibleToHuman(HistoricalExam exam, OffsetDateTime now) {
        if (exam == null) return false;
        if (exam.getArchiveStatus() == ArchiveStatus.WITHDRAWN) return false;
        OffsetDateTime ref = now != null ? now : nowInAppZone();
        return exam.getVisibleFrom() == null || !exam.getVisibleFrom().isAfter(ref);
    }

    /**
     * Idempotent ingestion of a COMPLETED Exam into HistoricalExam + CONFIRMED HistoricalQuestions.
     * Drafts and non-completed exams are never archived.
     */
    @Transactional
    public HistoricalExam archive(Exam exam) {
        if (exam == null || exam.getId() == null) return null;
        if (!"COMPLETED".equalsIgnoreCase(exam.getStatus())) {
            return null;
        }

        String resolvedCourseId = examCodeService != null
                ? examCodeService.inferCourseCode(exam)
                : exam.getCourseId();
        if (resolvedCourseId == null || resolvedCourseId.isBlank()) {
            return null;
        }
        Optional<Course> courseOpt = courseRepository.findById(resolvedCourseId.trim());
        if (courseOpt.isEmpty()) {
            logger.warn("Skipping auto-archive for exam {}: course {} not found.", exam.getId(), resolvedCourseId);
            return null;
        }
        Course course = courseOpt.get();

        String session = examCodeService != null
                ? examCodeService.normalizeSession(exam.getSession())
                : (exam.getSession() != null ? exam.getSession() : "FN");
        String examType = examCodeService != null
                ? examCodeService.normalizeExamType(examCodeService.inferExamType(exam))
                : "CAT1";
        LocalDate examDate = exam.getExamDate() != null
                ? exam.getExamDate()
                : (examCodeService != null ? examCodeService.todayInAppZone() : LocalDate.now());
        OffsetDateTime visibleFrom = computeVisibleFrom(examDate, session);

        HistoricalExam histExam = historicalExamRepository.findBySourceExamId(exam.getId()).orElse(null);
        boolean isNew = (histExam == null);
        if (histExam == null) {
            histExam = new HistoricalExam();
            histExam.setSource(ArchiveSource.GENERATED);
            histExam.setSourceExamId(exam.getId());
        }

        histExam.setCourse(course);
        histExam.setSource(ArchiveSource.GENERATED);
        histExam.setArchiveStatus(ArchiveStatus.ACTIVE);
        histExam.setVisibleFrom(visibleFrom);
        histExam.setExamYear(examDate.getYear());
        histExam.setExamMonth(examDate.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)));
        histExam.setExamDate(examDate.toString());
        histExam.setExamSession(session);
        histExam.setExamType(examType);

        String code = exam.getPaperCode();
        if (code == null || code.isBlank()) {
            code = course.getCourseId() + "-" + examType + "-" + exam.getId();
        }
        histExam.setPaperCode(code);
        histExam.setQpCode(code);
        histExam.setTitle(exam.getTitle() != null && !exam.getTitle().isBlank()
                ? exam.getTitle().trim()
                : (examType + " (" + course.getCourseId() + ")"));
        histExam.setNeedsReview(false);
        histExam.setReviewReason(null);
        histExam.setPageCount(0);

        if (exam.getFaculty() != null) {
            histExam.setAuthorUserId(exam.getFaculty().getId());
            histExam.setAuthorFacultyId(exam.getFaculty().getFacultyId());
            if (exam.getFaculty().getDepartment() != null) {
                histExam.setDepartmentCode(exam.getFaculty().getDepartment().getDepartmentCode());
            }
        }

        // Parse ExamPlan for authoritative unit/CO/marks/part mappings
        ExamPlan plan = parsePlan(exam.getPlanJson());
        if (plan != null && plan.pattern > 0) {
            histExam.setPatternType(plan.pattern);
        }

        // Save/ensure parent exam first so sourceExamId unique constraint prevents duplicates
        if (isNew) {
            try {
                histExam = historicalExamRepository.save(histExam);
            } catch (DataIntegrityViolationException dup) {
                histExam = historicalExamRepository.findBySourceExamId(exam.getId()).orElseThrow(() -> dup);
                histExam.setArchiveStatus(ArchiveStatus.ACTIVE);
                histExam.setVisibleFrom(visibleFrom);
                histExam.setExamDate(examDate.toString());
                histExam.setExamSession(session);
                histExam = historicalExamRepository.save(histExam);
            }
        }

        // Build/sync generated questions only if empty or updating completed paper
        List<HistoricalQuestion> parsedQuestions = extractGeneratedQuestions(exam, histExam, plan, visibleFrom);
        if (!parsedQuestions.isEmpty()) {
            List<Long> oldIds = new ArrayList<>();
            if (histExam.getQuestions() != null) {
                for (HistoricalQuestion existingQ : histExam.getQuestions()) {
                    if (existingQ.getId() != null) oldIds.add(existingQ.getId());
                }
                histExam.getQuestions().clear();
            }
            if (!oldIds.isEmpty()) {
                try {
                    chromaService.deleteQuestions(oldIds);
                } catch (Exception ignored) {}
            }
            for (HistoricalQuestion hq : parsedQuestions) {
                histExam.addQuestion(hq);
            }
        } else if (histExam.getQuestions() != null) {
            for (HistoricalQuestion q : histExam.getQuestions()) {
                q.setSource(ArchiveSource.GENERATED);
                q.setSourceExamId(exam.getId());
                q.setArchiveStatus(ArchiveStatus.ACTIVE);
                q.setVisibleFrom(visibleFrom);
                q.setTagStatus("CONFIRMED");
            }
        }

        HistoricalExam saved = historicalExamRepository.save(histExam);
        bumpArchiveRevision();

        if (saved.getQuestions() != null && !saved.getQuestions().isEmpty()) {
            try {
                chromaService.upsertQuestions(course.getCourseId(), saved.getExamYear(), saved.getQuestions());
            } catch (Exception e) {
                logger.warn("Chroma indexing failed during auto-archive for exam {}: {}", exam.getId(), e.getMessage());
            }
        }

        logger.info("Auto-archived exam {} ({}) with {} CONFIRMED question(s); visibleFrom={}",
                exam.getId(), saved.getPaperCode(),
                saved.getQuestions() != null ? saved.getQuestions().size() : 0,
                saved.getVisibleFrom());
        return saved;
    }

    /**
     * Synchronizes edits on an exam:
     * - If previously completed and now reopened/cancelled (status != COMPLETED), marks archive WITHDRAWN.
     * - If COMPLETED and date/session changed, recomputes visibleFrom on exam & questions and re-indexes ChromaDB.
     */
    @Transactional
    public void syncExamLifecycleChange(Exam exam) {
        if (exam == null || exam.getId() == null) return;
        if ("COMPLETED".equalsIgnoreCase(exam.getStatus())) {
            archive(exam);
        } else {
            withdrawForExam(exam.getId());
        }
    }

    /**
     * Soft-withdraws the auto-archived copy when the source exam is reopened, cancelled, or deleted.
     */
    @Transactional
    public void withdrawForExam(Long sourceExamId) {
        if (sourceExamId == null) return;
        Optional<HistoricalExam> opt = historicalExamRepository.findBySourceExamId(sourceExamId);
        if (opt.isEmpty()) return;

        HistoricalExam histExam = opt.get();
        histExam.setArchiveStatus(ArchiveStatus.WITHDRAWN);
        List<Long> qIds = new ArrayList<>();
        if (histExam.getQuestions() != null) {
            for (HistoricalQuestion q : histExam.getQuestions()) {
                q.setArchiveStatus(ArchiveStatus.WITHDRAWN);
                if (q.getId() != null) qIds.add(q.getId());
            }
        }
        historicalExamRepository.save(histExam);
        bumpArchiveRevision();

        if (!qIds.isEmpty()) {
            try {
                chromaService.deleteQuestions(qIds);
            } catch (Exception ignored) {}
        }
        logger.info("Soft-withdrew archived paper {} for source exam {}", histExam.getPaperCode(), sourceExamId);
    }

    private ExamPlan parsePlan(String planJson) {
        if (planJson == null || planJson.isBlank()) return null;
        try {
            return objectMapper.readValue(planJson, ExamPlan.class);
        } catch (Exception e) {
            return null;
        }
    }

    private List<HistoricalQuestion> extractGeneratedQuestions(Exam exam,
                                                             HistoricalExam parent,
                                                             ExamPlan plan,
                                                             OffsetDateTime visibleFrom) {
        Map<String, PlannedSlot> slotMap = new LinkedHashMap<>();
        if (plan != null && plan.slots != null) {
            for (PlannedSlot ps : plan.slots) {
                if (ps != null && ps.id != null) {
                    slotMap.put(ps.id.toUpperCase(Locale.ROOT), ps);
                }
            }
        }

        List<HistoricalQuestion> out = new ArrayList<>();
        String html = exam.getHtmlContent() != null ? exam.getHtmlContent() : "";
        Matcher trMatcher = SLOT_TR_PATTERN.matcher(html);

        String lastPairCo = null;
        String lastPairBloom = null;
        Integer lastPairMarks = null;

        while (trMatcher.find()) {
            String attrs = trMatcher.group(1) != null ? trMatcher.group(1) : "";
            String rowBody = trMatcher.group(2) != null ? trMatcher.group(2) : "";

            String slotId = extractAttr(attrs, "data-slot");
            String rowKind = extractAttr(attrs, "data-row-kind");
            if (slotId == null || slotId.isBlank()) continue;
            if (slotId.endsWith("-or") || "col-header".equalsIgnoreCase(rowKind) || "part-heading".equalsIgnoreCase(rowKind)) {
                continue;
            }

            List<String> cells = new ArrayList<>();
            Matcher tdMatcher = TD_PATTERN.matcher(rowBody);
            while (tdMatcher.find()) {
                cells.add(tdMatcher.group(2) != null ? tdMatcher.group(2) : "");
            }
            if (cells.size() < 2) continue;

            PlannedSlot planned = slotMap.get(slotId.toUpperCase(Locale.ROOT));
            String qNoCell = stripHtmlToPlainText(cells.get(0));
            String qContentHtml = cells.get(1);

            String co = cells.size() >= 3 ? stripHtmlToPlainText(cells.get(2)) : "";
            String bloom = cells.size() >= 4 ? stripHtmlToPlainText(cells.get(3)) : "";
            Integer marks = cells.size() >= 5 ? parsePositiveInt(stripHtmlToPlainText(cells.get(4))) : null;

            boolean isSubB = slotId.matches("(?i)^[BC]\\d+b$") || qNoCell.equalsIgnoreCase("(b)");
            if (isSubB) {
                if (co.isBlank() && lastPairCo != null) co = lastPairCo;
                if (bloom.isBlank() && lastPairBloom != null) bloom = lastPairBloom;
                if (marks == null && lastPairMarks != null) marks = lastPairMarks;
            } else {
                lastPairCo = co;
                lastPairBloom = bloom;
                lastPairMarks = marks;
            }

            if (co.isBlank() && planned != null) co = planned.co;
            if (bloom.isBlank() && planned != null) bloom = planned.bloomLevel;
            if (marks == null && planned != null && planned.marks > 0) marks = planned.marks;

            String part = planned != null && planned.part != null
                    ? planned.part.toUpperCase(Locale.ROOT)
                    : slotId.substring(0, 1).toUpperCase(Locale.ROOT);
            if (!List.of("A", "B", "C").contains(part)) part = "A";

            if (marks == null) {
                marks = "A".equals(part) ? 2 : ("C".equals(part) ? 15 : 13);
            }

            Integer unitNum = planned != null && planned.unit > 0 ? planned.unit : inferUnitFromCo(co);
            String subChoice = resolveSubChoice(slotId, qNoCell, planned);
            String cleanQNo = resolveQuestionNumber(slotId, qNoCell, planned);

            // Extract structured stem, subparts, and table
            ParsedCellContent parsedCell = parseQuestionCell(qContentHtml);
            String flatText = flattenCellText(parsedCell, qContentHtml);
            if (flatText.isBlank() && planned != null && planned.topic != null) {
                flatText = planned.topic;
            }
            if (flatText.isBlank()) continue;

            HistoricalQuestion hq = new HistoricalQuestion();
            hq.setHistoricalExam(parent);
            hq.setSource(ArchiveSource.GENERATED);
            hq.setSourceExamId(exam.getId());
            hq.setArchiveStatus(ArchiveStatus.ACTIVE);
            hq.setVisibleFrom(visibleFrom);
            hq.setQuestionNumber(cleanQNo);
            hq.setPart(part);
            hq.setSubChoice(subChoice);
            hq.setUnitNumber(unitNum);
            hq.setCo(co != null && !co.isBlank() ? co.trim().toUpperCase(Locale.ROOT) : null);
            hq.setBloomLevel(bloom != null && !bloom.isBlank() ? bloom.trim().toUpperCase(Locale.ROOT) : null);
            hq.setMarks(marks);
            hq.setMarksSource(MarksSource.HEADING);
            hq.setText(flatText);
            hq.setTagStatus("CONFIRMED");
            hq.setConfidence(1.0);
            hq.setNeedsReview(false);
            hq.setReviewReason(null);
            hq.setCropsJson("[]");

            if (parsedCell.subparts != null && !parsedCell.subparts.isEmpty()) {
                try {
                    hq.setSubpartsJson(objectMapper.writeValueAsString(parsedCell.subparts));
                } catch (Exception ignored) {}
            }
            if (parsedCell.table != null) {
                try {
                    hq.setTableJson(objectMapper.writeValueAsString(parsedCell.table));
                } catch (Exception ignored) {}
            }
            out.add(hq);
        }

        // Fallback if exam was completed programmatically with planJson only
        if (out.isEmpty() && plan != null && plan.slots != null) {
            for (PlannedSlot ps : plan.slots) {
                if (ps == null || ps.topic == null || ps.topic.isBlank()) continue;
                HistoricalQuestion hq = new HistoricalQuestion();
                hq.setHistoricalExam(parent);
                hq.setSource(ArchiveSource.GENERATED);
                hq.setSourceExamId(exam.getId());
                hq.setArchiveStatus(ArchiveStatus.ACTIVE);
                hq.setVisibleFrom(visibleFrom);
                hq.setQuestionNumber(ps.qNo != null ? ps.qNo : ps.id);
                hq.setPart(ps.part != null ? ps.part.toUpperCase(Locale.ROOT) : "A");
                hq.setSubChoice(ps.choice);
                hq.setUnitNumber(ps.unit > 0 ? ps.unit : inferUnitFromCo(ps.co));
                hq.setCo(ps.co);
                hq.setBloomLevel(ps.bloomLevel);
                hq.setMarks(ps.marks > 0 ? ps.marks : 2);
                hq.setMarksSource(MarksSource.HEADING);
                hq.setText(ps.topic);
                hq.setTagStatus("CONFIRMED");
                hq.setConfidence(1.0);
                hq.setNeedsReview(false);
                hq.setCropsJson("[]");
                out.add(hq);
            }
        }
        return out;
    }

    private String resolveSubChoice(String slotId, String qNoCell, PlannedSlot planned) {
        if (planned != null && planned.choice != null && !planned.choice.isBlank()) {
            return planned.choice.trim().toLowerCase(Locale.ROOT);
        }
        if (slotId != null && slotId.matches("(?i)^[BC]\\d+([ab])$")) {
            return slotId.substring(slotId.length() - 1).toLowerCase(Locale.ROOT);
        }
        if (qNoCell != null) {
            if (qNoCell.toLowerCase(Locale.ROOT).contains("(a)")) return "a";
            if (qNoCell.toLowerCase(Locale.ROOT).contains("(b)")) return "b";
        }
        return null;
    }

    private String resolveQuestionNumber(String slotId, String qNoCell, PlannedSlot planned) {
        if (planned != null && planned.qNo != null && !planned.qNo.isBlank()) {
            if ("b".equalsIgnoreCase(planned.choice) && !planned.qNo.toLowerCase(Locale.ROOT).contains("(b)")) {
                return planned.qNo + "(b)";
            }
            if ("a".equalsIgnoreCase(planned.choice) && !planned.qNo.toLowerCase(Locale.ROOT).contains("(a)")) {
                return planned.qNo + "(a)";
            }
            return planned.qNo;
        }
        if (slotId != null) {
            Matcher m = Pattern.compile("^[ABC](\\d+)([ab])?$", Pattern.CASE_INSENSITIVE).matcher(slotId.trim());
            if (m.matches()) {
                return m.group(2) != null ? (m.group(1) + "(" + m.group(2).toLowerCase(Locale.ROOT) + ")") : m.group(1);
            }
        }
        return (qNoCell != null && !qNoCell.isBlank()) ? qNoCell : slotId;
    }

    private Integer inferUnitFromCo(String co) {
        if (co == null) return null;
        Matcher m = Pattern.compile("CO([1-5])", Pattern.CASE_INSENSITIVE).matcher(co.trim());
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }

    private static class ParsedCellContent {
        String stem = "";
        List<SubpartItem> subparts = new ArrayList<>();
        SlotTable table;
    }

    private ParsedCellContent parseQuestionCell(String cellHtml) {
        ParsedCellContent res = new ParsedCellContent();
        if (cellHtml == null || cellHtml.isBlank()) return res;

        // 1. Subparts
        Matcher spM = SUBPART_DIV_PATTERN.matcher(cellHtml);
        while (spM.find()) {
            String fullDiv = spM.group(0);
            String inner = spM.group(1);
            Integer spMarks = parsePositiveInt(extractAttr(fullDiv, "data-marks"));
            Matcher txtM = SUBPART_TEXT_PATTERN.matcher(inner);
            String text = txtM.find() ? stripHtmlToPlainText(txtM.group(1)) : stripHtmlToPlainText(inner);
            if (!text.isBlank()) {
                SubpartItem sp = new SubpartItem();
                sp.text = text;
                sp.marks = spMarks != null ? spMarks : 0;
                res.subparts.add(sp);
            }
        }

        // 2. Table (prefer data-table-json if edited in TipTap, else HTML nx-slot-subtable)
        Matcher jsonM = DATA_TABLE_JSON_PATTERN.matcher(cellHtml);
        if (jsonM.find()) {
            String rawJson = unescapeHtml(jsonM.group(1));
            try {
                SlotTable tbl = objectMapper.readValue(rawJson, SlotTable.class);
                if (tbl != null && (!tbl.headers.isEmpty() || !tbl.rows.isEmpty())) {
                    res.table = tbl;
                }
            } catch (Exception ignored) {}
        }
        if (res.table == null) {
            Matcher tblM = SUBTABLE_PATTERN.matcher(cellHtml);
            if (tblM.find()) {
                SlotTable tbl = parseHtmlTable(tblM.group(1));
                if (!tbl.headers.isEmpty() || !tbl.rows.isEmpty()) {
                    res.table = tbl;
                }
            }
        }

        // 3. Stem paragraphs outside subparts and tables
        if (res.subparts.isEmpty()) {
            String withoutSubtables = SUBTABLE_PATTERN.matcher(cellHtml).replaceAll("");
            withoutSubtables = withoutSubtables.replaceAll("(?is)<div\\b[^>]*data-type=\"slot-data-table\"[^>]*>.*?</div>", "");
            Matcher pM = P_PATTERN.matcher(withoutSubtables);
            StringBuilder stemSb = new StringBuilder();
            while (pM.find()) {
                String pTxt = stripHtmlToPlainText(pM.group(1));
                if (!pTxt.isBlank()) {
                    if (stemSb.length() > 0) stemSb.append(" ");
                    stemSb.append(pTxt);
                }
            }
            res.stem = stemSb.length() > 0 ? stemSb.toString() : stripHtmlToPlainText(withoutSubtables);
        }
        return res;
    }

    private SlotTable parseHtmlTable(String innerTableHtml) {
        SlotTable tbl = new SlotTable();
        Matcher trM = SLOT_TR_PATTERN.matcher(innerTableHtml);
        boolean firstRow = true;
        while (trM.find()) {
            String rowHtml = trM.group(2);
            List<String> rowVals = new ArrayList<>();
            boolean hasTh = rowHtml.toLowerCase(Locale.ROOT).contains("<th");
            Matcher cellM = TD_PATTERN.matcher(rowHtml);
            while (cellM.find()) {
                rowVals.add(stripHtmlToPlainText(cellM.group(2)));
            }
            if (rowVals.isEmpty()) continue;
            if (firstRow && hasTh) {
                tbl.headers.addAll(rowVals);
            } else {
                tbl.rows.add(rowVals);
            }
            firstRow = false;
        }
        return tbl;
    }

    private String flattenCellText(ParsedCellContent parsed, String fallbackHtml) {
        StringBuilder sb = new StringBuilder();
        if (parsed.stem != null && !parsed.stem.isBlank()) {
            sb.append(parsed.stem.trim());
        }
        if (parsed.subparts != null && !parsed.subparts.isEmpty()) {
            for (int i = 0; i < parsed.subparts.size(); i++) {
                SubpartItem sp = parsed.subparts.get(i);
                if (sp.text == null || sp.text.isBlank()) continue;
                if (sb.length() > 0) sb.append(" ");
                sb.append("(").append(i == 0 ? "i" : (i == 1 ? "ii" : String.valueOf(i + 1))).append(") ")
                        .append(sp.text.trim());
                if (sp.marks > 0) sb.append(" (").append(sp.marks).append(")");
            }
        }
        if (parsed.table != null && parsed.table.rows != null && !parsed.table.rows.isEmpty()) {
            if (parsed.table.headers != null && !parsed.table.headers.isEmpty()) {
                sb.append(" [Table: ").append(String.join(" | ", parsed.table.headers)).append("]");
            }
        }
        String out = sb.toString().replaceAll("\\s+", " ").trim();
        return out.isEmpty() ? stripHtmlToPlainText(fallbackHtml) : out;
    }

    private String extractAttr(String tagAttrs, String name) {
        if (tagAttrs == null || name == null) return null;
        Matcher m = Pattern.compile("(?is)\\b" + Pattern.quote(name) + "\\s*=\\s*\"([^\"]*)\"").matcher(tagAttrs);
        if (m.find()) return unescapeHtml(m.group(1));
        Matcher m2 = Pattern.compile("(?is)\\b" + Pattern.quote(name) + "\\s*=\\s*'([^']*)'").matcher(tagAttrs);
        if (m2.find()) return unescapeHtml(m2.group(1));
        return null;
    }

    private String stripHtmlToPlainText(String html) {
        if (html == null) return "";
        String withMath = html.replaceAll("(?is)<span\\b[^>]*data-latex=\"([^\"]*)\"[^>]*>.*?</span>", "$$1$");
        String noTags = withMath.replaceAll("(?is)<[^>]+>", " ");
        return unescapeHtml(noTags).replaceAll("\\s+", " ").trim();
    }

    private String unescapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ");
    }

    private Integer parsePositiveInt(String s) {
        if (s == null) return null;
        try {
            int val = Integer.parseInt(s.replaceAll("[^0-9]", ""));
            return val > 0 ? val : null;
        } catch (Exception e) {
            return null;
        }
    }
}
