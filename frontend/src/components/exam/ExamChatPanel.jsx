import React, { useState, useRef, useEffect } from 'react';
import { formatSlotChipLabel } from './slotHelpers';
import { renderLatexInHtml } from '../../utils/examPdf';

const QUICK_ACTIONS = [
  { label: 'Rephrase', prompt: 'Rephrase this question clearly while keeping the same K-level and topic.' },
  { label: 'Make harder', prompt: 'Make this question more challenging and analytical for this unit.' },
  { label: 'Make easier', prompt: 'Simplify the wording so it is clearer for undergraduate students while staying on topic.' },
  { label: 'New topic (same unit)', prompt: 'Replace this question with a fresh question on a different concept within the same syllabus unit.' },
  { label: 'Add table', prompt: 'Rewrite this question to include a concrete data table in the table JSON field.' },
  { label: 'Add equation', prompt: 'Include a relevant mathematical formula or recurrence relation in LaTeX ($...$).' },
  { label: 'Add figure', actionType: 'openFigureDrawer' },
  { label: 'Question from figure', actionType: 'questionFromFigure' },
  { label: 'Regenerate pair', prompt: 'Regenerate both (a) and (b) options of this question pair consistently.', isPair: true },
  { label: 'Check this question', prompt: 'Validate this exact current question and report any Bloom, marks, uniqueness, or topic issues.', isCheckOnly: true },
];

