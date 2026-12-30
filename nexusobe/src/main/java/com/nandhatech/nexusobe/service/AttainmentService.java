package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.model.Assessment.AssessmentType;
import com.nandhatech.nexusobe.repository.*;
import com.nandhatech.nexusobe.service.CsvScoreParser.ParseResult;
import com.nandhatech.nexusobe.service.CsvScoreParser.ParsedScoreRow;
import com.nandhatech.nexusobe.service.CsvScoreParser.QuestionColumnMeta;
import com.nandhatech.nexusobe.service.ExamHtmlSlotParser.ParsedExamSlot;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AttainmentService {

    public static final List<String> CO_CODES = List.of("CO1", "CO2", "CO3", "CO4", "CO5");
    public static final List<String> PO_CODES = List.of(
            "PO1", "PO2", "PO3", "PO4", "PO5", "PO6", "PO7", "PO8", "PO9", "PO10", "PO11", "PO12",
            "PSO1", "PSO2", "PSO3"
    );

    public static class CoPoMatrixEntryDto {
        @NotBlank public String coCode;
        @NotBlank public String poCode;
        @Min(0) @Max(3) public int level;
    }

    public static class CoPoMatrixSaveRequest {
        @NotNull @Valid
        public List<CoPoMatrixEntryDto> entries = new ArrayList<>();
    }

    public static class AttainmentSettingsDto {
        public String courseId;
        @DecimalMin("1.0") @DecimalMax("100.0") public double targetPercent = 60.0;
        @DecimalMin("1.0") @DecimalMax("100.0") public double level3Threshold = 70.0;
        @DecimalMin("1.0") @DecimalMax("100.0") public double level2Threshold = 60.0;
        @DecimalMin("1.0") @DecimalMax("100.0") public double level1Threshold = 50.0;
        @DecimalMin("0.0") @DecimalMax("100.0") public double internalWeight = 40.0;
        @DecimalMin("0.0") @DecimalMax("100.0") public double externalWeight = 60.0;
    }

    public static class CreateAssessmentRequest {
        public Long examId;
        @NotBlank public String name;
        @NotBlank public String type; // CAT1 | CAT2 | ESE | ASSIGNMENT
        @Positive public double maxMarks;
        @NotBlank public String semester;
    }

    public static class AssessmentDto {
        public Long id;
        public String courseId;
        public Long examId;
        public String examPaperCode;
        public String name;
        public String type;
        public double maxMarks;
        public String semester;
        public long scoreRowCount;
        public String createdAt;
    }

    public static class ScoreImportResultDto {
        public Long assessmentId;
        public int studentsImported;
        public int scoresSaved;
        public List<String> mappedColumns = new ArrayList<>();
    }

    public static class AssessmentCoBreakdown {
        public Long assessmentId;
        public String assessmentName;
        public String type;
        public boolean internal;
        public int studentsEvaluated;
        public int studentsAttaining;
        public double percentAttaining;
        public int level;
    }

    public static class CoAttainmentRow {
        public String coCode;
        public Double internalLevel;
        public Double externalLevel;
        public double finalLevel;
        public double percentAttainingInternal;
        public double percentAttainingExternal;
        public List<AssessmentCoBreakdown> assessments = new ArrayList<>();
    }

    public static class PoAttainmentRow {
        public String poCode;
        public double attainment;
        public double weightedNumerator;
        public int mappingSum;
        public Map<String, Integer> coMappings = new LinkedHashMap<>();
    }

    public static class AttainmentReportDto {
        public String courseId;
        public String courseName;
        public String semester;
        public AttainmentSettingsDto settings;
        public List<CoAttainmentRow> coTable = new ArrayList<>();
        public List<PoAttainmentRow> poTable = new ArrayList<>();
        public List<AssessmentDto> assessments = new ArrayList<>();
    }

    private final CoPoMappingRepository coPoMappingRepository;
    private final AssessmentRepository assessmentRepository;
    private final AssessmentScoreRepository assessmentScoreRepository;
    private final AttainmentSettingsRepository attainmentSettingsRepository;
    private final CourseRepository courseRepository;
    private final CourseAllocationRepository courseAllocationRepository;
    private final ExamRepository examRepository;
    private final CallerIdentityService callerIdentityService;
    private final ActivityLogger activityLogger;

    @Autowired
    public AttainmentService(CoPoMappingRepository coPoMappingRepository,
                             AssessmentRepository assessmentRepository,
                             AssessmentScoreRepository assessmentScoreRepository,
                             AttainmentSettingsRepository attainmentSettingsRepository,
                             CourseRepository courseRepository,
                             CourseAllocationRepository courseAllocationRepository,
                             ExamRepository examRepository,
                             CallerIdentityService callerIdentityService,
                             @Autowired(required = false) ActivityLogger activityLogger) {
        this.coPoMappingRepository = coPoMappingRepository;
        this.assessmentRepository = assessmentRepository;
        this.assessmentScoreRepository = assessmentScoreRepository;
        this.attainmentSettingsRepository = attainmentSettingsRepository;
        this.courseRepository = courseRepository;
        this.courseAllocationRepository = courseAllocationRepository;
        this.examRepository = examRepository;
        this.callerIdentityService = callerIdentityService;
        this.activityLogger = activityLogger;
    }

    public void assertCourseAccess(String courseId, Faculty caller) {
        Course course = courseRepository.findById(courseId.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Course not found: " + courseId));
        if (callerIdentityService.isAdmin(caller)) return;
        if (caller.getCollege() != null && course.getCollege() != null
                && !caller.getCollege().getCollegeCode().equalsIgnoreCase(course.getCollege().getCollegeCode())) {
            throw new ForbiddenException("Course belongs to another college.");
        }
        if (callerIdentityService.isHod(caller)) return;
        // Faculty scope: strictly allocated courses only
        boolean allocated = courseAllocationRepository.existsByCourseIdAndFacultyIdAndActiveTrue(
                course.getCourseId(), caller.getFacultyId());
        if (!allocated) {
            throw new ForbiddenException("You can view or manage attainment only for courses allocated to you.");
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getCoPoMatrix(String courseId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        assertCourseAccess(courseId, caller);

        List<CoPoMapping> rows = coPoMappingRepository.findByCourseIdOrderByCoCodeAscPoCodeAsc(courseId.trim());
        Map<String, Integer> matrix = new LinkedHashMap<>();
        for (String co : CO_CODES) {
            for (String po : PO_CODES) {
                matrix.put(co + "_" + po, 0);
            }
        }
        for (CoPoMapping r : rows) {
            matrix.put(r.getCoCode() + "_" + r.getPoCode(), r.getLevel());
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("courseId", courseId.trim());
        out.put("cos", CO_CODES);
        out.put("pos", PO_CODES);
        out.put("matrix", matrix);
        return out;
    }

    @Transactional
    public Map<String, Object> saveCoPoMatrix(String courseId,
                                              CoPoMatrixSaveRequest req,
                                              Long callerUserId,
                                              String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        assertCourseAccess(courseId, caller);

        String cleanCourseId = courseId.trim();
        for (CoPoMatrixEntryDto entry : req.entries) {
            String co = entry.coCode.trim().toUpperCase(Locale.ROOT);
            String po = entry.poCode.trim().toUpperCase(Locale.ROOT);
            if (!CO_CODES.contains(co) || !PO_CODES.contains(po)) {
                throw new IllegalArgumentException("Invalid CO/PO code: " + co + " / " + po);
            }
            if (entry.level < 0 || entry.level > 3) {
                throw new IllegalArgumentException("Mapping level must be between 0 and 3.");
            }
            CoPoMapping row = coPoMappingRepository.findByCourseIdAndCoCodeAndPoCode(cleanCourseId, co, po)
                    .orElseGet(() -> {
                        CoPoMapping m = new CoPoMapping();
                        m.setCourseId(cleanCourseId);
                        m.setCoCode(co);
                        m.setPoCode(po);
                        return m;
                    });
            row.setLevel(entry.level);
            coPoMappingRepository.save(row);
        }
        return getCoPoMatrix(cleanCourseId, callerUserId, callerFacultyId);
    }

    @Transactional(readOnly = true)
    public AttainmentSettingsDto getSettings(String courseId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        assertCourseAccess(courseId, caller);
        return toSettingsDto(courseId.trim(), attainmentSettingsRepository.findByCourseId(courseId.trim()).orElse(null));
    }

    @Transactional
    public AttainmentSettingsDto saveSettings(String courseId,
                                              AttainmentSettingsDto dto,
                                              Long callerUserId,
                                              String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        assertCourseAccess(courseId, caller);
        if (dto.level3Threshold < dto.level2Threshold || dto.level2Threshold < dto.level1Threshold) {
            throw new IllegalArgumentException("Thresholds must satisfy Level 3 >= Level 2 >= Level 1.");
        }
        if (Math.abs((dto.internalWeight + dto.externalWeight) - 100.0) > 0.01) {
            throw new IllegalArgumentException("Internal and External weights must sum to 100%.");
        }

        String cleanCourseId = courseId.trim();
        AttainmentSettings entity = attainmentSettingsRepository.findByCourseId(cleanCourseId)
                .orElseGet(() -> {
                    AttainmentSettings s = new AttainmentSettings();
                    s.setCourseId(cleanCourseId);
                    return s;
                });
        entity.setTargetPercent(dto.targetPercent);
        entity.setLevel3Threshold(dto.level3Threshold);
        entity.setLevel2Threshold(dto.level2Threshold);
        entity.setLevel1Threshold(dto.level1Threshold);
        entity.setInternalWeight(dto.internalWeight);
        entity.setExternalWeight(dto.externalWeight);
        entity.setUpdatedBy(caller.getFacultyId());
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        return toSettingsDto(cleanCourseId, attainmentSettingsRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<AssessmentDto> listAssessments(String courseId, String semester, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        assertCourseAccess(courseId, caller);
        List<Assessment> list = (semester != null && !semester.isBlank())
                ? assessmentRepository.findByCourseIdAndSemesterIgnoreCaseOrderByCreatedAtDescIdDesc(courseId.trim(), semester.trim())
                : assessmentRepository.findByCourseIdOrderByCreatedAtDescIdDesc(courseId.trim());
        return list.stream().map(this::toAssessmentDto).toList();
    }

    @Transactional
    public AssessmentDto createAssessment(String courseId,
                                          CreateAssessmentRequest req,
                                          Long callerUserId,
                                          String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        assertCourseAccess(courseId, caller);

        AssessmentType type;
        try {
            type = AssessmentType.valueOf(req.type.trim().toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Type must be CAT1, CAT2, ESE, or ASSIGNMENT.");
        }
        if (req.examId != null) {
            Exam exam = examRepository.findById(req.examId)
                    .orElseThrow(() -> new ResourceNotFoundException("Linked exam not found: " + req.examId));
            if (exam.getCourseId() != null && !exam.getCourseId().equalsIgnoreCase(courseId.trim())) {
                throw new IllegalArgumentException("Linked exam belongs to a different course.");
            }
        }
        Assessment a = new Assessment();
        a.setCourseId(courseId.trim());
        a.setExamId(req.examId);
        a.setName(req.name.trim());
        a.setType(type);
        a.setMaxMarks(req.maxMarks);
        a.setSemester(req.semester.trim());
        a.setCreatedBy(caller.getFacultyId());
        return toAssessmentDto(assessmentRepository.save(a));
    }

    @Transactional
    public void deleteAssessment(String courseId, Long assessmentId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        assertCourseAccess(courseId, caller);
        Assessment a = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found: " + assessmentId));
        if (!courseId.trim().equalsIgnoreCase(a.getCourseId())) {
            throw new ResourceNotFoundException("Assessment does not belong to course " + courseId);
        }
        assessmentScoreRepository.deleteByAssessmentId(assessmentId);
        assessmentRepository.delete(a);
    }

    @Transactional
    public ScoreImportResultDto importCsvScores(Long assessmentId,
                                                String csvContent,
                                                Long callerUserId,
                                                String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Assessment assessment = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found: " + assessmentId));
        assertCourseAccess(assessment.getCourseId(), caller);

        List<ParsedExamSlot> examSlots = Collections.emptyList();
        if (assessment.getExamId() != null) {
            examSlots = examRepository.findById(assessment.getExamId())
                    .map(ExamHtmlSlotParser::parseExamSlots)
                    .orElse(Collections.emptyList());
        }

        // First read header row so we can build per-column QuestionColumnMeta (with CO & maxMarks)
        List<List<String>> previewRows = CsvScoreParser.parseRawCsvRows(
                csvContent != null && csvContent.startsWith("\uFEFF") ? csvContent.substring(1) : (csvContent != null ? csvContent : ""));
        Map<Integer, QuestionColumnMeta> colMeta = new LinkedHashMap<>();
        if (!previewRows.isEmpty()) {
            List<String> hdr = previewRows.get(0);
            int qColCount = Math.max(1, hdr.size() - 1);
            for (int cIdx = 1; cIdx < hdr.size(); cIdx++) {
                String rawCol = hdr.get(cIdx) != null ? hdr.get(cIdx).trim() : ("Q" + cIdx);
                QuestionColumnMeta meta = resolveColumnMeta(rawCol, cIdx, qColCount, assessment.getMaxMarks(), examSlots);
                colMeta.put(cIdx, meta);
            }
        }

        ParseResult parsed = CsvScoreParser.parse(csvContent, colMeta);
        if (parsed.hasErrors()) {
            throw new CsvValidationException("CSV marks validation failed.", parsed.errors);
        }

        assessmentScoreRepository.deleteByAssessmentId(assessmentId);
        List<AssessmentScore> toSave = new ArrayList<>();
        for (ParsedScoreRow row : parsed.rows) {
            for (Map.Entry<Integer, Double> cell : row.marksByColIndex.entrySet()) {
                QuestionColumnMeta meta = colMeta.get(cell.getKey());
                AssessmentScore s = new AssessmentScore();
                s.setAssessmentId(assessmentId);
                s.setStudentRoll(row.rollNo);
                s.setSlotId(meta.slotId);
                s.setQuestionNo(meta.questionNo);
                s.setCoCode(meta.coCode);
                s.setMaxMarks(meta.maxMarks);
                s.setMarksObtained(cell.getValue());
                toSave.add(s);
            }
        }
        assessmentScoreRepository.saveAll(toSave);

        ScoreImportResultDto out = new ScoreImportResultDto();
        out.assessmentId = assessmentId;
        out.studentsImported = parsed.rows.size();
        out.scoresSaved = toSave.size();
        colMeta.values().forEach(m -> out.mappedColumns.add(m.questionNo + " -> " + m.coCode + " (max " + m.maxMarks + ")"));
        return out;
    }

    public static class CsvValidationException extends RuntimeException {
        public final List<String> rowErrors;
        public CsvValidationException(String message, List<String> rowErrors) {
            super(message);
            this.rowErrors = rowErrors;
        }
    }

    @Transactional(readOnly = true)
    public AttainmentReportDto computeReport(String courseId,
                                             String semester,
                                             Long callerUserId,
                                             String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        assertCourseAccess(courseId, caller);

        String cleanCourseId = courseId.trim();
        Course course = courseRepository.findById(cleanCourseId).orElseThrow();
        AttainmentSettingsDto settings = toSettingsDto(
                cleanCourseId, attainmentSettingsRepository.findByCourseId(cleanCourseId).orElse(null));

        List<Assessment> assessments = (semester != null && !semester.isBlank())
                ? assessmentRepository.findByCourseIdAndSemesterIgnoreCaseOrderByCreatedAtDescIdDesc(cleanCourseId, semester.trim())
                : assessmentRepository.findByCourseIdOrderByCreatedAtDescIdDesc(cleanCourseId);

        List<Long> aIds = assessments.stream().map(Assessment::getId).toList();
        List<AssessmentScore> allScores = aIds.isEmpty() ? Collections.emptyList()
                : assessmentScoreRepository.findByAssessmentIdIn(aIds);
        Map<Long, List<AssessmentScore>> scoresByAssessment = new HashMap<>();
        for (AssessmentScore s : allScores) {
            scoresByAssessment.computeIfAbsent(s.getAssessmentId(), k -> new ArrayList<>()).add(s);
        }

        // Compute per-CO attainment levels across internal and external assessments
        List<CoAttainmentRow> coTable = new ArrayList<>();
        Map<String, Double> finalCoLevels = new LinkedHashMap<>();

        for (String co : CO_CODES) {
            CoAttainmentRow row = new CoAttainmentRow();
            row.coCode = co;

            List<Integer> internalLevels = new ArrayList<>();
            List<Double> internalPercents = new ArrayList<>();
            List<Integer> externalLevels = new ArrayList<>();
            List<Double> externalPercents = new ArrayList<>();

            for (Assessment a : assessments) {
                List<AssessmentScore> scores = scoresByAssessment.getOrDefault(a.getId(), Collections.emptyList());
                if (scores.isEmpty()) continue;

                // Aggregate obtained & max marks per student roll for THIS CO in THIS assessment
                Map<String, double[]> rollTotals = new LinkedHashMap<>();
                for (AssessmentScore sc : scores) {
                    if (!co.equalsIgnoreCase(sc.getCoCode())) continue;
                    double[] agg = rollTotals.computeIfAbsent(sc.getStudentRoll(), k -> new double[2]);
                    agg[0] += sc.getMarksObtained();
                    agg[1] += sc.getMaxMarks();
                }
                if (rollTotals.isEmpty()) continue;

                int totalStudents = rollTotals.size();
                int attaining = 0;
                for (double[] agg : rollTotals.values()) {
                    if (agg[1] > 0) {
                        double pct = (agg[0] * 100.0) / agg[1];
                        if (pct >= settings.targetPercent - 1e-9) {
                            attaining++;
                        }
                    }
                }
                double sharePct = round2((attaining * 100.0) / totalStudents);
                int level = mapShareToLevel(sharePct, settings);
                boolean isInternal = a.getType() != AssessmentType.ESE;

                AssessmentCoBreakdown br = new AssessmentCoBreakdown();
                br.assessmentId = a.getId();
                br.assessmentName = a.getName();
                br.type = a.getType().name();
                br.internal = isInternal;
                br.studentsEvaluated = totalStudents;
                br.studentsAttaining = attaining;
                br.percentAttaining = sharePct;
                br.level = level;
                row.assessments.add(br);

                if (isInternal) {
                    internalLevels.add(level);
                    internalPercents.add(sharePct);
                } else {
                    externalLevels.add(level);
                    externalPercents.add(sharePct);
                }
            }

            Double intAvg = internalLevels.isEmpty() ? null
                    : round2(internalLevels.stream().mapToInt(Integer::intValue).average().orElse(0.0));
            Double extAvg = externalLevels.isEmpty() ? null
                    : round2(externalLevels.stream().mapToInt(Integer::intValue).average().orElse(0.0));
            row.internalLevel = intAvg;
            row.externalLevel = extAvg;
            row.percentAttainingInternal = internalPercents.isEmpty() ? 0.0
                    : round2(internalPercents.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));
            row.percentAttainingExternal = externalPercents.isEmpty() ? 0.0
                    : round2(externalPercents.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));

            double weightSum = settings.internalWeight + settings.externalWeight;
            double combined = 0.0;
            if (weightSum > 0) {
                double iVal = intAvg != null ? intAvg : 0.0;
                double eVal = extAvg != null ? extAvg : 0.0;
                if (intAvg != null && extAvg != null) {
                    combined = (iVal * settings.internalWeight + eVal * settings.externalWeight) / weightSum;
                } else if (intAvg != null) {
                    combined = (iVal * settings.internalWeight) / weightSum;
                } else if (extAvg != null) {
                    combined = (eVal * settings.externalWeight) / weightSum;
                }
            }
            row.finalLevel = round2(combined);
            finalCoLevels.put(co, row.finalLevel);
            coTable.add(row);
        }

        // Load CO-PO mapping & compute PO attainment = sum(COlevel * mappingLevel) / sum(mappingLevel)
        List<CoPoMapping> mappings = coPoMappingRepository.findByCourseIdOrderByCoCodeAscPoCodeAsc(cleanCourseId);
        Map<String, Integer> mapLookup = new HashMap<>();
        for (CoPoMapping m : mappings) {
            mapLookup.put(m.getCoCode() + "_" + m.getPoCode(), m.getLevel());
        }

        List<PoAttainmentRow> poTable = new ArrayList<>();
        for (String po : PO_CODES) {
            PoAttainmentRow prow = new PoAttainmentRow();
            prow.poCode = po;
            double num = 0.0;
            int den = 0;
            for (String co : CO_CODES) {
                int lvl = mapLookup.getOrDefault(co + "_" + po, 0);
                prow.coMappings.put(co, lvl);
                if (lvl > 0) {
                    num += finalCoLevels.getOrDefault(co, 0.0) * lvl;
                    den += lvl;
                }
            }
            prow.weightedNumerator = round2(num);
            prow.mappingSum = den;
            prow.attainment = den > 0 ? round2(num / den) : 0.0;
            poTable.add(prow);
        }

        AttainmentReportDto report = new AttainmentReportDto();
        report.courseId = cleanCourseId;
        report.courseName = course.getCourseName();
        report.semester = semester;
        report.settings = settings;
        report.coTable = coTable;
        report.poTable = poTable;
        report.assessments = assessments.stream().map(this::toAssessmentDto).toList();
        return report;
    }

    private QuestionColumnMeta resolveColumnMeta(String header,
                                                 int colIdx,
                                                 int totalQCols,
                                                 double assessmentMaxMarks,
                                                 List<ParsedExamSlot> examSlots) {
        String cleanHdr = header != null ? header.trim() : ("Q" + colIdx);
        String upper = cleanHdr.toUpperCase(Locale.ROOT).replaceAll("[\\s().-]+", "");

        if (!examSlots.isEmpty()) {
            for (ParsedExamSlot s : examSlots) {
                String slotUp = s.slotId.toUpperCase(Locale.ROOT);
                String numOnly = slotUp.replaceFirst("^[ABC]", "");
                if (upper.equals(slotUp) || upper.equals("Q" + slotUp) || upper.equals(numOnly) || upper.equals("Q" + numOnly)) {
                    String co = (s.co != null && !s.co.isBlank() && !s.co.contains("-")) ? s.co.trim().toUpperCase(Locale.ROOT)
                            : ("CO" + Math.max(1, Math.min(5, s.unit != null ? s.unit : 1)));
                    double m = s.marks > 0 ? s.marks : (assessmentMaxMarks / totalQCols);
                    return new QuestionColumnMeta(cleanHdr, s.slotId, cleanHdr, co, m);
                }
            }
        }

        // Parse optional header tags like "Q1(CO2:10)" or "Q1_CO2"
        String co = "CO" + (((colIdx - 1) % 5) + 1);
        double maxM = totalQCols > 0 ? round2(assessmentMaxMarks / totalQCols) : assessmentMaxMarks;

        Matcher mFull = Pattern.compile("(?i)(CO[1-5])\\s*[:\\-]\\s*(\\d+(?:\\.\\d+)?)").matcher(cleanHdr);
        if (mFull.find()) {
            co = mFull.group(1).toUpperCase(Locale.ROOT);
            maxM = Double.parseDouble(mFull.group(2));
        } else {
            Matcher mCo = Pattern.compile("(?i)\\b(CO[1-5])\\b").matcher(cleanHdr);
            if (mCo.find()) {
                co = mCo.group(1).toUpperCase(Locale.ROOT);
            }
        }
        return new QuestionColumnMeta(cleanHdr, cleanHdr, cleanHdr, co, maxM);
    }

    static int mapShareToLevel(double sharePct, AttainmentSettingsDto settings) {
        if (sharePct >= settings.level3Threshold - 1e-9) return 3;
        if (sharePct >= settings.level2Threshold - 1e-9) return 2;
        if (sharePct >= settings.level1Threshold - 1e-9) return 1;
        return 0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private AttainmentSettingsDto toSettingsDto(String courseId, AttainmentSettings entity) {
        AttainmentSettingsDto dto = new AttainmentSettingsDto();
        dto.courseId = courseId;
        if (entity != null) {
            dto.targetPercent = entity.getTargetPercent();
            dto.level3Threshold = entity.getLevel3Threshold();
            dto.level2Threshold = entity.getLevel2Threshold();
            dto.level1Threshold = entity.getLevel1Threshold();
            dto.internalWeight = entity.getInternalWeight();
            dto.externalWeight = entity.getExternalWeight();
        }
        return dto;
    }

    private AssessmentDto toAssessmentDto(Assessment a) {
        AssessmentDto dto = new AssessmentDto();
        dto.id = a.getId();
        dto.courseId = a.getCourseId();
        dto.examId = a.getExamId();
        if (a.getExamId() != null) {
            dto.examPaperCode = examRepository.findById(a.getExamId()).map(Exam::getPaperCode).orElse(null);
        }
        dto.name = a.getName();
        dto.type = a.getType() != null ? a.getType().name() : null;
        dto.maxMarks = a.getMaxMarks();
        dto.semester = a.getSemester();
        dto.scoreRowCount = assessmentScoreRepository.countByAssessmentId(a.getId());
        dto.createdAt = a.getCreatedAt() != null ? a.getCreatedAt().toString() : null;
        return dto;
    }
}
