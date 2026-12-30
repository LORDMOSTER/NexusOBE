package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.config.FeatureFlagsProperties;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.SlotContent;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.SlotTable;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.SubpartItem;
import com.nandhatech.nexusobe.event.ExamCompletedEvent;
import com.nandhatech.nexusobe.exception.ConflictException;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.model.BankQuestion.BankSource;
import com.nandhatech.nexusobe.model.BankQuestion.BankStatus;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus;
import com.nandhatech.nexusobe.repository.*;
import com.nandhatech.nexusobe.service.ExamHtmlSlotParser.ParsedExamSlot;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class QuestionBankService {

    public static class PromoteRequest {
        public List<Long> historicalQuestionIds;
        public Long historicalExamId;
    }

    public static class PromoteResult {
        public int added;
        public int skippedDuplicates;
        public int skippedNotEligible;
        public List<BankQuestionDto> items = new ArrayList<>();
    }

    public static class ManualCreateRequest {
        public String courseId;
        public String stem;
        public String subpartsJson;
        public List<SubpartInput> subparts;
        public String tableJson;
        public String imageRef;
        public Integer marks;
        public String part;
        public Integer unit;
        public String co;
        public String bloom;
        public String kLevel;
        public String source;
        public String sourceRefId;
    }

    public static class SubpartInput {
        public String text;
        public int marks;
    }

    public static class BankQuestionDto {
        public Long id;
        public String courseId;
        public String courseName;
        public String stem;
        public String subpartsJson;
        public List<SubpartInput> subparts = new ArrayList<>();
        public String tableJson;
        public String renderedHtml;
        public String imageRef;
        public Integer marks;
        public String part;
        public Integer unit;
        public String co;
        public String bloom;
        public String kLevel;
        public String source;
        public String sourceRefId;
        public String status;
        public String createdBy;
        public String approvedBy;
        public int usedCount;
        public String lastUsedAt;
        public String lastUsedPaperCode;
        public String usageSummary;
        public boolean cooling;
        public String textHash;
        public String createdAt;
        public String updatedAt;
    }

    public static class BrowseResult {
        public List<BankQuestionDto> items;
        public long total;
        public long coolingHiddenCount;
        public int page;
        public int size;
        public int cooldownWindow;
    }

    private final BankQuestionRepository bankQuestionRepository;
    private final BankUsageRepository bankUsageRepository;
    private final HistoricalQuestionRepository historicalQuestionRepository;
    private final CourseRepository courseRepository;
    private final ExamRepository examRepository;
    private final FacultyRepository facultyRepository;
    private final CallerIdentityService callerIdentityService;
    private final NotificationService notificationService;
    private final ActivityLogger activityLogger;
    private final FeatureFlagsProperties featureFlags;
    private final ExamTemplateBuilder templateBuilder;
    private final ArchiveIngestionService archiveIngestionService;
    private final ExamCodeService examCodeService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${nexus.bank.cooldown-exams:2}")
    private int cooldownExams = 2;

    @Autowired
    public QuestionBankService(BankQuestionRepository bankQuestionRepository,
                               BankUsageRepository bankUsageRepository,
                               HistoricalQuestionRepository historicalQuestionRepository,
                               CourseRepository courseRepository,
                               ExamRepository examRepository,
                               FacultyRepository facultyRepository,
                               CallerIdentityService callerIdentityService,
                               NotificationService notificationService,
                               @Autowired(required = false) ActivityLogger activityLogger,
                               FeatureFlagsProperties featureFlags,
                               ExamTemplateBuilder templateBuilder,
                               @Autowired(required = false) ArchiveIngestionService archiveIngestionService,
                               @Autowired(required = false) ExamCodeService examCodeService) {
        this.bankQuestionRepository = bankQuestionRepository;
        this.bankUsageRepository = bankUsageRepository;
        this.historicalQuestionRepository = historicalQuestionRepository;
        this.courseRepository = courseRepository;
        this.examRepository = examRepository;
        this.facultyRepository = facultyRepository;
        this.callerIdentityService = callerIdentityService;
        this.notificationService = notificationService;
        this.activityLogger = activityLogger;
        this.featureFlags = featureFlags != null ? featureFlags : new FeatureFlagsProperties();
        this.templateBuilder = templateBuilder != null ? templateBuilder : new ExamTemplateBuilder();
        this.archiveIngestionService = archiveIngestionService;
        this.examCodeService = examCodeService;
    }

    public int getCooldownExams() {
        return Math.max(0, cooldownExams);
    }

    public void setCooldownExams(int cooldownExams) {
        this.cooldownExams = Math.max(0, cooldownExams);
    }

    public void requireEnabled() {
        if (!featureFlags.isQuestionBank()) {
            throw new ResourceNotFoundException("Question Bank feature is disabled.");
        }
    }

    @Transactional
    public PromoteResult promoteFromArchive(PromoteRequest req, Long callerUserId, String callerFacultyId) {
        requireEnabled();
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);

        List<HistoricalQuestion> candidates = new ArrayList<>();
        if (req != null && req.historicalQuestionIds != null && !req.historicalQuestionIds.isEmpty()) {
            candidates.addAll(historicalQuestionRepository.findAllById(req.historicalQuestionIds));
        } else if (req != null && req.historicalExamId != null) {
            candidates.addAll(historicalQuestionRepository.findByHistoricalExam_Id(req.historicalExamId));
        } else {
            throw new IllegalArgumentException("Provide historicalQuestionIds or historicalExamId.");
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneId.of("Asia/Kolkata"));
        PromoteResult result = new PromoteResult();
        Map<String, Course> courseCache = new HashMap<>();

        for (HistoricalQuestion hq : candidates) {
            if (hq == null) {
                result.skippedNotEligible++;
                continue;
            }
            HistoricalExam he = hq.getHistoricalExam();
            boolean confirmed = "CONFIRMED".equalsIgnoreCase(hq.getTagStatus());
            boolean qActive = hq.getArchiveStatus() == null || hq.getArchiveStatus() == ArchiveStatus.ACTIVE;
            boolean eActive = he != null && (he.getArchiveStatus() == null || he.getArchiveStatus() == ArchiveStatus.ACTIVE);
            OffsetDateTime effVisibleFrom = hq.getVisibleFrom() != null
                    ? hq.getVisibleFrom()
                    : (he != null ? he.getVisibleFrom() : null);
            boolean humanVisible = archiveIngestionService != null
                    ? archiveIngestionService.isVisibleToHuman(he, now)
                      && (effVisibleFrom == null || !effVisibleFrom.isAfter(now))
                    : (effVisibleFrom == null || !effVisibleFrom.isAfter(now));

            if (!confirmed || !qActive || !eActive || !humanVisible || he.getCourse() == null) {
                result.skippedNotEligible++;
                continue;
            }

            String courseId = he.getCourse().getCourseId();
            if (!callerIdentityService.isAdmin(caller) && caller.getCollege() != null
                    && he.getCourse().getCollege() != null
                    && !caller.getCollege().getCollegeCode().equalsIgnoreCase(he.getCourse().getCollege().getCollegeCode())) {
                result.skippedNotEligible++;
                continue;
            }

            String stem = ExamHtmlSlotParser.cleanWhitespace(hq.getText());
            String subpartsJson = normalizeSubpartsJson(hq.getSubpartsJson());
            if (stem.isEmpty() && (subpartsJson == null || subpartsJson.isBlank())) {
                result.skippedNotEligible++;
                continue;
            }
            String textHash = ExamHtmlSlotParser.computeTextHash(subpartsJson != null && !subpartsJson.isBlank() ? "" : stem, subpartsJson);

            if (bankQuestionRepository.findByCourseIdAndTextHash(courseId, textHash).isPresent()) {
                result.skippedDuplicates++;
                continue;
            }

            BankQuestion bq = new BankQuestion();
            bq.setCourseId(courseId);
            bq.setStem(subpartsJson != null && !subpartsJson.isBlank() ? "" : stem);
            bq.setSubpartsJson(subpartsJson);
            bq.setTableJson(hq.getTableJson());
            bq.setImageRef(extractFirstCropImageRef(hq.getCropsJson()));
            bq.setMarks(hq.getMarks() != null && hq.getMarks() > 0 ? hq.getMarks() : 2);
            bq.setPart(normalizePart(hq.getPart(), bq.getMarks()));
            bq.setUnit(hq.getUnitNumber() != null && hq.getUnitNumber() >= 1 && hq.getUnitNumber() <= 5 ? hq.getUnitNumber() : 1);
            bq.setCo(normalizeCo(hq.getCo(), bq.getUnit()));
            String normK = normalizeKLevel(hq.getBloomLevel());
            bq.setkLevel(normK);
            bq.setBloom(normK);
            bq.setSource(BankSource.ARCHIVE);
            bq.setSourceRefId("HQ-" + hq.getId());
            // Promoted archive questions are already CONFIRMED by an institution reviewer
            bq.setStatus(BankStatus.APPROVED);
            bq.setCreatedBy(caller.getFacultyId());
            bq.setApprovedBy(callerIdentityService.isAdminOrHod(caller) ? caller.getFacultyId() : "ARCHIVE_CONFIRMED");
            bq.setTextHash(textHash);

            BankQuestion saved = bankQuestionRepository.save(bq);
            courseCache.putIfAbsent(courseId, he.getCourse());
            result.added++;
            result.items.add(toDto(saved, courseCache.get(courseId), false));
        }

        if (result.added > 0 && activityLogger != null) {
            String firstCourse = result.items.get(0).courseId;
            activityLogger.log(
                    caller,
                    ActivityAction.BANK_QUESTION_PROMOTED,
                    "BANK_QUESTION",
                    firstCourse,
                    firstCourse,
                    "Promoted " + result.added + " archive question(s) to Question Bank",
                    Map.of("added", result.added, "skippedDuplicates", result.skippedDuplicates)
            );
        }
        return result;
    }

    @Transactional
    public BankQuestionDto createManual(ManualCreateRequest req, Long callerUserId, String callerFacultyId) {
        requireEnabled();
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);

        if (req == null || req.courseId == null || req.courseId.isBlank()) {
            throw new IllegalArgumentException("Course is required.");
        }
        Course course = courseRepository.findById(req.courseId.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Course not found: " + req.courseId));

        if (!callerIdentityService.isAdmin(caller) && caller.getCollege() != null
                && course.getCollege() != null
                && !caller.getCollege().getCollegeCode().equalsIgnoreCase(course.getCollege().getCollegeCode())) {
            throw new ForbiddenException("Access denied for course outside your college.");
        }
        if (req.marks == null || req.marks <= 0) {
            throw new IllegalArgumentException("Valid marks are required.");
        }
        String stem = req.stem != null ? ExamHtmlSlotParser.cleanWhitespace(req.stem) : "";
        String subpartsJson = normalizeSubpartsFromReq(req.subpartsJson, req.subparts);
        if (stem.isEmpty() && (subpartsJson == null || subpartsJson.isBlank())) {
            throw new IllegalArgumentException("Question stem or sub-parts are required.");
        }

        String textHash = ExamHtmlSlotParser.computeTextHash(subpartsJson != null ? "" : stem, subpartsJson);
        if (bankQuestionRepository.findByCourseIdAndTextHash(course.getCourseId(), textHash).isPresent()) {
            throw new ConflictException("An identical question already exists in the bank for " + course.getCourseId() + ".");
        }

        boolean autoApprove = callerIdentityService.isAdminOrHod(caller);
        int unitNum = (req.unit != null && req.unit >= 1 && req.unit <= 5) ? req.unit : 1;
        String part = normalizePart(req.part, req.marks);
        String co = normalizeCo(req.co, unitNum);
        String kLevel = normalizeKLevel(req.kLevel != null && !req.kLevel.isBlank() ? req.kLevel : req.bloom);

        BankQuestion bq = new BankQuestion();
        bq.setCourseId(course.getCourseId());
        bq.setStem(subpartsJson != null ? "" : stem);
        bq.setSubpartsJson(subpartsJson);
        bq.setTableJson(req.tableJson != null && !req.tableJson.isBlank() ? req.tableJson.trim() : null);
        bq.setImageRef(req.imageRef != null && !req.imageRef.isBlank() ? req.imageRef.trim() : null);
        bq.setMarks(req.marks);
        bq.setPart(part);
        bq.setUnit(unitNum);
        bq.setCo(co);
        bq.setkLevel(kLevel);
        bq.setBloom(req.bloom != null && !req.bloom.isBlank() ? req.bloom.trim().toUpperCase(Locale.ROOT) : kLevel);
        bq.setSource(parseSource(req.source));
        bq.setSourceRefId(req.sourceRefId);
        bq.setStatus(autoApprove ? BankStatus.APPROVED : BankStatus.PENDING_APPROVAL);
        bq.setCreatedBy(caller.getFacultyId());
        bq.setApprovedBy(autoApprove ? caller.getFacultyId() : null);
        bq.setTextHash(textHash);

        BankQuestion saved;
        try {
            saved = bankQuestionRepository.save(bq);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Duplicate question already exists in Question Bank.");
        }

        if (!autoApprove) {
            notifyDepartmentHods(caller, saved);
        }
        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.BANK_QUESTION_ADDED,
                    "BANK_QUESTION",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    (autoApprove ? "Added & approved" : "Submitted") + " bank question #" + saved.getId()
                            + " for " + saved.getCourseId() + " (" + saved.getPart() + ", " + saved.getMarks() + "m)",
                    Map.of("bankQuestionId", saved.getId(), "status", saved.getStatus().name())
            );
        }
        return toDto(saved, course, false);
    }

    @Transactional
    public BankQuestionDto approveQuestion(Long id, Long callerUserId, String callerFacultyId) {
        requireEnabled();
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        if (!callerIdentityService.isAdminOrHod(caller)) {
            throw new ForbiddenException("Only HOD or Admin can approve Question Bank items.");
        }
        BankQuestion bq = bankQuestionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bank question not found: " + id));
        assertHodDeptMatch(caller, bq.getCreatedBy());
        if (bq.getStatus() == BankStatus.RETIRED) {
            throw new ConflictException("Cannot approve a retired question.");
        }
        bq.setStatus(BankStatus.APPROVED);
        bq.setApprovedBy(caller.getFacultyId());
        BankQuestion saved = bankQuestionRepository.save(bq);

        if (saved.getCreatedBy() != null && !saved.getCreatedBy().equalsIgnoreCase(caller.getFacultyId())) {
            notificationService.notify(
                    saved.getCreatedBy(),
                    "BANK_QUESTION_APPROVED",
                    "Bank question approved: " + saved.getCourseId(),
                    caller.getFullName() + " approved your Question Bank submission (#" + saved.getId() + ").",
                    "/faculty?tab=questions"
            );
        }
        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.BANK_QUESTION_APPROVED,
                    "BANK_QUESTION",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    "Approved bank question #" + saved.getId() + " for " + saved.getCourseId(),
                    Map.of("bankQuestionId", saved.getId())
            );
        }
        Course c = courseRepository.findById(saved.getCourseId()).orElse(null);
        return toDto(saved, c, false);
    }

    @Transactional
    public BankQuestionDto retireQuestion(Long id, Long callerUserId, String callerFacultyId) {
        requireEnabled();
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        if (!callerIdentityService.isAdminOrHod(caller)) {
            throw new ForbiddenException("Only HOD or Admin can retire Question Bank items.");
        }
        BankQuestion bq = bankQuestionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bank question not found: " + id));
        assertHodDeptMatch(caller, bq.getCreatedBy());
        bq.setStatus(BankStatus.RETIRED);
        BankQuestion saved = bankQuestionRepository.save(bq);

        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.BANK_QUESTION_RETIRED,
                    "BANK_QUESTION",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    "Retired bank question #" + saved.getId() + " for " + saved.getCourseId(),
                    Map.of("bankQuestionId", saved.getId())
            );
        }
        Course c = courseRepository.findById(saved.getCourseId()).orElse(null);
        return toDto(saved, c, false);
    }

    @Transactional(readOnly = true)
    public BrowseResult browse(Long callerUserId,
                               String callerFacultyId,
                               String course,
                               Integer unit,
                               String co,
                               String kLevel,
                               Integer marks,
                               String part,
                               String source,
                               String status,
                               String keyword,
                               String examType,
                               boolean showCooling,
                               String sort,
                               int page,
                               int size) {
        requireEnabled();
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);

        Specification<BankQuestion> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (course != null && !course.isBlank() && !"ALL".equalsIgnoreCase(course.trim())) {
                p.add(cb.equal(cb.upper(root.get("courseId")), course.trim().toUpperCase(Locale.ROOT)));
            }
            if (unit != null && unit > 0) {
                p.add(cb.equal(root.get("unit"), unit));
            }
            if (co != null && !co.isBlank() && !"ALL".equalsIgnoreCase(co.trim())) {
                p.add(cb.equal(cb.upper(root.get("co")), co.trim().toUpperCase(Locale.ROOT)));
            }
            if (kLevel != null && !kLevel.isBlank() && !"ALL".equalsIgnoreCase(kLevel.trim())) {
                String normK = normalizeKLevel(kLevel);
                p.add(cb.equal(cb.upper(root.get("kLevel")), normK));
            }
            if (marks != null && marks > 0) {
                p.add(cb.equal(root.get("marks"), marks));
            }
            if (part != null && !part.isBlank() && !"ALL".equalsIgnoreCase(part.trim())) {
                p.add(cb.equal(cb.upper(root.get("part")), part.trim().toUpperCase(Locale.ROOT)));
            }
            if (source != null && !source.isBlank() && !"ALL".equalsIgnoreCase(source.trim())) {
                p.add(cb.equal(root.get("source"), parseSource(source)));
            }
            if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status.trim())) {
                p.add(cb.equal(root.get("status"), parseStatus(status)));
            } else if (!callerIdentityService.isAdminOrHod(caller)) {
                // Regular faculty default browse shows APPROVED or own PENDING submissions
                p.add(cb.or(
                        cb.equal(root.get("status"), BankStatus.APPROVED),
                        cb.equal(root.get("createdBy"), caller.getFacultyId())
                ));
            }
            if (keyword != null && !keyword.isBlank()) {
                String needle = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
                p.add(cb.or(
                        cb.like(cb.lower(root.get("stem")), needle),
                        cb.like(cb.lower(root.get("subpartsJson")), needle),
                        cb.like(cb.lower(root.get("courseId")), needle)
                ));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };

        List<BankQuestion> matched = new ArrayList<>(bankQuestionRepository.findAll(spec));

        // Sort: least recently used first by default (null lastUsedAt first -> lowest usedCount -> oldest id)
        if ("recent".equalsIgnoreCase(sort)) {
            matched.sort(Comparator.comparing(BankQuestion::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(BankQuestion::getId, Comparator.reverseOrder()));
        } else {
            matched.sort(Comparator
                    .comparing(BankQuestion::getLastUsedAt, Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparingInt(BankQuestion::getUsedCount)
                    .thenComparing(BankQuestion::getId));
        }

        // Cooldown filter: hide questions used in the last N exams of the same course & examType unless showCooling=true
        Set<Long> coolingIds = findCoolingQuestionIds(course, examType);
        long coolingHidden = 0;
        List<BankQuestion> visible = new ArrayList<>();
        for (BankQuestion bq : matched) {
            boolean isCooling = coolingIds.contains(bq.getId());
            if (isCooling && !showCooling) {
                coolingHidden++;
                continue;
            }
            visible.add(bq);
        }

        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        int from = Math.min(visible.size(), safePage * safeSize);
        int to = Math.min(visible.size(), from + safeSize);

        Set<String> courseIds = visible.subList(from, to).stream()
                .map(BankQuestion::getCourseId)
                .collect(Collectors.toSet());
        Map<String, Course> courseMap = courseRepository.findAllById(courseIds).stream()
                .collect(Collectors.toMap(Course::getCourseId, Function.identity(), (a, b) -> a));

        List<BankQuestionDto> dtos = visible.subList(from, to).stream()
                .map(bq -> toDto(bq, courseMap.get(bq.getCourseId()), coolingIds.contains(bq.getId())))
                .toList();

        BrowseResult res = new BrowseResult();
        res.items = dtos;
        res.total = visible.size();
        res.coolingHiddenCount = coolingHidden;
        res.page = safePage;
        res.size = safeSize;
        res.cooldownWindow = getCooldownExams();
        return res;
    }

    /**
     * Computes BankQuestion IDs used within the most recent `nexus.bank.cooldown-exams` exams
     * of the same course (and examType when provided).
     */
    public Set<Long> findCoolingQuestionIds(String courseId, String examType) {
        int window = getCooldownExams();
        if (window <= 0) return Collections.emptySet();

        List<BankUsage> usages;
        if (courseId != null && !courseId.isBlank() && !"ALL".equalsIgnoreCase(courseId.trim())) {
            String cid = courseId.trim().toUpperCase(Locale.ROOT);
            if (examType != null && !examType.isBlank() && !"ALL".equalsIgnoreCase(examType.trim())) {
                usages = bankUsageRepository.findByCourseIdAndExamTypeOrderByUsedAtDescIdDesc(
                        cid, PaperRequestService.normalizeRequestExamType(examType));
            } else {
                usages = bankUsageRepository.findByCourseIdOrderByUsedAtDescIdDesc(cid);
            }
        } else {
            usages = bankUsageRepository.findAll().stream()
                    .sorted(Comparator.comparing(BankUsage::getUsedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        }

        if (usages.isEmpty()) return Collections.emptySet();

        // Preserve cooldown per (courseId, examType) so mixed-course browse remains accurate
        Map<String, LinkedHashSet<Long>> recentExamIdsByGroup = new HashMap<>();
        Set<Long> cooling = new HashSet<>();
        for (BankUsage u : usages) {
            if (u.getExamId() == null || u.getBankQuestionId() == null) continue;
            String groupKey = (u.getCourseId() != null ? u.getCourseId() : "")
                    + "|" + (u.getExamType() != null ? u.getExamType() : "");
            LinkedHashSet<Long> recentExams = recentExamIdsByGroup.computeIfAbsent(groupKey, k -> new LinkedHashSet<>());
            if (!recentExams.contains(u.getExamId()) && recentExams.size() >= window) {
                continue;
            }
            recentExams.add(u.getExamId());
            cooling.add(u.getBankQuestionId());
        }
        return cooling;
    }

    /**
     * Triggered when an exam completes: matches its slot questions to approved/existing BankQuestions
     * by normalized text hash, writes BankUsage rows idempotently, and updates usedCount + lastUsedAt.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onExamCompleted(ExamCompletedEvent event) {
        if (event == null || event.getExamId() == null) return;
        examRepository.findById(event.getExamId()).ifPresent(this::recordUsageForCompletedExam);
    }

    @Transactional
    public int recordUsageForCompletedExam(Exam exam) {
        if (exam == null || exam.getId() == null || !"COMPLETED".equalsIgnoreCase(exam.getStatus())) {
            return 0;
        }
        String courseId = examCodeService != null
                ? examCodeService.inferCourseCode(exam)
                : (exam.getCourseId() != null ? exam.getCourseId().trim() : "");
        if (courseId.isBlank()) return 0;

        String rawExamType = examCodeService != null ? examCodeService.inferExamType(exam) : "CAT1";
        String normExamType = PaperRequestService.normalizeRequestExamType(rawExamType);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        List<ParsedExamSlot> slots = ExamHtmlSlotParser.parseExamSlots(exam);
        int recorded = 0;
        for (ParsedExamSlot slot : slots) {
            String subJson = ExamHtmlSlotParser.serializeSubparts(slot.subparts);
            String hash = ExamHtmlSlotParser.computeTextHash(slot.stem, subJson);
            Optional<BankQuestion> matchOpt = bankQuestionRepository.findByCourseIdAndTextHash(courseId, hash);
            if (matchOpt.isEmpty()) continue;

            BankQuestion bq = matchOpt.get();
            if (bankUsageRepository.existsByBankQuestionIdAndExamId(bq.getId(), exam.getId())) {
                continue;
            }
            BankUsage usage = new BankUsage();
            usage.setBankQuestionId(bq.getId());
            usage.setExamId(exam.getId());
            usage.setCourseId(courseId);
            usage.setExamType(normExamType);
            usage.setPaperCode(exam.getPaperCode());
            usage.setUsedAt(now);
            bankUsageRepository.save(usage);

            bq.setUsedCount(bq.getUsedCount() + 1);
            bq.setLastUsedAt(now);
            bq.setLastUsedPaperCode(exam.getPaperCode());
            bankQuestionRepository.save(bq);
            recorded++;
        }
        return recorded;
    }

    /**
     * Converts APPROVED bank questions for a course into HistoricalQuestion-shaped style examples
     * so the generator can learn phrasing without polluting historical archive tables.
     */
    @Transactional(readOnly = true)
    public List<HistoricalQuestion> getApprovedBankStyleExamples(Course course) {
        if (course == null || course.getCourseId() == null) return Collections.emptyList();
        List<BankQuestion> approved = bankQuestionRepository
                .findByCourseIdAndStatusOrderByLastUsedAtAscUsedCountAscIdAsc(course.getCourseId(), BankStatus.APPROVED);
        List<HistoricalQuestion> out = new ArrayList<>();
        for (BankQuestion bq : approved) {
            HistoricalQuestion hq = new HistoricalQuestion();
            hq.setPart(bq.getPart());
            hq.setUnitNumber(bq.getUnit());
            hq.setCo(bq.getCo());
            hq.setBloomLevel(bq.getkLevel() != null ? bq.getkLevel() : bq.getBloom());
            hq.setMarks(bq.getMarks());
            hq.setSubpartsJson(bq.getSubpartsJson());
            hq.setTableJson(bq.getTableJson());
            hq.setText((bq.getStem() != null && !bq.getStem().isBlank())
                    ? bq.getStem()
                    : ExamHtmlSlotParser.normalizeTextForHash("", bq.getSubpartsJson()));
            hq.setTagStatus("CONFIRMED");
            out.add(hq);
        }
        return out;
    }

    private void assertHodDeptMatch(Faculty caller, String creatorFacultyId) {
        if (!callerIdentityService.isHod(caller) || creatorFacultyId == null) return;
        facultyRepository.findByFacultyId(creatorFacultyId).ifPresent(creator -> {
            if (!callerIdentityService.sameCollege(caller, creator)
                    || !callerIdentityService.sameDepartment(caller, creator)) {
                throw new ForbiddenException("HOD can manage bank questions only within their department.");
            }
        });
    }

    private void notifyDepartmentHods(Faculty creator, BankQuestion saved) {
        String collegeCode = callerIdentityService.collegeCode(creator);
        String deptCode = callerIdentityService.departmentCode(creator);
        for (Faculty f : facultyRepository.findAll()) {
            if (!f.isActive()) continue;
            if (!callerIdentityService.isHod(f)) continue;
            if (collegeCode.equalsIgnoreCase(callerIdentityService.collegeCode(f))
                    && deptCode.equalsIgnoreCase(callerIdentityService.departmentCode(f))) {
                notificationService.notify(
                        f.getFacultyId(),
                        "BANK_QUESTION_PENDING",
                        "Question Bank approval needed: " + saved.getCourseId(),
                        creator.getFullName() + " submitted a " + saved.getMarks() + "-mark question for approval.",
                        "/faculty?tab=questions"
                );
            }
        }
    }

    private BankQuestionDto toDto(BankQuestion bq, Course course, boolean cooling) {
        BankQuestionDto dto = new BankQuestionDto();
        dto.id = bq.getId();
        dto.courseId = bq.getCourseId();
        dto.courseName = course != null ? course.getCourseName() : bq.getCourseId();
        dto.stem = bq.getStem() != null ? bq.getStem() : "";
        dto.subpartsJson = bq.getSubpartsJson();
        dto.subparts = parseSubpartsList(bq.getSubpartsJson());
        dto.tableJson = bq.getTableJson();
        dto.imageRef = bq.getImageRef();
        dto.marks = bq.getMarks();
        dto.part = bq.getPart();
        dto.unit = bq.getUnit();
        dto.co = bq.getCo();
        dto.bloom = bq.getBloom();
        dto.kLevel = bq.getkLevel();
        dto.source = bq.getSource() != null ? bq.getSource().name() : null;
        dto.sourceRefId = bq.getSourceRefId();
        dto.status = bq.getStatus() != null ? bq.getStatus().name() : null;
        dto.createdBy = bq.getCreatedBy();
        dto.approvedBy = bq.getApprovedBy();
        dto.usedCount = bq.getUsedCount();
        dto.lastUsedAt = bq.getLastUsedAt() != null ? bq.getLastUsedAt().toString() : null;
        dto.lastUsedPaperCode = bq.getLastUsedPaperCode();
        dto.usageSummary = bq.getUsedCount() <= 0
                ? "Never used yet"
                : ("used " + bq.getUsedCount() + (bq.getUsedCount() == 1 ? " time" : " times")
                   + (bq.getLastUsedPaperCode() != null ? ", last in " + bq.getLastUsedPaperCode() : ""));
        dto.cooling = cooling;
        dto.textHash = bq.getTextHash();
        dto.createdAt = bq.getCreatedAt() != null ? bq.getCreatedAt().toString() : null;
        dto.updatedAt = bq.getUpdatedAt() != null ? bq.getUpdatedAt().toString() : null;
        dto.renderedHtml = renderBankSlotHtml(dto);
        return dto;
    }

    private String renderBankSlotHtml(BankQuestionDto dto) {
        SlotContent sc = new SlotContent();
        sc.stem = dto.stem;
        if (dto.subparts != null && !dto.subparts.isEmpty()) {
            sc.subparts = new ArrayList<>();
            for (SubpartInput s : dto.subparts) {
                SubpartItem si = new SubpartItem();
                si.text = s.text;
                si.marks = s.marks;
                sc.subparts.add(si);
            }
        }
        if (dto.tableJson != null && !dto.tableJson.isBlank()) {
            try {
                sc.table = objectMapper.readValue(dto.tableJson, SlotTable.class);
            } catch (Exception ignored) {}
        }
        return templateBuilder.renderSlotQuestionHtml(sc);
    }

    private List<SubpartInput> parseSubpartsList(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(json, new TypeReference<List<SubpartInput>>() {});
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private String normalizeSubpartsFromReq(String subpartsJson, List<SubpartInput> list) {
        if (list != null && !list.isEmpty()) {
            List<SubpartInput> clean = list.stream()
                    .filter(s -> s != null && s.text != null && !s.text.isBlank())
                    .toList();
            if (!clean.isEmpty()) {
                try { return objectMapper.writeValueAsString(clean); } catch (Exception ignored) {}
            }
        }
        return normalizeSubpartsJson(subpartsJson);
    }

    private String normalizeSubpartsJson(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            JsonNode arr = objectMapper.readTree(raw);
            if (!arr.isArray() || arr.size() == 0) return null;
            List<Map<String, Object>> cleaned = new ArrayList<>();
            for (JsonNode n : arr) {
                String txt = ExamHtmlSlotParser.cleanWhitespace(n.path("text").asText(""));
                int m = n.path("marks").asInt(0);
                if (!txt.isEmpty() || m > 0) {
                    cleaned.add(Map.of("text", txt, "marks", m));
                }
            }
            return cleaned.isEmpty() ? null : objectMapper.writeValueAsString(cleaned);
        } catch (Exception ex) {
            return null;
        }
    }

    private String extractFirstCropImageRef(String cropsJson) {
        if (cropsJson == null || cropsJson.isBlank()) return null;
        try {
            JsonNode arr = objectMapper.readTree(cropsJson);
            if (arr.isArray() && arr.size() > 0) {
                String path = arr.get(0).path("imagePath").asText("");
                if (path.isBlank()) path = arr.get(0).path("imageUrl").asText("");
                return path.isBlank() ? null : path;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private BankSource parseSource(String raw) {
        if (raw == null || raw.isBlank()) return BankSource.MANUAL;
        try { return BankSource.valueOf(raw.trim().toUpperCase(Locale.ROOT)); } catch (Exception ex) { return BankSource.MANUAL; }
    }

    private BankStatus parseStatus(String raw) {
        if (raw == null || raw.isBlank()) return BankStatus.APPROVED;
        try { return BankStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT)); } catch (Exception ex) { return BankStatus.APPROVED; }
    }

    private String normalizePart(String part, Integer marks) {
        if (part != null && !part.isBlank()) {
            String p = part.trim().toUpperCase(Locale.ROOT);
            if (p.startsWith("A")) return "A";
            if (p.startsWith("B")) return "B";
            if (p.startsWith("C")) return "C";
        }
        if (marks != null && marks <= 2) return "A";
        if (marks != null && marks == 15) return "C";
        return "B";
    }

    private String normalizeCo(String co, int unit) {
        if (co != null && !co.isBlank()) {
            String u = co.trim().toUpperCase(Locale.ROOT);
            if (u.startsWith("CO")) return u;
            if (u.matches("\\d")) return "CO" + u;
        }
        return "CO" + Math.max(1, Math.min(5, unit));
    }

    private String normalizeKLevel(String raw) {
        if (raw == null || raw.isBlank()) return "K2";
        String u = raw.trim().toUpperCase(Locale.ROOT);
        for (int k = 1; k <= 6; k++) {
            if (u.contains("K" + k)) return "K" + k;
        }
        if (u.contains("REMEMBER")) return "K1";
        if (u.contains("UNDERSTAND")) return "K2";
        if (u.contains("APPLY")) return "K3";
        if (u.contains("ANALY")) return "K4";
        if (u.contains("EVALUAT")) return "K5";
        if (u.contains("CREAT")) return "K6";
        return "K2";
    }
}
