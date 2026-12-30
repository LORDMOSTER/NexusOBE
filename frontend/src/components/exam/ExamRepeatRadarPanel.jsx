import React from 'react';
import { formatSlotChipLabel } from './slotHelpers';

const BAND_STYLES = {
  GREEN: { bg: '#EDF5EE', color: '#2F6B35', border: '#B8D9BC', label: 'Low' },
  AMBER: { bg: '#FFF0C2', color: '#6A4600', border: '#E5CE85', label: 'Near Repeat' },
  RED: { bg: '#FDECEB', color: '#B42318', border: '#F5C2BE', label: 'Repeat' },
};

const API_ORIGIN = 'http://localhost:8080';

const ExamRepeatRadarPanel = ({
  scanSummary,
  scanningPaper,
  onRescanPaper,
  selectedSlotInfo,
  slotResult,
  checkingSlot,
  onSelectSlot,
}) => {
  const anyOffline = Boolean(scanSummary?.approximateOfflineMode || slotResult?.approximateOfflineMode);
  const scanSlots = Array.isArray(scanSummary?.slots) ? scanSummary.slots : [];
  const flaggedScanSlots = scanSlots.filter((s) => s.band === 'RED' || s.band === 'AMBER');

  return (
    <div style={{ padding: '14px', overflowY: 'auto', height: '100%', display: 'flex', flexDirection: 'column', gap: '12px' }}>
      {/* Top Paper Summary Line */}
      <div style={{
        background: 'var(--canvas)',
        border: '1px solid var(--border)',
        borderRadius: '12px',
        padding: '10px 12px',
        display: 'flex',
        flexDirection: 'column',
        gap: '6px',
      }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px' }}>
          <span style={{ fontSize: '12.5px', fontWeight: 700, color: 'var(--text)' }}>
            {scanningPaper
              ? 'Scanning paper against archive…'
              : (scanSummary?.summaryText || '0 repeats - 0 near repeats')}
          </span>
          {onRescanPaper && (
            <button
              type="button"
              onClick={onRescanPaper}
              disabled={scanningPaper}
              className="btn btn-secondary btn-sm"
              style={{ padding: '3px 9px', fontSize: '11px' }}
            >
              {scanningPaper ? 'Scanning…' : 'Rescan'}
            </button>
          )}
        </div>

        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '6px', flexWrap: 'wrap' }}>
          <span style={{ fontSize: '11px', color: 'var(--text-muted)' }}>
            Reference only · never blocks saving or completion
          </span>
          {anyOffline && (
            <span style={{
              fontSize: '10.5px',
              fontWeight: 600,
              background: '#FFF0C2',
              color: '#6A4600',
              border: '1px solid #E5CE85',
              borderRadius: '9999px',
              padding: '2px 8px',
            }}>
              Approximate (offline mode)
            </span>
          )}
        </div>
      </div>

      {/* Flagged slots quick jump list */}
      {flaggedScanSlots.length > 0 && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '6px' }}>
          <div style={{ fontSize: '11px', fontWeight: 700, color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
            Paper-wide Matches
          </div>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
            {flaggedScanSlots.map((sl) => {
              const st = BAND_STYLES[sl.band] || BAND_STYLES.GREEN;
              const isSelected = selectedSlotInfo?.slotId === sl.slotId;
              return (
                <button
                  key={sl.slotId}
                  type="button"
                  onClick={() => onSelectSlot?.(sl.slotId, { scroll: true })}
                  style={{
                    border: `1.5px solid ${isSelected ? 'var(--primary)' : st.border}`,
                    background: st.bg,
                    color: st.color,
                    borderRadius: '9999px',
                    padding: '3px 9px',
                    fontSize: '11px',
                    fontWeight: 700,
                    cursor: 'pointer',
                  }}
                >
                  {formatSlotChipLabel(sl.slotId)} · {sl.maxSimilarityPercent ?? 0}%
                </button>
              );
            })}
          </div>
        </div>
      )}

      {/* Selected Slot Top 3 Matches */}
      {!selectedSlotInfo ? (
        <div style={{
          padding: '18px 14px',
          background: '#FFFFFF',
          border: '1px dashed var(--border)',
          borderRadius: '12px',
          fontSize: '12.5px',
          color: 'var(--text-muted)',
          textAlign: 'center',
        }}>
          Select any question row in the paper to view its top 3 archive similarity hits.
        </div>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <span style={{ fontSize: '12px', fontWeight: 700, color: 'var(--text)' }}>
              Matches for {formatSlotChipLabel(selectedSlotInfo.slotId)}
            </span>
            {checkingSlot && (
              <span style={{ fontSize: '11px', color: 'var(--primary)', fontWeight: 600 }}>
                Checking…
              </span>
            )}
          </div>

          {(!slotResult || !Array.isArray(slotResult.hits) || slotResult.hits.length === 0) ? (
            <div style={{
              padding: '14px',
              background: '#EDF5EE',
              border: '1px solid #B8D9BC',
              borderRadius: '12px',
              fontSize: '12px',
              color: '#2F6B35',
            }}>
              {checkingSlot
                ? 'Comparing against archived and upcoming course questions…'
                : 'No similar archive questions found for this slot.'}
            </div>
          ) : (
            slotResult.hits.map((hit, idx) => {
              const band = BAND_STYLES[hit.band] || BAND_STYLES.GREEN;
              const isMasked = hit.visibility === 'MASKED';

              return (
                <div
                  key={idx}
                  style={{
                    background: '#FFFFFF',
                    border: `1px solid ${band.border}`,
                    borderRadius: '12px',
                    padding: '10px 12px',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '6px',
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                    <span style={{
                      background: band.bg,
                      color: band.color,
                      border: `1px solid ${band.border}`,
                      borderRadius: '9999px',
                      padding: '2px 9px',
                      fontSize: '11px',
                      fontWeight: 700,
                      fontFamily: 'var(--font-mono)',
                    }}>
                      {hit.similarityPercent ?? Math.round((hit.similarity || 0) * 100)}% · {band.label}
                    </span>

                    {!isMasked && (
                      <span style={{ fontSize: '11px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
                        {[hit.paperCode, hit.year, hit.partAndNo].filter(Boolean).join(' · ')}
                      </span>
                    )}
                  </div>

                  {isMasked ? (
                    <div style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: '7px',
                      fontSize: '12px',
                      fontWeight: 600,
                      color: 'var(--text-muted)',
                      padding: '4px 0',
                    }}>
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                        <rect x="3" y="11" width="18" height="11" rx="2" ry="2" />
                        <path d="M7 11V7a5 5 0 0 1 10 0v4" />
                      </svg>
                      <span>{hit.text || 'Similar to an upcoming paper'}</span>
                    </div>
                  ) : (
                    <>
                      {hit.text && (
                        <div style={{ fontSize: '12px', color: 'var(--text)', lineHeight: 1.45 }}>
                          {hit.text}
                        </div>
                      )}
                      {hit.imageRef && (
                        <img
                          src={`${API_ORIGIN}${hit.imageRef}`}
                          alt={`Archive match ${hit.paperCode || ''}`}
                          style={{
                            width: '100%',
                            height: 'auto',
                            borderRadius: '6px',
                            border: '1px solid var(--border)',
                            marginTop: '2px',
                          }}
                        />
                      )}
                    </>
                  )}
                </div>
              );
            })
          )}
        </div>
      )}
    </div>
  );
};

export default ExamRepeatRadarPanel;
