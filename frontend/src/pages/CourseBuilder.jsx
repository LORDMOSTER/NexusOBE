import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../components/PageHeader';
import { SkeletonList } from '../components/Skeleton';
import StatePanel from '../components/StatePanel';
import StickySaveBar from '../components/StickySaveBar';
import { useToast, useConfirm } from '../components/Notifications';
import HistoricalPapersArchive from '../components/HistoricalPapersArchive';
import { subscribeUploadStore, getActiveUploadCourseIds, getUploadState } from '../utils/historicalUploadStore';

/* ── OCR Upload Button (preserved) ── */
const OcrButton = ({ onExtracted }) => {
  const toast = useToast();
  const [loading, setLoading] = useState(false);

  const handleFile = async (e) => {
    const file = e.target.files[0];
    if (!file) return;
    setLoading(true);
    const fd = new FormData();
    fd.append('file', file);
    try {
      const res = await fetch('http://localhost:8080/api/ocr/extract', { method: 'POST', body: fd });
      if (res.ok) {
        onExtracted(await res.text());
        toast('OCR extraction complete.', 'success');
      } else {
        toast('OCR failed: ' + await res.text(), 'error');
      }
    } catch {
      toast('Cannot reach OCR service.', 'error');
    } finally {
      setLoading(false);
      e.target.value = '';
    }
  };

  return (
    <label className="btn btn-secondary btn-sm" style={{ cursor: 'pointer', gap: '6px' }}>
      {loading ? 'Extracting…' : (
        <>
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
            <path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z" />
            <circle cx="12" cy="13" r="4" />
          </svg>
          OCR Extract
        </>
      )}
      <input type="file" accept="image/*" style={{ display: 'none' }} onChange={handleFile} disabled={loading} />
    </label>
  );
};

function formatDeptShort(dept) {
  if (!dept) return '';
  const code = String(dept.departmentCode || '').trim();
  const name = String(dept.departmentName || '').trim();
  if (!name) return code;
  if (/science\s*(&|and)\s*humanities/i.test(name)) return 'S&H';
  if (/\bcivil\b/i.test(name)) return 'CIVIL';
  if (/\bmechanical\b/i.test(name)) return 'MECH';
  if (/\binformation\s+technology\b/i.test(name)) return 'IT';
  const words = name
    .replace(/[()]/g, ' ')
    .split(/\s+/)
    .filter((w) => w && !['and', 'of', 'for', 'the', 'in', '&'].includes(w.toLowerCase()));
  if (words.length === 1) return words[0].slice(0, 6).toUpperCase();
  const abbr = words.map((w) => w.charAt(0).toUpperCase()).join('');
  return abbr || code;
}

function blankUnits() {
  return [1, 2, 3, 4, 5].map(n => ({ unitNumber: n, unitTitle: '', content: '' }));
}

