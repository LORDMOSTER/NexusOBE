import React, { useState, useMemo } from 'react';
import { NodeViewWrapper, NodeViewContent } from '@tiptap/react';
import katex from 'katex';

/**
 * Editable TipTap NodeView for a syllabus question sub-part:
 * fixed non-editable "(i)" label on left, editable/alignable text body,
 * and fixed non-editable "(8)" marks pinned to the right.
 */
export const SubPartNodeView = ({ node }) => {
  const cleanLabel = String(node.attrs.label || 'i').replace(/[()]/g, '').trim() || 'i';
  const marks = node.attrs.marks != null ? node.attrs.marks : '';
  const align = node.attrs.textAlign || 'left';

  return (
    <NodeViewWrapper
      as="div"
      className="nx-subpart-row"
      data-subpart="true"
      data-label={cleanLabel}
      data-marks={String(marks)}
      data-text-align={align}
      style={{ textAlign: align }}
    >
      <span
        className="nx-subpart-label"
        data-subpart-label="true"
        contentEditable={false}
      >
        ({cleanLabel})
      </span>
      <NodeViewContent
        as="span"
        className="nx-subpart-text"
        data-subpart-text="true"
      />
      <span
        className="nx-subpart-marks"
        data-subpart-marks="true"
        contentEditable={false}
      >
        ({marks})
      </span>
    </NodeViewWrapper>
  );
};

/**
 * Atomic inline KaTeX formula node view inside TipTap.
 * Displays rendered KaTeX and opens a compact popover on click to edit LaTeX.
 */
export const InlineMathNodeView = ({ node, updateAttributes, selected }) => {
  const latex = node.attrs.latex || '';
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState(latex);

  const renderedHtml = useMemo(() => {
    try {
      return katex.renderToString(latex || '\\;', { throwOnError: false, displayMode: false });
    } catch {
      return latex;
    }
  }, [latex]);

  const commit = () => {
    updateAttributes({ latex: draft.trim() || latex });
    setEditing(false);
  };

  return (
    <NodeViewWrapper
      as="span"
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        position: 'relative',
        padding: '0 3px',
        margin: '0 1px',
        borderRadius: '4px',
        cursor: 'pointer',
        background: selected ? 'rgba(29, 78, 216, 0.12)' : 'transparent',
        outline: selected ? '1px solid #1D4ED8' : 'none',
        color: '#000000',
      }}
      onClick={(e) => {
        e.stopPropagation();
        setDraft(latex);
        setEditing(true);
      }}
      title="Click to edit LaTeX equation"
    >
      <span dangerouslySetInnerHTML={{ __html: renderedHtml }} />
      {editing && (
        <span
          contentEditable={false}
          onClick={(e) => e.stopPropagation()}
          style={{
            position: 'absolute',
            top: 'calc(100% + 6px)',
            left: 0,
            zIndex: 120,
            background: '#FFFFFF',
            border: '1px solid #C7D2E3',
            borderRadius: '10px',
            boxShadow: '0 10px 26px rgba(11, 19, 36, 0.18)',
            padding: '8px 10px',
            display: 'flex',
            gap: '6px',
            alignItems: 'center',
            minWidth: '240px',
          }}
        >
          <input
            type="text"
            value={draft}
            autoFocus
            onChange={(e) => setDraft(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                e.preventDefault();
                commit();
              } else if (e.key === 'Escape') {
                setEditing(false);
              }
            }}
            style={{
              flex: 1,
              fontFamily: 'var(--font-mono, monospace)',
              fontSize: '12px',
              padding: '5px 8px',
              border: '1px solid #DCE2EC',
              borderRadius: '6px',
              color: '#0B1324',
            }}
          />
          <button
            type="button"
            onClick={commit}
            className="btn btn-primary btn-sm"
            style={{ padding: '4px 10px', fontSize: '11px' }}
          >
            Apply
          </button>
        </span>
      )}
    </NodeViewWrapper>
  );
};

