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