const CourseBuilder = ({ currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const [courses, setCourses] = useState([]);
  const [readinessByCourse, setReadinessByCourse] = useState({});
  const [courseSearch, setCourseSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [selectedId, setSelectedId] = useState(null);
  const [detail, setDetail] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const [mode, setMode] = useState('view'); // 'view' | 'edit' | 'create'
  const [activeStep, setActiveStep] = useState(0); // 0..4 (Unit 1..5)
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [validationError, setValidationError] = useState('');
  const [, setUploadTick] = useState(0);
  useEffect(() => subscribeUploadStore(() => setUploadTick(t => t + 1)), []);
  const activeUploadIds = getActiveUploadCourseIds();

  const [eCourseId, setECourseId] = useState('');
  const [eCourseName, setECourseName] = useState('');
  const [eUnits, setEUnits] = useState(blankUnits());

  // Course Allocation state (Admin & HOD)
  const [allocations, setAllocations] = useState([]);
  const [allocLoading, setAllocLoading] = useState(false);
  const [allocSaving, setAllocSaving] = useState(false);
  const [semesterLabel, setSemesterLabel] = useState('2026-27 ODD');
  const [allFaculty, setAllFaculty] = useState([]);
  const [selectedFacultyIds, setSelectedFacultyIds] = useState([]);
  const [facultySearch, setFacultySearch] = useState('');
  const [facultyDeptFilter, setFacultyDeptFilter] = useState('ALL');

  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  const canAllocate = useMemo(() => {
    const r = String(currentUser?.role || '').toUpperCase();
    return r === 'ROLE_ADMIN' || r === 'ROLE_HOD';
  }, [currentUser?.role]);

  const loadAllocationsForCourse = useCallback(async (courseId) => {
    if (!courseId || !canAllocate) return;
    setAllocLoading(true);
    try {
      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(courseId)}/allocations`, {
        headers: authHeaders,
      });
      if (res.ok) {
        const list = await res.json();
        setAllocations(Array.isArray(list) ? list : []);
      } else {
        setAllocations([]);
      }
    } catch {
      setAllocations([]);
    } finally {
      setAllocLoading(false);
    }
  }, [canAllocate, authHeaders]);

  useEffect(() => {
    if (!canAllocate) return;
    fetch('http://localhost:8080/api/faculty/all', { headers: authHeaders })
      .then((r) => (r.ok ? r.json() : []))
      .then((list) => {
        const arr = Array.isArray(list) ? list : [];
        const myCollege = currentUser?.college?.collegeCode;
        const myDept = currentUser?.department?.departmentCode;
        const isHod = String(currentUser?.role || '').toUpperCase() === 'ROLE_HOD';
        setAllFaculty(arr.filter((f) => {
          if (f.active === false || f.isActive === false) return false;
          if (myCollege && f.college?.collegeCode !== myCollege) return false;
          if (isHod && myDept && f.department?.departmentCode !== myDept) return false;
          return true;
        }));
      })
      .catch(() => setAllFaculty([]));
  }, [canAllocate, currentUser, authHeaders]);

  useEffect(() => {
    if (selectedId && canAllocate) {
      setSelectedFacultyIds([]);
      setFacultySearch('');
      loadAllocationsForCourse(selectedId);
    }
  }, [selectedId, canAllocate, loadAllocationsForCourse]);

  const facultyDeptById = useMemo(() => {
    const map = {};
    allFaculty.forEach((f) => {
      if (f.facultyId && f.department?.departmentCode) {
        map[String(f.facultyId).toUpperCase()] = {
          code: f.department.departmentCode,
          label: formatDeptShort(f.department),
          fullName: f.department.departmentName || f.department.departmentCode,
        };
      }
    });
    return map;
  }, [allFaculty]);

  const facultyDepartments = useMemo(() => {
    const byCode = new Map();
    allFaculty.forEach((f) => {
      const code = f.department?.departmentCode;
      if (!code) return;
      const existing = byCode.get(code);
      if (existing) {
        existing.count += 1;
      } else {
        byCode.set(code, {
          code,
          label: formatDeptShort(f.department),
          fullName: f.department?.departmentName || code,
          count: 1,
        });
      }
    });
    return Array.from(byCode.values()).sort((a, b) => a.label.localeCompare(b.label));
  }, [allFaculty]);

  const assignedInSemesterSet = useMemo(() => {
    const set = new Set();
    allocations.forEach((a) => {
      if (String(a.semester || '').toUpperCase() === semesterLabel.toUpperCase() && a.facultyId) {
        set.add(String(a.facultyId).toUpperCase());
      }
    });
    return set;
  }, [allocations, semesterLabel]);

  const filteredFaculty = useMemo(() => {
    const q = facultySearch.trim().toLowerCase();
    return allFaculty.filter((f) => {
      const dept = f.department?.departmentCode || '';
      if (facultyDeptFilter !== 'ALL' && dept !== facultyDeptFilter) return false;
      if (!q) return true;
      const hay = `${f.fullName || ''} ${f.facultyId || ''} ${dept} ${f.department?.departmentName || ''}`.toLowerCase();
      return hay.includes(q);
    });
  }, [allFaculty, facultyDeptFilter, facultySearch]);

  const handleAssignFaculty = async () => {
    if (!detail?.courseId || selectedFacultyIds.length === 0) {
      toast('Select at least one faculty member to assign.', 'warning');
      return;
    }
    setAllocSaving(true);
    try {
      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(detail.courseId)}/allocations`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          semester: semesterLabel,
          facultyIds: selectedFacultyIds,
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Could not assign faculty.');
      toast(`Assigned ${selectedFacultyIds.length} faculty member(s) for ${semesterLabel}.`, 'success');
      setSelectedFacultyIds([]);
      loadAllocationsForCourse(detail.courseId);
    } catch (err) {
      toast(err.message || 'Failed to save allocations.', 'error');
    } finally {
      setAllocSaving(false);
    }
  };

  const handleRemoveAllocation = async (allocationId) => {
    if (!detail?.courseId) return;
    try {
      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(detail.courseId)}/allocations/${allocationId}`, {
        method: 'DELETE',
        headers: authHeaders,
      });
      if (!res.ok) {
        const d = await res.json().catch(() => ({}));
        throw new Error(d.error || 'Could not remove allocation.');
      }
      toast('Allocation removed.', 'info');
      loadAllocationsForCourse(detail.courseId);
    } catch (err) {
      toast(err.message || 'Failed to remove allocation.', 'error');
    }
  };

  const fetchReadinessAll = useCallback(async () => {
    try {
      const res = await fetch('http://localhost:8080/api/courses/archive/readiness');
      if (res.ok) {
        const map = await res.json();
        setReadinessByCourse(map || {});
      }
    } catch {
      // Non-fatal if offline
    }
  }, []);

  const fetchCourses = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [res, rRes] = await Promise.all([
        fetch('http://localhost:8080/api/courses/all'),
        fetch('http://localhost:8080/api/courses/archive/readiness').catch(() => null),
      ]);
      if (!res.ok) throw new Error('Unable to load curriculum courses.');
      const data = await res.json();
      const list = currentUser?.college
        ? data.filter(c => c.college?.collegeCode === currentUser.college.collegeCode)
        : data;
      setCourses(list);
      if (rRes && rRes.ok) {
        const map = await rRes.json();
        setReadinessByCourse(map || {});
      }
    } catch (err) {
      setError(err.message || 'Network error loading courses.');
    } finally {
      setLoading(false);
    }
  }, [currentUser]);

  useEffect(() => { fetchCourses(); }, [fetchCourses]);

  const selectCourse = async (id) => {
    setSelectedId(id);
    setMode('view');
    setActiveStep(0);
    setValidationError('');
    setDetailLoading(true);
    setDetail(null);
    try {
      const res = await fetch(`http://localhost:8080/api/courses/${id}`);
      if (!res.ok) throw new Error('Could not fetch course details.');
      const data = await res.json();
      const sorted = (data.syllabusUnits || []).sort((a, b) => a.unitNumber - b.unitNumber);
      setDetail({ ...data, syllabusUnits: sorted });
    } catch (err) {
      toast(err.message || 'Failed to load course.', 'error');
    } finally {
      setDetailLoading(false);
    }
  };

  const startEdit = () => {
    if (!detail) return;
    setECourseId(detail.courseId);
    setECourseName(detail.courseName);
    const existing = detail.syllabusUnits || [];
    const normalized = [1, 2, 3, 4, 5].map(n => {
      const found = existing.find(u => u.unitNumber === n);
      return found ? { unitNumber: n, unitTitle: found.unitTitle || '', content: found.content || '' } : { unitNumber: n, unitTitle: '', content: '' };
    });
    setEUnits(normalized);
    setValidationError('');
    setMode('edit');
  };

  const cancelEdit = () => {
    setValidationError('');
    setMode('view');
  };

  const openCreate = () => {
    setSelectedId(null);
    setDetail(null);
    setECourseId('');
    setECourseName('');
    setEUnits(blankUnits());
    setActiveStep(0);
    setValidationError('');
    setMode('create');
  };

  const updateUnit = (idx, field, val) => {
    setEUnits(prev => {
      const next = [...prev];
      next[idx] = { ...next[idx], [field]: val };
      return next;
    });
  };

  const deleteCourse = async (id, e) => {
    e.stopPropagation();
    const ok = await confirm({
      title: 'Delete Course',
      message: `Permanently delete Course "${id}" and all associated syllabi? This action cannot be undone.`,
    });
    if (!ok) return;
    try {
      const res = await fetch(`http://localhost:8080/api/courses/delete/${id}`, { method: 'DELETE' });
      if (res.ok) {
        if (selectedId === id) {
          setSelectedId(null);
          setDetail(null);
          setMode('view');
        }
        await fetchCourses();
        toast('Course deleted successfully.', 'success');
      } else {
        toast('Failed to delete course.', 'error');
      }
    } catch {
      toast('Network error.', 'error');
    }
  };

  const isDirty = useMemo(() => {
    if (mode === 'create') {
      return Boolean(eCourseId.trim() || eCourseName.trim() || eUnits.some(u => u.unitTitle.trim() || u.content.trim()));
    }
    if (mode === 'edit' && detail) {
      if (eCourseName !== (detail.courseName || '')) return true;
      const orig = detail.syllabusUnits || [];
      return eUnits.some(u => {
        const match = orig.find(o => o.unitNumber === u.unitNumber);
        return u.unitTitle !== (match?.unitTitle || '') || u.content !== (match?.content || '');
      });
    }
    return false;
  }, [mode, eCourseId, eCourseName, eUnits, detail]);

  const handleSave = async () => {
    if (!eCourseId.trim() || !eCourseName.trim()) {
      setValidationError('Course ID and Course Name are required.');
      return;
    }
    for (let i = 0; i < eUnits.length; i++) {
      const u = eUnits[i];
      if (!u.unitTitle.trim() || !u.content.trim()) {
        setActiveStep(i);
        setValidationError(`Unit ${u.unitNumber} needs both a title and syllabus content.`);
        return;
      }
    }
    setValidationError('');
    setIsSubmitting(true);
    const payload = {
      courseId: eCourseId.trim().toUpperCase(),
      courseName: eCourseName.trim(),
      collegeCode: currentUser?.college?.collegeCode,
      units: eUnits.map(u => ({ unitNumber: u.unitNumber, unitTitle: u.unitTitle, content: u.content })),
    };
    const url = mode === 'edit'
      ? `http://localhost:8080/api/courses/update/${eCourseId}`
      : 'http://localhost:8080/api/courses/add';
    const method = mode === 'edit' ? 'PUT' : 'POST';
    try {
      const res = await fetch(url, {
        method,
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
      });
      if (res.ok) {
        toast(`Course ${mode === 'edit' ? 'updated' : 'created'} successfully!`, 'success');
        await fetchCourses();
        await selectCourse(payload.courseId);
      } else {
        setValidationError(await res.text() || 'Failed to save course.');
      }
    } catch {
      toast('Network error.', 'error');
    } finally {
      setIsSubmitting(false);
    }
  };

  const filteredCourses = useMemo(() => {
    const q = courseSearch.trim().toLowerCase();
    return courses.filter(c =>
      !q ||
      (c.courseId || '').toLowerCase().includes(q) ||
      (c.courseName || '').toLowerCase().includes(q)
    );
  }, [courses, courseSearch]);

  const currentUnits = mode === 'view' ? (detail?.syllabusUnits || []) : eUnits;
  const activeUnit = currentUnits[activeStep] || { unitNumber: activeStep + 1, unitTitle: '', content: '' };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', width: '100%' }}>
      <PageHeader
        title="Curriculum"
        description="Searchable course registry with a five-step unit syllabus editor and historical question paper archive."
        actions={
          <button type="button" className="btn btn-primary" onClick={openCreate}>
            + New Course
          </button>
        }
      />

      {error ? (
        <StatePanel tone="error" title="Could not load curriculum" description={error} actionLabel="Retry" onAction={fetchCourses} />
      ) : (
        <div className="nx-curr-grid" style={{
          display: 'grid',
          gridTemplateColumns: 'minmax(260px, 320px) minmax(0, 1fr)',
          gap: '24px',
          alignItems: 'start',
        }}>
          {/* ── LEFT: SEARCHABLE COURSE LIST ── */}
          <aside className="card" style={{ padding: '20px', display: 'flex', flexDirection: 'column', gap: '14px', position: 'sticky', top: '96px' }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <span style={{ fontFamily: 'var(--font-serif)', fontSize: '18px', fontWeight: 600, color: 'var(--text)' }}>
                Courses
              </span>
              <span style={{ fontSize: '12px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
                {courses.length}
              </span>
            </div>

            <input
              type="search"
              className="form-input"
              placeholder="Search code or name..."
              value={courseSearch}
              onChange={e => setCourseSearch(e.target.value)}
              style={{ padding: '10px 14px', fontSize: '14px' }}
            />

            {loading ? (
              <SkeletonList rows={5} rowHeight="52px" />
            ) : filteredCourses.length === 0 ? (
              <div style={{ padding: '24px 12px', textAlign: 'center', fontSize: '13px', color: 'var(--text-muted)' }}>
                No courses found.
              </div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '6px', maxHeight: '60vh', overflowY: 'auto' }}>
                {filteredCourses.map(c => {
                  const isActive = selectedId === c.courseId && mode !== 'create';
                  const rd = readinessByCourse[c.courseId];
                  const rdLevel = rd?.level || 'EMPTY';
                  const rdPct = Math.round(rd?.percentConfirmed ?? 0);
                  const rdColors = rdLevel === 'READY'
                    ? { bg: '#EDF5EE', color: '#2F6B35', border: '#B8D9BC', label: `Ready · ${rdPct}%` }
                    : rdLevel === 'GOOD'
                      ? { bg: '#E3ECFD', color: '#1D4ED8', border: '#C2D3FA', label: `Good · ${rdPct}%` }
                      : rdLevel === 'LOW'
                        ? { bg: '#FFF0C2', color: '#6A4600', border: '#E5CE85', label: `Low · ${rdPct}%` }
                        : { bg: '#F4F6FA', color: '#526079', border: '#DCE2EC', label: 'Empty' };
                  return (
                    <div
                      key={c.courseId}
                      onClick={() => selectCourse(c.courseId)}
                      role="button"
                      tabIndex={0}
                      onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); selectCourse(c.courseId); } }}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: '8px',
                        padding: '12px 14px',
                        borderRadius: '14px',
                        border: `1px solid ${isActive ? 'var(--primary)' : 'var(--border)'}`,
                        background: isActive ? 'var(--tint)' : 'var(--surface)',
                        cursor: 'pointer',
                        transition: 'background 150ms ease, border-color 150ms ease',
                      }}
                    >
                      <div style={{ minWidth: 0 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: '6px', flexWrap: 'wrap' }}>
                          <span style={{ fontFamily: 'var(--font-mono)', fontSize: '12px', fontWeight: 600, color: 'var(--primary)' }}>
                            {c.courseId}
                          </span>
                          <span
                            title={rd ? `${rd.papersVisible} visible / ${rd.papersLocked} locked · ${rd.confirmed}/${rd.questionsTotal} confirmed` : 'No archived papers yet'}
                            style={{
                              fontSize: '10px',
                              fontWeight: 700,
                              padding: '1px 6px',
                              borderRadius: '9999px',
                              background: rdColors.bg,
                              color: rdColors.color,
                              border: `1px solid ${rdColors.border}`,
                            }}
                          >
                            {rdColors.label}
                          </span>
                          {activeUploadIds.has(c.courseId) && (() => {
                            const st = getUploadState(c.courseId);
                            const qTotal = (st.activeJobs?.length || 0) + (st.awaitingJobs?.length || 0);
                            const prefix = qTotal > 1 ? `Queue (${qTotal})` : 'Uploading';
                            return (
                              <span className="badge badge-blue" style={{ fontSize: '10px', padding: '1px 6px' }}>
                                {st.isProcessing
                                  ? `${prefix} ${st.percent || 0}%`
                                  : `Confirm${qTotal > 1 ? ` (${qTotal})` : ''}`}
                              </span>
                            );
                          })()}
                        </div>
                        <div style={{ fontSize: '13px', fontWeight: 600, color: 'var(--text)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', marginTop: '2px' }}>
                          {c.courseName}
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={(e) => deleteCourse(c.courseId, e)}
                        title={`Delete ${c.courseId}`}
                        aria-label={`Delete ${c.courseId}`}
                        className="nx-icon-circle-btn"
                        style={{ width: 28, height: 28, flexShrink: 0 }}
                      >
                        <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                          <line x1="18" y1="6" x2="6" y2="18" />
                          <line x1="6" y1="6" x2="18" y2="18" />
                        </svg>
                      </button>
                    </div>
                  );
                })}
              </div>
            )}
          </aside>

          {/* ── RIGHT: 5-STEP UNIT STEPPER + ARCHIVE ── */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', minWidth: 0 }}>
            {detailLoading ? (
              <div className="card" style={{ padding: '28px' }}>
                <SkeletonList rows={4} rowHeight="56px" />
              </div>
            ) : !detail && mode === 'view' ? (
              <StatePanel
                title="Select a course"
                description="Choose a course from the list on the left to inspect or edit its five syllabus units and historical papers."
                actionLabel="+ Create Course"
                actionVariant="primary"
                onAction={openCreate}
              />
            ) : (
              <>
                <section className="card" style={{ padding: '28px', display: 'flex', flexDirection: 'column', gap: '24px' }}>
                  {/* Course Title Header */}
                  <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: '16px', flexWrap: 'wrap', paddingBottom: '18px', borderBottom: '1px solid var(--border)' }}>
                    {mode === 'view' ? (
                      <div>
                        <span className="badge badge-code">{detail.courseId}</span>
                        <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '26px', fontWeight: 600, color: 'var(--text)', margin: '8px 0 0' }}>
                          {detail.courseName}
                        </h2>
                      </div>
                    ) : (
                      <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 180px) minmax(0, 1fr)', gap: '14px', flex: 1, minWidth: '240px' }}>
                        <div>
                          <label className="form-label" htmlFor="cb-course-id">Course Code</label>
                          <input
                            id="cb-course-id"
                            className="form-input"
                            value={eCourseId}
                            disabled={mode === 'edit'}
                            placeholder="e.g. CS3352"
                            onChange={e => setECourseId(e.target.value)}
                          />
                        </div>
                        <div>
                          <label className="form-label" htmlFor="cb-course-name">Course Title</label>
                          <input
                            id="cb-course-name"
                            className="form-input"
                            value={eCourseName}
                            placeholder="e.g. Foundations of Data Science"
                            onChange={e => setECourseName(e.target.value)}
                          />
                        </div>
                      </div>
                    )}

                    <div style={{ display: 'flex', gap: '10px', flexShrink: 0 }}>
                      {mode === 'view' ? (
                        <button type="button" className="btn btn-primary btn-sm" onClick={startEdit}>
                          Edit Syllabus
                        </button>
                      ) : (
                        <button type="button" className="btn btn-secondary btn-sm" onClick={cancelEdit}>
                          Cancel
                        </button>
                      )}
                    </div>
                  </div>

                  {/* 5-Step Unit Stepper */}
                  <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, minmax(0, 1fr))', gap: '8px' }} role="tablist" aria-label="Syllabus units">
                    {[0, 1, 2, 3, 4].map(idx => {
                      const u = currentUnits[idx] || { unitNumber: idx + 1, unitTitle: '', content: '' };
                      const isCurrent = activeStep === idx;
                      const isFilled = Boolean(u.unitTitle?.trim() && u.content?.trim());
                      return (
                        <button
                          key={idx}
                          type="button"
                          role="tab"
                          aria-selected={isCurrent}
                          onClick={() => setActiveStep(idx)}
                          style={{
                            padding: '12px 10px',
                            borderRadius: '14px',
                            border: `1.5px solid ${isCurrent ? 'var(--primary)' : 'var(--border)'}`,
                            background: isCurrent ? 'var(--tint)' : 'var(--canvas)',
                            color: isCurrent ? 'var(--primary)' : 'var(--text)',
                            cursor: 'pointer',
                            textAlign: 'left',
                            transition: 'all 150ms ease',
                          }}
                        >
                          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '4px' }}>
                            <span style={{ fontFamily: 'var(--font-mono)', fontSize: '12px', fontWeight: 700 }}>
                              Unit {idx + 1}
                            </span>
                            {isFilled && (
                              <span style={{ width: 7, height: 7, borderRadius: '50%', background: 'var(--success)' }} title="Completed" />
                            )}
                          </div>
                          <div style={{
                            fontSize: '12px',
                            color: 'var(--text-muted)',
                            marginTop: '4px',
                            overflow: 'hidden',
                            textOverflow: 'ellipsis',
                            whiteSpace: 'nowrap',
                          }}>
                            {u.unitTitle || 'Untitled'}
                          </div>
                        </button>
                      );
                    })}
                  </div>

                  {validationError && (
                    <div className="nx-field-error" style={{ fontSize: '13px', padding: '10px 14px', borderRadius: '12px', background: 'var(--error-surface)', border: '1px solid var(--error-border)' }}>
                      {validationError}
                    </div>
                  )}

                  {/* Single Active Unit Editor / Viewer */}
                  <div className="nx-fade-in" key={`${mode}-${activeStep}`} style={{
                    background: 'var(--canvas)',
                    border: '1px solid var(--border)',
                    borderRadius: '16px',
                    padding: '22px',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '16px',
                  }}>
                    {mode === 'view' ? (
                      <>
                        <div>
                          <div style={{ fontSize: '11px', fontFamily: 'var(--font-mono)', textTransform: 'uppercase', letterSpacing: '0.06em', color: 'var(--text-muted)' }}>
                            Unit {activeStep + 1}
                          </div>
                          <h3 style={{ fontFamily: 'var(--font-serif)', fontSize: '21px', fontWeight: 600, color: 'var(--text)', margin: '4px 0 0' }}>
                            {activeUnit.unitTitle || 'No title set'}
                          </h3>
                        </div>
                        <div style={{
                          background: '#FFFFFF',
                          border: '1px solid var(--border)',
                          borderRadius: '12px',
                          padding: '16px 18px',
                          fontSize: '14px',
                          lineHeight: 1.7,
                          whiteSpace: 'pre-wrap',
                          wordBreak: 'break-word',
                          color: 'var(--text)',
                        }}>
                          {activeUnit.content || <span style={{ color: 'var(--text-muted)', fontStyle: 'italic' }}>No syllabus content defined for this unit.</span>}
                        </div>
                      </>
                    ) : (
                      <>
                        <div>
                          <label className="form-label" htmlFor="cb-unit-title">Unit {activeStep + 1} Title</label>
                          <input
                            id="cb-unit-title"
                            className="form-input"
                            value={activeUnit.unitTitle}
                            placeholder={`e.g. Unit ${activeStep + 1} — Algorithms & Problem Solving`}
                            onChange={e => updateUnit(activeStep, 'unitTitle', e.target.value)}
                          />
                        </div>
                        <div>
                          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '8px', gap: '8px', flexWrap: 'wrap' }}>
                            <label className="form-label" htmlFor="cb-unit-content" style={{ margin: 0 }}>
                              Syllabus Content &amp; Topics
                            </label>
                            <OcrButton onExtracted={text => updateUnit(activeStep, 'content', text)} />
                          </div>
                          <textarea
                            id="cb-unit-content"
                            className="form-input"
                            style={{ minHeight: '180px', lineHeight: 1.65 }}
                            placeholder="Paste syllabus topics or use OCR Extract..."
                            value={activeUnit.content}
                            onChange={e => updateUnit(activeStep, 'content', e.target.value)}
                          />
                        </div>
                      </>
                    )}

                    {/* Stepper Prev / Next */}
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', paddingTop: '8px' }}>
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        disabled={activeStep === 0}
                        onClick={() => setActiveStep(s => Math.max(0, s - 1))}
                      >
                        ← Previous Unit
                      </button>
                      <span style={{ fontSize: '12px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
                        Step {activeStep + 1} of 5
                      </span>
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        disabled={activeStep === 4}
                        onClick={() => setActiveStep(s => Math.min(4, s + 1))}
                      >
                        Next Unit →
                      </button>
                    </div>
                  </div>
                </section>

                {/* Course Allocation Panel (Admin & HOD) */}
                {mode === 'view' && detail && canAllocate && (
                  <section className="card" style={{ padding: '24px', display: 'flex', flexDirection: 'column', gap: '18px' }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '14px', flexWrap: 'wrap' }}>
                      <div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
                          <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px', fontWeight: 600, color: 'var(--text)' }}>
                            Course Allocations
                          </h3>
                          <span style={{
                            padding: '3px 10px',
                            borderRadius: '9999px',
                            background: allocations.length > 0 ? 'var(--tint)' : 'var(--canvas)',
                            border: '1px solid var(--border)',
                            fontSize: '12px',
                            fontWeight: 600,
                            color: allocations.length > 0 ? 'var(--primary)' : 'var(--text-muted)',
                          }}>
                            {allocLoading ? 'Loading…' : `${allocations.length} active`}
                          </span>
                        </div>
                        <p style={{ margin: '4px 0 0', fontSize: '13.5px', color: 'var(--text-muted)' }}>
                          Assign faculty members teaching <strong style={{ color: 'var(--text)', fontWeight: 600 }}>{detail.courseId}</strong> for {semesterLabel}.
                        </p>
                      </div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                        <span style={{ fontSize: '12px', fontWeight: 600, color: 'var(--text-muted)' }}>Semester</span>
                        <div style={{ position: 'relative', display: 'inline-flex', alignItems: 'center' }}>
                          <select
                            className="form-input"
                            aria-label="Semester"
                            value={semesterLabel}
                            onChange={(e) => {
                              const nextSem = e.target.value;
                              setSemesterLabel(nextSem);
                              setSelectedFacultyIds([]);
                            }}
                            style={{
                              width: 'auto',
                              minWidth: '162px',
                              height: 'auto',
                              padding: '8px 36px 8px 14px',
                              fontSize: '13.5px',
                              fontWeight: 600,
                              lineHeight: 1.35,
                              borderRadius: '10px',
                              appearance: 'none',
                              WebkitAppearance: 'none',
                              cursor: 'pointer',
                            }}
                          >
                            <option value="2026-27 ODD">2026-27 ODD</option>
                            <option value="2026-27 EVEN">2026-27 EVEN</option>
                            <option value="2027-28 ODD">2027-28 ODD</option>
                            <option value="2027-28 EVEN">2027-28 EVEN</option>
                          </select>
                          <svg
                            width="14"
                            height="14"
                            viewBox="0 0 24 24"
                            fill="none"
                            stroke="var(--text-muted)"
                            strokeWidth="2.2"
                            strokeLinecap="round"
                            strokeLinejoin="round"
                            style={{ position: 'absolute', right: '12px', pointerEvents: 'none' }}
                          >
                            <polyline points="6 9 12 15 18 9" />
                          </svg>
                        </div>
                      </div>
                    </div>

                    {/* Assigned Faculty Strip */}
                    <div style={{
                      background: 'var(--canvas)',
                      border: '1px solid var(--border)',
                      borderRadius: '14px',
                      padding: '14px 16px',
                      display: 'flex',
                      flexDirection: 'column',
                      gap: '10px',
                    }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                        <span style={{ fontSize: '11.5px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.06em', color: 'var(--text-muted)' }}>
                          Assigned Faculty
                        </span>
                      </div>

                      {allocLoading ? (
                        <div style={{ fontSize: '13px', color: 'var(--text-muted)', padding: '6px 0' }}>
                          Loading current assignments…
                        </div>
                      ) : allocations.length === 0 ? (
                        <div style={{ fontSize: '13.5px', color: 'var(--text-muted)', padding: '4px 0' }}>
                          No faculty assigned to {detail.courseId} yet. Select faculty members below to assign them.
                        </div>
                      ) : (
                        <div style={{
                          display: 'grid',
                          gridTemplateColumns: 'repeat(auto-fill, minmax(245px, 1fr))',
                          gap: '10px',
                        }}>
                          {allocations.map((a) => {
                            const name = a.facultyName || a.facultyId || 'Faculty';
                            const initial = name.replace(/^(Dr\.?|Mr\.?|Mrs\.?|Ms\.?)\s*/i, '').charAt(0).toUpperCase() || name.charAt(0).toUpperCase();
                            const deptInfo = facultyDeptById[String(a.facultyId || '').toUpperCase()];
                            const deptLabel = deptInfo?.label || a.departmentCode;
                            return (
                              <div
                                key={a.id}
                                style={{
                                  display: 'flex',
                                  alignItems: 'center',
                                  justifyContent: 'space-between',
                                  gap: '10px',
                                  padding: '10px 12px',
                                  borderRadius: '12px',
                                  background: 'var(--surface)',
                                  border: '1px solid var(--border)',
                                  boxShadow: 'var(--shadow-1)',
                                }}
                              >
                                <div style={{ display: 'flex', alignItems: 'center', gap: '10px', minWidth: 0 }}>
                                  <div style={{
                                    width: '32px',
                                    height: '32px',
                                    borderRadius: '9999px',
                                    background: 'var(--tint)',
                                    border: '1px solid var(--border)',
                                    color: 'var(--primary)',
                                    display: 'flex',
                                    alignItems: 'center',
                                    justifyContent: 'center',
                                    fontFamily: 'var(--font-serif)',
                                    fontSize: '13px',
                                    fontWeight: 700,
                                    flexShrink: 0,
                                  }}>
                                    {initial}
                                  </div>
                                  <div style={{ minWidth: 0 }}>
                                    <div style={{ fontSize: '13.5px', fontWeight: 600, color: 'var(--text)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                                      {name}
                                    </div>
                                    <div style={{ display: 'flex', alignItems: 'center', gap: '6px', marginTop: '2px', flexWrap: 'wrap' }}>
                                      {a.facultyId && (
                                        <span style={{ fontSize: '11px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
                                          {a.facultyId}
                                        </span>
                                      )}
                                      {deptLabel && (
                                        <span
                                          title={deptInfo?.fullName || deptLabel}
                                          style={{ fontSize: '10.5px', fontWeight: 600, padding: '1px 6px', borderRadius: '9999px', background: 'var(--tint)', color: 'var(--primary)' }}
                                        >
                                          {deptLabel}
                                        </span>
                                      )}
                                      <span style={{ fontSize: '10.5px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
                                        {a.semester}
                                      </span>
                                    </div>
                                  </div>
                                </div>
                                <button
                                  type="button"
                                  title="Remove allocation"
                                  aria-label={`Remove ${name}`}
                                  onClick={() => handleRemoveAllocation(a.id)}
                                  style={{
                                    width: '26px',
                                    height: '26px',
                                    borderRadius: '9999px',
                                    background: 'var(--error-surface)',
                                    border: '1px solid var(--error-border)',
                                    color: 'var(--danger)',
                                    cursor: 'pointer',
                                    display: 'inline-flex',
                                    alignItems: 'center',
                                    justifyContent: 'center',
                                    fontSize: '15px',
                                    fontWeight: 700,
                                    lineHeight: 1,
                                    flexShrink: 0,
                                  }}
                                >
                                  ×
                                </button>
                              </div>
                            );
                          })}
                        </div>
                      )}
                    </div>

                    {/* Assign Faculty Picker */}
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
                        <span style={{ fontSize: '12px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.06em', color: 'var(--text-muted)' }}>
                          Assign Faculty · {semesterLabel}
                        </span>
                        <div style={{ position: 'relative', flex: '1 1 240px', maxWidth: '320px' }}>
                          <svg
                            width="14"
                            height="14"
                            viewBox="0 0 24 24"
                            fill="none"
                            stroke="var(--text-muted)"
                            strokeWidth="2"
                            strokeLinecap="round"
                            strokeLinejoin="round"
                            style={{ position: 'absolute', left: '12px', top: '50%', transform: 'translateY(-50%)', pointerEvents: 'none' }}
                          >
                            <circle cx="11" cy="11" r="8" />
                            <line x1="21" y1="21" x2="16.65" y2="16.65" />
                          </svg>
                          <input
                            type="text"
                            className="form-input"
                            placeholder="Search name, ID, or department…"
                            value={facultySearch}
                            onChange={(e) => setFacultySearch(e.target.value)}
                            style={{
                              padding: facultySearch ? '8px 30px 8px 34px' : '8px 12px 8px 34px',
                              height: 'auto',
                              lineHeight: 1.35,
                              fontSize: '13px',
                              borderRadius: '10px',
                            }}
                          />
                          {facultySearch && (
                            <button
                              type="button"
                              aria-label="Clear faculty search"
                              onClick={() => setFacultySearch('')}
                              style={{
                                position: 'absolute',
                                right: '8px',
                                top: '50%',
                                transform: 'translateY(-50%)',
                                border: 'none',
                                background: 'none',
                                color: 'var(--text-muted)',
                                cursor: 'pointer',
                                fontSize: '15px',
                                lineHeight: 1,
                                padding: '2px 4px',
                              }}
                            >
                              ×
                            </button>
                          )}
                        </div>
                      </div>

                      {/* Department Filter Chips (shown when multiple departments exist) */}
                      {facultyDepartments.length > 1 && (
                        <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', alignItems: 'center' }}>
                          <button
                            type="button"
                            className={`nx-filter-chip${facultyDeptFilter === 'ALL' ? ' active' : ''}`}
                            onClick={() => setFacultyDeptFilter('ALL')}
                            style={{ padding: '4px 12px', fontSize: '12px' }}
                          >
                            All ({allFaculty.length})
                          </button>
                          {facultyDepartments.map((dept) => (
                            <button
                              key={dept.code}
                              type="button"
                              title={`${dept.fullName} (${dept.code})`}
                              className={`nx-filter-chip${facultyDeptFilter === dept.code ? ' active' : ''}`}
                              onClick={() => setFacultyDeptFilter(dept.code)}
                              style={{ padding: '4px 12px', fontSize: '12px' }}
                            >
                              {dept.label} ({dept.count})
                            </button>
                          ))}
                        </div>
                      )}

                      {/* Faculty Card Grid */}
                      <div style={{
                        maxHeight: '264px',
                        overflowY: 'auto',
                        display: 'grid',
                        gridTemplateColumns: 'repeat(auto-fill, minmax(255px, 1fr))',
                        gap: '8px',
                        background: 'var(--canvas)',
                        border: '1px solid var(--border)',
                        borderRadius: '14px',
                        padding: '12px',
                      }}>
                        {filteredFaculty.length === 0 ? (
                          <div style={{ gridColumn: '1 / -1', textAlign: 'center', padding: '24px 12px', fontSize: '13px', color: 'var(--text-muted)' }}>
                            {allFaculty.length === 0
                              ? 'No active faculty profiles found.'
                              : 'No faculty match the current search or department filter.'}
                          </div>
                        ) : (
                          filteredFaculty.map((f) => {
                            const fId = f.facultyId;
                            const alreadyAssigned = assignedInSemesterSet.has(String(fId || '').toUpperCase());
                            const checked = selectedFacultyIds.includes(fId);
                            const deptCode = f.department?.departmentCode;
                            const deptLabel = formatDeptShort(f.department);
                            const deptFull = f.department?.departmentName || deptCode;
                            return (
                              <button
                                key={fId}
                                type="button"
                                disabled={alreadyAssigned}
                                onClick={() => setSelectedFacultyIds((prev) =>
                                  checked ? prev.filter((id) => id !== fId) : [...prev, fId]
                                )}
                                style={{
                                  display: 'flex',
                                  alignItems: 'center',
                                  gap: '10px',
                                  padding: '10px 12px',
                                  borderRadius: '12px',
                                  border: `1.5px solid ${alreadyAssigned ? 'var(--border)' : checked ? 'var(--primary)' : 'var(--border)'}`,
                                  background: alreadyAssigned ? 'var(--surface-subtle)' : checked ? 'var(--tint)' : 'var(--surface)',
                                  opacity: alreadyAssigned ? 0.65 : 1,
                                  cursor: alreadyAssigned ? 'default' : 'pointer',
                                  textAlign: 'left',
                                  transition: 'border-color 140ms ease, background 140ms ease',
                                  minWidth: 0,
                                }}
                              >
                                <span
                                  aria-hidden="true"
                                  style={{
                                    width: '18px',
                                    height: '18px',
                                    borderRadius: '6px',
                                    border: `1.5px solid ${alreadyAssigned ? 'var(--success)' : checked ? 'var(--primary)' : 'var(--border-strong)'}`,
                                    background: alreadyAssigned ? 'var(--success)' : checked ? 'var(--primary)' : '#FFFFFF',
                                    color: '#FFFFFF',
                                    display: 'inline-flex',
                                    alignItems: 'center',
                                    justifyContent: 'center',
                                    flexShrink: 0,
                                  }}
                                >
                                  {(checked || alreadyAssigned) && (
                                    <svg width="11" height="11" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round">
                                      <polyline points="20 6 9 17 4 12" />
                                    </svg>
                                  )}
                                </span>
                                <div style={{ minWidth: 0, flex: 1 }}>
                                  <div style={{
                                    fontSize: '13.5px',
                                    fontWeight: checked ? 600 : 500,
                                    color: 'var(--text)',
                                    overflow: 'hidden',
                                    textOverflow: 'ellipsis',
                                    whiteSpace: 'nowrap',
                                  }}>
                                    {f.fullName}
                                  </div>
                                  <div style={{ display: 'flex', alignItems: 'center', gap: '6px', marginTop: '2px', flexWrap: 'wrap' }}>
                                    <span style={{ fontSize: '11.5px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
                                      {fId}
                                    </span>
                                    {(deptLabel || deptCode) && (
                                      <span
                                        title={deptFull}
                                        style={{
                                          fontSize: '10.5px',
                                          fontWeight: 600,
                                          padding: '1px 6px',
                                          borderRadius: '9999px',
                                          background: checked ? '#FFFFFF' : 'var(--canvas)',
                                          border: '1px solid var(--border)',
                                          color: 'var(--text-muted)',
                                        }}
                                      >
                                        {deptLabel || deptCode}
                                      </span>
                                    )}
                                    {alreadyAssigned && (
                                      <span style={{ fontSize: '10.5px', fontWeight: 600, color: 'var(--success)' }}>
                                        Assigned
                                      </span>
                                    )}
                                  </div>
                                </div>
                              </button>
                            );
                          })
                        )}
                      </div>

                      {/* Selection Footer */}
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', fontSize: '12.5px', color: 'var(--text-muted)' }}>
                          <span>
                            Showing {filteredFaculty.length} of {allFaculty.length}
                          </span>
                          {selectedFacultyIds.length > 0 && (
                            <>
                              <span>·</span>
                              <span style={{ color: 'var(--primary)', fontWeight: 600 }}>
                                {selectedFacultyIds.length} selected
                              </span>
                              <button
                                type="button"
                                onClick={() => setSelectedFacultyIds([])}
                                style={{
                                  background: 'none',
                                  border: 'none',
                                  padding: 0,
                                  color: 'var(--text-muted)',
                                  textDecoration: 'underline',
                                  fontSize: '12.5px',
                                  cursor: 'pointer',
                                }}
                              >
                                Clear
                              </button>
                            </>
                          )}
                        </div>
                        <button
                          type="button"
                          className="btn btn-primary btn-sm"
                          disabled={allocSaving || selectedFacultyIds.length === 0}
                          onClick={handleAssignFaculty}
                        >
                          {allocSaving ? 'Assigning…' : `Assign Selected (${selectedFacultyIds.length})`}
                        </button>
                      </div>
                    </div>
                  </section>
                )}

                {/* Historical Papers Archive for selected course */}
                {mode === 'view' && detail && (
                  <HistoricalPapersArchive
                    course={detail}
                    currentUser={currentUser}
                    onReadinessChanged={fetchReadinessAll}
                  />
                )}
              </>
            )}
          </div>
        </div>
      )}

      <StickySaveBar
        visible={isDirty}
        message={mode === 'create' ? 'New course draft not saved yet' : `Unsaved syllabus changes for ${eCourseId}`}
        saving={isSubmitting}
        saveLabel={mode === 'create' ? 'Create Course' : 'Save Syllabus'}
        onSave={handleSave}
        onDiscard={cancelEdit}
      />

      <style>{`
        @media (max-width: 960px) {
          .nx-curr-grid { grid-template-columns: 1fr !important; }
        }
      `}</style>
    </div>
  );
};

export default CourseBuilder;
