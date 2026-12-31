import React, { useState } from 'react';
import { formatSlotChipLabel } from './slotHelpers';

const CO_COLORS = {
  CO1: 'var(--co1, #1D4ED8)',
  CO2: 'var(--co2, #0F766E)',
  CO3: 'var(--co3, #92600A)',
  CO4: 'var(--co4, #9F1239)',
  CO5: 'var(--co5, #475569)',
};

const BLOOM_KEYS = ['K1', 'K2', 'K3', 'K4', 'K5', 'K6'];

const ExamCompliancePanel = ({
  compliance,
  paginationInfo = null,
  layoutDensity = 'NORMAL',
  onTightenLayout = null,
  selectedSlotId,
  onSelectSlot,
  onFixWithFigure,
  onRegenerateWithData,
}) => {
  const [showAllSlots, setShowAllSlots] = useState(false);

  if (!compliance) {
    return (
      <div style={{ padding: '20px', fontSize: '13px', color: 'var(--text-muted)', textAlign: 'center' }}>
        Generate a paper or edit questions in the table to view real-time OBE compliance metrics.
      </div>
    );
  }

  const slots = Array.isArray(compliance.slotLogs) ? compliance.slotLogs : [];
  const flaggedSlots = slots.filter(
    (s) => s.needsReview
      || (s.violations && s.violations.length > 0)
      || (s.warnings && s.warnings.length > 0)
  );
  const displayedSlots = showAllSlots ? slots : flaggedSlots;

  const k12Pct = Number(compliance.actualK1K2Percent || 0);
  const k3Pct = Number(compliance.actualK3PlusPercent || 0);
  const maxRule = Number(compliance.maxK1K2PercentRule || 40);
  const minRule = Number(compliance.minK3PlusPercentRule || 60);

  const pageFills = Array.isArray(paginationInfo?.pageFill) ? paginationInfo.pageFill : [];
  const totalPagesCount = paginationInfo?.pageCount || pageFills.length || 1;
  const lowFillPages = pageFills.filter((pf) => pf.lowFill);
  const scaledFigs = Array.isArray(paginationInfo?.scaledFigures) ? paginationInfo.scaledFigures : [];
  const canTightenFurther = layoutDensity !== 'TIGHT';

  return (
    <div style={{ padding: '14px', overflowY: 'auto', height: '100%', display: 'flex', flexDirection: 'column', gap: '14px' }}>
      {/* Summary Tiles */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: '8px' }}>
        <div style={{ background: 'var(--canvas)', border: '1px solid var(--border)', borderRadius: '10px', padding: '8px 10px' }}>
          <div style={{ fontSize: '10px', fontWeight: 700, textTransform: 'uppercase', color: 'var(--text-muted)' }}>Total Marks</div>
          <div style={{ fontSize: '18px', fontWeight: 700, color: 'var(--text)' }}>{compliance.totalMarks}</div>
        </div>
        <div style={{ background: 'var(--canvas)', border: '1px solid var(--border)', borderRadius: '10px', padding: '8px 10px' }}>
          <div style={{ fontSize: '10px', fontWeight: 700, textTransform: 'uppercase', color: 'var(--text-muted)' }}>Duplicates</div>
          <div style={{ fontSize: '18px', fontWeight: 700, color: compliance.duplicateCount > 0 ? 'var(--danger)' : 'var(--success)' }}>
            {compliance.duplicateCount || 0}
          </div>
        </div>
        <div style={{ background: 'var(--canvas)', border: '1px solid var(--border)', borderRadius: '10px', padding: '8px 10px' }}>
          <div style={{ fontSize: '10px', fontWeight: 700, textTransform: 'uppercase', color: 'var(--text-muted)' }}>Flagged</div>
          <div style={{ fontSize: '18px', fontWeight: 700, color: compliance.needsReviewCount > 0 ? '#92600A' : 'var(--success)' }}>
            {compliance.needsReviewCount || 0}
          </div>
        </div>
      </div>

      {/* Bloom Target Bar */}
      <div style={{ background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '12px', padding: '12px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px' }}>
          <span style={{ fontSize: '12px', fontWeight: 700, color: 'var(--text)' }}>Cognitive Mix (Target ≤{maxRule}% / ≥{minRule}%)</span>
          <span className={compliance.bloomRuleSatisfied ? 'badge badge-green' : 'badge badge-red'} style={{ fontSize: '10px' }}>
            {compliance.bloomRuleSatisfied ? 'Aligned' : 'Out of target'}
          </span>
        </div>

        <div style={{ height: '12px', borderRadius: '9999px', overflow: 'hidden', display: 'flex', background: 'var(--tint)', border: '1px solid var(--border)' }}>
          <div
            style={{ width: `${Math.min(100, Math.max(0, k12Pct))}%`, background: '#94B0F3', transition: 'width 200ms ease' }}
            title={`K1+K2: ${k12Pct}%`}
          />
          <div
            style={{ width: `${Math.min(100, Math.max(0, k3Pct))}%`, background: '#1D4ED8', transition: 'width 200ms ease' }}
            title={`K3+: ${k3Pct}%`}
          />
        </div>
        <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '11px', color: 'var(--text-muted)', marginTop: '5px' }}>
          <span>K1–K2: <strong>{k12Pct}%</strong></span>
          <span>K3–K6: <strong>{k3Pct}%</strong></span>
        </div>

        {/* Individual K1..K6 marks */}
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(6, minmax(0, 1fr))', gap: '4px', marginTop: '10px' }}>
          {BLOOM_KEYS.map((k) => (
            <div key={k} style={{ textAlign: 'center', background: 'var(--canvas)', borderRadius: '6px', padding: '4px 2px', border: '1px solid var(--border)' }}>
              <div style={{ fontSize: '10px', fontWeight: 700, color: 'var(--text-muted)' }}>{k}</div>
              <div style={{ fontSize: '12px', fontWeight: 700, color: 'var(--text)' }}>{compliance.marksPerBloom?.[k] ?? 0}</div>
            </div>
          ))}
        </div>

        {Array.isArray(compliance.relaxations) && compliance.relaxations.length > 0 && (
          <div style={{ marginTop: '8px', fontSize: '11px', background: 'var(--warning-bg)', color: 'var(--warning-text)', borderRadius: '8px', padding: '6px 8px' }}>
            {compliance.relaxations[compliance.relaxations.length - 1]}
          </div>
        )}
      </div>

      {/* Page Fill Meter */}
      {pageFills.length > 0 && (
        <div style={{ background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '12px', padding: '10px 12px', display: 'flex', flexDirection: 'column', gap: '7px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '6px' }}>
            <span style={{ fontSize: '12px', fontWeight: 700, color: 'var(--text)' }}>Page fill</span>
            <span className="badge badge-blue" style={{ fontSize: '10.5px' }}>
              {totalPagesCount} {totalPagesCount === 1 ? 'page' : 'pages'}
            </span>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: '5px' }}>
            {pageFills.map((pf) => {
              const isLast = pf.pageNumber === totalPagesCount;
              const isWarn = Boolean(pf.lowFill && !isLast);
              return (
                <div key={pf.pageNumber} style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '11px' }}>
                  <span style={{ width: '48px', fontWeight: 600, color: 'var(--text-muted)', flexShrink: 0 }}>
                    Page {pf.pageNumber}
                  </span>
                  <div style={{ flex: 1, height: '8px', borderRadius: '9999px', background: 'var(--canvas)', border: '1px solid var(--border)', overflow: 'hidden' }}>
                    <div
                      style={{
                        width: `${Math.max(4, Math.min(100, pf.fillPercent))}%`,
                        height: '100%',
                        background: isWarn ? '#D97706' : '#1D4ED8',
                        transition: 'width 180ms ease',
                      }}
                    />
                  </div>
                  <span style={{ width: '38px', textAlign: 'right', fontWeight: 700, fontFamily: 'var(--font-mono)', color: isWarn ? '#92600A' : 'var(--text)' }}>
                    {pf.fillPercent}%
                  </span>
                </div>
              );
            })}
          </div>

          {lowFillPages.length > 0 && (
            <div style={{
              marginTop: '2px',
              background: '#FFF8E1',
              border: '1px solid #F6D88C',
              borderRadius: '8px',
              padding: '6px 9px',
              fontSize: '11px',
              color: '#6A4600',
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'center',
              gap: '8px',
              flexWrap: 'wrap',
            }}>
              <span>
                Page {lowFillPages.map((p) => p.pageNumber).join(', ')} under 60% full.
              </span>
              {canTightenFurther && onTightenLayout && (
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  style={{ fontSize: '10.5px', padding: '3px 9px' }}
                  onClick={onTightenLayout}
                >
                  Tighten layout
                </button>
              )}
            </div>
          )}

          {scaledFigs.length > 0 && (
            <div style={{ fontSize: '10.5px', color: '#1D4ED8', fontWeight: 600 }}>
              Figure scaled to fit cleanly in {layoutDensity} layout.
            </div>
          )}
        </div>
      )}

      {compliance.isEgPattern && (
        <div style={{ background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '12px', padding: '10px', display: 'flex', flexDirection: 'column', gap: '6px' }}>
          <div style={{ fontSize: '11px', fontWeight: 700, color: 'var(--text)' }}>Engineering Graphics 5×20 Checks</div>
          <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
            <span className={compliance.egUnitsComplete ? 'badge badge-green' : 'badge badge-red'} style={{ fontSize: '10.5px' }}>
              {compliance.egUnitsComplete ? '5/5 Units Covered' : 'Units Incomplete'}
            </span>
            <span className={compliance.egParityValid ? 'badge badge-green' : 'badge badge-red'} style={{ fontSize: '10.5px' }}>
              {compliance.egParityValid ? '(a)/(b) Parity Valid' : '(a)/(b) Parity Mismatch'}
            </span>
          </div>
          {Array.isArray(compliance.egWarnings) && compliance.egWarnings.length > 0 && (
            <div style={{ fontSize: '11px', color: 'var(--warning-text)', background: 'var(--warning-bg)', borderRadius: '8px', padding: '6px 8px' }}>
              {compliance.egWarnings.join(' · ')}
            </div>
          )}
        </div>
      )}

      {/* Marks per CO & Units Covered */}
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }}>
        <div style={{ background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '12px', padding: '10px' }}>
          <div style={{ fontSize: '11px', fontWeight: 700, color: 'var(--text)', marginBottom: '6px' }}>Marks per CO</div>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px' }}>
            {Object.entries(compliance.marksPerCo || {}).map(([co, m]) => (
              <span
                key={co}
                style={{
                  background: CO_COLORS[co] || '#1D4ED8',
                  color: '#FFFFFF',
                  borderRadius: '9999px',
                  padding: '2px 8px',
                  fontSize: '10.5px',
                  fontWeight: 600,
                }}
              >
                {co}: {m}m
              </span>
            ))}
          </div>
        </div>

        <div style={{ background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '12px', padding: '10px' }}>
          <div style={{ fontSize: '11px', fontWeight: 700, color: 'var(--text)', marginBottom: '6px' }}>Units Covered</div>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px' }}>
            {Object.entries(compliance.unitCoverage || {}).map(([u, count]) => (
              <span key={u} className="badge badge-blue" style={{ fontSize: '10.5px' }}>
                U{u}: {count}Q
              </span>
            ))}
          </div>
        </div>
      </div>

      {/* Word Counts Per Part */}
      {(compliance.avgWordsPerPart && Object.keys(compliance.avgWordsPerPart).length > 0) && (
        <div style={{ background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '12px', padding: '10px' }}>
          <div style={{ fontSize: '11px', fontWeight: 700, color: 'var(--text)', marginBottom: '6px' }}>Word Count Summary (Avg / Max Words)</div>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
            {Object.keys(compliance.avgWordsPerPart).sort().map((partKey) => (
              <span key={partKey} className="badge badge-gray" style={{ fontSize: '10.5px', fontFamily: 'var(--font-mono)' }}>
                Part {partKey}: {compliance.avgWordsPerPart[partKey]} / {compliance.maxWordsPerPart?.[partKey] ?? 0}w
              </span>
            ))}
          </div>
        </div>
      )}

      {/* Flagged / All Slots */}
      <div style={{ background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '12px', padding: '10px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <span style={{ fontSize: '12px', fontWeight: 700, color: 'var(--text)' }}>
            {showAllSlots ? `All Slots (${slots.length})` : `Flagged Slots (${flaggedSlots.length})`}
          </span>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            style={{ padding: '3px 8px', fontSize: '10.5px' }}
            onClick={() => setShowAllSlots((p) => !p)}
          >
            {showAllSlots ? 'Show Flagged Only' : `Show All (${slots.length})`}
          </button>
        </div>

        {displayedSlots.length === 0 ? (
          <div style={{ fontSize: '12px', color: 'var(--success)', padding: '6px 2px' }}>
            ✓ Every question meets all Bloom, marks, uniqueness, and topic rules.
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '6px' }}>
            {displayedSlots.map((sl) => {
              const active = selectedSlotId === sl.slotId;
              const hasSoftWarning = Array.isArray(sl.warnings) && sl.warnings.length > 0;
              const hasNumericWarning = Array.isArray(sl.warningCodes) && sl.warningCodes.includes('NUMERIC_DATA_MISSING');
              return (
                <div
                  key={sl.slotId}
                  role="button"
                  tabIndex={0}
                  onClick={() => onSelectSlot(sl.slotId, { scroll: true })}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      onSelectSlot(sl.slotId, { scroll: true });
                    }
                  }}
                  style={{
                    textAlign: 'left',
                    padding: '8px 10px',
                    borderRadius: '10px',
                    border: `1.5px solid ${active ? 'var(--primary)' : (sl.needsReview || hasSoftWarning) ? '#E5CE85' : 'var(--border)'}`,
                    background: active ? '#E8EDF7' : (sl.needsReview || hasSoftWarning) ? '#FFF9E6' : 'var(--canvas)',
                    cursor: 'pointer',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '4px',
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '11.5px', fontWeight: 700, color: 'var(--text)' }}>
                    <span>{formatSlotChipLabel(sl.slotId)} · {sl.bloomLevel} · {sl.co} · {sl.marks}m</span>
                    <span style={{ fontSize: '10.5px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
                      sim {Number(sl.maxSimilarity || 0).toFixed(2)}
                    </span>
                  </div>
                  {sl.topic && (
                    <div style={{ fontSize: '11px', color: 'var(--text-muted)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {sl.topic}
                    </div>
                  )}
                  {Array.isArray(sl.violations) && sl.violations.length > 0 && (
                    <div style={{ fontSize: '10.5px', color: '#92600A' }}>
                      {sl.violations.join(' · ')}
                    </div>
                  )}
                  {hasSoftWarning && (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '5px', marginTop: '2px' }}>
                      <div style={{ fontSize: '10.5px', color: '#92600A', fontWeight: 600 }}>
                        ⚠ {sl.warnings.join(' · ')}
                      </div>
                      {hasNumericWarning && (
                        <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            style={{ fontSize: '10.5px', padding: '3px 8px', background: '#FFFFFF' }}
                            onClick={(e) => {
                              e.stopPropagation();
                              onFixWithFigure?.(sl.slotId);
                            }}
                          >
                            Fix with a figure
                          </button>
                          <button
                            type="button"
                            className="btn btn-primary btn-sm"
                            style={{ fontSize: '10.5px', padding: '3px 8px' }}
                            onClick={(e) => {
                              e.stopPropagation();
                              onRegenerateWithData?.(sl.slotId);
                            }}
                          >
                            Regenerate with data
                          </button>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
};

export default ExamCompliancePanel;
