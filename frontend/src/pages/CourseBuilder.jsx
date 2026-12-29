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

function blankUnits() {
  return [1, 2, 3, 4, 5].map(n => ({ unitNumber: n, unitTitle: '', content: '' }));
}

const CourseBuilder = ({ currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const [courses, setCourses] = useState([]);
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

  const fetchCourses = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await fetch('http://localhost:8080/api/courses/all');
      if (!res.ok) throw new Error('Unable to load curriculum courses.');
      const data = await res.json();
      const list = currentUser?.college
        ? data.filter(c => c.college?.collegeCode === currentUser.college.collegeCode)
        : data;
      setCourses(list);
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
                        <div style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
                          <span style={{ fontFamily: 'var(--font-mono)', fontSize: '12px', fontWeight: 600, color: 'var(--primary)' }}>
                            {c.courseId}
                          </span>
                          {activeUploadIds.has(c.courseId) && (
                            <span className="badge badge-blue" style={{ fontSize: '10px', padding: '1px 6px' }}>
                              {getUploadState(c.courseId).isProcessing
                                ? `Uploading ${getUploadState(c.courseId).percent || 0}%`
                                : 'Confirm'}
                            </span>
                          )}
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

                {/* Historical Papers Archive for selected course */}
                {mode === 'view' && detail && (
                  <HistoricalPapersArchive course={detail} currentUser={currentUser} />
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
