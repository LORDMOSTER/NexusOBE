import React, { useState, useEffect, useCallback, useMemo } from 'react';
import DrawioModal from './DrawioModal';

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

const ACCEPTED_EXT = ['.png', '.jpg', '.jpeg', '.webp', '.svg'];
const MAX_UPLOAD_BYTES = 2 * 1024 * 1024;

/**
 * Shared 3-tab drawer (Library | Upload | Draw) for inserting figures into any question slot.
 * Manual attach is never blocked by course figure policy or fact-confirmation status.
 */
const InsertFigureDrawer = ({
  open,
  initialTab = 'library',
  examId = null,
  courseId,
  selectedSlotInfo,
  availableSlots = [],
  paperFigureCount = 0,
  prefillDiagramIdea = null,
  onPrefillConsumed,
  authHeaders,
  toast,
  onClose,
  onInsertFigure,
  onApplyGeneratedProposal,
}) => {
  const [tab, setTab] = useState(initialTab || 'library');
  const [targetSlotId, setTargetSlotId] = useState(selectedSlotInfo?.slotId || '');

  // Library state
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [figures, setFigures] = useState([]);
  const [coursePolicy, setCoursePolicy] = useState('ALLOW');
  const [courseCap, setCourseCap] = useState(4);
  const [filterUnit, setFilterUnit] = useState('ALL');
  const [filterType, setFilterType] = useState('ALL');

  // Upload state (only title & caption required)
  const [uploadFile, setUploadFile] = useState(null);
  const [uploadPreviewUrl, setUploadPreviewUrl] = useState('');
  const [uploadTitle, setUploadTitle] = useState('');
  const [uploadCaption, setUploadCaption] = useState('');
  const [uploadType, setUploadType] = useState('OTHER');
  const [uploadUnit, setUploadUnit] = useState('');
  const [addFactsLater, setAddFactsLater] = useState(true);
  const [uploadError, setUploadError] = useState('');
  const [uploading, setUploading] = useState(false);

  // Draw state
  const [drawTitle, setDrawTitle] = useState('');
  const [drawCaption, setDrawCaption] = useState('');
  const [drawType, setDrawType] = useState('FLOWCHART');
  const [drawUnit, setDrawUnit] = useState('');
  const [useIdeaFacts, setUseIdeaFacts] = useState(true);
  const [drawError, setDrawError] = useState('');
  const [drawioOpen, setDrawioOpen] = useState(false);
  const [savingDraw, setSavingDraw] = useState(false);
  const [drawInitialXml, setDrawInitialXml] = useState('');
  const [editingGenFigId, setEditingGenFigId] = useState(null);

  // Generate diagram state (4th tab)
  const [genType, setGenType] = useState('CIRCUIT');
  const [genDifficulty, setGenDifficulty] = useState(1);
  const [genTemplateId, setGenTemplateId] = useState('');
  const [genTopicHint, setGenTopicHint] = useState('');
  const [templatesData, setTemplatesData] = useState({ circuitTemplates: [], flowchartTemplates: [], treeModes: [] });
  const [generatingDiagram, setGeneratingDiagram] = useState(false);
  const [genError, setGenError] = useState('');
  const [genResult, setGenResult] = useState(null);

  useEffect(() => {
    if (open) {
      setTab(initialTab || 'library');
      setTargetSlotId(prefillDiagramIdea?.slotId || selectedSlotInfo?.slotId || availableSlots[0]?.slotId || '');
      setUploadError('');
      setDrawError('');
      setGenError('');
      setEditingGenFigId(null);
      setDrawInitialXml('');
      if (selectedSlotInfo?.unit && !uploadUnit) {
        setUploadUnit(String(selectedSlotInfo.unit));
        setDrawUnit(String(selectedSlotInfo.unit));
      }
      if (prefillDiagramIdea) {
        setDrawTitle(prefillDiagramIdea.title || '');
        setDrawCaption(prefillDiagramIdea.title || '');
        if (prefillDiagramIdea.figureType && FIGURE_TYPES.includes(prefillDiagramIdea.figureType)) {
          setDrawType(prefillDiagramIdea.figureType);
        }
        if (prefillDiagramIdea.unit) {
          setDrawUnit(String(prefillDiagramIdea.unit));
        }
        setUseIdeaFacts(true);
      }
    }
  }, [open, initialTab, selectedSlotInfo, availableSlots, prefillDiagramIdea]);

  useEffect(() => {
    if (!uploadFile) {
      setUploadPreviewUrl('');
      return undefined;
    }
    const url = URL.createObjectURL(uploadFile);
    setUploadPreviewUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [uploadFile]);

  const fetchLibrary = useCallback(async () => {
    if (!open || !courseId) return;
    setLoading(true);
    setLoadError('');
    try {
      const params = new URLSearchParams();
      if (filterUnit !== 'ALL') params.set('unit', filterUnit);
      if (filterType !== 'ALL') params.set('type', filterType);
      if (selectedSlotInfo?.co) params.set('co', selectedSlotInfo.co);
      if (selectedSlotInfo?.bloomLevel) params.set('kLevel', selectedSlotInfo.bloomLevel);
      const res = await fetch(
        `http://localhost:8080/api/figures/course/${encodeURIComponent(courseId)}?${params.toString()}`,
        { headers: authHeaders || {} }
      );
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        throw new Error(data.message || data.error || 'Could not load course figures.');
      }
      setFigures(Array.isArray(data.items) ? data.items : []);
      if (data.figurePolicy) setCoursePolicy(data.figurePolicy);
      if (data.courseCap) setCourseCap(data.courseCap);
    } catch (err) {
      setLoadError(err.message || 'Network error loading figures.');
    } finally {
      setLoading(false);
    }
  }, [open, courseId, filterUnit, filterType, selectedSlotInfo?.co, selectedSlotInfo?.bloomLevel, authHeaders]);

  useEffect(() => {
    if (open && tab === 'library') {
      fetchLibrary();
    }
  }, [open, tab, fetchLibrary]);

  useEffect(() => {
    if (!open || tab !== 'generate') return;
    fetch('http://localhost:8080/api/diagrams/templates', { headers: authHeaders || {} })
      .then((r) => (r.ok ? r.json() : null))
      .then((d) => {
        if (d) {
          setTemplatesData({
            circuitTemplates: Array.isArray(d.circuitTemplates) ? d.circuitTemplates : [],
            flowchartTemplates: Array.isArray(d.flowchartTemplates) ? d.flowchartTemplates : [],
            treeModes: Array.isArray(d.treeModes) ? d.treeModes : [],
          });
        }
      })
      .catch(() => {});
  }, [open, tab, authHeaders]);

  const effectiveSlotId = targetSlotId || selectedSlotInfo?.slotId || '';
  const policyAmberNote = useMemo(() => {
    if (coursePolicy === 'PREFER_NONE') {
      return 'Course policy prefers text-only questions, but manual attach is still allowed.';
    }
    if (paperFigureCount >= courseCap) {
      return `Course policy recommends up to ${courseCap} figure(s) per paper (${paperFigureCount} currently attached). Manual attach is still allowed.`;
    }
    return '';
  }, [coursePolicy, courseCap, paperFigureCount]);

  if (!open) return null;

  const handleSelectFile = (file) => {
    setUploadError('');
    if (!file) return;
    const lower = file.name.toLowerCase();
    if (!ACCEPTED_EXT.some((ext) => lower.endsWith(ext))) {
      setUploadError('Unsupported file format. Choose PNG, JPEG, WebP, or SVG.');
      return;
    }
    if (file.size === 0 || file.size > MAX_UPLOAD_BYTES) {
      setUploadError('Image exceeds the 2 MB limit or is empty.');
      return;
    }
    setUploadFile(file);
    if (!uploadTitle.trim()) {
      setUploadTitle(file.name.replace(/\.[^.]+$/, '').replace(/[_-]+/g, ' '));
    }
  };

  const handleUploadSubmit = async (e) => {
    e.preventDefault();
    setUploadError('');
    if (!effectiveSlotId) {
      setUploadError('Select a target question first.');
      return;
    }
    if (!uploadFile) {
      setUploadError('Please select or drop an image file.');
      return;
    }
    if (!uploadTitle.trim()) {
      setUploadError('Figure title is required.');
      return;
    }
    if (!uploadCaption.trim()) {
      setUploadError('Figure caption is required.');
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
      if (uploadUnit && !addFactsLater) {
        fd.append('unit', uploadUnit);
      } else if (uploadUnit) {
        fd.append('unit', uploadUnit);
      }

      const res = await fetch('http://localhost:8080/api/figures/upload', {
        method: 'POST',
        headers: authHeaders || {},
        body: fd,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        throw new Error(data.message || data.error || 'Could not upload figure.');
      }

      onInsertFigure?.(effectiveSlotId, {
        figureId: data.id,
        src: data.imageUrl,
        title: data.title,
        caption: uploadCaption.trim() || data.caption || data.title,
        factsConfirmed: Boolean(data.factsConfirmed),
      });
      toast?.(
        addFactsLater
          ? `Inserted "${data.title}". Add facts in Figures library when ready for AI generation.`
          : `Inserted "${data.title}" into ${effectiveSlotId}.`,
        'success'
      );
      setUploadFile(null);
      setUploadTitle('');
      setUploadCaption('');
      onClose?.();
    } catch (err) {
      setUploadError(err.message || 'Upload failed.');
    } finally {
      setUploading(false);
    }
  };

  const handleOpenDraw = () => {
    setDrawError('');
    if (!drawTitle.trim()) {
      setDrawError('Enter a figure title before opening Draw.io.');
      return;
    }
    setDrawioOpen(true);
  };

  const handleDrawSaved = async ({ xml, pngBase64 }) => {
    setDrawioOpen(false);
    setSavingDraw(true);
    setDrawError('');
    try {
      if (editingGenFigId) {
        const updRes = await fetch(`http://localhost:8080/api/figures/${editingGenFigId}/drawio`, {
          method: 'PUT',
          headers: { 'Content-Type': 'application/json', ...(authHeaders || {}) },
          body: JSON.stringify({
            title: genResult?.proposal?.figure?.caption || 'Generated Diagram',
            caption: genResult?.proposal?.figure?.caption || '',
            figureType: genType === 'TREE' ? 'DATA_STRUCTURE' : genType,
            pngBase64,
            drawioXml: xml,
          }),
        });
        const updData = await updRes.json().catch(() => ({}));
        if (!updRes.ok) {
          throw new Error(updData.message || updData.error || 'Could not update diagram.');
        }
        setGenResult((prev) => prev ? ({
          ...prev,
          imageUrl: updData.imageUrl || prev.imageUrl,
          seed: Date.now(),
          editedAfterGeneration: true,
          factsConfirmed: Boolean(updData.factsConfirmed),
          verifiedByFaculty: Boolean(updData.verifiedByFaculty),
        }) : prev);
        setEditingGenFigId(null);
        setDrawInitialXml('');
        toast?.('Diagram changed - recheck the facts', 'warning');
        return;
      }
      const payload = {
        courseId,
        title: drawTitle.trim(),
        caption: drawCaption.trim() || drawTitle.trim(),
        figureType: drawType,
        pngBase64,
        drawioXml: xml,
        unit: drawUnit ? Number(drawUnit) : null,
      };
      const res = await fetch('http://localhost:8080/api/figures/drawio', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...(authHeaders || {}) },
        body: JSON.stringify(payload),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        throw new Error(data.message || data.error || 'Could not save diagram.');
      }

      let finalFactsConfirmed = Boolean(data.factsConfirmed);
      if (prefillDiagramIdea && useIdeaFacts && data.id) {
        try {
          const factsPayload = {
            title: drawTitle.trim(),
            caption: drawCaption.trim() || drawTitle.trim(),
            figureType: drawType,
            unit: drawUnit ? Number(drawUnit) : (prefillDiagramIdea.unit || selectedSlotInfo?.unit || 1),
            coCodes: prefillDiagramIdea.co ? [prefillDiagramIdea.co] : (selectedSlotInfo?.co ? [selectedSlotInfo.co] : []),
            kLevels: prefillDiagramIdea.bloomLevel ? [prefillDiagramIdea.bloomLevel] : (selectedSlotInfo?.bloomLevel ? [selectedSlotInfo.bloomLevel] : []),
            facts: {
              labels: Array.isArray(prefillDiagramIdea.componentsOrNodes) ? prefillDiagramIdea.componentsOrNodes : [],
              values: Array.isArray(prefillDiagramIdea.values) ? prefillDiagramIdea.values : [],
              structure: prefillDiagramIdea.whatToAsk || drawTitle.trim(),
            },
            factsConfirmed: true,
          };
          const fRes = await fetch(`http://localhost:8080/api/figures/${data.id}/facts`, {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json', ...(authHeaders || {}) },
            body: JSON.stringify(factsPayload),
          });
          if (fRes.ok) {
            finalFactsConfirmed = true;
          }
        } catch {
          // Non-blocking: figure is still saved
        }
        onPrefillConsumed?.();
      }

      onInsertFigure?.(effectiveSlotId, {
        figureId: data.id,
        src: data.imageUrl,
        title: data.title,
        caption: data.caption || data.title,
        factsConfirmed: finalFactsConfirmed,
      });
      toast?.(
        finalFactsConfirmed
          ? 'Saved diagram and pre-filled verified facts — ready for AI question generation!'
          : 'Add facts so the AI can write questions from this diagram',
        finalFactsConfirmed ? 'success' : 'info'
      );
      setDrawTitle('');
      setDrawCaption('');
      onClose?.();
    } catch (err) {
      setDrawError(err.message || 'Failed to save Draw.io diagram.');
    } finally {
      setSavingDraw(false);
    }
  };

  return (
    <>
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Insert Figure Drawer"
        style={{
          position: 'fixed',
          inset: 0,
          background: 'rgba(15, 23, 42, 0.45)',
          zIndex: 470,
          display: 'flex',
          justifyContent: 'flex-end',
        }}
        onClick={(e) => { if (e.target === e.currentTarget) onClose?.(); }}
      >
        <div
          style={{
            width: '500px',
            maxWidth: '95vw',
            height: '100%',
            background: 'var(--surface)',
            borderLeft: '1px solid var(--border)',
            padding: '22px',
            display: 'flex',
            flexDirection: 'column',
            gap: '14px',
            boxShadow: 'var(--shadow-3)',
            overflow: 'hidden',
          }}
        >
          {/* Header */}
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '10px' }}>
            <div>
              <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px', color: 'var(--text)' }}>
                Insert Figure
              </h3>
              <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px' }}>
                {courseId || 'Course'} · Attach manually to any question slot
              </div>
            </div>
            <button type="button" className="btn btn-secondary btn-sm" onClick={onClose} aria-label="Close Insert Figure Drawer">
              Close
            </button>
          </div>

          {/* Target slot selector */}
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
            <label htmlFor="nx-fig-target-slot" style={{ fontSize: '12px', fontWeight: 700, color: 'var(--text-muted)' }}>
              Target question:
            </label>
            <select
              id="nx-fig-target-slot"
              className="form-input"
              value={effectiveSlotId}
              onChange={(e) => setTargetSlotId(e.target.value)}
              style={{ flex: 1, minWidth: '160px', padding: '6px 10px', fontSize: '12.5px', fontWeight: 600 }}
            >
              {availableSlots.length === 0 && (
                <option value="">Click a question on the paper first</option>
              )}
              {availableSlots.map((s) => (
                <option key={s.slotId} value={s.slotId}>{s.label} ({s.slotId})</option>
              ))}
            </select>
          </div>

          {/* Non-blocking policy amber note */}
          {policyAmberNote && (
            <div style={{
              background: '#FFF8E1',
              border: '1px solid #F6D88C',
              color: '#6A4600',
              borderRadius: '10px',
              padding: '8px 12px',
              fontSize: '12px',
              fontWeight: 600,
            }}>
              {policyAmberNote}
            </div>
          )}

          {/* 4 Tabs */}
          <div style={{ display: 'flex', gap: '6px', background: 'var(--canvas)', padding: '4px', borderRadius: '9999px', border: '1px solid var(--border)' }}>
            {[
              { id: 'library', label: 'Library' },
              { id: 'upload', label: 'Upload' },
              { id: 'draw', label: 'Draw' },
              { id: 'generate', label: 'Generate' },
            ].map((t) => (
              <button
                key={t.id}
                type="button"
                onClick={() => setTab(t.id)}
                className={tab === t.id ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                style={{ flex: 1, borderRadius: '9999px', border: 'none', boxShadow: tab === t.id ? undefined : 'none' }}
              >
                {t.label}
              </button>
            ))}
          </div>

          {/* TAB 1: LIBRARY */}
          {tab === 'library' && (
            <div style={{ flex: 1, minHeight: 0, display: 'flex', flexDirection: 'column', gap: '10px' }}>
              <div style={{ display: 'flex', gap: '8px' }}>
                <select
                  aria-label="Filter figures by unit"
                  className="form-input"
                  value={filterUnit}
                  onChange={(e) => setFilterUnit(e.target.value)}
                  style={{ flex: 1, padding: '6px 10px', fontSize: '12.5px' }}
                >
                  <option value="ALL">All Units</option>
                  {[1, 2, 3, 4, 5].map((u) => <option key={u} value={String(u)}>Unit {u}</option>)}
                </select>
                <select
                  aria-label="Filter figures by type"
                  className="form-input"
                  value={filterType}
                  onChange={(e) => setFilterType(e.target.value)}
                  style={{ flex: 1.2, padding: '6px 10px', fontSize: '12.5px' }}
                >
                  <option value="ALL">All Types</option>
                  {FIGURE_TYPES.map((t) => <option key={t} value={t}>{t.replace(/_/g, ' ')}</option>)}
                </select>
              </div>

              <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                {loading ? (
                  <div style={{ padding: '24px', textAlign: 'center', fontSize: '13px', color: 'var(--text-muted)' }}>
                    Loading course figures…
                  </div>
                ) : loadError ? (
                  <div style={{ padding: '16px', background: '#FDECEB', border: '1px solid #F5C2BE', borderRadius: '12px', color: '#B42318', fontSize: '13px' }}>
                    <div style={{ fontWeight: 700, marginBottom: '6px' }}>{loadError}</div>
                    <button type="button" className="btn btn-secondary btn-sm" onClick={fetchLibrary}>Retry</button>
                  </div>
                ) : figures.length === 0 ? (
                  <div style={{
                    padding: '28px 16px',
                    textAlign: 'center',
                    background: 'var(--canvas)',
                    border: '1px dashed var(--border-strong)',
                    borderRadius: '14px',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '10px',
                    alignItems: 'center',
                  }}>
                    <div style={{ fontSize: '14px', fontWeight: 600, color: 'var(--text)' }}>
                      No figures yet - draw one or upload an image
                    </div>
                    <div style={{ display: 'flex', gap: '8px' }}>
                      <button type="button" className="btn btn-primary btn-sm" onClick={() => setTab('draw')}>
                        Draw Diagram
                      </button>
                      <button type="button" className="btn btn-secondary btn-sm" onClick={() => setTab('upload')}>
                        Upload Image
                      </button>
                    </div>
                  </div>
                ) : (
                  figures.map((fig) => (
                    <div
                      key={fig.id}
                      style={{
                        padding: '12px',
                        borderRadius: '12px',
                        border: `1px solid ${fig.recommended ? '#93C5FD' : 'var(--border)'}`,
                        background: fig.recommended ? '#F8FAFF' : 'var(--canvas)',
                        display: 'flex',
                        gap: '12px',
                        alignItems: 'center',
                      }}
                    >
                      <img
                        src={`http://localhost:8080${fig.imageUrl}`}
                        alt={fig.title}
                        style={{
                          width: '76px',
                          height: '64px',
                          objectFit: 'contain',
                          background: '#FFFFFF',
                          border: '1px solid var(--border)',
                          borderRadius: '8px',
                          flexShrink: 0,
                        }}
                      />
                      <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: '4px' }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: '6px', flexWrap: 'wrap' }}>
                          <span style={{ fontSize: '13.5px', fontWeight: 700, color: 'var(--text)' }}>{fig.title}</span>
                          {fig.recommended && (
                            <span className="badge badge-blue" style={{ fontSize: '10px' }}>
                              Best match for this question
                            </span>
                          )}
                        </div>
                        <div style={{ display: 'flex', gap: '5px', flexWrap: 'wrap', alignItems: 'center', fontSize: '11px', color: 'var(--text-muted)' }}>
                          <span>{fig.sourceType === 'DRAWIO' ? 'Draw.io' : 'Uploaded'}</span>
                          <span>·</span>
                          <span>{String(fig.figureType || 'OTHER').replace(/_/g, ' ')}</span>
                          {fig.unit && <><span>·</span><span>Unit {fig.unit}</span></>}
                          {fig.coCodes?.length > 0 && <><span>·</span><span>{fig.coCodes.join(', ')}</span></>}
                          {fig.kLevels?.length > 0 && <><span>·</span><span>{fig.kLevels.join(', ')}</span></>}
                        </div>
                        {!fig.factsConfirmed && (
                          <span style={{
                            alignSelf: 'flex-start',
                            fontSize: '10.5px',
                            fontWeight: 600,
                            padding: '2px 7px',
                            borderRadius: '9999px',
                            background: '#FFF0C2',
                            color: '#6A4600',
                            border: '1px solid #E5CE85',
                          }}>
                            Facts not confirmed - AI cannot use this yet
                          </span>
                        )}
                      </div>
                      <button
                        type="button"
                        disabled={!effectiveSlotId}
                        onClick={() => {
                          onInsertFigure?.(effectiveSlotId, {
                            figureId: fig.id,
                            src: fig.imageUrl,
                            title: fig.title,
                            caption: fig.generated ? (fig.caption || '') : (fig.caption || fig.title),
                            factsConfirmed: Boolean(fig.factsConfirmed),
                            generated: Boolean(fig.generated),
                            verifiedByFaculty: Boolean(fig.verifiedByFaculty),
                          });
                          onClose?.();
                        }}
                        className="btn btn-primary btn-sm"
                        style={{ flexShrink: 0 }}
                      >
                        Insert
                      </button>
                    </div>
                  ))
                )}
              </div>
            </div>
          )}

          {/* TAB 2: UPLOAD */}
          {tab === 'upload' && (
            <form onSubmit={handleUploadSubmit} style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '12px' }}>
              <label
                style={{
                  border: '2px dashed #C2D3FA',
                  borderRadius: '14px',
                  padding: '18px',
                  background: '#F8FAFF',
                  textAlign: 'center',
                  cursor: 'pointer',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  gap: '8px',
                }}
              >
                <input
                  type="file"
                  accept=".png,.jpg,.jpeg,.webp,.svg"
                  style={{ display: 'none' }}
                  onChange={(e) => handleSelectFile(e.target.files?.[0])}
                />
                {uploadPreviewUrl ? (
                  <img src={uploadPreviewUrl} alt="Preview" style={{ maxHeight: '140px', maxWidth: '100%', objectFit: 'contain', background: '#FFFFFF', padding: '4px', borderRadius: '8px', border: '1px solid #DCE2EC' }} />
                ) : (
                  <div style={{ fontSize: '13px', fontWeight: 600, color: '#1D4ED8' }}>
                    Drop or click to choose PNG, JPEG, WebP, or SVG (max 2 MB)
                  </div>
                )}
                {uploadFile && (
                  <span style={{ fontSize: '11.5px', color: 'var(--text-muted)' }}>
                    {uploadFile.name} ({Math.round(uploadFile.size / 1024)} KB)
                  </span>
                )}
              </label>

              <div>
                <label className="form-label" htmlFor="nx-up-title">Title *</label>
                <input
                  id="nx-up-title"
                  className="form-input"
                  value={uploadTitle}
                  onChange={(e) => setUploadTitle(e.target.value)}
                  placeholder="e.g. Wheatstone Bridge Circuit"
                />
              </div>

              <div>
                <label className="form-label" htmlFor="nx-up-caption">Caption *</label>
                <input
                  id="nx-up-caption"
                  className="form-input"
                  value={uploadCaption}
                  onChange={(e) => setUploadCaption(e.target.value)}
                  placeholder="e.g. Balanced Wheatstone bridge network"
                />
              </div>

              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }}>
                <div>
                  <label className="form-label" htmlFor="nx-up-type">Type (optional)</label>
                  <select id="nx-up-type" className="form-input" value={uploadType} onChange={(e) => setUploadType(e.target.value)}>
                    {FIGURE_TYPES.map((t) => <option key={t} value={t}>{t.replace(/_/g, ' ')}</option>)}
                  </select>
                </div>
                <div>
                  <label className="form-label" htmlFor="nx-up-unit">Unit (optional)</label>
                  <select id="nx-up-unit" className="form-input" value={uploadUnit} onChange={(e) => setUploadUnit(e.target.value)}>
                    <option value="">Any unit</option>
                    {[1, 2, 3, 4, 5].map((u) => <option key={u} value={String(u)}>Unit {u}</option>)}
                  </select>
                </div>
              </div>

              <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '12.5px', color: 'var(--text-muted)', cursor: 'pointer' }}>
                <input
                  type="checkbox"
                  checked={addFactsLater}
                  onChange={(e) => setAddFactsLater(e.target.checked)}
                />
                <span>Add facts later (insert immediately for manual use; confirm facts later to enable AI question writing)</span>
              </label>

              {uploadError && (
                <div role="alert" style={{ padding: '8px 12px', borderRadius: '10px', background: '#FDECEB', border: '1px solid #F5C2BE', color: '#B42318', fontSize: '12.5px', fontWeight: 600 }}>
                  {uploadError}
                </div>
              )}

              <button type="submit" className="btn btn-primary" disabled={uploading}>
                {uploading ? 'Uploading & Inserting…' : 'Upload & Insert Figure'}
              </button>
            </form>
          )}

          {/* TAB 3: DRAW */}
          {tab === 'draw' && (
            <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '12px' }}>
              <div style={{ fontSize: '13px', color: 'var(--text-muted)', lineHeight: 1.5 }}>
                Sketch flowcharts, circuits, UML, or trees in the offline Draw.io editor. Saving inserts the diagram immediately into the selected question and keeps the editable XML in your Figure Library.
              </div>

              <div>
                <label className="form-label" htmlFor="nx-dr-title">Diagram Title *</label>
                <input
                  id="nx-dr-title"
                  className="form-input"
                  value={drawTitle}
                  onChange={(e) => setDrawTitle(e.target.value)}
                  placeholder="e.g. Two-Phase Commit State Diagram"
                />
              </div>

              <div>
                <label className="form-label" htmlFor="nx-dr-caption">Caption (optional)</label>
                <input
                  id="nx-dr-caption"
                  className="form-input"
                  value={drawCaption}
                  onChange={(e) => setDrawCaption(e.target.value)}
                  placeholder="Caption printed under the figure"
                />
              </div>

              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }}>
                <div>
                  <label className="form-label" htmlFor="nx-dr-type">Type</label>
                  <select id="nx-dr-type" className="form-input" value={drawType} onChange={(e) => setDrawType(e.target.value)}>
                    {FIGURE_TYPES.map((t) => <option key={t} value={t}>{t.replace(/_/g, ' ')}</option>)}
                  </select>
                </div>
                <div>
                  <label className="form-label" htmlFor="nx-dr-unit">Unit (optional)</label>
                  <select id="nx-dr-unit" className="form-input" value={drawUnit} onChange={(e) => setDrawUnit(e.target.value)}>
                    <option value="">Any unit</option>
                    {[1, 2, 3, 4, 5].map((u) => <option key={u} value={String(u)}>Unit {u}</option>)}
                  </select>
                </div>
              </div>

              {drawError && (
                <div role="alert" style={{ padding: '8px 12px', borderRadius: '10px', background: '#FDECEB', border: '1px solid #F5C2BE', color: '#B42318', fontSize: '12.5px', fontWeight: 600 }}>
                  {drawError}
                </div>
              )}

              {prefillDiagramIdea && (
                <div style={{ padding: '10px 12px', borderRadius: '10px', background: '#EEF4FF', border: '1px solid #C7D9FF', fontSize: '12px', color: 'var(--text)', display: 'flex', flexDirection: 'column', gap: '6px' }}>
                  <div style={{ fontWeight: 700, color: 'var(--primary)' }}>Suggested Diagram Idea Pre-filled</div>
                  {Array.isArray(prefillDiagramIdea.componentsOrNodes) && prefillDiagramIdea.componentsOrNodes.length > 0 && (
                    <div><strong>Labels:</strong> {prefillDiagramIdea.componentsOrNodes.join(', ')}</div>
                  )}
                  {Array.isArray(prefillDiagramIdea.values) && prefillDiagramIdea.values.length > 0 && (
                    <div>
                      <strong>Values:</strong>{' '}
                      {prefillDiagramIdea.values.map((v) => `${v.name}=${v.value}${v.unit ? ` ${v.unit}` : ''}`).join(', ')}
                    </div>
                  )}
                  <label style={{ display: 'flex', alignItems: 'center', gap: '7px', fontWeight: 600, cursor: 'pointer', marginTop: '2px' }}>
                    <input
                      type="checkbox"
                      checked={useIdeaFacts}
                      onChange={(e) => setUseIdeaFacts(e.target.checked)}
                    />
                    <span>Pre-fill & confirm these diagram facts automatically when I save</span>
                  </label>
                </div>
              )}

              <button
                type="button"
                className="btn btn-primary"
                disabled={savingDraw || !effectiveSlotId}
                onClick={handleOpenDraw}
              >
                {savingDraw ? 'Saving & Inserting…' : 'Open Offline Draw.io Studio'}
              </button>
            </div>
          )}

          {/* TAB 4: GENERATE */}
          {tab === 'generate' && (
            <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '12px' }}>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }}>
                <div>
                  <label className="form-label" htmlFor="nx-gen-type">Diagram Type</label>
                  <select
                    id="nx-gen-type"
                    className="form-input"
                    value={genType}
                    onChange={(e) => {
                      setGenType(e.target.value);
                      setGenTemplateId('');
                    }}
                  >
                    <option value="CIRCUIT">Circuit (Series-Parallel DC)</option>
                    <option value="FLOWCHART">Flowchart (Algorithm / Control)</option>
                    <option value="TREE">Binary Tree / BST</option>
                  </select>
                </div>
                <div>
                  <label className="form-label" htmlFor="nx-gen-diff">Difficulty</label>
                  <select
                    id="nx-gen-diff"
                    className="form-input"
                    value={String(genDifficulty)}
                    onChange={(e) => setGenDifficulty(Number(e.target.value))}
                  >
                    <option value="1">1 — Basic</option>
                    <option value="2">2 — Intermediate</option>
                    <option value="3">3 — Analytical</option>
                  </select>
                </div>
              </div>

              <div>
                <label className="form-label" htmlFor="nx-gen-tpl">Template / Variant</label>
                <select
                  id="nx-gen-tpl"
                  className="form-input"
                  value={genTemplateId}
                  onChange={(e) => setGenTemplateId(e.target.value)}
                >
                  <option value="">Auto-pick best fit</option>
                  {genType === 'CIRCUIT' && templatesData.circuitTemplates.map((t) => (
                    <option key={t.id} value={t.id}>{t.title} (Difficulty {t.difficulty})</option>
                  ))}
                  {genType === 'FLOWCHART' && templatesData.flowchartTemplates.map((t) => (
                    <option key={t.id} value={t.id}>{t.title} (Difficulty {t.difficulty})</option>
                  ))}
                  {genType === 'TREE' && templatesData.treeModes.map((t) => (
                    <option key={t.id} value={t.id}>{t.title}</option>
                  ))}
                </select>
              </div>

              <div>
                <label className="form-label" htmlFor="nx-gen-hint">Topic / Focus Hint (optional)</label>
                <input
                  id="nx-gen-hint"
                  className="form-input"
                  value={genTopicHint}
                  onChange={(e) => setGenTopicHint(e.target.value)}
                  placeholder={genType === 'FLOWCHART' ? 'e.g. Prime number check or Factorial' : (genType === 'TREE' ? 'e.g. Binary Search Tree traversal & height' : 'e.g. Branch currents and total power')}
                />
              </div>

              {genError && (
                <div role="alert" style={{ padding: '8px 12px', borderRadius: '10px', background: '#FDECEB', border: '1px solid #F5C2BE', color: '#B42318', fontSize: '12.5px', fontWeight: 600 }}>
                  {genError}
                </div>
              )}

              <button
                type="button"
                className="btn btn-primary"
                disabled={generatingDiagram || !courseId}
                onClick={async () => {
                  setGenError('');
                  setGeneratingDiagram(true);
                  try {
                    const url = (examId && effectiveSlotId)
                      ? `http://localhost:8080/api/exams/${examId}/slots/${encodeURIComponent(effectiveSlotId)}/generate-diagram`
                      : `http://localhost:8080/api/courses/${encodeURIComponent(courseId)}/diagrams/generate`;
                    const res = await fetch(url, {
                      method: 'POST',
                      headers: { 'Content-Type': 'application/json', ...(authHeaders || {}) },
                      body: JSON.stringify({
                        type: genType,
                        templateId: genTemplateId || null,
                        difficulty: genDifficulty,
                        topicHint: genTopicHint.trim() || null,
                        unit: selectedSlotInfo?.unit || 1,
                        co: selectedSlotInfo?.co || 'CO1',
                        bloomLevel: selectedSlotInfo?.bloomLevel || 'K3',
                        marks: selectedSlotInfo?.marks || 13,
                      }),
                    });
                    const data = await res.json().catch(() => ({}));
                    if (!res.ok) {
                      throw new Error(data.message || data.error || 'Could not generate diagram.');
                    }
                    setGenResult(data);
                  } catch (err) {
                    setGenError(err.message || 'Diagram generation failed.');
                  } finally {
                    setGeneratingDiagram(false);
                  }
                }}
              >
                {generatingDiagram ? 'Generating & Checking Layout…' : 'Generate Diagram'}
              </button>

              {genResult && (
                <div style={{ border: '1px solid var(--border-strong)', borderRadius: '12px', padding: '12px', background: '#F8FAFC', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px' }}>
                    <span className="badge badge-amber">Generated - verify before use</span>
                    <span style={{ fontSize: '11px', color: 'var(--text-muted)', fontFamily: 'var(--font-mono)' }}>
                      Seed: {genResult.seed}
                    </span>
                  </div>

                  {genResult.editedAfterGeneration && !genResult.factsConfirmed && (
                    <div style={{ fontSize: '11.5px', fontWeight: 700, color: '#B42318', background: '#FDECEB', border: '1px solid #F5C2BE', borderRadius: '8px', padding: '6px 9px' }}>
                      Diagram changed - recheck the facts
                    </div>
                  )}

                  <div style={{ background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '10px', padding: '8px', textAlign: 'center' }}>
                    <img
                      src={`http://localhost:8080${genResult.imageUrl}?v=${genResult.seed || 1}`}
                      alt="Generated Diagram"
                      style={{ maxWidth: '100%', maxHeight: '220px', objectFit: 'contain' }}
                    />
                  </div>

                  {genResult.proposal && (
                    <div style={{ fontSize: '12px', color: 'var(--text)', background: '#FFFFFF', padding: '8px 10px', borderRadius: '8px', border: '1px solid var(--border)' }}>
                      <div style={{ fontWeight: 700, marginBottom: '4px', fontSize: '11px', color: 'var(--primary)' }}>Question Draft</div>
                      {Array.isArray(genResult.proposal.subparts) && genResult.proposal.subparts.length > 0 ? (
                        genResult.proposal.subparts.map((sp, i) => (
                          <div key={i}>({['i', 'ii', 'iii'][i] || i + 1}) {sp.text} ({sp.marks})</div>
                        ))
                      ) : (
                        <div>{genResult.proposal.stem}</div>
                      )}
                    </div>
                  )}

                  {genResult.answerText && (
                    <div style={{ fontSize: '11.5px', color: '#2F6B35', background: '#EDF5EE', padding: '7px 10px', borderRadius: '8px', border: '1px solid #B8D9BC' }}>
                      <strong>Computed Answer Key (faculty to verify):</strong> {genResult.answerText}
                    </div>
                  )}

                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      disabled={generatingDiagram}
                      onClick={async () => {
                        setGenError('');
                        setGeneratingDiagram(true);
                        try {
                          const res = await fetch(`http://localhost:8080/api/figures/${genResult.figureId}/regenerate`, {
                            method: 'POST',
                            headers: { 'Content-Type': 'application/json', ...(authHeaders || {}) },
                            body: JSON.stringify({
                              examId: examId || null,
                              slotId: effectiveSlotId || null,
                              difficulty: genDifficulty,
                            }),
                          });
                          const data = await res.json().catch(() => ({}));
                          if (!res.ok) throw new Error(data.message || data.error || 'Could not regenerate diagram.');
                          setGenResult(data);
                        } catch (err) {
                          setGenError(err.message || 'Regeneration failed.');
                        } finally {
                          setGeneratingDiagram(false);
                        }
                      }}
                    >
                      New values
                    </button>
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      onClick={async () => {
                        try {
                          const r = await fetch(`http://localhost:8080/api/figures/${genResult.figureId}/drawio`, { headers: authHeaders || {} });
                          const d = r.ok ? await r.json() : {};
                          setEditingGenFigId(genResult.figureId);
                          setDrawInitialXml(d.drawioXml || genResult.drawioXml || '');
                          setDrawioOpen(true);
                        } catch {
                          setDrawError('Could not load diagram XML for Draw.io.');
                        }
                      }}
                    >
                      Open in editor
                    </button>
                    {effectiveSlotId && (
                      <>
                        {onApplyGeneratedProposal && genResult.renderedHtml && (
                          <button
                            type="button"
                            className="btn btn-primary btn-sm"
                            style={{ marginLeft: 'auto' }}
                            onClick={() => {
                              onApplyGeneratedProposal(effectiveSlotId, genResult);
                              onClose?.();
                            }}
                          >
                            Use diagram + question
                          </button>
                        )}
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => {
                            onInsertFigure?.(effectiveSlotId, {
                              figureId: genResult.figureId,
                              src: genResult.imageUrl,
                              title: genResult.proposal?.figure?.caption || 'Generated Diagram',
                              caption: genResult.proposal?.figure?.caption || '',
                              factsConfirmed: true,
                              generated: true,
                              verifiedByFaculty: Boolean(genResult.verifiedByFaculty),
                            });
                            onClose?.();
                          }}
                        >
                          Attach diagram only
                        </button>
                      </>
                    )}
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      </div>

      <DrawioModal
        open={drawioOpen}
        title={editingGenFigId ? 'Edit Generated Diagram' : (drawTitle.trim() || 'Draw Diagram')}
        initialXml={drawInitialXml}
        onSave={handleDrawSaved}
        onClose={() => { setDrawioOpen(false); setEditingGenFigId(null); setDrawInitialXml(''); }}
      />
    </>
  );
};

export default InsertFigureDrawer;
