/**
 * Shared exam generation configuration rules (mirrored on backend by ExamConfigValidator).
 */

export function normalizeStrictExamType(raw) {
  if (!raw || typeof raw !== 'string') return null;
  const compact = raw.trim().toUpperCase().replace(/[\s_-]+/g, '');
  if (compact === 'CAT1') return 'CAT1';
  if (compact === 'CAT2') return 'CAT2';
  if (compact === 'ESE' || compact === 'ENDSEM' || compact === 'ENDSEMESTER') return 'ESE';
  if (compact === 'QUIZ' || compact === 'MCQQUIZ' || compact === 'CLASSTEST') return 'QUIZ';
  return null;
}

export function expectedTotalMarksFor(examType, pattern) {
  const norm = normalizeStrictExamType(examType);
  const pat = Number(pattern);
  if (!norm || (pat !== 1 && pat !== 2 && pat !== 3)) return null;
  if (norm === 'QUIZ') return pat === 2 ? 20 : (pat === 1 ? 10 : null);
  // Pattern 1 (10x2 + 5x16), Pattern 2 (10x2 + 5x13 + 1x15), Pattern 3 (EG 5x20) all equal 100 marks
  return 100;
}

export function todayInKolkataYyyyMmDd() {
  try {
    const parts = new Intl.DateTimeFormat('en-CA', {
      timeZone: 'Asia/Kolkata',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    }).formatToParts(new Date());
    const map = {};
    parts.forEach((p) => { map[p.type] = p.value; });
    if (map.year && map.month && map.day) {
      return `${map.year}-${map.month}-${map.day}`;
    }
  } catch {
    // Fallback below
  }
  const d = new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function parseLocalDateStr(str) {
  if (!str || typeof str !== 'string') return null;
  const match = str.trim().match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (!match) return null;
  const y = Number(match[1]);
  const mo = Number(match[2]);
  const d = Number(match[3]);
  const dt = new Date(y, mo - 1, d);
  if (dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== d) return null;
  return dt;
}

/**
 * Validates the exam configuration against all server-enforced rules.
 * Returns { valid, errors, errorsByField, emptyUnits, missingTooltip }.
 */
export function validateExamConfig(config, selectedCourse, { initialLoadedDate = null, hasExistingExam = false } = {}) {
  const errors = [];
  const addErr = (field, code, message) => errors.push({ field, code, message });

  // 1. Course code & course name + all 5 units filled
  const courseCode = (config?.courseId || selectedCourse?.courseId || '').trim();
  const courseName = (selectedCourse?.courseName || config?.subject || '').trim();
  const emptyUnits = [];

  if (!courseCode || !selectedCourse) {
    addErr('courseId', 'COURSE_CODE_MISSING', 'Select an existing course from the course list.');
  } else {
    if (!courseName) {
      addErr('subject', 'COURSE_NAME_MISSING', 'Selected course must have a non-blank name.');
    }
    const units = Array.isArray(selectedCourse.syllabusUnits) ? selectedCourse.syllabusUnits : [];
    const byNum = new Map();
    units.forEach((u) => {
      if (u && u.unitNumber != null) byNum.set(Number(u.unitNumber), u);
    });
    for (let u = 1; u <= 5; u++) {
      const unitObj = byNum.get(u);
      if (!unitObj || !unitObj.content || !String(unitObj.content).trim()) {
        emptyUnits.push(u);
      }
    }
    if (emptyUnits.length > 0) {
      addErr(
        'units',
        'SYLLABUS_UNITS_INCOMPLETE',
        `All 5 syllabus units must have topics filled (missing Unit ${emptyUnits.join(', Unit ')}).`
      );
    }
  }

  // 2. Exam type is one of CAT1, CAT2, ESE, QUIZ
  const normType = normalizeStrictExamType(config?.examType);
  if (!normType) {
    addErr('examType', 'INVALID_EXAM_TYPE', 'Exam type must be CAT-1, CAT-2, End Semester (ESE), or Quiz.');
  }

  // 3. Pattern selected & blueprint total marks match
  const pat = Number(config?.pattern);
  const expectedTotal = expectedTotalMarksFor(config?.examType, pat);
  if (pat !== 1 && pat !== 2 && pat !== 3) {
    addErr('pattern', 'PATTERN_REQUIRED', 'Select Blueprint Pattern 1, Pattern 2, or Pattern 3 (EG 5x20 Either-Or).');
  } else if (pat === 3 && normType !== 'ESE') {
    addErr('pattern', 'EG_REQUIRES_END_SEM', 'EG 5x20 Either-Or pattern is supported only for End Semester (ESE) exams.');
  } else if (expectedTotal != null) {
    const rawMax = String(config?.maxMarks ?? '').trim();
    const numMax = Number(rawMax);
    if (!rawMax || !Number.isInteger(numMax) || numMax !== expectedTotal) {
      addErr('maxMarks', 'TOTAL_MARKS_MISMATCH', `Max marks must match the blueprint total (${expectedTotal}).`);
    }
  }

  // 4. Exam date today or later in Asia/Kolkata
  const todayIst = todayInKolkataYyyyMmDd();
  const dateVal = (config?.date || '').trim();
  const parsedDate = parseLocalDateStr(dateVal);
  const unchangedSavedDate = Boolean(hasExistingExam && initialLoadedDate && dateVal === initialLoadedDate && parsedDate);
  if (!parsedDate) {
    addErr('examDate', 'INVALID_EXAM_DATE', 'Pick a valid exam date (today or later in Asia/Kolkata).');
  } else if (!unchangedSavedDate && dateVal < todayIst) {
    addErr('examDate', 'EXAM_DATE_PAST', `Exam date must be today (${todayIst}) or later in Asia/Kolkata.`);
  }

  // 5. Session is FN or AN
  const sess = String(config?.session || '').trim().toUpperCase();
  if (sess !== 'FN' && sess !== 'AN') {
    addErr('session', 'INVALID_SESSION', 'Select Exam Session (FN or AN).');
  }

  const errorsByField = {};
  for (const err of errors) {
    if (!errorsByField[err.field]) {
      errorsByField[err.field] = err.message;
    }
  }

  return {
    valid: errors.length === 0,
    errors,
    errorsByField,
    emptyUnits,
    todayIst,
    missingTooltip: errors.map((e) => e.message).join(' • '),
  };
}
