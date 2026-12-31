import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../../components/PageHeader';
import StatePanel from '../../components/StatePanel';
import { SkeletonList } from '../../components/Skeleton';
import { useToast, useConfirm } from '../../components/Notifications';
import DrawioModal from '../../components/exam/DrawioModal';

const FIGURE_TYPES = [
  'CIRCUIT',
  'GRAPH_PLOT',
  'FLOWCHART',
  'UML',
  'NETWORK',
  'DATA_STRUCTURE',
  'ENGINEERING_DRAWING',
  'OTHER',
];
const CO_OPTIONS = ['CO1', 'CO2', 'CO3', 'CO4', 'CO5'];
const K_OPTIONS = ['K1', 'K2', 'K3', 'K4', 'K5', 'K6'];
const ASK_OPTIONS = ['IDENTIFY', 'EXPLAIN', 'ANALYSE', 'CALCULATE', 'DESIGN'];

const FigureLibraryPage = ({ currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  const [courses, setCourses] = useState([]);
  const [courseId, setCourseId] = useState('');
  const [figures, setFigures] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [filterUnit, setFilterUnit] = useState('ALL');
  const [filterType, setFilterType] = useState('ALL');

  // Upload form modal
  const [uploadOpen, setUploadOpen] = useState(false);
  const [uploadFile, setUploadFile] = useState(null);
  const [uploadTitle, setUploadTitle] = useState('');
  const [uploadCaption, setUploadCaption] = useState('');
  const [uploadType, setUploadType] = useState('OTHER');
  const [uploadErr, setUploadErr] = useState('');
  const [uploading, setUploading] = useState(false);

  // Draw.io create / edit modal
  const [drawSetupOpen, setDrawSetupOpen] = useState(false);
  const [drawTitle, setDrawTitle] = useState('');
  const [drawCaption, setDrawCaption] = useState('');
  const [drawType, setDrawType] = useState('FLOWCHART');
  const [editingDrawFig, setEditingDrawFig] = useState(null);
  const [drawioOpen, setDrawioOpen] = useState(false);

  // Confirm Facts modal
  const [factsTarget, setFactsTarget] = useState(null);
  const [factsTitle, setFactsTitle] = useState('');
  const [factsCaption, setFactsCaption] = useState('');
  const [factsUnit, setFactsUnit] = useState('1');
  const [factsCos, setFactsCos] = useState([]);
  const [factsKs, setFactsKs] = useState([]);
  const [factsAsks, setFactsAsks] = useState([]);
  const [factsStructure, setFactsStructure] = useState('');
  const [factsLabels, setFactsLabels] = useState('');
  const [factsValues, setFactsValues] = useState([]);
  const [factsConfirmed, setFactsConfirmed] = useState(true);
  const [savingFacts, setSavingFacts] = useState(false);
  const [factsErr, setFactsErr] = useState('');

  useEffect(() => {
    fetch('http://localhost:8080/api/courses/all')
      .then((r) => (r.ok ? r.json() : []))
      .then((list) => {
        const collegeCode = currentUser?.college?.collegeCode;
        const filtered = Array.isArray(list)
          ? list.filter((c) => !collegeCode || c.college?.collegeCode === collegeCode)
          : [];
        setCourses(filtered);
        if (filtered.length > 0 && !courseId) {
          setCourseId(filtered[0].courseId);
        }
      })
      .catch(() => {});
  }, [currentUser]);

  const loadFigures = useCallback(async () => {
    if (!courseId) return;
    setLoading(true);
    setError('');
    try {
      const params = new URLSearchParams();
      if (filterUnit !== 'ALL') params.set('unit', filterUnit);
      if (filterType !== 'ALL') params.set('type', filterType);
      const res = await fetch(
        `http://localhost:8080/api/figures/course/${encodeURIComponent(courseId)}?${params.toString()}`,
        { headers: authHeaders }
      );
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.message || data.error || 'Could not load figures.');
      setFigures(Array.isArray(data.items) ? data.items : []);
    } catch (err) {
      setError(err.message || 'Network error loading figures.');
    } finally {
      setLoading(false);
    }
  }, [courseId, filterUnit, filterType, authHeaders]);

  useEffect(() => {
    loadFigures();
  }, [loadFigures]);

  const openFactsModal = (fig) => {
    setFactsTarget(fig);
    setFactsTitle(fig.title || '');
    setFactsCaption(fig.caption || '');
    setFactsUnit(fig.unit ? String(fig.unit) : '1');
    setFactsCos(Array.isArray(fig.coCodes) ? fig.coCodes : []);
    setFactsKs(Array.isArray(fig.kLevels) ? fig.kLevels : []);
    setFactsAsks(Array.isArray(fig.suggestedAsks) ? fig.suggestedAsks : []);
    setFactsStructure(fig.facts?.structure || '');
    setFactsLabels(Array.isArray(fig.facts?.labels) ? fig.facts.labels.join(', ') : '');
    setFactsValues(Array.isArray(fig.facts?.values) ? fig.facts.values : []);
    setFactsConfirmed(true);
    setFactsErr('');
  };

  const handleSaveFacts = async (e) => {
    e.preventDefault();
    if (!factsTarget) return;
    setFactsErr('');
    if (factsConfirmed && (!factsUnit || factsCos.length === 0 || factsKs.length === 0)) {
      setFactsErr('Select Unit, at least one CO, and at least one K level to mark facts confirmed & READY.');
      return;
    }
    setSavingFacts(true);
    try {
      const payload = {
        title: factsTitle.trim() || factsTarget.title,
        caption: factsCaption.trim(),
        unit: factsUnit ? Number(factsUnit) : null,
        coCodes: factsCos,
        kLevels: factsKs,
        suggestedAsks: factsAsks,
        factsConfirmed,
        facts: {
          structure: factsStructure.trim(),
          labels: factsLabels.split(',').map((s) => s.trim()).filter(Boolean),
          values: factsValues.filter((v) => v.name && v.name.trim()),
        },
      };
      const res = await fetch(`http://localhost:8080/api/figures/${factsTarget.id}/facts`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify(payload),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.message || data.error || 'Could not update facts.');
      toast?.('Saved figure facts.', 'success');
      setFactsTarget(null);
      loadFigures();
    } catch (err) {
      setFactsErr(err.message || 'Save failed.');
    } finally {
      setSavingFacts(false);
    }
  };

  const handleUploadNew = async (e) => {
    e.preventDefault();
    setUploadErr('');
    if (!uploadFile) {
      setUploadErr('Select a PNG, JPEG, WebP, or SVG image.');
      return;
    }
    if (!uploadTitle.trim() || !uploadCaption.trim()) {
      setUploadErr('Both title and caption are required.');
      return;
    }
    setUploading(true);
    try {
      const fd = new FormData();
      fd.append('file', uploadFile);
      fd.append('courseId', courseId);
      fd.append('title', uploadTitle.trim());
      fd.append('caption', uploadCaption.trim());
      fd.append('figureType', uploadType);
      const res = await fetch('http://localhost:8080/api/figures/upload', {
        method: 'POST',
        headers: authHeaders,
        body: fd,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.message || data.error || 'Upload failed.');
      toast?.(`Added "${data.title}" to Figure Library.`, 'success');
      setUploadOpen(false);
      setUploadFile(null);
      setUploadTitle('');
      setUploadCaption('');
      loadFigures();
    } catch (err) {
      setUploadErr(err.message || 'Upload failed.');
    } finally {
      setUploading(false);
    }
  };

  const handleEditDrawio = async (fig) => {
    try {
      const res = await fetch(`http://localhost:8080/api/figures/${fig.id}/drawio`, { headers: authHeaders });
      const data = res.ok ? await res.json() : fig;
      setEditingDrawFig({ ...fig, ...data });
      setDrawTitle(data.title || fig.title || '');
      setDrawCaption(data.caption || fig.caption || '');
      setDrawType(data.figureType || fig.figureType || 'FLOWCHART');
      setDrawioOpen(true);
    } catch {
      toast?.('Could not load diagram XML.', 'error');
    }
  };

  const handleToggleGeneratedVerified = async (fig, nextVal) => {
    try {
      const res = await fetch(`http://localhost:8080/api/figures/${fig.id}/verify`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ verified: nextVal }),
      });
      if (!res.ok) throw new Error('Could not update verification status.');
      toast?.(nextVal ? 'Diagram marked as checked by faculty.' : 'Verification cleared.', 'success');
      loadFigures();
    } catch (err) {
      toast?.(err.message || 'Verification update failed.', 'error');
    }
  };

  const handleDrawSaved = async ({ xml, pngBase64 }) => {
    setDrawioOpen(false);
    try {
      if (editingDrawFig) {
        const res = await fetch(`http://localhost:8080/api/figures/${editingDrawFig.id}/drawio`, {
          method: 'PUT',
          headers: { 'Content-Type': 'application/json', ...authHeaders },
          body: JSON.stringify({
            title: drawTitle.trim() || editingDrawFig.title,
            caption: drawCaption.trim(),
            figureType: drawType,
            pngBase64,
            drawioXml: xml,
          }),
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || data.error || 'Could not update diagram.');
        if (data.generated && data.editedAfterGeneration && !data.factsConfirmed) {
          toast?.('Diagram changed - recheck the facts before AI question generation.', 'warning');
        } else {
          toast?.(`Updated "${data.title}".`, 'success');
        }
      } else {
        const res = await fetch('http://localhost:8080/api/figures/drawio', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', ...authHeaders },
          body: JSON.stringify({
            courseId,
            title: drawTitle.trim() || 'Untitled Diagram',
            caption: drawCaption.trim() || drawTitle.trim(),
            figureType: drawType,
            pngBase64,
            drawioXml: xml,
          }),
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || data.error || 'Could not save diagram.');
        toast?.('Add facts so the AI can write questions from this diagram', 'info');
      }
      setEditingDrawFig(null);
      setDrawTitle('');
      setDrawCaption('');
      loadFigures();
    } catch (err) {
      toast?.(err.message || 'Could not save diagram.', 'error');
    }
  };

  const handleRetire = async (fig) => {
    const ok = await confirm?.({
      title: `Retire "${fig.title}"?`,
      message: 'This removes the figure from active course pickers (existing saved exam papers keep their copy).',
    });
    if (!ok) return;
    try {
      const res = await fetch(`http://localhost:8080/api/figures/${fig.id}`, {
        method: 'DELETE',
        headers: authHeaders,
      });
      if (!res.ok) {
        const d = await res.json().catch(() => ({}));
        throw new Error(d.message || d.error || 'Could not retire figure.');
      }
      toast?.('Figure retired.', 'info');
      loadFigures();
    } catch (err) {
      toast?.(err.message || 'Could not retire figure.', 'error');
    }
  };

  const toggleArr = (setter, val) => {
    setter((prev) => (prev.includes(val) ? prev.filter((x) => x !== val) : [...prev, val]));
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
      <PageHeader
        title="Course Figure Library"
        description="Upload images or draw diagrams offline with Draw.io, confirm verified facts for AI generation, and reuse across papers."
        actions={
          <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setUploadOpen(true)} disabled={!courseId}>
              Upload Image
            </button>
            <button
              type="button"
              className="btn btn-primary"
              disabled={!courseId}
              onClick={() => {
                setEditingDrawFig(null);
                setDrawTitle('');
                setDrawCaption('');
                setDrawSetupOpen(true);
              }}
            >
              Draw Diagram
            </button>
          </div>
        }
      />

      {/* Filter Bar */}
      <div className="card" style={{ padding: '16px 20px', display: 'flex', gap: '12px', flexWrap: 'wrap', alignItems: 'center' }}>
        <div style={{ flex: '1 1 260px' }}>
          <label className="form-label" htmlFor="nx-fl-course">Course</label>
          <select id="nx-fl-course" className="form-input" value={courseId} onChange={(e) => setCourseId(e.target.value)} style={{ padding: '8px 12px', height: 'auto' }}>
            {courses.map((c) => (
              <option key={c.courseId} value={c.courseId}>{c.courseId} — {c.courseName}</option>
            ))}
          </select>
        </div>
        <div style={{ width: '160px' }}>
          <label className="form-label" htmlFor="nx-fl-unit">Unit</label>
          <select id="nx-fl-unit" className="form-input" value={filterUnit} onChange={(e) => setFilterUnit(e.target.value)} style={{ padding: '8px 12px', height: 'auto' }}>
            <option value="ALL">All Units</option>
            {[1, 2, 3, 4, 5].map((u) => <option key={u} value={String(u)}>Unit {u}</option>)}
          </select>
        </div>
        <div style={{ width: '210px' }}>
          <label className="form-label" htmlFor="nx-fl-type">Type</label>
          <select id="nx-fl-type" className="form-input" value={filterType} onChange={(e) => setFilterType(e.target.value)} style={{ padding: '8px 12px', height: 'auto' }}>
            <option value="ALL">All Types</option>
            {FIGURE_TYPES.map((t) => <option key={t} value={t}>{t.replace(/_/g, ' ')}</option>)}
          </select>
        </div>
      </div>

      {/* Library Grid */}
      {loading ? (
        <div className="card" style={{ padding: '24px' }}><SkeletonList rows={4} rowHeight="90px" /></div>
      ) : error ? (
        <StatePanel tone="error" title="Could not load figures" description={error} actionLabel="Retry" onAction={loadFigures} />
      ) : figures.length === 0 ? (
        <StatePanel
          title="No figures yet - draw one or upload an image"
          description="Uploaded images and Draw.io diagrams appear here and can always be inserted manually into any question."
          actionLabel="Draw Diagram"
          onAction={() => { setEditingDrawFig(null); setDrawSetupOpen(true); }}
        />
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(310px, 1fr))', gap: '16px' }}>
          {figures.map((fig) => (
            <div key={fig.id} className="card" style={{ padding: '16px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
              <div style={{
                height: '160px',
                background: '#FFFFFF',
                border: '1px solid var(--border)',
                borderRadius: '12px',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                padding: '8px',
              }}>
                <img
                  src={`http://localhost:8080${fig.imageUrl}`}
                  alt={fig.title}
                  style={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain' }}
                />
              </div>

              <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '8px' }}>
                  <div style={{ fontSize: '15px', fontWeight: 700, color: 'var(--text)' }}>{fig.title}</div>
                  <span className={fig.status === 'READY' ? 'badge badge-green' : 'badge badge-amber'}>
                    {fig.status}
                  </span>
                </div>
                {fig.caption && (
                  <div style={{ fontSize: '12.5px', color: 'var(--text-muted)', fontStyle: 'italic' }}>
                    {fig.caption}
                  </div>
                )}
                <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', marginTop: '4px' }}>
                  <span className="badge badge-code">{fig.sourceType}</span>
                  <span className="badge badge-code">{String(fig.figureType || 'OTHER').replace(/_/g, ' ')}</span>
                  {fig.unit && <span className="badge badge-blue">Unit {fig.unit}</span>}
                  {fig.coCodes?.map((c) => <span key={c} className="badge badge-code">{c}</span>)}
                  {fig.kLevels?.map((k) => <span key={k} className="badge badge-code">{k}</span>)}
                  {fig.generated && !fig.verifiedByFaculty && (
                    <span className="badge badge-amber">Generated - verify before use</span>
                  )}
                </div>
                {fig.generated && fig.editedAfterGeneration && !fig.factsConfirmed && (
                  <div style={{ fontSize: '11.5px', fontWeight: 700, color: '#B42318', marginTop: '4px' }}>
                    Diagram changed - recheck the facts
                  </div>
                )}
                {!fig.factsConfirmed && !(fig.generated && fig.editedAfterGeneration) && (
                  <div style={{ fontSize: '11.5px', fontWeight: 600, color: '#6A4600', marginTop: '4px' }}>
                    Facts not confirmed - AI cannot use this yet
                  </div>
                )}
                {fig.generated && (
                  <label style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12px', fontWeight: 600, color: 'var(--text)', marginTop: '4px', cursor: 'pointer' }}>
                    <input
                      type="checkbox"
                      checked={Boolean(fig.verifiedByFaculty)}
                      onChange={(e) => handleToggleGeneratedVerified(fig, e.target.checked)}
                    />
                    <span>I checked this diagram</span>
                  </label>
                )}
              </div>

              <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', marginTop: 'auto', paddingTop: '8px', borderTop: '1px solid var(--border-subtle)' }}>
                <button type="button" className="btn btn-primary btn-sm" onClick={() => openFactsModal(fig)}>
                  {fig.factsConfirmed ? 'Edit Facts' : 'Confirm Facts'}
                </button>
                {(fig.sourceType === 'DRAWIO' || fig.generated) && fig.hasDrawioXml && (
                  <button type="button" className="btn btn-secondary btn-sm" onClick={() => handleEditDrawio(fig)}>
                    Open in editor
                  </button>
                )}
                <button type="button" className="btn btn-secondary btn-sm" style={{ color: '#B42318', marginLeft: 'auto' }} onClick={() => handleRetire(fig)}>
                  Retire
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Upload Modal */}
      {uploadOpen && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 500, background: 'rgba(11,19,36,0.45)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '20px' }} onClick={() => setUploadOpen(false)}>
          <form onSubmit={handleUploadNew} onClick={(e) => e.stopPropagation()} className="card" style={{ width: '100%', maxWidth: '460px', padding: '24px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
            <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px' }}>Upload Figure Image</h3>
            <input type="file" accept=".png,.jpg,.jpeg,.webp,.svg" onChange={(e) => setUploadFile(e.target.files?.[0] || null)} />
            <div>
              <label className="form-label">Title *</label>
              <input className="form-input" value={uploadTitle} onChange={(e) => setUploadTitle(e.target.value)} placeholder="Figure title" />
            </div>
            <div>
              <label className="form-label">Caption *</label>
              <input className="form-input" value={uploadCaption} onChange={(e) => setUploadCaption(e.target.value)} placeholder="Printed caption" />
            </div>
            <div>
              <label className="form-label">Type</label>
              <select className="form-input" value={uploadType} onChange={(e) => setUploadType(e.target.value)}>
                {FIGURE_TYPES.map((t) => <option key={t} value={t}>{t.replace(/_/g, ' ')}</option>)}
              </select>
            </div>
            {uploadErr && <div style={{ color: '#B42318', fontSize: '12.5px', fontWeight: 600 }}>{uploadErr}</div>}
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setUploadOpen(false)}>Cancel</button>
              <button type="submit" className="btn btn-primary btn-sm" disabled={uploading}>{uploading ? 'Uploading…' : 'Save Figure'}</button>
            </div>
          </form>
        </div>
      )}

      {/* Draw.io Title Setup Modal */}
      {drawSetupOpen && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 500, background: 'rgba(11,19,36,0.45)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '20px' }} onClick={() => setDrawSetupOpen(false)}>
          <div onClick={(e) => e.stopPropagation()} className="card" style={{ width: '100%', maxWidth: '440px', padding: '24px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
            <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px' }}>New Draw.io Diagram</h3>
            <div>
              <label className="form-label">Title *</label>
              <input className="form-input" value={drawTitle} onChange={(e) => setDrawTitle(e.target.value)} placeholder="e.g. Ring Election Diagram" />
            </div>
            <div>
              <label className="form-label">Caption</label>
              <input className="form-input" value={drawCaption} onChange={(e) => setDrawCaption(e.target.value)} placeholder="Optional caption" />
            </div>
            <div>
              <label className="form-label">Type</label>
              <select className="form-input" value={drawType} onChange={(e) => setDrawType(e.target.value)}>
                {FIGURE_TYPES.map((t) => <option key={t} value={t}>{t.replace(/_/g, ' ')}</option>)}
              </select>
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setDrawSetupOpen(false)}>Cancel</button>
              <button type="button" className="btn btn-primary btn-sm" onClick={() => {
                if (!drawTitle.trim()) { toast?.('Title is required.', 'warning'); return; }
                setDrawSetupOpen(false);
                setDrawioOpen(true);
              }}>Open Studio</button>
            </div>
          </div>
        </div>
      )}

      {/* Facts Editor Modal */}
      {factsTarget && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 510, background: 'rgba(11,19,36,0.45)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '20px' }} onClick={() => setFactsTarget(null)}>
          <form onSubmit={handleSaveFacts} onClick={(e) => e.stopPropagation()} className="card" style={{ width: '100%', maxWidth: '580px', maxHeight: '88vh', overflowY: 'auto', padding: '24px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
            <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px' }}>Confirm Verified Figure Facts</h3>
            <div style={{ fontSize: '12.5px', color: 'var(--text-muted)' }}>
              The AI uses ONLY these confirmed text facts (never the raw image) when writing questions from this figure.
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }}>
              <div>
                <label className="form-label">Title</label>
                <input className="form-input" value={factsTitle} onChange={(e) => setFactsTitle(e.target.value)} />
              </div>
              <div>
                <label className="form-label">Unit</label>
                <select className="form-input" value={factsUnit} onChange={(e) => setFactsUnit(e.target.value)}>
                  {[1, 2, 3, 4, 5].map((u) => <option key={u} value={String(u)}>Unit {u}</option>)}
                </select>
              </div>
            </div>
            <div>
              <label className="form-label">Caption</label>
              <input className="form-input" value={factsCaption} onChange={(e) => setFactsCaption(e.target.value)} />
            </div>
            <div>
              <label className="form-label">Structure Description</label>
              <textarea rows={2} className="form-input" value={factsStructure} onChange={(e) => setFactsStructure(e.target.value)} placeholder="Describe connections, nodes, or components accurately…" />
            </div>
            <div>
              <label className="form-label">Labels (comma-separated)</label>
              <input className="form-input" value={factsLabels} onChange={(e) => setFactsLabels(e.target.value)} placeholder="R1, R2, Vin, Vout" />
            </div>
            <div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '4px' }}>
                <label className="form-label" style={{ margin: 0 }}>Given Values</label>
                <button type="button" className="btn btn-secondary btn-sm" onClick={() => setFactsValues((p) => [...p, { name: '', value: '', unit: '' }])}>+ Add Value</button>
              </div>
              {factsValues.map((v, idx) => (
                <div key={idx} style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 0.7fr auto', gap: '6px', marginBottom: '6px' }}>
                  <input className="form-input" placeholder="Name" value={v.name || ''} onChange={(e) => setFactsValues((p) => p.map((x, i) => i === idx ? { ...x, name: e.target.value } : x))} />
                  <input className="form-input" placeholder="Value" value={v.value || ''} onChange={(e) => setFactsValues((p) => p.map((x, i) => i === idx ? { ...x, value: e.target.value } : x))} />
                  <input className="form-input" placeholder="Unit" value={v.unit || ''} onChange={(e) => setFactsValues((p) => p.map((x, i) => i === idx ? { ...x, unit: e.target.value } : x))} />
                  <button type="button" className="btn btn-secondary btn-sm" onClick={() => setFactsValues((p) => p.filter((_, i) => i !== idx))}>×</button>
                </div>
              ))}
            </div>
            <div>
              <label className="form-label">CO Codes</label>
              <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                {CO_OPTIONS.map((co) => (
                  <button key={co} type="button" className={`nx-filter-chip${factsCos.includes(co) ? ' active' : ''}`} onClick={() => toggleArr(setFactsCos, co)}>{co}</button>
                ))}
              </div>
            </div>
            <div>
              <label className="form-label">Allowed K Levels</label>
              <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                {K_OPTIONS.map((k) => (
                  <button key={k} type="button" className={`nx-filter-chip${factsKs.includes(k) ? ' active' : ''}`} onClick={() => toggleArr(setFactsKs, k)}>{k}</button>
                ))}
              </div>
            </div>
            <div>
              <label className="form-label">Suggested Asks</label>
              <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                {ASK_OPTIONS.map((a) => (
                  <button key={a} type="button" className={`nx-filter-chip${factsAsks.includes(a) ? ' active' : ''}`} onClick={() => toggleArr(setFactsAsks, a)}>{a}</button>
                ))}
              </div>
            </div>
            <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '13px', fontWeight: 600 }}>
              <input type="checkbox" checked={factsConfirmed} onChange={(e) => setFactsConfirmed(e.target.checked)} />
              <span>Mark facts as confirmed (READY for AI question generation)</span>
            </label>
            {factsErr && <div style={{ color: '#B42318', fontSize: '12.5px', fontWeight: 600 }}>{factsErr}</div>}
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setFactsTarget(null)}>Cancel</button>
              <button type="submit" className="btn btn-primary btn-sm" disabled={savingFacts}>{savingFacts ? 'Saving…' : 'Save & Confirm'}</button>
            </div>
          </form>
        </div>
      )}

      <DrawioModal
        open={drawioOpen}
        title={editingDrawFig ? `Edit: ${editingDrawFig.title}` : (drawTitle || 'Draw Diagram')}
        initialXml={editingDrawFig?.drawioXml || ''}
        onSave={handleDrawSaved}
        onClose={() => { setDrawioOpen(false); setEditingDrawFig(null); }}
      />
    </div>
  );
};

export default FigureLibraryPage;
