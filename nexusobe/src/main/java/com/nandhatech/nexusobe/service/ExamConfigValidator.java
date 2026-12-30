package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.exam.ConfigValidationError;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.BlueprintDef;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.repository.CourseRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * Server-side gate blocking AI exam generation unless every configuration rule holds.
 */
@Service
public class ExamConfigValidator {

    private final CourseRepository courseRepository;
    private final BlueprintConfigService blueprintConfigService;
    private final ExamCodeService examCodeService;

    @Autowired
    public ExamConfigValidator(CourseRepository courseRepository,
                               BlueprintConfigService blueprintConfigService,
                               ExamCodeService examCodeService) {
        this.courseRepository = courseRepository;
        this.blueprintConfigService = blueprintConfigService;
        this.examCodeService = examCodeService;
    }

    public static class ValidationOutcome {
        public Course resolvedCourse;
        public String normalizedExamType; // CAT1 | CAT2 | ESE
        public String blueprintExamType;  // CAT-1 | CAT-2 | END_SEM
        public int pattern;
        public LocalDate examDate;
        public String session;
        public List<ConfigValidationError> errors = new ArrayList<>();

        public boolean isValid() {
            return errors.isEmpty();
        }
    }

    public ValidationOutcome validate(String courseId,
                                      String subject,
                                      String examType,
                                      Integer pattern,
                                      String maxMarksRaw,
                                      String examDateRaw,
                                      String sessionRaw) {
        ValidationOutcome out = new ValidationOutcome();

        // 1. Course code & course name + all 5 units non-blank
        String cleanCode = courseId != null ? courseId.trim() : "";
        if (cleanCode.isEmpty() && subject != null && !subject.isBlank()) {
            String firstToken = subject.trim().split("\\s+")[0];
            if (courseRepository.existsById(firstToken)) {
                cleanCode = firstToken;
            }
        }
        if (cleanCode.isEmpty()) {
            out.errors.add(new ConfigValidationError("courseId", "COURSE_CODE_MISSING", "Select a valid course with a course code."));
        } else {
            Optional<Course> courseOpt = courseRepository.findById(cleanCode);
            if (courseOpt.isEmpty()) {
                out.errors.add(new ConfigValidationError("courseId", "COURSE_NOT_FOUND", "Course not found: " + cleanCode));
            } else {
                Course course = courseOpt.get();
                out.resolvedCourse = course;
                if (course.getCourseName() == null || course.getCourseName().isBlank()) {
                    out.errors.add(new ConfigValidationError("subject", "COURSE_NAME_MISSING", "Selected course is missing a course name."));
                }
                Map<Integer, SyllabusUnit> byNum = new LinkedHashMap<>();
                if (course.getSyllabusUnits() != null) {
                    for (SyllabusUnit u : course.getSyllabusUnits()) {
                        if (u != null && u.getUnitNumber() != null) {
                            byNum.put(u.getUnitNumber(), u);
                        }
                    }
                }
                for (int u = 1; u <= 5; u++) {
                    SyllabusUnit unit = byNum.get(u);
                    if (unit == null || unit.getContent() == null || unit.getContent().isBlank()) {
                        out.errors.add(new ConfigValidationError(
                                "units",
                                "UNIT_" + u + "_EMPTY",
                                "Syllabus Unit " + u + " must have at least one topic filled."
                        ));
                    }
                }
            }
        }
        if (subject != null && subject.isBlank()) {
            out.errors.add(new ConfigValidationError("subject", "COURSE_NAME_MISSING", "Course subject title cannot be blank."));
        }

        // 2. Exam type strictly one of CAT1, CAT2, ESE, QUIZ
        String normType = normalizeStrictExamType(examType);
        if (normType == null) {
            out.errors.add(new ConfigValidationError("examType", "INVALID_EXAM_TYPE", "Exam type must be CAT1, CAT2, ESE, or QUIZ."));
        } else {
            out.normalizedExamType = normType;
            out.blueprintExamType = "CAT1".equals(normType) ? "CAT-1"
                    : ("CAT2".equals(normType) ? "CAT-2"
                    : ("QUIZ".equals(normType) ? "QUIZ" : "END_SEM"));
        }

        // 3. Pattern/blueprint selected and total marks match (1, 2, or 3 / EG_5x20_EITHER_OR on END_SEM)
        if (pattern == null || (pattern != 1 && pattern != 2 && pattern != 3)) {
            out.errors.add(new ConfigValidationError("pattern", "PATTERN_REQUIRED", "Select Pattern 1, Pattern 2, or Pattern 3 (EG 5x20 Either-Or)."));
        } else if (pattern == 3 && !"ESE".equals(out.normalizedExamType)) {
            out.errors.add(new ConfigValidationError("pattern", "EG_REQUIRES_END_SEM", "Engineering Graphics 5x20 Either-Or pattern is only supported for End Semester (ESE) exams."));
        } else {
            out.pattern = pattern;
            if (out.blueprintExamType != null) {
                try {
                    BlueprintDef def = blueprintConfigService.getBlueprint(out.blueprintExamType, pattern);
                    if (maxMarksRaw != null && !maxMarksRaw.isBlank()) {
                        try {
                            int mm = Integer.parseInt(maxMarksRaw.trim());
                            if (mm != def.totalMarks) {
                                out.errors.add(new ConfigValidationError(
                                        "maxMarks",
                                        "TOTAL_MARKS_MISMATCH",
                                        "Max marks (" + mm + ") must match blueprint total marks (" + def.totalMarks + ")."
                                ));
                            }
                        } catch (NumberFormatException nfe) {
                            out.errors.add(new ConfigValidationError("maxMarks", "TOTAL_MARKS_INVALID", "Max marks must be " + def.totalMarks + "."));
                        }
                    }
                } catch (IllegalArgumentException ex) {
                    out.errors.add(new ConfigValidationError("pattern", "BLUEPRINT_NOT_FOUND", ex.getMessage()));
                }
            }
        }

        // 4. Exam date today or later in Asia/Kolkata
        LocalDate parsedDate = null;
        try {
            parsedDate = examCodeService.parseExamDate(examDateRaw);
        } catch (IllegalArgumentException ex) {
            out.errors.add(new ConfigValidationError("examDate", "INVALID_EXAM_DATE", "Exam date must be a valid YYYY-MM-DD date."));
        }
        if (parsedDate == null) {
            if (out.errors.stream().noneMatch(e -> "examDate".equals(e.field))) {
                out.errors.add(new ConfigValidationError("examDate", "EXAM_DATE_REQUIRED", "Exam date is required (today or later in Asia/Kolkata)."));
            }
        } else {
            LocalDate todayIst = examCodeService.todayInAppZone();
            if (parsedDate.isBefore(todayIst)) {
                out.errors.add(new ConfigValidationError(
                        "examDate",
                        "EXAM_DATE_PAST",
                        "Exam date must be today or later (" + todayIst + " in " + examCodeService.getZoneId().getId() + ")."
                ));
            } else {
                out.examDate = parsedDate;
            }
        }

        // 5. Session strictly FN or AN
        String cleanSess = sessionRaw != null ? sessionRaw.trim().toUpperCase(Locale.ROOT) : "";
        if (!"FN".equals(cleanSess) && !"AN".equals(cleanSess)) {
            out.errors.add(new ConfigValidationError("session", "INVALID_SESSION", "Session must be FN or AN."));
        } else {
            out.session = cleanSess;
        }

        return out;
    }

    public String normalizeStrictExamType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String compact = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s_\\-]+", "");
        if ("CAT1".equals(compact)) return "CAT1";
        if ("CAT2".equals(compact)) return "CAT2";
        if ("QUIZ".equals(compact) || compact.contains("MCQQUIZ")) return "QUIZ";
        if ("ESE".equals(compact) || "ENDSEM".equals(compact) || "ENDSEMESTER".equals(compact)) return "ESE";
        return null;
    }
}
