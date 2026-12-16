import React, { useState, useEffect } from 'react';
import { useToast, useConfirm } from '../components/Notifications';
import HistoricalPapersArchive from '../components/HistoricalPapersArchive';

/* ─────────────────────── OCR UPLOAD BUTTON ─────────────────────── */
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
      if (res.ok) { onExtracted(await res.text()); toast('OCR extraction complete.', 'success'); }
      else toast('OCR failed: ' + await res.text(), 'error');
    } catch { toast('Cannot reach OCR service.', 'error'); }
    finally { setLoading(false); e.target.value = ''; }
  };
  return (
    <label className="btn btn-secondary btn-sm" style={{ cursor: 'pointer', gap: '6px' }}>
      {loading ? (
        <>
          <span style={{ display: 'inline-block', width: '12px', height: '12px', border: '2px solid var(--primary-200)', borderTopColor: 'var(--primary-600)', borderRadius: '50%', animation: 'aurora-spin 0.8s linear infinite' }}></span>
          Extracting…
        </>
      ) : (
        <>
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
            <path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z"></path>
            <circle cx="12" cy="13" r="4"></circle>
          </svg>
          OCR Extract
        </>
      )}
      <input type="file" accept="image/*" style={{ display: 'none' }} onChange={handleFile} disabled={loading} />
    </label>
  );
};

/* ─────────────────────── UNIT ROW (view/edit) ─────────────────────── */
const UnitRow = ({ unit, index, editing, onChange }) => {
  const [open, setOpen] = useState(index === 0);

  return (
    <div style={{ border: '1px solid var(--border-default)', borderRadius: 'var(--radius-md)', overflow: 'hidden', background: 'var(--surface-card)', transition: 'border-color var(--transition-base)' }}>
      {/* Header */}
      <button
        type="button"
        onClick={() => setOpen(o => !o)}
        style={{
          width: '100%', padding: '14px 18px',
          display: 'flex', justifyContent: 'space-between', alignItems: 'center',
          background: open ? 'var(--primary-50)' : 'var(--surface-card)',
          border: 'none', cursor: 'pointer',
          borderBottom: open ? '1px solid var(--border-default)' : 'none',
          transition: 'background var(--transition-base)',
          fontFamily: 'inherit',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '14px' }}>
          <div style={{
            width: 28, height: 28, borderRadius: 'var(--radius-sm)',
            background: open ? 'var(--primary-600)' : 'var(--neutral-100)',
            color: open ? '#ffffff' : 'var(--neutral-700)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            fontSize: '12px', fontWeight: '700', flexShrink: 0,
            fontFamily: 'var(--font-mono)'
          }}>
            U{unit.unitNumber}
          </div>
          <span style={{ fontWeight: '600', fontSize: '14px', color: open ? 'var(--primary-700)' : 'var(--text-primary)', textAlign: 'left' }}>
            {unit.unitTitle || `Unit ${unit.unitNumber} Title`}
          </span>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
          <span style={{ fontSize: '11px', fontWeight: '500', color: 'var(--text-muted)' }}>
            {unit.content ? `${unit.content.length} chars` : 'Empty'}
          </span>
          <span style={{ color: 'var(--neutral-400)', fontSize: '12px' }}>{open ? '▲' : '▼'}</span>
        </div>
      </button>

      {/* Body */}
      {open && (
        <div style={{ padding: '18px', background: 'var(--surface-card)', display: 'flex', flexDirection: 'column', gap: '14px' }}>
          {editing ? (
            <>
              <div>
                <label className="form-label">Unit Title</label>
                <input 
                  className="form-input" 
                  value={unit.unitTitle} 
                  placeholder={`e.g. Unit ${unit.unitNumber} — Algorithms & Problem Solving`}
                  onChange={e => onChange(index, 'unitTitle', e.target.value)} 
                />
              </div>
              <div>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px' }}>
                  <label className="form-label" style={{ margin: 0 }}>Syllabus Content & Topics</label>
                  <OcrButton onExtracted={text => onChange(index, 'content', text)} />
                </div>
                <textarea 
                  className="form-input" 
                  style={{ minHeight: '140px', lineHeight: '1.6', fontFamily: 'var(--font-body)' }}
                  placeholder="Paste syllabus topics, outcomes, and keywords or click OCR Upload to extract from textbook..."
                  value={unit.content}
                  onChange={e => onChange(index, 'content', e.target.value)} 
                />
              </div>
            </>
          ) : (
            <>
              {unit.unitTitle && (
                <div style={{ fontSize: '13px', color: 'var(--text-secondary)', display: 'flex', gap: '8px' }}>
                  <span style={{ fontWeight: '600', color: 'var(--neutral-700)' }}>Title:</span>
                  <span>{unit.unitTitle}</span>
                </div>
              )}
              <div style={{
                background: 'var(--neutral-50)', border: '1px solid var(--border-subtle)',
                borderRadius: 'var(--radius-sm)', padding: '14px 16px',
                fontSize: '13px', color: 'var(--text-primary)', lineHeight: '1.7',
                whiteSpace: 'pre-wrap', wordBreak: 'break-word',
              }}>
                {unit.content || <span style={{ color: 'var(--text-muted)', fontStyle: 'italic' }}>No syllabus content defined for this unit.</span>}
              </div>
            </>
          )}
        </div>
      )}
    </div>
  );
};

