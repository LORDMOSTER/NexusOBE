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
  onSendPrompt,
  onAcceptProposal,
  onRejectProposal,
  onRetryProposal,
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
    if (!trimmed || sending || !selectedSlotInfo || readOnly) return;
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
    const html = (slotObj && ((Array.isArray(slotObj.subparts) && slotObj.subparts.length > 0) || slotObj.stem || slotObj.table))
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
            onClick={() => onSendPrompt({ instruction: qa.prompt, isPair: qa.isPair, isCheckOnly: qa.isCheckOnly })}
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

            {m.proposals && m.proposals.map((prop, idx) => {
              const violations = Array.isArray(prop.violations) ? prop.violations : [];
              const hasVerbIssue = violations.some((v) => /verb|bloom|tier/i.test(v));
              const hasMarksIssue = violations.some((v) => /mark|subpart|sum|split/i.test(v));
              const hasDupIssue = violations.some((v) => /duplicate|similarity/i.test(v));
              const hasTopicIssue = violations.some((v) => /topic|drifted|unit/i.test(v));
              const hasInstructionIssue = violations.some((v) => /instruction|self-check|single|split/i.test(v));
              const simNum = typeof prop.similarity === 'number' ? prop.similarity.toFixed(3) : '0.000';
              const propKey = `${m.id}_${idx}`;
              const isPairedSlot = /^[BC]\d+[ab]$/i.test(prop.slotId || '');
              const siblingSide = isPairedSlot && prop.slotId.toLowerCase().endsWith('a') ? 'b' : 'a';
              const showPairSyncOption = isPairedSlot && Boolean(prop.shapeChanged) && !m.isPair && !prop.isCheckOnly;
              const applyToSibling = pairSyncMap[propKey] ?? true;

              return (
                <div
                  key={propKey}
                  style={{
                    marginTop: '8px',
                    background: '#FFFFFF',
                    border: '1px solid var(--border-strong)',
                    borderRadius: '12px',
                    padding: '10px',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '8px',
                  }}
                >
                  <div style={{ fontSize: '11px', fontWeight: 700, color: 'var(--primary)', display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '6px' }}>
                    <span>{formatSlotChipLabel(prop.slotId)} Proposal</span>
                    <span className={prop.valid ? 'badge badge-green' : 'badge badge-amber'}>
                      {prop.valid ? 'Valid' : 'Rule Warning'}
                    </span>
                  </div>

                  {/* Before */}
                  <div style={{ background: '#F8FAFC', borderRadius: '8px', padding: '8px', border: '1px dashed var(--border)' }}>
                    <div style={{ fontSize: '10px', fontWeight: 700, textTransform: 'uppercase', color: 'var(--text-muted)', marginBottom: '3px' }}>
                      Before
                    </div>
                    {renderSlotPreviewBox(prop.beforeSlot)}
                  </div>

                  {/* After */}
                  <div style={{ background: '#F0F7FF', borderRadius: '8px', padding: '8px', border: '1px solid #C2D3FA' }}>
                    <div style={{ fontSize: '10px', fontWeight: 700, textTransform: 'uppercase', color: '#1D4ED8', marginBottom: '3px' }}>
                      After
                    </div>
                    {renderSlotPreviewBox(prop.proposal, prop.renderedHtml)}
                  </div>

                  {/* Validation Badges */}
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px' }}>
                    {prop.instructionSummary && (
                      <span
                        className={hasInstructionIssue ? 'badge badge-red' : 'badge badge-blue'}
                        style={{ fontSize: '10px' }}
                      >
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

                  {!prop.valid && violations.length > 0 && (
                    <div style={{ background: 'var(--warning-bg)', color: 'var(--warning-text)', borderRadius: '8px', padding: '7px 9px', fontSize: '11px' }}>
                      <div style={{ fontWeight: 700, marginBottom: '2px' }}>Validation notices:</div>
                      {violations.map((v, vi) => (
                        <div key={vi}>• {v}</div>
                      ))}
                    </div>
                  )}

                  {prop.status === 'ACCEPTED' ? (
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
                        {prop.valid ? 'Accept' : 'Accept (overrides rule)'}
                      </button>
                      <button
                        type="button"
                        disabled={readOnly}
                        onClick={() => onRejectProposal(m.id, idx)}
                        className="btn btn-secondary btn-sm"
                        style={{ fontSize: '11px', padding: '5px 10px' }}
                      >
                        Reject
                      </button>
                      <button
                        type="button"
                        disabled={sending || readOnly}
                        onClick={() => onRetryProposal(m.id)}
                        className="btn btn-secondary btn-sm"
                        style={{ fontSize: '11px', padding: '5px 10px' }}
                      >
                        Try again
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
            Generating &amp; validating {formatSlotChipLabel(selectedSlotInfo?.slotId)} with Ollama…
          </div>
        )}
      </div>

      {/* Input Form */}
      <form onSubmit={handleSubmit} style={{ padding: '12px 14px', borderTop: '1px solid var(--border)', display: 'flex', gap: '8px', background: '#FFFFFF' }}>
        <input
          ref={inputRef}
          type="text"
          value={input}
          disabled={!selectedSlotInfo || sending || readOnly}
          onChange={(e) => setInput(e.target.value)}
          placeholder={readOnly
            ? 'Read-only: draft is locked by another user'
            : (selectedSlotInfo ? `Edit ${formatSlotChipLabel(selectedSlotInfo.slotId)} (e.g. "make this K4 with a table")…` : 'Select a question row first…')}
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
          disabled={!selectedSlotInfo || sending || readOnly || !input.trim()}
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