const ExamChatPanel = ({
  examId,
  readOnly = false,
  selectedSlotInfo,
  selectedText,
  onClearSlot,
  onClearSelectedText,
  onClearChat,
  messages,
  sending,
  attemptStatusText = '',
  onSendPrompt,
  onAcceptProposal,
  onRejectProposal,
  onRetryProposal,
  onTryDifferentTopic,
  onEditManually,
  onOpenFigureDrawer,
  onQuestionFromFigure,
  onPickTargetSlot,
  onSelectChatFigure,
  onSuggestDiagramIdea,
  onPickDiagramType,
  onRegenerateDiagram,
  onOpenGeneratedInDrawio,
  inputRef,
}) => {
  const [input, setInput] = useState('');
  const [pairSyncMap, setPairSyncMap] = useState({});
  const listRef = useRef(null);

  useEffect(() => {
    if (listRef.current) {
      listRef.current.scrollTop = listRef.current.scrollHeight;
    }
  }, [messages, sending]);

  const handleSubmit = (e) => {
    e.preventDefault();
    const trimmed = input.trim();
    if (!trimmed || sending || readOnly) return;
    setInput('');
    onSendPrompt({ instruction: trimmed });
  };

  const escapeHtml = (str) =>
    String(str ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');

  const slotJsonToPaperHtml = (slotObj) => {
    if (!slotObj) return '';
    const parts = [];
    const hasSubparts = Array.isArray(slotObj.subparts) && slotObj.subparts.length > 0;
    if (!hasSubparts && slotObj.stem) {
      parts.push(`<p>${escapeHtml(slotObj.stem)}</p>`);
    }
    if (slotObj.figure && slotObj.figure.figureId) {
      const fid = String(slotObj.figure.figureId);
      const cap = escapeHtml(slotObj.figure.caption || '');
      const pct = Number(slotObj.figure.widthPercent) || 65;
      parts.push(
        `<figure class="nx-figure-block" data-type="figure-block" data-figure-id="${fid}" style="text-align:center;">` +
          `<img class="nx-figure-img" src="http://localhost:8080/api/figures/${fid}/image" alt="${cap || 'Figure'}" style="width:auto;max-width:${pct}%;max-height:89mm;height:auto;object-fit:contain;background:transparent;" />` +
          `<figcaption class="nx-figure-caption">Fig. 1${cap ? ` — ${cap}` : ''}</figcaption>` +
        `</figure>`
      );
    }
    if (hasSubparts) {
      const romans = ['i', 'ii', 'iii'];
      slotObj.subparts.forEach((sp, i) => {
        const roman = romans[i] || String(i + 1);
        parts.push(
          `<div class="nx-subpart-row" data-subpart="true" data-label="${roman}" data-marks="${sp.marks || 0}" style="text-align:left;">` +
            `<span class="nx-subpart-label" data-subpart-label="true">(${roman})</span>` +
            `<span class="nx-subpart-text" data-subpart-text="true">${escapeHtml(sp.text || '')}</span>` +
            `<span class="nx-subpart-marks" data-subpart-marks="true">(${sp.marks || 0})</span>` +
          `</div>`
        );
      });
    }
    if (slotObj.table && Array.isArray(slotObj.table.rows) && slotObj.table.rows.length > 0) {
      const hdr = (slotObj.table.headers || []).map((h) => `<th>${escapeHtml(h)}</th>`).join('');
      const bdy = slotObj.table.rows
        .map((r) => `<tr>${r.map((c) => `<td>${escapeHtml(c)}</td>`).join('')}</tr>`)
        .join('');
      parts.push(
        `<table class="nx-slot-subtable" border="1" cellpadding="3" cellspacing="0"><tbody>` +
          (hdr ? `<tr>${hdr}</tr>` : '') +
          bdy +
        `</tbody></table>`
      );
    }
    return parts.join('');
  };

  // Both BEFORE and AFTER render with the shared paper sub-part & table layout (.nx-proposal-paper-preview)
  const renderSlotPreviewBox = (slotObj, renderedHtmlOverride = null) => {
    const html = (slotObj && ((Array.isArray(slotObj.subparts) && slotObj.subparts.length > 0) || slotObj.stem || slotObj.table || slotObj.figure))
      ? slotJsonToPaperHtml(slotObj)
      : (renderedHtmlOverride || '');
    if (!html) return <span style={{ color: 'var(--text-muted)' }}>Empty</span>;
    return (
      <div
        className="nx-proposal-paper-preview"
        dangerouslySetInnerHTML={{ __html: renderLatexInHtml(html) }}
      />
    );
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%', minHeight: 0 }}>
      {/* Targeted Question Chip Bar + Clear Chat Button */}
      <div style={{ padding: '12px 14px', borderBottom: '1px solid var(--border)', background: 'var(--canvas)', display: 'flex', flexDirection: 'column', gap: '8px' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '8px' }}>
          <span style={{ fontSize: '11px', fontWeight: 700, color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
            {examId ? `Paper #${examId} Chat` : 'New Paper Chat'}
          </span>
          {onClearChat && (
            <button
              type="button"
              disabled={messages.length === 0 || sending || readOnly}
              onClick={onClearChat}
              className="btn btn-secondary btn-sm"
              style={{
                padding: '3px 9px',
                fontSize: '11px',
                opacity: (messages.length === 0 || sending || readOnly) ? 0.5 : 1,
              }}
              title="Clear all chat messages for this paper"
            >
              Clear chat
            </button>
          )}
        </div>
        {selectedSlotInfo ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '8px' }}>
              <span
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: '6px',
                  background: '#E3ECFD',
                  color: '#142766',
                  border: '1px solid #BDD0FA',
                  borderRadius: '9999px',
                  padding: '4px 10px',
                  fontSize: '12px',
                  fontWeight: 600,
                }}
              >
                <span>
                  {formatSlotChipLabel(selectedSlotInfo.slotId)} · {selectedSlotInfo.bloomLevel || 'K?'} · {selectedSlotInfo.co || 'CO?'} · {selectedSlotInfo.marks} marks
                </span>
                <button
                  type="button"
                  onClick={onClearSlot}
                  aria-label="Clear selected question"
                  style={{
                    border: 'none',
                    background: 'transparent',
                    color: '#142766',
                    cursor: 'pointer',
                    fontWeight: 700,
                    padding: '0 2px',
                    fontSize: '14px',
                    lineHeight: 1,
                  }}
                >
                  ×
                </button>
              </span>
            </div>

            {selectedText && (
              <div
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  gap: '8px',
                  background: '#FFF0C2',
                  color: '#6A4600',
                  borderRadius: '8px',
                  padding: '4px 8px',
                  fontSize: '11px',
                }}
              >
                <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                  Selection: “{selectedText}”
                </span>
                <button
                  type="button"
                  onClick={onClearSelectedText}
                  style={{ border: 'none', background: 'transparent', color: '#6A4600', cursor: 'pointer', fontWeight: 700 }}
                >
                  ×
                </button>
              </div>
            )}
          </div>
        ) : (
          <p style={{ margin: 0, fontSize: '12px', color: 'var(--text-muted)' }}>
            Click any question row in the paper to select and edit it with AI.
          </p>
        )}
      </div>

      {/* Quick Actions */}
      <div style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
        {QUICK_ACTIONS.map((qa) => (
          <button
            key={qa.label}
            type="button"
            disabled={!selectedSlotInfo || sending || readOnly}
            onClick={() => {
              if (qa.actionType === 'openFigureDrawer') {
                onOpenFigureDrawer?.('library');
                return;
              }
              if (qa.actionType === 'questionFromFigure') {
                onQuestionFromFigure?.();
                return;
              }
              onSendPrompt({ instruction: qa.prompt, isPair: qa.isPair, isCheckOnly: qa.isCheckOnly });
            }}
            className="btn btn-secondary btn-sm"
            style={{
              padding: '4px 9px',
              fontSize: '11px',
              borderRadius: '9999px',
              opacity: (!selectedSlotInfo || readOnly) ? 0.55 : 1,
            }}
          >
            {qa.label}
          </button>
        ))}
      </div>

      {/* Scrollable Chat History & Proposal Cards */}
      <div
        ref={listRef}
        style={{
          flex: 1,
          overflowY: 'auto',
          padding: '14px',
          display: 'flex',
          flexDirection: 'column',
          gap: '12px',
          minHeight: 0,
        }}
      >
        {messages.length === 0 && (
          <div style={{ textAlign: 'center', color: 'var(--text-muted)', fontSize: '12px', marginTop: '24px', lineHeight: 1.6 }}>
            Select a question on the left, then pick a quick action or describe the change you want. AI will propose a validated revision before touching the paper.
          </div>
        )}

        {messages.map((m) => (
          <div
            key={m.id}
            style={{
              alignSelf: m.role === 'user' ? 'flex-end' : 'stretch',
              maxWidth: m.role === 'user' ? '88%' : '100%',
              background: m.role === 'user' ? 'var(--primary)' : '#F8FAFC',
              color: m.role === 'user' ? '#FFFFFF' : 'var(--text)',
              border: m.role === 'user' ? 'none' : '1px solid var(--border)',
              borderRadius: '14px',
              padding: '10px 12px',
              fontSize: '12.5px',
              lineHeight: 1.5,
            }}
          >
            {m.slotLabel && (
              <div style={{ fontSize: '10.5px', opacity: 0.85, fontWeight: 600, marginBottom: '4px' }}>
                {m.slotLabel}
              </div>
            )}
            {m.text && <div style={{ whiteSpace: 'pre-wrap' }}>{m.text}</div>}

            {/* 422 TYPE_REQUIRED diagram type picker buttons */}
            {m.kind === 'TYPE_REQUIRED' && Array.isArray(m.choices) && m.choices.length > 0 && (
              <div style={{ marginTop: '8px', display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
                {m.choices.map((ch) => (
                  <button
                    key={ch}
                    type="button"
                    disabled={sending || readOnly}
                    onClick={() => onPickDiagramType?.(m, ch)}
                    className="btn btn-primary btn-sm"
                    style={{ fontSize: '11.5px', padding: '5px 12px', borderRadius: '9999px' }}
                  >
                    {ch === 'CIRCUIT' ? 'Circuit Diagram' : ch === 'FLOWCHART' ? 'Flowchart' : ch === 'TREE' ? 'Binary Tree / BST' : ch}
                  </button>
                ))}
              </div>
            )}

            {/* 422 TARGET_REQUIRED slot picker buttons */}
            {m.kind === 'TARGET_REQUIRED' && Array.isArray(m.availableSlots) && m.availableSlots.length > 0 && (
              <div style={{ marginTop: '8px', display: 'flex', flexWrap: 'wrap', gap: '5px' }}>
                {m.availableSlots.map((sl) => (
                  <button
                    key={sl.slotId}
                    type="button"
                    disabled={sending || readOnly}
                    onClick={() => onPickTargetSlot?.(m, sl.slotId)}
                    className="btn btn-secondary btn-sm"
                    style={{ fontSize: '11px', padding: '4px 9px', borderRadius: '9999px', background: '#FFFFFF' }}
                    title={`Unit ${sl.unit} · ${sl.co} · ${sl.bloomLevel} · ${sl.marks}m`}
                  >
                    {formatSlotChipLabel(sl.slotId)}
                  </button>
                ))}
              </div>
            )}

            {/* FIGURE_OPTIONS: up to 3 matching figures with thumbnails & reasons */}
            {m.kind === 'FIGURE_OPTIONS' && Array.isArray(m.figures) && m.figures.length > 0 && (
              <div style={{ marginTop: '8px', display: 'flex', flexDirection: 'column', gap: '7px' }}>
                {m.figures.slice(0, 3).map((fig) => (
                  <button
                    key={fig.id}
                    type="button"
                    disabled={sending || readOnly}
                    onClick={() => onSelectChatFigure?.(m, fig)}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: '10px',
                      padding: '8px',
                      borderRadius: '10px',
                      border: '1px solid var(--border-strong)',
                      background: '#FFFFFF',
                      cursor: 'pointer',
                      textAlign: 'left',
                    }}
                  >
                    <img
                      src={`http://localhost:8080${fig.imageUrl}`}
                      alt={fig.title}
                      style={{ width: '54px', height: '42px', objectFit: 'contain', borderRadius: '6px', background: '#F8FAFC', border: '1px solid var(--border)', flexShrink: 0 }}
                    />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ fontSize: '12px', fontWeight: 700, color: 'var(--text)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                        {fig.title}
                      </div>
                      <div style={{ fontSize: '10.5px', color: 'var(--text-muted)', marginTop: '2px' }}>
                        {fig.matchReason || `Unit ${fig.unit || '-'} · ${fig.figureType}`}
                      </div>
                    </div>
                    <span className={fig.factsConfirmed ? 'badge badge-green' : 'badge badge-blue'} style={{ fontSize: '9.5px', flexShrink: 0 }}>
                      {m.action === 'ADD_FIGURE' ? 'Attach' : (fig.factsConfirmed ? 'Use facts' : 'Manual')}
                    </span>
                  </button>
                ))}
              </div>
            )}

            {/* NO_FIGURE_MATCH: honest reply + Draw / Upload / Library / Suggest diagram idea */}
            {m.kind === 'NO_FIGURE_MATCH' && (
              <div style={{ marginTop: '8px', display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
                <button
                  type="button"
                  disabled={readOnly}
                  onClick={() => onOpenFigureDrawer?.('draw', m.slotId)}
                  className="btn btn-primary btn-sm"
                  style={{ fontSize: '11px', padding: '5px 9px' }}
                >
                  Draw a diagram
                </button>
                <button
                  type="button"
                  disabled={readOnly}
                  onClick={() => onOpenFigureDrawer?.('upload', m.slotId)}
                  className="btn btn-secondary btn-sm"
                  style={{ fontSize: '11px', padding: '5px 9px', background: '#FFFFFF' }}
                >
                  Upload an image
                </button>
                <button
                  type="button"
                  disabled={readOnly}
                  onClick={() => onOpenFigureDrawer?.('library', m.slotId)}
                  className="btn btn-secondary btn-sm"
                  style={{ fontSize: '11px', padding: '5px 9px', background: '#FFFFFF' }}
                >
                  Open Figure library
                </button>
                <button
                  type="button"
                  disabled={sending || readOnly}
                  onClick={() => onSuggestDiagramIdea?.(m)}
                  className="btn btn-secondary btn-sm"
                  style={{ fontSize: '11px', padding: '5px 9px', background: '#EEF4FF', borderColor: '#C2D3FA', color: '#1D4ED8' }}
                >
                  Suggest a diagram idea
                </button>
              </div>
            )}

            {/* PAPER_FIGURE_SCAN: per-slot usable figure matches */}
            {m.kind === 'PAPER_FIGURE_SCAN' && (
              <div style={{ marginTop: '8px', display: 'flex', flexDirection: 'column', gap: '7px' }}>
                {Array.isArray(m.matchingSlots) && m.matchingSlots.length > 0 ? (
                  m.matchingSlots.map((item) => (
                    <div
                      key={item.slotId}
                      style={{ background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '10px', padding: '8px', display: 'flex', flexDirection: 'column', gap: '6px' }}
                    >
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '11.5px', fontWeight: 700, color: 'var(--primary)' }}>
                        <span>{formatSlotChipLabel(item.slotId)} · Unit {item.unit} · {item.co} · {item.marks}m</span>
                        <span style={{ fontSize: '10.5px', fontWeight: 500, color: 'var(--text-muted)' }}>{item.reason}</span>
                      </div>
                      <div style={{ display: 'flex', flexDirection: 'column', gap: '5px' }}>
                        {(item.figures || []).map((fig) => (
                          <button
                            key={fig.id}
                            type="button"
                            disabled={sending || readOnly}
                            onClick={() => onSelectChatFigure?.({ ...m, slotId: item.slotId }, fig)}
                            style={{
                              display: 'flex',
                              alignItems: 'center',
                              gap: '8px',
                              padding: '6px 8px',
                              borderRadius: '8px',
                              border: '1px solid var(--border)',
                              background: '#F8FAFC',
                              cursor: 'pointer',
                              textAlign: 'left',
                            }}
                          >
                            <img
                              src={`http://localhost:8080${fig.imageUrl}`}
                              alt={fig.title}
                              style={{ width: '40px', height: '32px', objectFit: 'contain', borderRadius: '4px', background: '#FFFFFF', flexShrink: 0 }}
                            />
                            <span style={{ fontSize: '11.5px', fontWeight: 600, color: 'var(--text)', flex: 1 }}>{fig.title}</span>
                            <span className="badge badge-blue" style={{ fontSize: '9.5px' }}>Use</span>
                          </button>
                        ))}
                      </div>
                    </div>
                  ))
                ) : (
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
                    <button type="button" disabled={readOnly} onClick={() => onOpenFigureDrawer?.('draw', null)} className="btn btn-primary btn-sm" style={{ fontSize: '11px' }}>
                      Draw a diagram
                    </button>
                    <button type="button" disabled={readOnly} onClick={() => onOpenFigureDrawer?.('upload', null)} className="btn btn-secondary btn-sm" style={{ fontSize: '11px', background: '#FFFFFF' }}>
                      Upload an image
                    </button>
                    <button type="button" disabled={readOnly} onClick={() => onOpenFigureDrawer?.('library', null)} className="btn btn-secondary btn-sm" style={{ fontSize: '11px', background: '#FFFFFF' }}>
                      Open Figure library
                    </button>
                  </div>
                )}
              </div>
            )}

            {/* DIAGRAM_IDEA: structured Draw.io idea card with pre-fill action */}
            {m.kind === 'DIAGRAM_IDEA' && m.diagramIdea && (
              <div style={{ marginTop: '8px', background: '#FFFFFF', border: '1px solid #C2D3FA', borderRadius: '10px', padding: '10px', display: 'flex', flexDirection: 'column', gap: '6px' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '6px' }}>
                  <strong style={{ fontSize: '12px', color: 'var(--primary)' }}>{m.diagramIdea.title}</strong>
                  <span className="badge badge-blue" style={{ fontSize: '9.5px' }}>{(m.diagramIdea.figureType || 'OTHER').replace(/_/g, ' ')}</span>
                </div>
                {Array.isArray(m.diagramIdea.componentsOrNodes) && m.diagramIdea.componentsOrNodes.length > 0 && (
                  <div style={{ fontSize: '11px', color: 'var(--text)' }}>
                    <strong>Components / Nodes:</strong> {m.diagramIdea.componentsOrNodes.join(', ')}
                  </div>
                )}
                {Array.isArray(m.diagramIdea.values) && m.diagramIdea.values.length > 0 && (
                  <div style={{ fontSize: '11px', color: 'var(--text)' }}>
                    <strong>Suggested Values:</strong>{' '}
                    {m.diagramIdea.values.map((v) => `${v.name}=${v.value}${v.unit ? ` ${v.unit}` : ''}`).join(', ')}
                  </div>
                )}
                {m.diagramIdea.whatToAsk && (
                  <div style={{ fontSize: '11px', color: 'var(--text-muted)' }}>
                    <strong>What to ask:</strong> {m.diagramIdea.whatToAsk}
                  </div>
                )}
                <div>
                  <button
                    type="button"
                    disabled={readOnly}
                    onClick={() => onOpenFigureDrawer?.('draw', m.slotId, m.diagramIdea)}
                    className="btn btn-primary btn-sm"
                    style={{ fontSize: '11px', padding: '5px 10px' }}
                  >
                    Draw this idea & pre-fill facts
                  </button>
                </div>
              </div>
            )}

            {m.proposals && m.proposals.map((prop, idx) => {
              const violations = Array.isArray(prop.violations) ? prop.violations : [];
              const hasVerbIssue = violations.some((v) => /verb|bloom|tier/i.test(v));
              const hasMarksIssue = violations.some((v) => /mark|subpart|sum|split/i.test(v));
              const hasDupIssue = violations.some((v) => /duplicate|similarity/i.test(v));
              const hasTopicIssue = violations.some((v) => /topic|drifted|unit/i.test(v));
              const hasInstructionIssue = violations.some((v) => /instruction|self-check|single|split/i.test(v));
              const simNum = typeof prop.similarity === 'number' ? prop.similarity.toFixed(3) : '0.000';
              const propKey = `${m.id}_${idx}`;
              const isPairedSlot = /^[BCM]\d+[ab]$/i.test(prop.slotId || '');
              const siblingSide = isPairedSlot && prop.slotId.toLowerCase().endsWith('a') ? 'b' : 'a';
              const showPairSyncOption = isPairedSlot && Boolean(prop.shapeChanged) && !m.isPair && !prop.isCheckOnly && prop.status !== 'FAILED';
              const applyToSibling = pairSyncMap[propKey] ?? true;
              const isFailed = prop.status === 'FAILED';
              const checks = Array.isArray(prop.checks) ? prop.checks : [];
              const changedChips = Array.isArray(prop.changedChips) ? prop.changedChips : [];
              const impact = prop.coverageImpact || null;

              return (
                <div
                  key={propKey}
                  style={{
                    marginTop: '8px',
                    background: '#FFFFFF',
                    border: `1px solid ${isFailed ? '#F5C2BE' : 'var(--border-strong)'}`,
                    borderRadius: '12px',
                    padding: '10px',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '8px',
                  }}
                >
                  <div style={{ fontSize: '11px', fontWeight: 700, color: isFailed ? '#B42318' : 'var(--primary)', display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                    <span>
                      {formatSlotChipLabel(prop.slotId)} {isFailed ? 'Failed' : 'Proposal'}
                      {prop.attemptCount
                        ? (isFailed
                          ? ` · Failed after ${prop.attemptCount} ${prop.attemptCount === 1 ? 'try' : 'tries'}`
                          : ` · Succeeded on try ${prop.attemptCount}`)
                        : ''}
                    </span>
                    <span className={isFailed ? 'badge badge-red' : (prop.valid ? 'badge badge-green' : 'badge badge-amber')} style={{ flexShrink: 0 }}>
                      {isFailed ? 'Failed' : (prop.valid ? 'Valid' : 'Rule Warning')}
                    </span>
                  </div>

                  {/* Soft non-blocking AI second-opinion note when Java checks passed */}
                  {prop.secondOpinionNote && !isFailed && (
                    <div style={{
                      background: '#FFF8E1',
                      border: '1px solid #F2C96B',
                      borderRadius: '8px',
                      padding: '6px 9px',
                      fontSize: '11px',
                      color: '#7A4F01',
                      display: 'flex',
                      alignItems: 'flex-start',
                      gap: '5px',
                    }}>
                      <span style={{ fontWeight: 700, flexShrink: 0 }}>Note:</span>
                      <span>{prop.secondOpinionNote}</span>
                    </div>
                  )}

                  {/* What changed chips */}
                  {changedChips.length > 0 && !isFailed && (
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px' }}>
                      {changedChips.map((chip, ci) => (
                        <span key={ci} className="badge badge-blue" style={{ fontSize: '10px' }}>
                          {chip}
                        </span>
                      ))}
                    </div>
                  )}

                  {isFailed ? (
                    <div style={{ background: '#FDECEB', borderRadius: '8px', padding: '8px 10px', fontSize: '11.5px', color: '#B42318' }}>
                      <div style={{ fontWeight: 700 }}>{prop.honestMessage || prop.reviewReason || 'Could not change this question while keeping slot locks.'}</div>
                    </div>
                  ) : (
                    /* Before and After side by side (same paper renderer) */
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: '8px' }}>
                      <div style={{ background: '#F8FAFC', borderRadius: '8px', padding: '8px', border: '1px dashed var(--border)' }}>
                        <div style={{ fontSize: '10px', fontWeight: 700, textTransform: 'uppercase', color: 'var(--text-muted)', marginBottom: '3px' }}>
                          Before
                        </div>
                        {renderSlotPreviewBox(prop.beforeSlot)}
                      </div>

                      <div style={{ background: '#F0F7FF', borderRadius: '8px', padding: '8px', border: '1px solid #C2D3FA' }}>
                        <div style={{ fontSize: '10px', fontWeight: 700, textTransform: 'uppercase', color: '#1D4ED8', marginBottom: '3px' }}>
                          After
                        </div>
                        {renderSlotPreviewBox(prop.proposal, prop.renderedHtml)}
                      </div>
                    </div>
                  )}

                  {/* Checklist with ticks and crosses */}
                  {checks.length > 0 ? (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '3px', background: '#F8FAFC', borderRadius: '8px', padding: '6px 8px', border: '1px solid var(--border)' }}>
                      {checks.map((chk, cIdx) => (
                        <div key={cIdx} style={{ display: 'flex', alignItems: 'flex-start', gap: '6px', fontSize: '10.5px', color: chk.passed ? '#2F6B35' : '#B42318' }}>
                          <span style={{ fontWeight: 800, flexShrink: 0 }}>{chk.passed ? '✓' : '✕'}</span>
                          <span>
                            <strong>{chk.label || chk.code}</strong>
                            {!chk.passed && chk.reason ? `: ${chk.reason}` : ''}
                          </span>
                        </div>
                      ))}
                    </div>
                  ) : (
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px' }}>
                      {prop.instructionSummary && (
                        <span className={hasInstructionIssue ? 'badge badge-red' : 'badge badge-blue'} style={{ fontSize: '10px' }}>
                          Instruction: {prop.instructionSummary}
                        </span>
                      )}
                      <span className={hasVerbIssue ? 'badge badge-red' : 'badge badge-green'} style={{ fontSize: '10px' }}>
                        Verb: {hasVerbIssue ? 'Mismatch' : 'OK'}
                      </span>
                      <span className={hasMarksIssue ? 'badge badge-red' : 'badge badge-green'} style={{ fontSize: '10px' }}>
                        Marks: {hasMarksIssue ? 'Mismatch' : 'OK'}
                      </span>
                      <span className={hasDupIssue ? 'badge badge-red' : 'badge badge-green'} style={{ fontSize: '10px' }}>
                        Unique: sim {simNum}
                      </span>
                      <span className={hasTopicIssue ? 'badge badge-red' : 'badge badge-green'} style={{ fontSize: '10px' }}>
                        Topic: {hasTopicIssue ? 'Drift' : 'OK'}
                      </span>
                    </div>
                  )}

                  {/* Coverage Impact preview BEFORE Apply */}
                  {impact && !isFailed && (
                    <div style={{
                      background: impact.breaksCoverage ? '#FFF0C2' : '#F4F6FA',
                      border: `1px solid ${impact.breaksCoverage ? '#E5CE85' : 'var(--border)'}`,
                      borderRadius: '8px',
                      padding: '6px 8px',
                      fontSize: '10.5px',
                      color: impact.breaksCoverage ? '#6A4600' : 'var(--text-muted)',
                      display: 'flex',
                      flexDirection: 'column',
                      gap: '3px',
                    }}>
                      <div>
                        <strong>Impact:</strong> K1-2 {impact.k1k2Percent}% · K3+ {impact.k3PlusPercent}% · Dup {impact.duplicateCount}
                        {Object.keys(impact.marksPerCo || {}).length > 0 && (
                          <> · {Object.entries(impact.marksPerCo).map(([co, mk]) => `${co}:${mk}m`).join(' ')}</>
                        )}
                      </div>
                      {impact.warning && <div style={{ fontWeight: 700 }}>⚠ {impact.warning}</div>}
                    </div>
                  )}

                  {/* Symmetry checkbox for shape changes on paired (a)/(b) slots */}
                  {showPairSyncOption && prop.status === 'PENDING' && (
                    <div style={{ background: '#F8FAFC', border: '1px solid var(--border)', borderRadius: '8px', padding: '7px 9px', display: 'flex', flexDirection: 'column', gap: '4px' }}>
                      <label style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '11.5px', fontWeight: 600, color: 'var(--text)', cursor: 'pointer' }}>
                        <input
                          type="checkbox"
                          checked={applyToSibling}
                          onChange={(e) => setPairSyncMap((prev) => ({ ...prev, [propKey]: e.target.checked }))}
                        />
                        <span>Apply the same shape to ({siblingSide})</span>
                      </label>
                      {!applyToSibling && (
                        <span className="badge badge-amber" style={{ fontSize: '10px', alignSelf: 'flex-start' }}>
                          Pair shape mismatch: (a) and (b) formats will differ
                        </span>
                      )}
                    </div>
                  )}

                  {isFailed ? (
                    <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', paddingTop: '2px' }}>
                      <button
                        type="button"
                        disabled={sending || readOnly}
                        onClick={() => onTryDifferentTopic?.(m.id, prop)}
                        className="btn btn-primary btn-sm"
                        style={{ fontSize: '11px', padding: '5px 10px' }}
                      >
                        Try a different topic
                      </button>
                      <button
                        type="button"
                        disabled={readOnly}
                        onClick={() => onEditManually?.(prop.slotId)}
                        className="btn btn-secondary btn-sm"
                        style={{ fontSize: '11px', padding: '5px 10px' }}
                      >
                        Edit manually
                      </button>
                    </div>
                  ) : prop.status === 'ACCEPTED' ? (
                    <div style={{ fontSize: '11px', fontWeight: 600, color: 'var(--success)' }}>
                      ✓ Applied to paper (Ctrl+Z to undo)
                    </div>
                  ) : prop.status === 'REJECTED' ? (
                    <div style={{ fontSize: '11px', color: 'var(--text-muted)' }}>
                      ✕ Proposal discarded
                    </div>
                  ) : !prop.isCheckOnly ? (
                    <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', paddingTop: '2px' }}>
                      <button
                        type="button"
                        disabled={sending || readOnly}
                        onClick={() => onAcceptProposal(m.id, idx, applyToSibling)}
                        className={prop.valid ? 'btn btn-success btn-sm' : 'btn btn-secondary btn-sm'}
                        style={{
                          fontSize: '11px',
                          padding: '5px 10px',
                          ...(prop.valid ? {} : { background: 'var(--warning-bg)', color: 'var(--warning-text)', borderColor: '#E5CE85' }),
                        }}
                      >
                        {prop.valid ? 'Apply' : 'Apply (override rule)'}
                      </button>
                      <button
                        type="button"
                        disabled={sending || readOnly}
                        onClick={() => onRetryProposal(m.id, idx)}
                        className="btn btn-secondary btn-sm"
                        style={{ fontSize: '11px', padding: '5px 10px' }}
                      >
                        Try again
                      </button>
                      {(prop.generated || prop.action === 'GENERATE_DIAGRAM') && prop.proposal?.figure?.figureId && (
                        <>
                          <button
                            type="button"
                            disabled={sending || readOnly}
                            onClick={() => onRegenerateDiagram?.(m.id, idx, prop)}
                            className="btn btn-secondary btn-sm"
                            style={{ fontSize: '11px', padding: '5px 10px' }}
                          >
                            New values
                          </button>
                          <button
                            type="button"
                            disabled={sending || readOnly}
                            onClick={() => onOpenGeneratedInDrawio?.(m.id, idx, prop)}
                            className="btn btn-secondary btn-sm"
                            style={{ fontSize: '11px', padding: '5px 10px' }}
                          >
                            Open in editor
                          </button>
                        </>
                      )}
                      <button
                        type="button"
                        disabled={readOnly}
                        onClick={() => onRejectProposal(m.id, idx)}
                        className="btn btn-secondary btn-sm"
                        style={{ fontSize: '11px', padding: '5px 10px' }}
                      >
                        Discard
                      </button>
                    </div>
                  ) : null}
                </div>
              );
            })}
          </div>
        ))}

        {sending && (
          <div style={{
            background: '#F4F6FA',
            border: '1px solid var(--border)',
            borderRadius: '12px',
            padding: '10px 12px',
            fontSize: '12px',
            color: 'var(--primary)',
            fontWeight: 600,
          }}>
            {attemptStatusText || `Generating & validating ${formatSlotChipLabel(selectedSlotInfo?.slotId)}…`}
          </div>
        )}
      </div>

      {/* Input Form */}
      <form onSubmit={handleSubmit} style={{ padding: '12px 14px', borderTop: '1px solid var(--border)', display: 'flex', gap: '8px', background: '#FFFFFF' }}>
        <input
          ref={inputRef}
          type="text"
          value={input}
          disabled={sending || readOnly}
          onChange={(e) => setInput(e.target.value)}
          placeholder={readOnly
            ? 'Read-only: draft is locked by another user'
            : (selectedSlotInfo ? `Edit ${formatSlotChipLabel(selectedSlotInfo.slotId)} or e.g. "change Q11a and Q12b"…` : 'Name slot(s) (e.g. "change Q11a") or click a row…')}
          style={{
            flex: 1,
            height: '38px',
            padding: '0 12px',
            borderRadius: '10px',
            border: '1px solid var(--border-strong)',
            fontSize: '12.5px',
            outline: 'none',
            minWidth: 0,
          }}
        />
        <button
          type="submit"
          disabled={sending || readOnly || !input.trim()}
          className="btn btn-primary btn-sm"
          style={{ height: '38px', padding: '0 14px' }}
        >
          Send
        </button>
      </form>
    </div>
  );
};

export default ExamChatPanel;