/* ─────────────────────── MAIN COURSE BUILDER ─────────────────────── */
const CourseBuilder = ({ currentUser }) => {
  const toast   = useToast();
  const confirm = useConfirm();

  const [courses, setCourses]         = useState([]);
  const [courseSearch, setCourseSearch] = useState('');
  const [loading, setLoading]         = useState(true);
  const [selectedId, setSelectedId]   = useState(null);
  const [detail, setDetail]           = useState(null);
  const [detailLoading, setDL]        = useState(false);
  const [mode, setMode]               = useState('view'); // 'view' | 'edit' | 'create'
  const [isSubmitting, setIsSubmitting] = useState(false);

  const [eCourseId,   setECourseId]   = useState('');
  const [eCourseName, setECourseName] = useState('');
  const [eUnits,      setEUnits]      = useState(blankUnits());

  function blankUnits() {
    return [1,2,3,4,5].map(n => ({ unitNumber: n, unitTitle: '', content: '', inputMode: 'manual', loadingOcr: false }));
  }

  /* ─ fetch course list ─ */
  const fetchCourses = async () => {
    try {
      const res  = await fetch('http://localhost:8080/api/courses/all');
      const data = await res.json();
      const list = currentUser?.college
        ? data.filter(c => c.college?.collegeCode === currentUser.college.collegeCode)
        : data;
      setCourses(list);
    } catch (e) { console.error(e); }
    finally { setLoading(false); }
  };

  useEffect(() => { fetchCourses(); }, [currentUser]);

  /* ─ select course → view mode ─ */
  const selectCourse = async (id) => {
    if (id === selectedId && mode === 'view') return;
    setSelectedId(id);
    setMode('view');
    setDL(true);
    setDetail(null);
    try {
      const res  = await fetch(`http://localhost:8080/api/courses/${id}`);
      const data = await res.json();
      const sorted = (data.syllabusUnits || []).sort((a,b) => a.unitNumber - b.unitNumber);
      setDetail({ ...data, syllabusUnits: sorted });
    } catch (e) { console.error(e); }
    finally { setDL(false); }
  };

  /* ─ enter edit mode ─ */
  const startEdit = () => {
    if (!detail) return;
    setECourseId(detail.courseId);
    setECourseName(detail.courseName);
    setEUnits((detail.syllabusUnits || blankUnits()).map(u => ({ ...u, inputMode: 'manual', loadingOcr: false })));
    setMode('edit');
  };

  /* ─ cancel edit → back to view ─ */
  const cancelEdit = () => setMode('view');

  /* ─ open create form ─ */
  const openCreate = () => {
    setSelectedId(null);
    setDetail(null);
    setECourseId(''); setECourseName(''); setEUnits(blankUnits());
    setMode('create');
  };

  /* ─ update single unit field ─ */
  const updateUnit = (idx, field, val) => {
    setEUnits(prev => { const u = [...prev]; u[idx] = { ...u[idx], [field]: val }; return u; });
  };

  /* ─ delete ─ */
  const deleteCourse = async (id, e) => {
    e.stopPropagation();
    const ok = await confirm({ title: 'Delete Course', message: `Permanently delete Course "${id}" and all associated syllabi? This action cannot be undone.` });
    if (!ok) return;
    try {
      const res = await fetch(`http://localhost:8080/api/courses/delete/${id}`, { method: 'DELETE' });
      if (res.ok) { 
        if (selectedId === id) { setSelectedId(null); setDetail(null); setMode('view'); } 
        fetchCourses(); 
        toast('Course deleted successfully.', 'success'); 
      }
      else toast('Failed to delete course.', 'error');
    } catch { toast('Network error.', 'error'); }
  };

  /* ─ save (create or update) ─ */
  const handleSave = async () => {
    if (!eCourseId.trim() || !eCourseName.trim()) { 
      toast('Course ID and Course Name are required.', 'warning'); 
      return; 
    }
    for (const u of eUnits) {
      if (!u.unitTitle || !u.content) { 
        toast(`Unit ${u.unitNumber} needs both a title and content.`, 'warning'); 
        return; 
      }
    }
    setIsSubmitting(true);
    const payload = {
      courseId: eCourseId.trim().toUpperCase(), 
      courseName: eCourseName.trim(),
      collegeCode: currentUser?.college?.collegeCode,
      units: eUnits.map(u => ({ unitNumber: u.unitNumber, unitTitle: u.unitTitle, content: u.content })),
    };
    const url    = mode === 'edit' ? `http://localhost:8080/api/courses/update/${eCourseId}` : `http://localhost:8080/api/courses/add`;
    const method = mode === 'edit' ? 'PUT' : 'POST';
    try {
      const res = await fetch(url, { method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) });
      if (res.ok) {
        toast(`Course ${mode === 'edit' ? 'updated' : 'created'} successfully!`, 'success');
        await fetchCourses();
        if (mode === 'create') { setSelectedId(null); setDetail(null); setMode('view'); }
        else { await selectCourse(eCourseId); }
      } else { toast('Error: ' + await res.text(), 'error'); }
    } catch { toast('Network error.', 'error'); }
    finally { setIsSubmitting(false); }
  };

  const filteredCourses = courses.filter(c => 
    (c.courseId || '').toLowerCase().includes(courseSearch.toLowerCase()) ||
    (c.courseName || '').toLowerCase().includes(courseSearch.toLowerCase())
  );

  /* ─────────────── RENDER ─────────────── */
  return (
    <div style={{ display: 'flex', gap: '20px', height: 'calc(100vh - 56px - 56px)', overflow: 'hidden' }}>

      {/* ── LEFT: Course List ── */}
      <div className="card" style={{ width: '320px', flexShrink: 0, display: 'flex', flexDirection: 'column', overflow: 'hidden', padding: 0 }}>
        {/* Header */}
        <div style={{ padding: '16px 18px', borderBottom: '1px solid var(--border-subtle)', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div>
            <h2 style={{ fontSize: '15px', fontWeight: '700', color: 'var(--text-primary)', margin: 0, fontFamily: 'var(--font-headline)' }}>
              Curriculum Courses
            </h2>
            <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px' }}>{courses.length} courses registered</div>
          </div>
          <button className="btn btn-primary btn-sm" onClick={openCreate}>+ New</button>
        </div>

        {/* Search */}
        <div style={{ padding: '10px 14px', borderBottom: '1px solid var(--border-subtle)', background: 'var(--neutral-50)' }}>
          <input 
            className="form-input" 
            placeholder="Search course code or name..." 
            style={{ height: '34px', fontSize: '12px' }}
            value={courseSearch}
            onChange={e => setCourseSearch(e.target.value)}
          />
        </div>

        {/* List items with clear divider lines */}
        <div style={{ flex: 1, overflowY: 'auto' }}>
          {loading ? (
            <div style={{ padding: 24, textAlign: 'center', color: 'var(--text-muted)', fontSize: 13 }}>Loading courses…</div>
          ) : filteredCourses.length === 0 ? (
            <div style={{ padding: 24, textAlign: 'center', color: 'var(--text-muted)', fontSize: 13 }}>
              {courseSearch ? 'No courses match filter.' : 'No courses yet.\nClick + New to create one.'}
            </div>
          ) : filteredCourses.map(c => {
            const isSelected = selectedId === c.courseId;
            return (
              <div
                key={c.courseId}
                onClick={() => selectCourse(c.courseId)}
                style={{
                  padding: '13px 16px', 
                  cursor: 'pointer', 
                  borderBottom: '1px solid var(--border-subtle)',
                  background: isSelected ? 'var(--primary-50)' : 'transparent',
                  borderLeft: isSelected ? '4px solid var(--primary-600)' : '4px solid transparent',
                  transition: 'background var(--transition-fast), border-color var(--transition-fast)',
                  display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10,
                }}
                onMouseEnter={e => {
                  if (!isSelected) e.currentTarget.style.background = 'var(--neutral-50)';
                }}
                onMouseLeave={e => {
                  if (!isSelected) e.currentTarget.style.background = 'transparent';
                }}
              >
                <div style={{ overflow: 'hidden', flex: 1 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                    <span className="badge badge-code" style={{ fontSize: '11px', fontWeight: '700', color: isSelected ? 'var(--primary-700)' : 'var(--neutral-800)' }}>
                      {c.courseId}
                    </span>
                    <span style={{ fontSize: '11px', color: 'var(--text-muted)' }}>
                      {c.syllabusUnits?.length || 5} Units
                    </span>
                  </div>
                  <div style={{ fontSize: '13px', color: 'var(--text-primary)', marginTop: 4, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', fontWeight: isSelected ? '600' : '500' }}>
                    {c.courseName}
                  </div>
                </div>
                <button 
                  className="btn btn-secondary btn-sm" 
                  title="Delete Course"
                  style={{ flexShrink: 0, padding: '4px 8px', fontSize: '11px', color: 'var(--error-text)' }} 
                  onClick={e => deleteCourse(c.courseId, e)}
                >
                  ✕
                </button>
              </div>
            );
          })}
        </div>
      </div>

      {/* ── RIGHT: Detail / Editor ── */}
      <div style={{ flex: 1, overflow: 'hidden', display: 'flex', flexDirection: 'column', gap: '16px' }}>
        {mode === 'create' && (
          <CreateEditPane
            title="Create New Course & Syllabus"
            courseId={eCourseId} setCourseId={setECourseId}
            courseName={eCourseName} setCourseName={setECourseName}
            units={eUnits} updateUnit={updateUnit}
            isSubmitting={isSubmitting}
            onSave={handleSave} onCancel={() => setMode('view')}
            lockId={false}
          />
        )}

        {mode === 'edit' && (
          <CreateEditPane
            title={`Edit Course — ${eCourseId}`}
            courseId={eCourseId} setCourseId={setECourseId}
            courseName={eCourseName} setCourseName={setECourseName}
            units={eUnits} updateUnit={updateUnit}
            isSubmitting={isSubmitting}
            onSave={handleSave} onCancel={cancelEdit}
            lockId={true}
          />
        )}

        {mode === 'view' && !selectedId && !detailLoading && (
          <div className="card" style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 16, padding: '40px' }}>
            <div style={{
              width: 64, height: 64, borderRadius: 'var(--radius-xl)',
              background: 'var(--primary-50)', color: 'var(--primary-600)',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              boxShadow: 'var(--shadow-1)'
            }}>
              <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
                <path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"></path>
                <path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"></path>
                <line x1="9" y1="8" x2="15" y2="8"></line>
                <line x1="9" y1="12" x2="15" y2="12"></line>
              </svg>
            </div>
            <div style={{ textAlign: 'center' }}>
              <div style={{ fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
                Select a Course to View Syllabus
              </div>
              <div style={{ fontSize: '13px', color: 'var(--text-muted)', marginTop: '4px', maxWidth: '360px' }}>
                Select any course on the left panel to inspect syllabus units, run OCR extractions, or create a new curriculum entry.
              </div>
            </div>
            <button className="btn btn-primary" onClick={openCreate} style={{ marginTop: '8px' }}>
              + Create New Course
            </button>
          </div>
        )}

        {mode === 'view' && detailLoading && (
          <div className="card" style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 12 }}>
            <div style={{ display: 'inline-block', width: '28px', height: '28px', border: '3px solid var(--primary-200)', borderTopColor: 'var(--primary-600)', borderRadius: '50%', animation: 'aurora-spin 0.8s linear infinite' }}></div>
            <div style={{ color: 'var(--text-muted)', fontSize: 13 }}>Loading course syllabus…</div>
          </div>
        )}

        {mode === 'view' && detail && !detailLoading && (
          <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '16px', paddingRight: '4px' }}>
            {/* Course header */}
            <div className="card" style={{ padding: '20px 24px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexShrink: 0 }}>
              <div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 6 }}>
                  <span className="badge badge-admin">{detail.courseId}</span>
                  {detail.college?.collegeName && (
                    <span className="badge badge-gray">{detail.college.collegeName}</span>
                  )}
                  <span className="badge badge-green">5 Units Active</span>
                </div>
                <h2 style={{ fontSize: '20px', fontWeight: '700', color: 'var(--text-primary)', margin: 0, fontFamily: 'var(--font-headline)' }}>
                  {detail.courseName}
                </h2>
                <div style={{ fontSize: '13px', color: 'var(--text-muted)', marginTop: 4 }}>
                  Curriculum master record • Expand any unit to review syllabus and Bloom's mappings
                </div>
              </div>
              <div style={{ display: 'flex', gap: '10px' }}>
                <button className="btn btn-secondary" onClick={startEdit}>
                  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                    <path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"></path>
                    <path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"></path>
                  </svg>
                  Edit Course
                </button>
              </div>
            </div>

            {/* Units */}
            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px', flexShrink: 0 }}>
              {(detail.syllabusUnits || []).map((unit, idx) => (
                <UnitRow key={unit.id || idx} unit={unit} index={idx} editing={false} onChange={() => {}} />
              ))}
            </div>

            {/* Historical Papers Archive */}
            <HistoricalPapersArchive course={detail} currentUser={currentUser} />
          </div>
        )}
      </div>
    </div>
  );
};

/* ─────────────────────── CREATE / EDIT PANE ─────────────────────── */
const CreateEditPane = ({ title, courseId, setCourseId, courseName, setCourseName, units, updateUnit, isSubmitting, onSave, onCancel, lockId }) => (
  <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '16px', paddingRight: '4px' }}>
    <div className="card" style={{ padding: '18px 24px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexShrink: 0 }}>
      <div>
        <h2 style={{ fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)', margin: 0, fontFamily: 'var(--font-headline)' }}>
          {title}
        </h2>
        <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px' }}>
          Define course metadata and specify syllabus content for all 5 units.
        </div>
      </div>
      <div style={{ display: 'flex', gap: 10 }}>
        <button type="button" className="btn btn-secondary" onClick={onCancel}>Cancel</button>
        <button type="button" className="btn btn-primary" onClick={onSave} disabled={isSubmitting}>
          {isSubmitting ? 'Saving…' : 'Save Course & Syllabus'}
        </button>
      </div>
    </div>

    <div className="card" style={{ padding: '20px 24px', display: 'flex', gap: '16px', flexShrink: 0, flexWrap: 'wrap' }}>
      <div style={{ flex: '0 0 180px' }}>
        <label className="form-label">Course ID *</label>
        <input 
          className="form-input" 
          value={courseId} 
          onChange={e => setCourseId(e.target.value.toUpperCase())}
          placeholder="e.g. CS3352" 
          disabled={lockId} 
          style={lockId ? { background: 'var(--neutral-100)', color: 'var(--neutral-600)', cursor: 'not-allowed' } : {}} 
        />
      </div>
      <div style={{ flex: 1, minWidth: '240px' }}>
        <label className="form-label">Course Name *</label>
        <input 
          className="form-input" 
          value={courseName} 
          onChange={e => setCourseName(e.target.value)}
          placeholder="e.g. Foundations of Data Science" 
        />
      </div>
    </div>

    <div className="card" style={{ padding: '20px 24px', flexShrink: 0 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16 }}>
        <div>
          <div style={{ fontSize: '15px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
            Syllabus Specification (Units 1 to 5)
          </div>
          <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px' }}>
            Provide topics and descriptions for each unit. Use OCR to scan textbook pages.
          </div>
        </div>
      </div>
      <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
        {units.map((unit, idx) => (
          <UnitRow key={idx} unit={unit} index={idx} editing={true} onChange={updateUnit} />
        ))}
      </div>
    </div>
  </div>
);

export default CourseBuilder;