/**
 * Atomic block node view for question-embedded data tables (`table: { headers, rows }`).
 * Keeps TipTap's outer exam table commands isolated from question data tables,
 * while providing a dedicated "Edit Table" dialog.
 */
export const SlotDataTableNodeView = ({ node, updateAttributes, selected }) => {
  const headers = Array.isArray(node.attrs.headers) ? node.attrs.headers : [];
  const rows = Array.isArray(node.attrs.rows) ? node.attrs.rows : [];
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editHeaders, setEditHeaders] = useState(headers);
  const [editRows, setEditRows] = useState(rows);

  const openEditor = (e) => {
    e.stopPropagation();
    setEditHeaders(headers.map((h) => String(h ?? '')));
    setEditRows(rows.map((r) => (Array.isArray(r) ? r.map((c) => String(c ?? '')) : [])));
    setDialogOpen(true);
  };

  const addRow = () => {
    const colCount = Math.max(editHeaders.length, editRows[0]?.length || 2);
    setEditRows((prev) => [...prev, Array(colCount).fill('')]);
  };

  const addCol = () => {
    setEditHeaders((prev) => [...prev, `Col ${prev.length + 1}`]);
    setEditRows((prev) => prev.map((r) => [...r, '']));
  };

  const removeRow = (idx) => {
    setEditRows((prev) => prev.filter((_, i) => i !== idx));
  };

  const removeCol = (idx) => {
    if (editHeaders.length <= 1) return;
    setEditHeaders((prev) => prev.filter((_, i) => i !== idx));
    setEditRows((prev) => prev.map((r) => r.filter((_, i) => i !== idx)));
  };

  const saveDialog = () => {
    updateAttributes({ headers: editHeaders, rows: editRows });
    setDialogOpen(false);
  };

  return (
    <NodeViewWrapper
      as="div"
      contentEditable={false}
      style={{
        margin: '8px 0',
        position: 'relative',
        outline: selected ? '2px solid #1D4ED8' : 'none',
        borderRadius: '4px',
      }}
    >
      <div data-editor-only="true" className="nx-editor-only" style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: '4px' }}>
        <button
          type="button"
          onClick={openEditor}
          className="btn btn-secondary btn-sm"
          style={{ padding: '2px 8px', fontSize: '11px', lineHeight: 1.3 }}
        >
          Edit Table
        </button>
      </div>

      <table
        className="nx-slot-subtable"
        border="1"
        cellPadding="4"
        cellSpacing="0"
        style={{
          width: '96%',
          borderCollapse: 'collapse',
          fontSize: '12px',
          fontFamily: "'Times New Roman', Times, serif",
          color: '#000000',
          background: '#FFFFFF',
        }}
      >
        <tbody>
          {headers.length > 0 && (
            <tr>
              {headers.map((h, i) => (
                <td
                  key={i}
                  style={{
                    border: '1px solid #000000',
                    padding: '4px 6px',
                    fontWeight: 'bold',
                    background: '#F3F4F6',
                    textAlign: 'center',
                  }}
                >
                  {h}
                </td>
              ))}
            </tr>
          )}
          {rows.map((r, rIdx) => (
            <tr key={rIdx}>
              {(Array.isArray(r) ? r : []).map((cell, cIdx) => (
                <td
                  key={cIdx}
                  style={{
                    border: '1px solid #000000',
                    padding: '4px 6px',
                    textAlign: 'center',
                  }}
                >
                  {cell}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>

      {dialogOpen && (
        <div
          onClick={() => setDialogOpen(false)}
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 10000,
            background: 'rgba(11, 19, 36, 0.45)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: '20px',
          }}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            style={{
              background: '#FFFFFF',
              borderRadius: '16px',
              border: '1px solid #DCE2EC',
              boxShadow: '0 20px 50px rgba(11, 19, 36, 0.25)',
              padding: '20px',
              maxWidth: '680px',
              width: '100%',
              maxHeight: '80vh',
              display: 'flex',
              flexDirection: 'column',
              gap: '14px',
              fontFamily: 'var(--font-body, Inter, sans-serif)',
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <h3 style={{ margin: 0, fontSize: '16px', fontWeight: 700, color: '#0B1324' }}>
                Edit Question Data Table
              </h3>
              <div style={{ display: 'flex', gap: '8px' }}>
                <button type="button" className="btn btn-secondary btn-sm" onClick={addCol}>
                  + Column
                </button>
                <button type="button" className="btn btn-secondary btn-sm" onClick={addRow}>
                  + Row
                </button>
              </div>
            </div>

            <div style={{ overflow: 'auto', maxHeight: '48vh' }}>
              <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '12px' }}>
                <thead>
                  <tr>
                    {editHeaders.map((h, ci) => (
                      <th key={ci} style={{ padding: '4px', border: '1px solid #DCE2EC', background: '#F4F6FA' }}>
                        <div style={{ display: 'flex', gap: '4px', alignItems: 'center' }}>
                          <input
                            type="text"
                            value={h}
                            onChange={(e) => {
                              const next = [...editHeaders];
                              next[ci] = e.target.value;
                              setEditHeaders(next);
                            }}
                            style={{ width: '100%', padding: '4px 6px', fontSize: '12px', fontWeight: 600, border: '1px solid #C7D2E3', borderRadius: '6px' }}
                          />
                          {editHeaders.length > 1 && (
                            <button
                              type="button"
                              onClick={() => removeCol(ci)}
                              title="Delete column"
                              style={{ border: 'none', background: 'transparent', color: '#B42318', cursor: 'pointer', fontWeight: 700 }}
                            >
                              ×
                            </button>
                          )}
                        </div>
                      </th>
                    ))}
                    <th style={{ width: '32px' }} />
                  </tr>
                </thead>
                <tbody>
                  {editRows.map((row, ri) => (
                    <tr key={ri}>
                      {row.map((cell, ci) => (
                        <td key={ci} style={{ padding: '4px', border: '1px solid #DCE2EC' }}>
                          <input
                            type="text"
                            value={cell}
                            onChange={(e) => {
                              const next = editRows.map((r) => [...r]);
                              next[ri][ci] = e.target.value;
                              setEditRows(next);
                            }}
                            style={{ width: '100%', padding: '4px 6px', fontSize: '12px', border: '1px solid #DCE2EC', borderRadius: '6px' }}
                          />
                        </td>
                      ))}
                      <td style={{ textAlign: 'center', padding: '4px' }}>
                        <button
                          type="button"
                          onClick={() => removeRow(ri)}
                          title="Delete row"
                          style={{ border: 'none', background: 'transparent', color: '#B42318', cursor: 'pointer', fontWeight: 700 }}
                        >
                          ×
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setDialogOpen(false)}>
                Cancel
              </button>
              <button type="button" className="btn btn-primary btn-sm" onClick={saveDialog}>
                Save Table
              </button>
            </div>
          </div>
        </div>
      )}
    </NodeViewWrapper>
  );
};

const DEFAULT_MCQ_LABELS = ['A', 'B', 'C', 'D'];

/**
 * Atomic TipTap NodeView for 1-mark MCQ blocks (stem + 4 options A-D).
 * Keeps rendered paper view strictly black-on-white Times New Roman and provides an editor-only edit popup.
 */
export const McqBlockNodeView = ({ node, updateAttributes, selected }) => {
  const stem = node.attrs.stem || '';
  const options = Array.isArray(node.attrs.options) ? node.attrs.options : [];
  const correctLabel = node.attrs.correctLabel || 'A';
  const explanation = node.attrs.explanation || '';

  const [editing, setEditing] = useState(false);
  const [draftStem, setDraftStem] = useState(stem);
  const [draftOptions, setDraftOptions] = useState(options);
  const [draftCorrect, setDraftCorrect] = useState(correctLabel);
  const [draftExplanation, setDraftExplanation] = useState(explanation);

  const openEditor = (e) => {
    e.stopPropagation();
    setDraftStem(stem);
    const padded = DEFAULT_MCQ_LABELS.map((lbl, idx) => ({
      label: lbl,
      text: options[idx]?.text || '',
    }));
    setDraftOptions(padded);
    setDraftCorrect(correctLabel || 'A');
    setDraftExplanation(explanation || '');
    setEditing(true);
  };

  const saveMcq = () => {
    updateAttributes({
      stem: draftStem.trim(),
      options: draftOptions.map((o, idx) => ({
        label: DEFAULT_MCQ_LABELS[idx],
        text: (o.text || '').trim(),
      })),
      correctLabel: draftCorrect,
      explanation: draftExplanation.trim(),
    });
    setEditing(false);
  };

  return (
    <NodeViewWrapper
      as="div"
      className="nx-mcq-block"
      data-type="mcq-block"
      data-slot={node.attrs.slot || ''}
      data-correct-label={correctLabel}
      contentEditable={false}
      style={{
        outline: selected ? '1.5px solid #1D4ED8' : 'none',
        borderRadius: '2px',
        position: 'relative',
      }}
    >
      <div className="nx-mcq-stem-row">
        <div className="nx-mcq-stem">{stem}</div>
        <button
          type="button"
          data-editor-only="true"
          className="nx-editor-only btn btn-secondary btn-sm"
          onClick={openEditor}
          style={{ padding: '1px 6px', fontSize: '10px', lineHeight: 1.25, flexShrink: 0 }}
          title="Edit MCQ stem, options, and correct answer"
        >
          Edit MCQ
        </button>
      </div>
      <div className="nx-mcq-options">
        {options.map((opt, idx) => {
          const lbl = opt?.label || DEFAULT_MCQ_LABELS[idx] || String(idx + 1);
          return (
            <div key={lbl} className="nx-mcq-option" data-label={lbl}>
              <span className="nx-mcq-opt-label">({lbl})</span>{' '}
              <span className="nx-mcq-opt-text">{opt?.text || ''}</span>
            </div>
          );
        })}
      </div>

      {editing && (
        <div
          contentEditable={false}
          onClick={(e) => { e.stopPropagation(); setEditing(false); }}
          style={{
            position: 'fixed', inset: 0, zIndex: 120,
            background: 'rgba(11, 19, 36, 0.45)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            padding: '20px',
          }}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            style={{
              width: '100%', maxWidth: '560px', background: '#FFFFFF',
              borderRadius: '14px', border: '1px solid #DCE2EC',
              boxShadow: '0 20px 50px rgba(11, 19, 36, 0.25)',
              padding: '18px 20px', fontFamily: 'system-ui, -apple-system, sans-serif',
              display: 'flex', flexDirection: 'column', gap: '12px', color: '#0B1324',
            }}
          >
            <h3 style={{ margin: 0, fontSize: '16px', fontWeight: 700 }}>
              Edit MCQ Question {node.attrs.slot || ''}
            </h3>
            <div>
              <label style={{ display: 'block', fontSize: '12px', fontWeight: 600, marginBottom: '4px' }}>
                Question Stem
              </label>
              <textarea
                rows={2}
                value={draftStem}
                onChange={(e) => setDraftStem(e.target.value)}
                style={{ width: '100%', padding: '8px 10px', border: '1px solid #C9D2E4', borderRadius: '8px', fontSize: '13px', boxSizing: 'border-box' }}
              />
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
              <label style={{ fontSize: '12px', fontWeight: 600 }}>Options &amp; Correct Answer</label>
              {draftOptions.map((o, idx) => {
                const lbl = DEFAULT_MCQ_LABELS[idx];
                return (
                  <div key={lbl} style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                    <input
                      type="radio"
                      name={`mcq-correct-${node.attrs.slot || 'item'}`}
                      checked={draftCorrect === lbl}
                      onChange={() => setDraftCorrect(lbl)}
                      title={`Mark Option ${lbl} correct`}
                    />
                    <span style={{ fontWeight: 700, width: '24px', fontSize: '13px' }}>({lbl})</span>
                    <input
                      type="text"
                      value={o.text}
                      onChange={(e) => {
                        const next = [...draftOptions];
                        next[idx] = { label: lbl, text: e.target.value };
                        setDraftOptions(next);
                      }}
                      style={{ flex: 1, padding: '6px 10px', border: '1px solid #C9D2E4', borderRadius: '8px', fontSize: '13px' }}
                    />
                  </div>
                );
              })}
            </div>
            <div>
              <label style={{ display: 'block', fontSize: '12px', fontWeight: 600, marginBottom: '4px' }}>
                Answer Key Explanation (optional)
              </label>
              <textarea
                rows={2}
                value={draftExplanation}
                onChange={(e) => setDraftExplanation(e.target.value)}
                style={{ width: '100%', padding: '8px 10px', border: '1px solid #C9D2E4', borderRadius: '8px', fontSize: '13px', boxSizing: 'border-box' }}
              />
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setEditing(false)}>
                Cancel
              </button>
              <button type="button" className="btn btn-primary btn-sm" onClick={saveMcq}>
                Save MCQ
              </button>
            </div>
          </div>
        </div>
      )}
    </NodeViewWrapper>
  );
};

const WIDTH_BY_SIZE = { S: 40, M: 65, L: 90 };

/**
 * Atomic TipTap NodeView for a diagram/figure inside a question's Question cell.
 * Renders cleanly in black-on-white Times New Roman inside paper.css and exposes
 * editor-only S/M/L width toggles, alignment, caption edit, and remove controls.
 */
export const FigureBlockNodeView = ({ node, updateAttributes, deleteNode, selected }) => {
  const {
    figureId,
    src,
    title,
    caption,
    figureNumber = 1,
    widthSize = 'M',
    widthPercent = 65,
    alignment = 'center',
    factsConfirmed = false,
    generated = false,
    verifiedByFaculty = false,
  } = node.attrs;

  const [editingCaption, setEditingCaption] = useState(false);
  const [captionDraft, setCaptionDraft] = useState(caption || '');

  const resolvedSrc = useMemo(() => {
    const raw = src || (figureId ? `/api/figures/${figureId}/image` : '');
    if (!raw) return '';
    if (raw.startsWith('/')) return `http://localhost:8080${raw}`;
    return raw;
  }, [src, figureId]);

  const effectiveSize = ['S', 'M', 'L'].includes(String(widthSize).toUpperCase())
    ? String(widthSize).toUpperCase()
    : 'M';
  const effectivePct = Number(widthPercent) || WIDTH_BY_SIZE[effectiveSize] || 65;

  const setSize = (sz) => {
    updateAttributes({ widthSize: sz, widthPercent: WIDTH_BY_SIZE[sz] || 65 });
  };

  const setAlign = (al) => {
    updateAttributes({ alignment: al });
  };

  const commitCaption = () => {
    updateAttributes({ caption: captionDraft.trim() });
    setEditingCaption(false);
  };

  const num = Number(figureNumber) > 0 ? Number(figureNumber) : 1;
  const fullCaption = caption ? `Fig. ${num} — ${caption}` : `Fig. ${num}`;

  return (
    <NodeViewWrapper
      as="figure"
      className="nx-figure-block"
      data-type="figure-block"
      data-figure-id={String(figureId || '')}
      data-alignment={alignment || 'center'}
      contentEditable={false}
      style={{
        textAlign: alignment || 'center',
        background: 'transparent',
        position: 'relative',
      }}
    >
      {selected && (
        <div
          data-editor-only="true"
          className="nx-editor-only nx-figure-select-overlay"
          aria-hidden="true"
        />
      )}
      {/* Editor-only controls bar */}
      <div data-editor-only="true" className="nx-editor-only nx-figure-controls">
        {generated && !verifiedByFaculty && (
          <span
            className="nx-editor-only nx-figure-warn-chip"
            style={{ background: '#FFF0C2', color: '#6A4600', borderColor: '#E5CE85', marginRight: '6px', marginBottom: 0 }}
          >
            Generated - verify before use
          </span>
        )}
        {generated && figureId && (
          <label
            className="nx-editor-only"
            onClick={(e) => e.stopPropagation()}
            style={{ display: 'inline-flex', alignItems: 'center', gap: '4px', fontSize: '10.5px', fontWeight: 600, color: '#1E293B', marginRight: 'auto', cursor: 'pointer' }}
          >
            <input
              type="checkbox"
              checked={Boolean(verifiedByFaculty)}
              onChange={(e) => {
                const next = e.target.checked;
                updateAttributes({ verifiedByFaculty: next });
                window.dispatchEvent(new CustomEvent('nx-verify-figure', {
                  detail: { figureId, verified: next },
                }));
              }}
            />
            <span>I checked this diagram</span>
          </label>
        )}
        {!generated && !factsConfirmed && (
          <span className="nx-editor-only nx-figure-warn-chip" style={{ marginRight: 'auto', marginBottom: 0 }}>
            Facts not confirmed - AI cannot use this yet
          </span>
        )}
        {['S', 'M', 'L'].map((sz) => (
          <button
            key={sz}
            type="button"
            onClick={(e) => { e.stopPropagation(); setSize(sz); }}
            className={effectiveSize === sz ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
            style={{ padding: '1px 7px', fontSize: '10.5px', lineHeight: 1.3 }}
            title={`Width ${WIDTH_BY_SIZE[sz]}%`}
          >
            {sz}
          </button>
        ))}
        {['left', 'center', 'right'].map((al) => (
          <button
            key={al}
            type="button"
            onClick={(e) => { e.stopPropagation(); setAlign(al); }}
            className={alignment === al ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
            style={{ padding: '1px 6px', fontSize: '10.5px', lineHeight: 1.3 }}
            title={`Align ${al}`}
          >
            {al === 'left' ? 'L' : al === 'center' ? 'C' : 'R'}
          </button>
        ))}
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            setCaptionDraft(caption || '');
            setEditingCaption((prev) => !prev);
          }}
          className="btn btn-secondary btn-sm"
          style={{ padding: '1px 7px', fontSize: '10.5px', lineHeight: 1.3 }}
          title="Edit figure caption"
        >
          Caption
        </button>
        <button
          type="button"
          onClick={(e) => { e.stopPropagation(); deleteNode(); }}
          className="btn btn-secondary btn-sm"
          style={{ padding: '1px 7px', fontSize: '10.5px', lineHeight: 1.3, color: '#B42318' }}
          title="Remove figure from question"
          aria-label="Remove figure"
        >
          ×
        </button>
      </div>

      {editingCaption && (
        <div
          data-editor-only="true"
          className="nx-editor-only"
          onClick={(e) => e.stopPropagation()}
          style={{
            display: 'flex',
            gap: '6px',
            alignItems: 'center',
            marginBottom: '6px',
            background: '#F4F6FA',
            padding: '5px 8px',
            borderRadius: '8px',
            border: '1px solid #DCE2EC',
          }}
        >
          <input
            type="text"
            value={captionDraft}
            placeholder="Caption text..."
            onChange={(e) => setCaptionDraft(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') { e.preventDefault(); commitCaption(); }
              else if (e.key === 'Escape') { setEditingCaption(false); }
            }}
            style={{
              flex: 1,
              fontSize: '12px',
              padding: '4px 8px',
              borderRadius: '6px',
              border: '1px solid #C9D2E4',
            }}
          />
          <button type="button" className="btn btn-primary btn-sm" style={{ padding: '3px 9px', fontSize: '11px' }} onClick={commitCaption}>
            Save
          </button>
        </div>
      )}

      {resolvedSrc ? (
        <img
          className="nx-figure-img"
          src={resolvedSrc}
          alt={caption || title || `Figure ${num}`}
          style={{
            width: 'auto',
            maxWidth: `${effectivePct}%`,
            maxHeight: '89mm',
            height: 'auto',
            objectFit: 'contain',
            background: 'transparent',
          }}
        />
      ) : (
        <div style={{ padding: '12px', border: '1px dashed #999', fontSize: '11pt' }}>
          [Figure unavailable]
        </div>
      )}
      <figcaption className="nx-figure-caption">{fullCaption}</figcaption>
    </NodeViewWrapper>
  );
};
