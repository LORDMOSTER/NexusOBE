import React, { useState, useEffect } from 'react';
import { useToast, useConfirm } from '../components/Notifications';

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
    <label className="btn btn-secondary btn-sm" style={{ cursor: 'pointer' }}>
      {loading ? 'Extracting…' : '📷 OCR Upload'}
      <input type="file" accept="image/*" style={{ display: 'none' }} onChange={handleFile} disabled={loading} />
    </label>
  );
};

/* ─────────────────────── UNIT ROW (view/edit) ─────────────────────── */
const UnitRow = ({ unit, index, editing, onChange }) => {
  const [open, setOpen] = useState(index === 0);

  return (
    <div style={{ border: '1px solid var(--border)', borderRadius: 'var(--radius-md)', overflow: 'hidden' }}>
      {/* Header */}
      <button
        onClick={() => setOpen(o => !o)}
        style={{
          width: '100%', padding: '12px 16px',
          display: 'flex', justifyContent: 'space-between', alignItems: 'center',
          background: open ? 'var(--accent-light)' : 'var(--surface)',
          border: 'none', cursor: 'pointer',
          borderBottom: open ? '1px solid var(--border)' : 'none',
          transition: 'background 0.15s',
          fontFamily: 'inherit',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
          <div style={{
            width: 24, height: 24, borderRadius: '6px',
            background: open ? 'var(--accent)' : 'var(--border)',
            color: open ? '#fff' : 'var(--text-secondary)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            fontSize: '11px', fontWeight: '700', flexShrink: 0,
          }}>
            {unit.unitNumber}
          </div>
          <span style={{ fontWeight: '600', fontSize: '13px', color: open ? 'var(--accent)' : 'var(--text-primary)', textAlign: 'left' }}>
            {unit.unitTitle || `Unit ${unit.unitNumber}`}
          </span>
        </div>
        <span style={{ color: 'var(--text-muted)', fontSize: '12px' }}>{open ? '▲' : '▼'}</span>
      </button>

      {/* Body */}
      {open && (
        <div style={{ padding: '16px', background: 'var(--surface)', display: 'flex', flexDirection: 'column', gap: '14px' }}>
          {editing ? (
            <>
              <div>
                <label className="form-label">Unit Title</label>
                <input className="form-input" value={unit.unitTitle} placeholder={`Unit ${unit.unitNumber} Title`}
                  onChange={e => onChange(index, 'unitTitle', e.target.value)} />
              </div>
              <div>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px' }}>
                  <label className="form-label" style={{ margin: 0 }}>Syllabus Content</label>
                  <OcrButton onExtracted={text => onChange(index, 'content', text)} />
                </div>
                <textarea className="form-input" style={{ minHeight: '140px' }}
                  placeholder="Paste or OCR-extract syllabus content…"
                  value={unit.content}
                  onChange={e => onChange(index, 'content', e.target.value)} />
              </div>
            </>
          ) : (
            <>
              {unit.unitTitle && (
                <div style={{ fontSize: '12px', color: 'var(--text-secondary)' }}>
                  <span className="form-label" style={{ display: 'inline', marginRight: 6 }}>Title:</span>
                  {unit.unitTitle}
                </div>
              )}
              <div style={{
                background: 'var(--bg)', border: '1px solid var(--border)',
                borderRadius: 'var(--radius-sm)', padding: '12px 14px',
                fontSize: '13px', color: 'var(--text-primary)', lineHeight: '1.7',
                whiteSpace: 'pre-wrap', wordBreak: 'break-word',
              }}>
                {unit.content || <span style={{ color: 'var(--text-muted)' }}>No content recorded.</span>}
              </div>
            </>
          )}
        </div>
      )}
    </div>
  );
};

/* ─────────────────────── MAIN COMPONENT ─────────────────────── */
const CourseBuilder = ({ currentUser }) => {
  const toast   = useToast();
  const confirm = useConfirm();
  const [courses, setCourses]         = useState([]);
  const [loading, setLoading]         = useState(true);
  const [selectedId, setSelectedId]   = useState(null);
  const [detail, setDetail]           = useState(null);
  const [detailLoading, setDL]        = useState(false);
  const [mode, setMode]               = useState('view');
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
    const ok = await confirm({ title: 'Delete Course', message: `Permanently delete Course “${id}”? This cannot be undone.` });
    if (!ok) return;
    try {
      const res = await fetch(`http://localhost:8080/api/courses/delete/${id}`, { method: 'DELETE' });
      if (res.ok) { if (selectedId === id) { setSelectedId(null); setDetail(null); setMode('view'); } fetchCourses(); toast('Course deleted.', 'success'); }
      else toast('Failed to delete course.', 'error');
    } catch { toast('Network error.', 'error'); }
  };

  /* ─ save (create or update) ─ */
  const handleSave = async () => {
    if (!eCourseId || !eCourseName) { toast('Course ID and Name are required.', 'warning'); return; }
    for (const u of eUnits) {
      if (!u.unitTitle || !u.content) { toast(`Unit ${u.unitNumber} needs both a title and content.`, 'warning'); return; }
    }
    setIsSubmitting(true);
    const payload = {
      courseId: eCourseId, courseName: eCourseName,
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

  /* ─────────────── RENDER ─────────────── */
  return (
    <div style={{ display: 'flex', gap: '20px', height: 'calc(100vh - 56px - 48px)', overflow: 'hidden' }}>

      {/* ── LEFT: Course List ── */}
      <div className="card" style={{ width: '300px', flexShrink: 0, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
        <div style={{ padding: '16px 16px 12px', borderBottom: '1px solid var(--border)', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div>
            <h2 style={{ fontSize: '14px', fontWeight: '700', color: 'var(--text-primary)', margin: 0 }}>Courses</h2>
            <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>{courses.length} courses</div>
          </div>
          <button className="btn btn-primary btn-sm" onClick={openCreate}>+ New</button>
        </div>

        <div style={{ flex: 1, overflowY: 'auto', padding: '8px' }}>
          {loading ? (
            <div style={{ padding: 24, textAlign: 'center', color: 'var(--text-muted)', fontSize: 13 }}>Loading…</div>
          ) : courses.length === 0 ? (
            <div style={{ padding: 24, textAlign: 'center', color: 'var(--text-muted)', fontSize: 13 }}>No courses yet.<br />Click + New to add one.</div>
          ) : courses.map(c => (
            <div
              key={c.courseId}
              onClick={() => selectCourse(c.courseId)}
              style={{
                padding: '10px 12px', borderRadius: 'var(--radius-sm)', cursor: 'pointer', marginBottom: 4,
                background: selectedId === c.courseId ? 'var(--accent-light)' : 'transparent',
                border: selectedId === c.courseId ? '1px solid var(--accent)' : '1px solid transparent',
                transition: 'all 0.15s',
                display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8,
              }}
            >
              <div style={{ overflow: 'hidden' }}>
                <div style={{ fontSize: '13px', fontWeight: '600', color: selectedId === c.courseId ? 'var(--accent)' : 'var(--text-primary)', fontVariantNumeric: 'tabular-nums' }}>
                  {c.courseId}
                </div>
                <div style={{ fontSize: '11px', color: 'var(--text-muted)', marginTop: 2, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                  {c.courseName}
                </div>
              </div>
              <button className="btn btn-danger btn-sm" style={{ flexShrink: 0 }} onClick={e => deleteCourse(c.courseId, e)}>✕</button>
            </div>
          ))}
        </div>
      </div>

      {/* ── RIGHT: Detail / Editor ── */}
      <div style={{ flex: 1, overflow: 'hidden', display: 'flex', flexDirection: 'column', gap: '16px' }}>
        {mode === 'create' && (
          <CreateEditPane
            title="New Course"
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
          <div className="card" style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 12 }}>
            <div style={{ fontSize: 40 }}>📖</div>
            <div style={{ fontSize: '14px', fontWeight: '600', color: 'var(--text-primary)' }}>Select a course</div>
            <div style={{ fontSize: '13px', color: 'var(--text-muted)' }}>Click a course on the left to view its syllabus, or create a new one.</div>
          </div>
        )}

        {mode === 'view' && detailLoading && (
          <div className="card" style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--text-muted)', fontSize: 13 }}>
            Loading syllabus…
          </div>
        )}

        {mode === 'view' && detail && !detailLoading && (
          <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '16px' }}>
            {/* Course header */}
            <div className="card" style={{ padding: '20px 24px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexShrink: 0 }}>
              <div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 4 }}>
                  <span className="badge badge-blue">{detail.courseId}</span>
                  {detail.college?.collegeName && (
                    <span className="badge badge-gray">{detail.college.collegeName}</span>
                  )}
                </div>
                <h2 style={{ fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)', margin: 0 }}>{detail.courseName}</h2>
                <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: 4 }}>
                  {detail.syllabusUnits?.length || 0} units • Click a unit below to expand its content
                </div>
              </div>
              <button className="btn btn-secondary" onClick={startEdit}>✏️ Edit</button>
            </div>

            {/* Units */}
            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px', flexShrink: 0 }}>
              {(detail.syllabusUnits || []).map((unit, idx) => (
                <UnitRow key={unit.id || idx} unit={unit} index={idx} editing={false} onChange={() => {}} />
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

/* ─────────────────────── CREATE / EDIT PANE ─────────────────────── */
const CreateEditPane = ({ title, courseId, setCourseId, courseName, setCourseName, units, updateUnit, isSubmitting, onSave, onCancel, lockId }) => (
  <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '16px' }}>
    <div className="card" style={{ padding: '20px 24px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexShrink: 0 }}>
      <h2 style={{ fontSize: '16px', fontWeight: '700', color: 'var(--text-primary)', margin: 0 }}>{title}</h2>
      <div style={{ display: 'flex', gap: 10 }}>
        <button className="btn btn-secondary" onClick={onCancel}>Cancel</button>
        <button className="btn btn-success" onClick={onSave} disabled={isSubmitting}>
          {isSubmitting ? 'Saving…' : 'Save Course'}
        </button>
      </div>
    </div>

    <div className="card" style={{ padding: '20px 24px', display: 'flex', gap: '16px', flexShrink: 0 }}>
      <div style={{ flex: '0 0 160px' }}>
        <label className="form-label">Course ID</label>
        <input className="form-input" value={courseId} onChange={e => setCourseId(e.target.value)}
          placeholder="e.g. GE3151" disabled={lockId} style={lockId ? { opacity: 0.5, cursor: 'not-allowed' } : {}} />
      </div>
      <div style={{ flex: 1 }}>
        <label className="form-label">Course Name</label>
        <input className="form-input" value={courseName} onChange={e => setCourseName(e.target.value)}
          placeholder="e.g. Problem Solving and Python Programming" />
      </div>
    </div>

    <div className="card" style={{ padding: '20px 24px', flexShrink: 0 }}>
      <div style={{ fontSize: '13px', fontWeight: '600', color: 'var(--text-primary)', marginBottom: 14 }}>
        Syllabus — 5 Units Required
      </div>
      <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
        {units.map((unit, idx) => (
          <UnitRow key={idx} unit={unit} index={idx} editing={true} onChange={updateUnit} />
        ))}
      </div>
    </div>
  </div>
);

export default CourseBuilder;
