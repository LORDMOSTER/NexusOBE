import React, { useState, useEffect, useRef, useMemo, useCallback, useContext } from 'react';
import { useEditor, EditorContent } from '@tiptap/react';
import StarterKit from '@tiptap/starter-kit';
import { Table } from '@tiptap/extension-table';
import { TextAlign } from '@tiptap/extension-text-align';
import { Color } from '@tiptap/extension-color';
import { TextStyle } from '@tiptap/extension-text-style';
import 'katex/dist/katex.min.css';
import '../../components/exam/paper.css';

import { useToast, useConfirm } from '../../components/Notifications';
import { SettingsContext } from '../../context/SettingsContext';
import { validateExamConfig } from '../../utils/examConfigRules';
import {
  downloadExamPdf,
  downloadExamPdfFromStage,
  getPaginatedPageCardsFromEditorStage,
  exportPaginatedPagesToPdf,
  buildPaginatedCardsFromRawHtml,
  downloadAnswerKeyPdf,
  waitForImagesInContainer,
} from '../../utils/examPdf';
import {
  SlotTableRow,
  SlotTableCell,
  SlotTableHeader,
  SubPart,
  InlineMath,
  SlotDataTable,
  McqBlock,
  FigureBlock,
  prepareExamHtmlForEditor,
  createPaperPaginationExtension,
} from '../../components/exam/tiptapSlotExtensions';
import {
  extractSlotFromEditor,
  extractAllSlotsForScan,
  replaceSlotInEditor,
  computeLiveCompliance,
  resolveRowSlotId,
  formatSlotChipLabel,
  insertFigureIntoSlot,
  removeFigureFromSlot,
  countFiguresInEditor,
  listEditorQuestionSlots,
} from '../../components/exam/slotHelpers';
import { measureMmGeometry, PAGE_GAP_PX, findLayoutDensityForTargetPages, computeLivePagination } from '../../components/exam/paperPagination';
import ExamChatPanel from '../../components/exam/ExamChatPanel';
import ExamCompliancePanel from '../../components/exam/ExamCompliancePanel';
import ExamRepeatRadarPanel from '../../components/exam/ExamRepeatRadarPanel';
import InsertFigureDrawer from '../../components/exam/InsertFigureDrawer';
import DrawioModal from '../../components/exam/DrawioModal';
import {
  VaultSealConfirmModal,
  VaultLockedModal,
  VaultReasonModal,
  downloadExamDocxWithVault,
} from '../../components/exam/VaultModals';

/* ── Aurora spin keyframes (Paper styling lives exclusively in paper.css) ── */
const STYLES = `
@keyframes aurora-spin { to { transform: rotate(360deg); } }
@keyframes aurora-orb-glow {
  0%   { box-shadow: 0 0 40px rgba(29,78,216,0.6), 0 0 80px rgba(29,78,216,0.3), inset 0 0 20px rgba(29,78,216,0.2); }
  33%  { box-shadow: 0 0 50px rgba(29,78,216,0.7), 0 0 90px rgba(29,78,216,0.3), inset 0 0 20px rgba(29,78,216,0.2); }
  66%  { box-shadow: 0 0 45px rgba(232,168,124,0.6), 0 0 80px rgba(232,168,124,0.3), inset 0 0 20px rgba(232,168,124,0.2); }
  100% { box-shadow: 0 0 40px rgba(29,78,216,0.6), 0 0 80px rgba(29,78,216,0.3), inset 0 0 20px rgba(29,78,216,0.2); }
}
@keyframes aurora-orb-rotate {
  0%   { transform: rotate(0deg); }
  100% { transform: rotate(360deg); }
}
@keyframes aurora-ring-1 {
  0%   { transform: rotate(0deg) scale(1); opacity: 0.5; }
  50%  { opacity: 0.8; transform: rotate(180deg) scale(1.05); }
  100% { transform: rotate(360deg) scale(1); opacity: 0.5; }
}
@keyframes aurora-ring-2 {
  0%   { transform: rotate(0deg) scale(1.1); opacity: 0.3; }
  50%  { opacity: 0.6; transform: rotate(-180deg) scale(1.15); }
  100% { transform: rotate(-360deg) scale(1.1); opacity: 0.3; }
}
@keyframes float-pulse {
  0%, 100% { transform: translateY(0) scale(1); }
  50% { transform: translateY(-6px) scale(1.02); }
}
@keyframes nxPhraseFade {
  0%   { opacity: 0; transform: translateY(4px); }
  100% { opacity: 1; transform: translateY(0); }
}
`;

/* ── Field component ── */
const Field = ({ label, children }) => (
  <div>
    <label style={{ display: 'block', fontSize: '12px', fontWeight: 600, color: 'var(--text-secondary)', marginBottom: '6px', fontFamily: 'var(--font-body)' }}>
      {label}
    </label>
    {children}
  </div>
);

/* ── Enterprise input styles ── */
const inputStyle = {
  width: '100%', padding: '10px 14px',
  border: '1px solid var(--border-default)',
  borderRadius: 'var(--radius-sm)', background: 'var(--surface-card)',
  color: 'var(--text-primary)', fontSize: '13px',
  fontFamily: 'var(--font-body)',
  outline: 'none', transition: 'border-color 0.15s ease, box-shadow 0.15s ease',
  boxSizing: 'border-box',
};
const selectStyle = {
  ...inputStyle,
  cursor: 'pointer',
  WebkitAppearance: 'none',
  backgroundImage: `url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='14' height='14' viewBox='0 0 24 24' fill='none' stroke='%2364748B' stroke-width='2'%3E%3Cpolyline points='6 9 12 15 18 9'/%3E%3C/svg%3E")`,
  backgroundRepeat: 'no-repeat',
  backgroundPosition: 'right 12px center',
  paddingRight: '36px',
};

/* ── AI Orb loading animation with mixed rotating status phrases & percentage bar ── */
const getDynamicPhrases = (part) => ([
  'Analysing 5-unit syllabus topics…',
  'Mapping Course Outcomes (CO1–CO5)…',
  'Balancing Bloom’s Taxonomy levels (K1–K6)…',
  'Checking past year archive papers…',
  `Drafting Part ${part} stems & mark splits…`,
  'Validating question depth & uniqueness…',
]);

const AuroraOrb = ({ part, percent = 0 }) => {
  const phrases = useMemo(() => getDynamicPhrases(part || 'A'), [part]);
  const [phraseIdx, setPhraseIdx] = useState(0);

  useEffect(() => {
    setPhraseIdx(0);
    const id = setInterval(() => {
      setPhraseIdx((prev) => (prev + 1) % phrases.length);
    }, 1900);
    return () => clearInterval(id);
  }, [phrases]);

  const pct = Math.max(0, Math.min(100, Math.round(percent || 0)));

  return (
    <div style={{
      position: 'absolute', inset: 0, zIndex: 25,
      background: 'rgba(248,243,241,0.92)',
      backdropFilter: 'blur(8px)',
      display: 'flex', flexDirection: 'column',
      alignItems: 'center', justifyContent: 'center',
      borderRadius: '14px', gap: '20px', padding: '24px',
    }}>
      <div style={{ position: 'relative', width: 120, height: 120, animation: 'float-pulse 2.5s ease-in-out infinite' }}>
        <div style={{
          position: 'absolute', inset: -20, borderRadius: '50%',
          border: '1px solid rgba(29,78,216,0.25)',
          animation: 'aurora-ring-2 4s linear infinite',
        }}/>
        <div style={{
          position: 'absolute', inset: -10, borderRadius: '50%',
          border: '1px solid rgba(29,78,216,0.35)',
          animation: 'aurora-ring-1 3s linear infinite',
        }}/>
        <div style={{
          position: 'absolute', inset: 0, borderRadius: '50%',
          background: 'conic-gradient(from 0deg, #1D4ED8, #142766, #1D4ED8, #1D4ED8)',
          animation: 'aurora-orb-rotate 2s linear infinite, aurora-orb-glow 3s ease-in-out infinite',
          padding: '3px',
        }}>
          <div style={{
            width: '100%', height: '100%', borderRadius: '50%',
            background: '#FFFFFF',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
          }}>
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="url(#gg)" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
              <defs>
                <linearGradient id="gg" x1="0" y1="0" x2="24" y2="24">
                  <stop offset="0%" stopColor="#1D4ED8"/>
                  <stop offset="100%" stopColor="#142766"/>
                </linearGradient>
              </defs>
              <polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>
            </svg>
          </div>
        </div>
      </div>

      <div style={{ textAlign: 'center', maxWidth: '380px', width: '100%' }}>
        <div style={{
          fontFamily: "'Space Grotesk', sans-serif", fontSize: '18px', fontWeight: 700,
          color: '#0B1324', marginBottom: '6px',
        }}>
          {`AI crafting Part ${part} questions`}
        </div>
        <div
          key={phraseIdx}
          style={{
            fontFamily: "'Inter', sans-serif",
            fontSize: '13px',
            color: '#526079',
            minHeight: '20px',
            animation: 'nxPhraseFade 320ms ease',
          }}
        >
          {phrases[phraseIdx]}
        </div>

        {/* Live Percentage Progress Bar */}
        <div style={{ marginTop: '14px', width: '100%' }}>
          <div style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            fontSize: '12px',
            fontWeight: 600,
            color: '#526079',
            marginBottom: '6px',
          }}>
            <span>Generating Part {part}</span>
            <span style={{ fontFamily: "'JetBrains Mono', monospace", fontWeight: 700, color: '#1D4ED8' }}>
              {pct}%
            </span>
          </div>
          <div style={{
            width: '100%',
            height: '8px',
            borderRadius: '9999px',
            background: '#DCE2EC',
            overflow: 'hidden',
          }}>
            <div style={{
              width: `${pct}%`,
              height: '100%',
              borderRadius: '9999px',
              background: 'linear-gradient(90deg, #1D4ED8 0%, #2563EB 100%)',
              transition: 'width 320ms ease',
            }} />
          </div>
        </div>
      </div>
    </div>
  );
};

/* ── TipTap Toolbar ── */
const MenuBar = ({ editor, onOpenFigureDrawer }) => {
  if (!editor) return null;

  return (
    <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', alignItems: 'center' }}>
      <button type="button" onClick={() => editor.chain().focus().toggleBold().run()} disabled={!editor.can().chain().focus().toggleBold().run()} className={`neo-button btn-sm ${editor.isActive('bold') ? 'active' : ''}`}>Bold</button>
      <button type="button" onClick={() => editor.chain().focus().toggleItalic().run()} disabled={!editor.can().chain().focus().toggleItalic().run()} className={`neo-button btn-sm ${editor.isActive('italic') ? 'active' : ''}`}>Italic</button>
      <button type="button" onClick={() => editor.chain().focus().setTextAlign('left').run()} className={`neo-button btn-sm ${editor.isActive({ textAlign: 'left' }) ? 'active' : ''}`}>Left</button>
      <button type="button" onClick={() => editor.chain().focus().setTextAlign('center').run()} className={`neo-button btn-sm ${editor.isActive({ textAlign: 'center' }) ? 'active' : ''}`}>Center</button>
      <button type="button" onClick={() => editor.chain().focus().setTextAlign('right').run()} className={`neo-button btn-sm ${editor.isActive({ textAlign: 'right' }) ? 'active' : ''}`}>Right</button>

      <div style={{ width: '1px', height: '20px', background: '#DCE2EC', margin: '0 2px' }} />

      <button type="button" onClick={() => editor.chain().focus().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run()} className="neo-button btn-sm">Insert Table</button>
      {onOpenFigureDrawer && (
        <button
          type="button"
          onClick={() => onOpenFigureDrawer('library')}
          className="neo-button btn-sm"
          style={{ display: 'inline-flex', alignItems: 'center', gap: '5px' }}
          title="Insert diagram or image into selected question"
        >
          <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <rect x="3" y="3" width="18" height="18" rx="2" ry="2" />
            <circle cx="8.5" cy="8.5" r="1.5" />
            <polyline points="21 15 16 10 5 21" />
          </svg>
          <span>Insert figure</span>
        </button>
      )}
      <button type="button" onClick={() => editor.chain().focus().addColumnBefore().run()} disabled={!editor.can().addColumnBefore()} className="neo-button btn-sm">Add Col Before</button>
      <button type="button" onClick={() => editor.chain().focus().addColumnAfter().run()} disabled={!editor.can().addColumnAfter()} className="neo-button btn-sm">Add Col After</button>
      <button type="button" onClick={() => editor.chain().focus().deleteColumn().run()} disabled={!editor.can().deleteColumn()} className="neo-button btn-sm">Delete Col</button>
      <button type="button" onClick={() => editor.chain().focus().addRowBefore().run()} disabled={!editor.can().addRowBefore()} className="neo-button btn-sm">Add Row Before</button>
      <button type="button" onClick={() => editor.chain().focus().addRowAfter().run()} disabled={!editor.can().addRowAfter()} className="neo-button btn-sm">Add Row After</button>
      <button type="button" onClick={() => editor.chain().focus().deleteRow().run()} disabled={!editor.can().deleteRow()} className="neo-button btn-sm">Delete Row</button>
      <button type="button" onClick={() => editor.chain().focus().deleteTable().run()} disabled={!editor.can().deleteTable()} className="neo-button btn-sm" style={{ color: 'var(--danger-edge)' }}>Delete Table</button>
    </div>
  );
};

function escHtml(s) {
  return String(s || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
}

function renderSlotContentToCellHtml(content, slotId = '', paperLanguage = 'EN') {
  if (!content) return '';
  const lang = String(paperLanguage || 'EN').toUpperCase();
  const isTaOnly = lang === 'TA';
  const isBilingual = lang === 'BILINGUAL';

  if (Array.isArray(content.options) && content.options.length > 0) {
    const optsJson = JSON.stringify(content.options);
    const stemEn = content.stem || '';
    const stemTa = content.stemTa || '';
    const visibleStem = (isTaOnly && stemTa) ? stemTa : stemEn;
    const optsHtml = content.options
      .map((o, idx) => {
        const lbl = o?.label || ['A', 'B', 'C', 'D'][idx] || String(idx + 1);
        const txtEn = o?.text || '';
        const txtTa = o?.textTa || '';
        const visTxt = (isTaOnly && txtTa) ? txtTa : txtEn;
        return `<div class="nx-mcq-option" data-label="${escHtml(lbl)}"><span class="nx-mcq-opt-label">(${escHtml(lbl)})</span> <span class="nx-mcq-opt-text${isTaOnly ? ' nx-ta-text' : ''}"${isTaOnly ? ' lang="ta"' : ''}>${escHtml(visTxt)}</span>${isBilingual && txtTa ? `<div class="nx-ta-line" lang="ta">${escHtml(txtTa)}</div>` : ''}</div>`;
      })
      .join('');
    return `<div class="nx-mcq-block" data-type="mcq-block" data-slot="${escHtml(slotId)}" data-stem="${escHtml(visibleStem)}" data-en-stem="${escHtml(stemEn)}" data-ta-stem="${escHtml(stemTa)}" data-paper-language="${escHtml(lang)}" data-correct-label="${escHtml(content.correctLabel || 'A')}" data-explanation="${escHtml(content.explanation || '')}" data-options-json="${escHtml(optsJson)}"><div class="nx-mcq-stem${isTaOnly ? ' nx-ta-text' : ''}"${isTaOnly ? ' lang="ta"' : ''}>${escHtml(visibleStem)}</div>${isBilingual && stemTa ? `<div class="nx-ta-line" lang="ta">${escHtml(stemTa)}</div>` : ''}<div class="nx-mcq-options">${optsHtml}</div></div>`;
  }
  let out = '';
  const hasSubparts = Array.isArray(content.subparts) && content.subparts.length > 0;
  if (!hasSubparts && content.stem) {
    if (isTaOnly && content.stemTa) {
      out += `<p class="nx-ta-text" lang="ta" data-en-text="${escHtml(content.stem)}">${escHtml(content.stemTa)}</p>`;
    } else {
      out += `<p>${escHtml(content.stem)}</p>`;
      if (isBilingual && content.stemTa) {
        out += `<p class="nx-ta-line" lang="ta">${escHtml(content.stemTa)}</p>`;
      }
    }
  }
  if (content.figure && content.figure.figureId) {
    const fId = String(content.figure.figureId);
    const fCap = content.figure.caption || '';
    const fSize = content.figure.widthSize || 'M';
    const fPct = content.figure.widthPercent || 65;
    const fAlign = content.figure.alignment || 'center';
    out += `<figure class="nx-figure-block" data-type="figure-block" data-figure-id="${escHtml(fId)}" data-src="/api/figures/${escHtml(fId)}/image" data-caption="${escHtml(fCap)}" data-width-size="${escHtml(fSize)}" data-width-percent="${fPct}" data-alignment="${escHtml(fAlign)}" data-facts-confirmed="true" style="text-align:${escHtml(fAlign)};"><img class="nx-figure-img" src="http://localhost:8080/api/figures/${escHtml(fId)}/image" alt="${escHtml(fCap || 'Figure')}" style="width:${fPct}%;max-width:100%;height:auto;" /><figcaption class="nx-figure-caption">Fig. 1${fCap ? ` — ${escHtml(fCap)}` : ''}</figcaption></figure>`;
  }
  if (hasSubparts) {
    const romans = ['i', 'ii', 'iii'];
    content.subparts.forEach((sp, i) => {
      const code = romans[i] || String(i + 1);
      const txtEn = sp.text || '';
      const txtTa = sp.textTa || '';
      const visTxt = (isTaOnly && txtTa) ? txtTa : txtEn;
      out += `<div class="nx-subpart-row" data-subpart="true" data-label="${code}" data-marks="${sp.marks}" data-en-text="${escHtml(txtEn)}" data-ta-text="${escHtml(txtTa)}" data-text-align="left" style="text-align:left"><span class="nx-subpart-label" data-subpart-label="true">(${code})</span><span class="nx-subpart-text${isTaOnly ? ' nx-ta-text' : ''}" data-subpart-text="true"${isTaOnly ? ' lang="ta"' : ''}>${escHtml(visTxt)}</span><span class="nx-subpart-marks" data-subpart-marks="true">(${sp.marks})</span></div>`;
      if (isBilingual && txtTa) {
        out += `<p class="nx-ta-line" lang="ta">(${code}) ${escHtml(txtTa)}</p>`;
      }
    });
  }
  if (content.table && Array.isArray(content.table.rows) && content.table.rows.length > 0) {
    out += `<table class="nx-slot-subtable" border="1" cellpadding="3" cellspacing="0"><tbody>`;
    if (Array.isArray(content.table.headers) && content.table.headers.length > 0) {
      const hdrsTa = Array.isArray(content.table.headersTa) ? content.table.headersTa : [];
      out += `<tr>${content.table.headers.map((h, hIdx) => {
        const ht = hdrsTa[hIdx] || '';
        if (isTaOnly && ht) return `<th><span class="nx-ta-text" lang="ta">${escHtml(ht)}</span></th>`;
        if (isBilingual && ht) return `<th>${escHtml(h)}<br/><span class="nx-ta-line" lang="ta">${escHtml(ht)}</span></th>`;
        return `<th>${escHtml(h)}</th>`;
      }).join('')}</tr>`;
    }
    content.table.rows.forEach((row) => {
      out += `<tr>${(row || []).map((c) => `<td>${escHtml(c)}</td>`).join('')}</tr>`;
    });
    out += `</tbody></table>`;
  }
  return out;
}

function buildRowsFromPlanAndFinishedSlots(plan, finishedSlots) {
  if (!plan?.slots) return { aHtml: '', bHtml: '', cHtml: '', qHtml: '' };
  const byId = {};
  (finishedSlots || []).forEach((r) => {
    if (r?.slot?.id) byId[r.slot.id] = r;
  });

  const groupForSlot = (s) => {
    const m = String(s?.id || '').match(/^[ABCQM](\d+)/i);
    if (m) return `Q${m[1]}`;
    const mq = String(s?.qNo || '').match(/(\d+)/);
    return mq ? `Q${mq[1]}` : (s?.id || '');
  };

  const buildPart = (part) => {
    const partSlots = plan.slots.filter((s) => s.part === part);
    const pLang = plan?.paperLanguage || 'EN';
    if (partSlots.length === 0) return '';
    if (part === 'A' || part === 'Q') {
      return partSlots.map((s) => {
        const res = byId[s.id];
        const grp = groupForSlot(s);
        const cellHtml = res ? renderSlotContentToCellHtml(res.content, s.id, pLang) : `<p style="color:#64748B;">Generating ${s.qNo} (${s.topic})…</p>`;
        return `<tr data-slot="${s.id}" data-slot-group="${grp}"><td>${escHtml(s.qNo)}</td><td>${cellHtml}</td><td>${escHtml(s.co)}</td><td>${escHtml(s.bloomLevel)}</td><td>${s.marks}</td></tr>`;
      }).join('');
    }
    const pairs = [];
    const seen = new Set();
    partSlots.forEach((s) => {
      const pid = s.pairId || s.id;
      if (seen.has(pid)) return;
      seen.add(pid);
      const a = partSlots.find((x) => (x.pairId || x.id) === pid && x.choice === 'a') || s;
      const b = partSlots.find((x) => (x.pairId || x.id) === pid && x.choice === 'b');
      const grp = groupForSlot(a);
      const aRes = byId[a.id];
      const bRes = b ? byId[b.id] : null;
      const isMainEg = part === 'MAIN';
      const wrapEg = (inner, resObj, marksVal) => {
        const tplTag = resObj?.content?.templateId
          ? `<div class="nx-editor-only nx-template-tag" data-editor-only="true" contenteditable="false">Template: ${escHtml(resObj.content.templateId)}${resObj.content.problemType ? ` · ${escHtml(resObj.content.problemType)}` : ''}${resObj.content.seed != null ? ` · Seed ${resObj.content.seed}` : ''}</div>`
          : '';
        if (!isMainEg || (resObj?.content?.subparts && resObj.content.subparts.length > 0)) {
          return inner + tplTag;
        }
        return `<div class="nx-eg-choice-wrap">${inner}<span class="nx-eg-choice-marks" aria-hidden="true">(${marksVal})</span></div>${tplTag}`;
      };
      const aCellRaw = aRes ? renderSlotContentToCellHtml(aRes.content, a.id, pLang) : `<p style="color:#64748B;">Generating ${a.qNo} (${a.topic})…</p>`;
      const aCell = wrapEg(aCellRaw, aRes, a.marks);
      let html = `<tr data-slot="${a.id}" data-slot-group="${grp}" data-slot-role="a"><td>${escHtml(a.qNo)}</td><td>${aCell}</td><td rowspan="3">${escHtml(a.co)}</td><td rowspan="3">${escHtml(a.bloomLevel)}</td><td rowspan="3">${a.marks}</td></tr>`;
      if (b) {
        const bCellRaw = bRes ? renderSlotContentToCellHtml(bRes.content, b.id, pLang) : `<p style="color:#64748B;">Generating ${b.qNo} (${b.topic})…</p>`;
        const bCell = wrapEg(bCellRaw, bRes, b.marks);
        html += `<tr data-slot="${pid}-or" data-slot-group="${grp}" data-slot-role="or"><td colspan="2" class="nx-or-cell">Or</td></tr>`;
        html += `<tr data-slot="${b.id}" data-slot-group="${grp}" data-slot-role="b"><td>(b)</td><td>${bCell}</td></tr>`;
      }
      pairs.push(html);
    });
    return pairs.join('');
  };

  return {
    aHtml: buildPart('A'),
    bHtml: buildPart('B'),
    cHtml: buildPart('C'),
    qHtml: buildPart('Q'),
    mHtml: buildPart('MAIN'),
  };
}

function formatLocalYyyyMmDd(d) {
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function parseLocalYyyyMmDd(str) {
  if (!str || typeof str !== 'string') return null;
  const m = str.trim().match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (!m) return null;
  const y = Number(m[1]);
  const mo = Number(m[2]);
  const d = Number(m[3]);
  const dt = new Date(y, mo - 1, d);
  if (dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== d) return null;
  return dt;
}

function getNextWorkingDayStr(baseDate = new Date()) {
  const dt = new Date(baseDate.getFullYear(), baseDate.getMonth(), baseDate.getDate());
  dt.setDate(dt.getDate() + 1);
  while (dt.getDay() === 0) {
    dt.setDate(dt.getDate() + 1);
  }
  return formatLocalYyyyMmDd(dt);
}

function getNextMondayStr(baseDate = new Date()) {
  const dt = new Date(baseDate.getFullYear(), baseDate.getMonth(), baseDate.getDate());
  const day = dt.getDay();
  const diff = day === 0 ? 1 : (8 - day);
  dt.setDate(dt.getDate() + diff);
  return formatLocalYyyyMmDd(dt);
}

function cleanDisplayStr(val) {
  if (val == null) return '';
  const s = String(val).trim();
  if (!s || s.toLowerCase() === 'null' || s.toLowerCase() === 'undefined') return '';
  return s;
}

// Unique per browser tab in memory (sent via X-Client-Session on every exam request)
const TAB_CLIENT_SESSION_ID = (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function')
  ? crypto.randomUUID()
  : `tab_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`;

const conflictBackupKey = (examId) => `nx_conflict_backup_${examId}`;

function saveConflictBackupToSession(examId, payload) {
  if (!examId) return;
  try {
    sessionStorage.setItem(conflictBackupKey(examId), JSON.stringify({
      ...payload,
      backedUpAt: new Date().toISOString(),
    }));
  } catch {
    // ignore storage quota errors
  }
}

function loadConflictBackupFromSession(examId) {
  if (!examId) return null;
  try {
    const raw = sessionStorage.getItem(conflictBackupKey(examId));
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

function clearConflictBackupFromSession(examId) {
  if (!examId) return;
  try {
    sessionStorage.removeItem(conflictBackupKey(examId));
  } catch {
    // ignore
  }
}

function formatTimeHhMm(val) {
  if (!val) return '';
  const dt = val instanceof Date ? val : new Date(val);
  if (Number.isNaN(dt.getTime())) return '';
  return dt.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false });
}

/* ─────────────────────────────────────────────────────────────
   MAIN COMPONENT
   ───────────────────────────────────────────────────────────── */
const ExamWizard = ({ currentUser, resumeExamId, initialCourseId, requestContext, onExit }) => {
  const toast = useToast();
  const confirm = useConfirm();
  const { setReviewFocusMode } = useContext(SettingsContext) || {};
  const [wizardStep, setWizardStep] = useState(1); // 1: Configure, 2: Generate, 3: Review, 4: Finish
  const [loadedRequestCtx, setLoadedRequestCtx] = useState(requestContext || null);
  const [historyDrawerOpen, setHistoryDrawerOpen] = useState(false);
  const [versionsList, setVersionsList] = useState([]);
  const [versionsLoading, setVersionsLoading] = useState(false);
  const [restoringVersion, setRestoringVersion] = useState(null);
  const [approvalStatus, setApprovalStatus] = useState('NOT_SUBMITTED');
  const [approvedFooter, setApprovedFooter] = useState('');
  const [includeApprovalFooter, setIncludeApprovalFooter] = useState(true);
  const [submittingApproval, setSubmittingApproval] = useState(false);
  const [bankDrawerOpen, setBankDrawerOpen] = useState(false);
  const [bankCandidates, setBankCandidates] = useState([]);
  const [bankLoading, setBankLoading] = useState(false);
  const [showCoolingSwap, setShowCoolingSwap] = useState(false);
  const [figureDrawerOpen, setFigureDrawerOpen] = useState(false);
  const [figureDrawerTab, setFigureDrawerTab] = useState('library');
  const [writingFromFigure, setWritingFromFigure] = useState(false);
  const [courseFigurePolicy, setCourseFigurePolicy] = useState({ policy: 'ALLOW', cap: 4 });
  const [answerKeyItems, setAnswerKeyItems] = useState([]);
  const [answerKeyIsQuiz, setAnswerKeyIsQuiz] = useState(false);
  const [compactQuizKey, setCompactQuizKey] = useState('');
  const [answerKeyNotice, setAnswerKeyNotice] = useState('AI draft - faculty must verify');
  const [akLoading, setAkLoading] = useState(false);
  const [akGenerating, setAkGenerating] = useState(false);
  const [akRegenSlotId, setAkRegenSlotId] = useState(null);
  const [akSavingSlotId, setAkSavingSlotId] = useState(null);
  const [savedExamId, setSavedExamId] = useState(null);
  const [examStatus, setExamStatus] = useState('DRAFT');
  const [examStage, setExamStage] = useState('CONFIGURE');
  const [vaultState, setVaultState] = useState('OPEN');
  const [releaseAtDisplay, setReleaseAtDisplay] = useState('');
  const [sealedConfidentialHeader, setSealedConfidentialHeader] = useState('');
  const [sealModalOpen, setSealModalOpen] = useState(false);
  const [sealingPaper, setSealingPaper] = useState(false);
  const [vaultChallenge, setVaultChallenge] = useState(null);
  const [tamilVerifiedMap, setTamilVerifiedMap] = useState({});
  const [downloadingWord, setDownloadingWord] = useState(false);
  const [layoutDensity, setLayoutDensity] = useState('NORMAL');
  const [fitPagesInput, setFitPagesInput] = useState('');
  const [fitStatusNote, setFitStatusNote] = useState('');
  const [examVersion, setExamVersion] = useState(0);
  const examVersionRef = useRef(0);
  const syncExamVersion = useCallback((v) => {
    if (typeof v === 'number' && !Number.isNaN(v)) {
      examVersionRef.current = v;
      setExamVersion(v);
    }
  }, []);
  const [partGenPercent, setPartGenPercent] = useState(0);
  const [lastAutosaveAt, setLastAutosaveAt] = useState(null);
  const [autosaveStatus, setAutosaveStatus] = useState('idle'); // idle | saving | saved | retrying | conflict | error
  const [versionConflict, setVersionConflict] = useState(false);
  const [conflictDetails, setConflictDetails] = useState(null); // { currentVersion, lastSavedBy }
  const [pendingRestoreBackup, setPendingRestoreBackup] = useState(null);
  const [lockState, setLockState] = useState({ acquired: false, readOnly: false, sameUserOtherTab: false, lockedByName: '' });
  const [initialLoadedExamDate, setInitialLoadedExamDate] = useState(null);
  const [savingStatus, setSavingStatus] = useState(null);
  const [hasUnsavedChanges, setHasUnsavedChanges] = useState(false);
  const hasUnsavedRef = useRef(false);
  const autosaveInFlightRef = useRef(false);
  const pendingAutosaveRef = useRef(false);
  const retryingAutosaveTimerRef = useRef(null);

  const todayLocalStr = formatLocalYyyyMmDd(new Date());

  const resolvedTeacherId = (() => {
    if (currentUser?.id) return currentUser.id;
    try {
      const stored = JSON.parse(localStorage.getItem('user') || '{}');
      return stored?.id || 1;
    } catch {
      return 1;
    }
  })();

  const authHeaders = useMemo(() => {
    const h = { 'X-Client-Session': TAB_CLIENT_SESSION_ID };
    if (resolvedTeacherId) h['X-User-Id'] = String(resolvedTeacherId);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [resolvedTeacherId, currentUser]);

  const [wizardSessionKey] = useState(() => `nx_wizard_cfg_${resumeExamId || `new_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`}`);

  const [config, setConfig] = useState(() => {
    const baseCfg = {
      subject: '', examType: 'CAT-1', pattern: 1,
      teacherId: resolvedTeacherId, courseId: '',
      date: getNextWorkingDayStr(), session: 'FN',
      paperLanguage: 'EN',
      department: '', yearSem: '',
      maxMarks: '100', duration: '3 Hours',
      degreeExamTitle: 'B.E. / B.Tech. DEGREE EXAMINATIONS',
      regulations: 'Regulations 2021',
      paperCode: '',
    };
    if (resumeExamId) return baseCfg;
    try {
      const savedSessionCfg = sessionStorage.getItem(`nx_wizard_cfg_new`);
      if (savedSessionCfg) {
        const parsed = JSON.parse(savedSessionCfg);
        if (parsed && typeof parsed === 'object') {
          return { ...baseCfg, ...parsed, teacherId: resolvedTeacherId };
        }
      }
    } catch {
      // ignore storage errors
    }
    return baseCfg;
  });

  // Persist wizard config in sessionStorage keyed per wizard session (cleared on Finish/Discard/Save & Exit)
  useEffect(() => {
    try {
      const storageKey = savedExamId ? `nx_wizard_cfg_${savedExamId}` : wizardSessionKey;
      sessionStorage.setItem(storageKey, JSON.stringify(config));
      if (!savedExamId) {
        sessionStorage.setItem('nx_wizard_cfg_new', JSON.stringify(config));
      }
    } catch {
      // ignore quota errors
    }
  }, [config, savedExamId, wizardSessionKey]);

  const clearWizardSessionConfig = useCallback(() => {
    try {
      sessionStorage.removeItem(wizardSessionKey);
      sessionStorage.removeItem('nx_wizard_cfg_new');
      if (savedExamId) sessionStorage.removeItem(`nx_wizard_cfg_${savedExamId}`);
    } catch {
      // ignore
    }
  }, [wizardSessionKey, savedExamId]);
  const [dateError, setDateError] = useState('');

  const [settings, setSettings] = useState(null);
  const [courses, setCourses] = useState([]);
  const [courseReadiness, setCourseReadiness] = useState(null);
  const [archiveReadiness, setArchiveReadiness] = useState(null);
  const [serverConfigErrors, setServerConfigErrors] = useState([]);
  const [filteredCourses, setFilteredCourses] = useState([]);
  const [showDropdown, setShowDropdown] = useState(false);
  const [departments, setDepartments] = useState([]);
  const [showDeptDropdown, setShowDeptDropdown] = useState(false);
  const [partAHtml, setPartAHtml] = useState('');
  const [partBHtml, setPartBHtml] = useState('');
  const [partCHtml, setPartCHtml] = useState('');
  const [partQHtml, setPartQHtml] = useState('');
  const [partMHtml, setPartMHtml] = useState('');
  const [generatingPart, setGeneratingPart] = useState(null);
  const [jobProgress, setJobProgress] = useState(null); // { completed, total, partProgress, jobId }
  const [activeJobId, setActiveJobId] = useState(null);
  const [finishedSlotsList, setFinishedSlotsList] = useState([]);
  const [manualFallbackSlots, setManualFallbackSlots] = useState([]);
  const [resumedIntoReview, setResumedIntoReview] = useState(false);

  // Step 3 Workspace State
  const [examPlan, setExamPlan] = useState(null);
  const [slotMetaMap, setSlotMetaMap] = useState({});
  const [backendCompliance, setBackendCompliance] = useState(null);
  const [liveCompliance, setLiveCompliance] = useState(null);
  const [repeatScanSummary, setRepeatScanSummary] = useState(null);
  const [scanningPaperRadar, setScanningPaperRadar] = useState(false);
  const [slotRadarResult, setSlotRadarResult] = useState(null);
  const [checkingSlotRadar, setCheckingSlotRadar] = useState(false);
  const [viewMode, setViewMode] = useState('editor'); // 'editor' | 'preview'
  const [rightTab, setRightTab] = useState('chat'); // 'chat' | 'compliance' | 'radar'
  const [railCollapsed, setRailCollapsed] = useState(false);

  // Slot Selection & Inline Bubble
  const [selectedSlotId, setSelectedSlotId] = useState(null);
  const [selectedText, setSelectedText] = useState('');
  const [selectionBubble, setSelectionBubble] = useState(null); // { top, left, text, slotId }

  // Chat History keyed strictly by examId (server DB source of truth)
  const [chatByExamId, setChatByExamId] = useState({});
  const [chatMessages, setChatMessages] = useState([]);
  const [chatSending, setChatSending] = useState(false);
  const [chatAttemptText, setChatAttemptText] = useState('');
  const [prefillDiagramIdea, setPrefillDiagramIdea] = useState(null);

  // Paginated A4 stage & ResizeObserver scaling
  const leftDeskRef = useRef(null);
  const stageRef = useRef(null);
  const [paperScale, setPaperScale] = useState(1);
  const [paginationInfo, setPaginationInfo] = useState(() => ({
    pageCount: 1,
    metrics: measureMmGeometry(),
    breaks: [],
  }));
  const [previewPagesHtml, setPreviewPagesHtml] = useState([]);
  const [groupOutlineRect, setGroupOutlineRect] = useState(null);

  const wrapperRef = useRef(null);
  const deptWrapperRef = useRef(null);
  const complianceTimerRef = useRef(null);
  const pollTimerRef = useRef(null);
  const chatInputFocusRef = useRef(null);
  const suppressDirtyRef = useRef(false);

  // Load persisted chat history for current savedExamId from GET /api/exams/{id}/chat
  useEffect(() => {
    if (!savedExamId) {
      setChatMessages([]);
      return;
    }
    let cancelled = false;
    setChatMessages(chatByExamId[savedExamId] || []);
    (async () => {
      try {
        const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/chat`, { headers: authHeaders });
        if (!res.ok || cancelled) return;
        const rows = await res.json();
        if (cancelled || !Array.isArray(rows)) return;
        const mapped = rows.map((r) => {
          let proposals = null;
          if (r.proposalJson) {
            try { proposals = JSON.parse(r.proposalJson); } catch { proposals = null; }
          }
          return {
            id: `db_${r.id}`,
            dbId: r.id,
            role: String(r.role || 'USER').toLowerCase(),
            slotLabel: r.slotLabel || null,
            text: r.content || '',
            proposals: Array.isArray(proposals) ? proposals : undefined,
            createdAt: r.createdAt,
          };
        });
        setChatMessages(mapped);
        setChatByExamId((prev) => ({ ...prev, [savedExamId]: mapped }));
      } catch {
        // Keep in-memory state if offline
      }
    })();
    return () => { cancelled = true; };
  }, [savedExamId, authHeaders]);

  const persistMessages = useCallback((nextMsgs, targetExamId = savedExamId) => {
    setChatMessages(nextMsgs);
    if (targetExamId) {
      setChatByExamId((prev) => ({ ...prev, [targetExamId]: nextMsgs.slice(-50) }));
    }
  }, [savedExamId]);

  // Helper to detect active slot from TipTap selection
  const findSlotIdAtSelection = useCallback((ed) => {
    if (!ed) return null;
    const { $from } = ed.state.selection;
    for (let d = $from.depth; d > 0; d--) {
      const node = $from.node(d);
      if (node.type.name === 'tableRow') {
        const sid = resolveRowSlotId(node);
        if (sid && !sid.endsWith('-or')) return sid;
        return null;
      }
    }
    return null;
  }, []);

  // Initialize TipTap with SlotTableRow, SlotParagraph, InlineMath, SlotDataTable + Pagination Plugin
  const paginationExtension = useMemo(
    () =>
      createPaperPaginationExtension({
        getStageEl: () => stageRef.current,
        onPagesChange: (info) => setPaginationInfo(info),
      }),
    []
  );

  const editor = useEditor({
    extensions: [
      StarterKit.configure({
        link: false, // prevent "Q.No" or dotted headers from autolinking
      }),
      SubPart,
      TextAlign.configure({ types: ['heading', 'paragraph', 'subPart'] }),
      TextStyle,
      Color,
      Table.configure({ resizable: true }),
      SlotTableRow,
      SlotTableHeader,
      SlotTableCell,
      InlineMath,
      SlotDataTable,
      McqBlock,
      FigureBlock,
      paginationExtension,
    ],
    content: '',
    onUpdate: ({ editor: ed }) => {
      if (suppressDirtyRef.current) {
        suppressDirtyRef.current = false;
      } else {
        hasUnsavedRef.current = true;
        setHasUnsavedChanges(true);
        if (autosaveInFlightRef.current) {
          pendingAutosaveRef.current = true;
        }
      }
      if (complianceTimerRef.current) clearTimeout(complianceTimerRef.current);
      complianceTimerRef.current = setTimeout(() => {
        setLiveCompliance((prev) => computeLiveCompliance(ed, examPlan, slotMetaMap, prev || backendCompliance));
      }, 300);
    },
    onSelectionUpdate: ({ editor: ed }) => {
      const sid = findSlotIdAtSelection(ed);
      if (sid) setSelectedSlotId(sid);

      const { from, to, empty } = ed.state.selection;
      if (!empty && sid && to > from) {
        const txt = ed.state.doc.textBetween(from, to, ' ').trim();
        if (txt.length >= 2 && txt.length <= 240) {
          try {
            const coords = ed.view.coordsAtPos(to);
            setSelectionBubble({
              top: Math.max(8, coords.top - 38),
              left: Math.max(16, coords.left),
              text: txt,
              slotId: sid,
            });
            return;
          } catch {
            // ignore coordinate failure
          }
        }
      }
      setSelectionBubble(null);
    },
  });

  // Sync compliance when plan or slotMetaMap changes
  useEffect(() => {
    if (!editor || wizardStep !== 3) return;
    setLiveCompliance((prev) => computeLiveCompliance(editor, examPlan, slotMetaMap, prev || backendCompliance));
  }, [editor, wizardStep, examPlan, slotMetaMap, backendCompliance]);

  // Fetch initial metadata
  useEffect(() => {
    fetch('http://localhost:8080/api/settings').then((r) => r.json()).then(setSettings).catch(console.error);
    fetch('http://localhost:8080/api/courses/all').then((r) => r.json()).then(setCourses).catch(console.error);
    fetch('http://localhost:8080/api/department/all').then((r) => r.json()).then(setDepartments).catch(console.error);
  }, []);

  // Resolve active course object and shared config validation
  const selectedCourse = useMemo(() => {
    if (!Array.isArray(courses) || courses.length === 0) return null;
    if (config.courseId) {
      return courses.find((c) => c.courseId === config.courseId) || null;
    }
    const token = (config.subject || '').trim().split(/\s+/)[0];
    return courses.find((c) => c.courseId?.toLowerCase() === token.toLowerCase()) || null;
  }, [courses, config.courseId, config.subject]);

  const configValidation = useMemo(
    () => validateExamConfig(config, selectedCourse, {
      initialLoadedDate: initialLoadedExamDate,
      hasExistingExam: Boolean(savedExamId),
    }),
    [config, selectedCourse, initialLoadedExamDate, savedExamId]
  );

  // Check archived confirmed style-example count & archive readiness whenever a valid course is selected
  useEffect(() => {
    const cid = selectedCourse?.courseId || config.courseId;
    if (!cid) {
      setCourseReadiness(null);
      setArchiveReadiness(null);
      return;
    }
    let cancelled = false;
    fetch(`http://localhost:8080/api/exam/course-readiness/${encodeURIComponent(cid)}`, { headers: authHeaders })
      .then((r) => r.ok ? r.json() : null)
      .then((data) => { if (!cancelled && data) setCourseReadiness(data); })
      .catch(() => { if (!cancelled) setCourseReadiness(null); });
    fetch(`http://localhost:8080/api/courses/${encodeURIComponent(cid)}/archive/readiness`, { headers: authHeaders })
      .then((r) => r.ok ? r.json() : null)
      .then((data) => { if (!cancelled && data) setArchiveReadiness(data); })
      .catch(() => { if (!cancelled) setArchiveReadiness(null); });
    return () => { cancelled = true; };
  }, [selectedCourse?.courseId, config.courseId, authHeaders]);

  // Toggle layout focus mode when in Step 3 Review
  useEffect(() => {
    setReviewFocusMode?.(wizardStep === 3);
    return () => setReviewFocusMode?.(false);
  }, [wizardStep, setReviewFocusMode]);

  // Keep TipTap read-only when foreign edit lock is active
  useEffect(() => {
    if (editor) {
      editor.setEditable(!lockState.readOnly);
    }
  }, [editor, lockState.readOnly]);

  // Acquire & heartbeat review edit lock every 30s in Step 3 Review; release on exit
  const sendLockHeartbeat = useCallback(async (forceTakeover = false) => {
    if (wizardStep !== 3 || !savedExamId) return;
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/lock`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          userId: resolvedTeacherId,
          userName: currentUser?.fullName || '',
          clientSessionId: TAB_CLIENT_SESSION_ID,
          forceTakeover: Boolean(forceTakeover),
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (res.status === 423 || data.readOnly) {
        setLockState({
          acquired: false,
          readOnly: true,
          sameUserOtherTab: Boolean(data.sameUserOtherTab),
          lockedByName: data.lockedByName || 'another user',
        });
      } else if (res.ok) {
        if (!autosaveInFlightRef.current && typeof data.version === 'number') {
          syncExamVersion(data.version);
        }
        setLockState({
          acquired: true,
          readOnly: false,
          sameUserOtherTab: false,
          lockedByName: data.lockedByName || '',
        });
      }
    } catch {
      // Ignore transient heartbeat errors
    }
  }, [wizardStep, savedExamId, resolvedTeacherId, currentUser?.fullName, authHeaders, syncExamVersion]);

  useEffect(() => {
    if (wizardStep !== 3 || !savedExamId) {
      setLockState({ acquired: false, readOnly: false, sameUserOtherTab: false, lockedByName: '' });
      return;
    }
    sendLockHeartbeat(false);
    const hbTimer = setInterval(() => sendLockHeartbeat(false), 30000);
    return () => {
      clearInterval(hbTimer);
      fetch(`http://localhost:8080/api/exams/${savedExamId}/lock?userId=${resolvedTeacherId}`, {
        method: 'DELETE',
        headers: authHeaders,
        keepalive: true,
      }).catch(() => {});
    };
  }, [wizardStep, savedExamId, resolvedTeacherId, authHeaders, sendLockHeartbeat]);

  const handleTakeOverLock = useCallback(async () => {
    await sendLockHeartbeat(true);
    toast?.('Took over editing lock in this tab.', 'info');
  }, [sendLockHeartbeat, toast]);

  // Helper to build full HTML inside effects/handlers
  const buildFullPaperHtmlString = useCallback(() => {
    if (!editor) return '';
    return buildHeaderHtml(settings, config) + editor.getHTML();
  }, [editor, settings, config]);

  // Serialized autosave: max 1 in-flight request; queues one follow-up save if edits happen meanwhile;
  // silently adopts currentVersion on same-tab 409; backs up & shows conflict banner only on foreign 409.
  const runSerializedAutosave = useCallback(async () => {
    if (wizardStep !== 3 || !savedExamId || lockState.readOnly || versionConflict || !editor) {
      return;
    }
    if (autosaveInFlightRef.current) {
      pendingAutosaveRef.current = true;
      return;
    }
    autosaveInFlightRef.current = true;
    pendingAutosaveRef.current = false;
    setAutosaveStatus('saving');
    if (retryingAutosaveTimerRef.current) {
      clearTimeout(retryingAutosaveTimerRef.current);
      retryingAutosaveTimerRef.current = null;
    }

    let rerunNeeded = false;
    try {
      const sendPut = async (verToSend) => fetch(`http://localhost:8080/api/exams/${savedExamId}/autosave`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          version: verToSend,
          htmlContent: buildFullPaperHtmlString(),
          title: `${config.examType} - ${config.subject || 'Untitled'}`,
          stage: 'REVIEW',
          layoutDensity,
          planJson: examPlan ? JSON.stringify(examPlan) : null,
          generationReportJson: liveCompliance ? JSON.stringify(liveCompliance) : null,
          needsReview: Boolean(liveCompliance?.overallNeedsReview),
          userId: resolvedTeacherId,
        }),
      });

      let res = await sendPut(examVersionRef.current);
      if (res.status === 409) {
        const d409 = await res.json().catch(() => ({}));
        const sameTab = d409?.lastSavedBy?.clientSessionId
          && d409.lastSavedBy.clientSessionId === TAB_CLIENT_SESSION_ID;
        if (sameTab && typeof d409.currentVersion === 'number') {
          syncExamVersion(d409.currentVersion);
          res = await sendPut(d409.currentVersion);
        } else {
          saveConflictBackupToSession(savedExamId, {
            htmlContent: buildFullPaperHtmlString(),
            planJson: examPlan ? JSON.stringify(examPlan) : null,
            title: `${config.examType} - ${config.subject || 'Untitled'}`,
            paperCode: config.paperCode || '',
            currentVersion: d409?.currentVersion ?? null,
            lastSavedBy: d409?.lastSavedBy || null,
          });
          setConflictDetails({
            currentVersion: d409?.currentVersion ?? null,
            lastSavedBy: d409?.lastSavedBy || null,
          });
          setVersionConflict(true);
          setAutosaveStatus('conflict');
          pendingAutosaveRef.current = false;
          toast?.('This draft was changed in another window.', 'warning');
          return;
        }
      }

      if (res.status === 423) {
        const d423 = await res.json().catch(() => ({}));
        setLockState({
          acquired: false,
          readOnly: true,
          sameUserOtherTab: Boolean(d423.sameUserOtherTab),
          lockedByName: d423.lockedByName || 'another user',
        });
        setAutosaveStatus('error');
        return;
      }

      if (!res.ok) {
        throw new Error('Autosave failed');
      }

      const saved = await res.json();
      if (typeof saved.version === 'number') syncExamVersion(saved.version);
      setLastAutosaveAt(saved.lastAutosaveAt || new Date().toISOString());
      clearConflictBackupFromSession(savedExamId);
      setPendingRestoreBackup(null);
      if (!pendingAutosaveRef.current) {
        hasUnsavedRef.current = false;
        setHasUnsavedChanges(false);
        setAutosaveStatus('saved');
      } else {
        rerunNeeded = true;
      }
    } catch {
      setAutosaveStatus('retrying');
      retryingAutosaveTimerRef.current = setTimeout(() => {
        if (hasUnsavedRef.current) runSerializedAutosave();
      }, 5000);
    } finally {
      autosaveInFlightRef.current = false;
      if (rerunNeeded || (pendingAutosaveRef.current && !lockState.readOnly)) {
        setTimeout(() => { runSerializedAutosave(); }, 0);
      }
    }
  }, [
    wizardStep, savedExamId, lockState.readOnly, versionConflict, editor,
    buildFullPaperHtmlString, config.examType, config.subject, config.paperCode,
    examPlan, liveCompliance, resolvedTeacherId, authHeaders, syncExamVersion, toast,
  ]);

  // 30-second interval triggers serialized autosave when dirty in Step 3 Review
  useEffect(() => {
    if (wizardStep !== 3 || !savedExamId || !hasUnsavedChanges || lockState.readOnly || versionConflict) {
      return;
    }
    const timer = setInterval(() => {
      runSerializedAutosave();
    }, 30000);
    return () => clearInterval(timer);
  }, [wizardStep, savedExamId, hasUnsavedChanges, lockState.readOnly, versionConflict, runSerializedAutosave]);

  // Leave warning: beforeunload (tab close / reload) + popstate back guard in Step 3
  useEffect(() => {
    const shouldWarn = wizardStep === 3 || hasUnsavedChanges || generatingPart !== null;
    if (!shouldWarn) return;

    const handleBeforeUnload = (e) => {
      e.preventDefault();
      e.returnValue = '';
      return '';
    };
    window.addEventListener('beforeunload', handleBeforeUnload);

    let pushedSentinel = false;
    if (wizardStep === 3 && !window.history.state?.nxReviewGuard) {
      window.history.pushState({ ...(window.history.state || {}), nxReviewGuard: true }, '', window.location.href);
      pushedSentinel = true;
    }

    const handlePop = () => {
      if (wizardStep === 3) {
        const leave = window.confirm('You are in a locked review session with a draft paper. Leave without Save & Exit?');
        if (!leave) {
          window.history.pushState({ ...(window.history.state || {}), nxReviewGuard: true }, '', window.location.href);
        }
      }
    };
    window.addEventListener('popstate', handlePop);

    return () => {
      window.removeEventListener('beforeunload', handleBeforeUnload);
      window.removeEventListener('popstate', handlePop);
      if (pushedSentinel && window.history.state?.nxReviewGuard) {
        // Leave history clean when exiting via Save & Exit or Discard
      }
    };
  }, [wizardStep, hasUnsavedChanges, generatingPart]);

  // Load saved draft / completed exam when resumed from FacultyDashboard
  const loadSavedExamById = useCallback(async (idToLoad, { vaultReason, vaultReasonText } = {}) => {
    if (!idToLoad || !editor) return;
    const params = new URLSearchParams();
    if (vaultReason) params.set('reason', vaultReason);
    if (vaultReasonText) params.set('reasonText', vaultReasonText);
    const qs = params.toString() ? `?${params.toString()}` : '';

    const res = await fetch(`http://localhost:8080/api/exams/${idToLoad}${qs}`, { headers: authHeaders });
    if (res.status === 423) {
      const sealedData = await res.json().catch(() => ({}));
      setVaultChallenge({ ...sealedData, examId: idToLoad, targetAction: 'VIEW' });
      return;
    }
    if (!res.ok) throw new Error('Could not load saved exam.');
    const exam = await res.json();

    setSavedExamId(exam.id);
    setExamStatus(exam.status || 'DRAFT');
    setExamStage(exam.stage || (exam.status === 'COMPLETED' ? 'FINISHED' : 'REVIEW'));
    setVaultState(exam.vaultState || 'OPEN');
    setReleaseAtDisplay(exam.releaseAtDisplay || '');
    setSealedConfidentialHeader(exam.sealedConfidentialHeader || '');
    syncExamVersion(typeof exam.version === 'number' ? exam.version : 0);
    setLastAutosaveAt(exam.lastAutosaveAt || exam.updatedAt || null);
    setVersionConflict(false);
    setConflictDetails(null);
    setAutosaveStatus(exam.lastAutosaveAt ? 'saved' : 'idle');
    setPendingRestoreBackup(loadConflictBackupFromSession(exam.id));
    setInitialLoadedExamDate(exam.examDate || null);

    const titleStr = exam.title || '';
    const dashIdx = titleStr.indexOf(' - ');
    const parsedExamType = dashIdx > 0 ? titleStr.slice(0, dashIdx).trim() : 'CAT-1';
    const parsedSubject = dashIdx > 0 ? titleStr.slice(dashIdx + 3).trim() : titleStr;

    let parsedPlan = null;
    if (exam.planJson) {
      try { parsedPlan = JSON.parse(exam.planJson); } catch { parsedPlan = null; }
    }
    let parsedReport = null;
    if (exam.generationReportJson) {
      try { parsedReport = JSON.parse(exam.generationReportJson); } catch { parsedReport = null; }
    }

    setConfig((prev) => ({
      ...prev,
      subject: parsedSubject || prev.subject,
      courseId: exam.courseId || parsedPlan?.courseId || prev.courseId,
      examType: parsedPlan?.examType || parsedExamType || prev.examType,
      pattern: parsedPlan?.pattern || prev.pattern,
      date: exam.examDate || prev.date || todayLocalStr,
      session: exam.session === 'AN' ? 'AN' : 'FN',
      paperLanguage: exam.paperLanguage || parsedPlan?.paperLanguage || 'EN',
      paperCode: exam.paperCode || '',
    }));
    setLayoutDensity(exam.layoutDensity || 'NORMAL');
    setFitStatusNote('');
    if (exam.paperRequestId || exam.requestBanner) {
      setLoadedRequestCtx({
        paperRequestId: exam.paperRequestId,
        lockedFields: exam.lockedFields || ['courseId', 'examType', 'examDate', 'session', 'dueDate'],
        bannerText: exam.requestBanner,
        reviewComment: exam.reviewComment,
        dueDate: exam.dueDate,
      });
    }
    setApprovalStatus(exam.approvalStatus || 'NOT_SUBMITTED');
    setApprovedFooter(exam.approvalFooter || '');
    setDateError('');

    if (parsedPlan) setExamPlan(parsedPlan);
    if (parsedReport) {
      setBackendCompliance(parsedReport);
      setLiveCompliance(parsedReport);
          if (Array.isArray(parsedReport.slotLogs)) {
        const meta = {};
        const vMap = {};
        parsedReport.slotLogs.forEach((sl) => {
          meta[sl.slotId] = {
            unit: sl.unit,
            topic: sl.topic,
            attempts: sl.attempts,
            needsReview: sl.needsReview,
            translationNeedsReview: Boolean(sl.translationNeedsReview),
            translationReason: sl.translationReason || '',
            maxSimilarity: sl.maxSimilarity,
            matchedDuplicate: sl.matchedDuplicate,
            violations: sl.violations || [],
            warningCodes: sl.warningCodes || [],
            warnings: sl.warnings || [],
          };
          if (sl.translationVerified) vMap[sl.slotId] = true;
        });
        setSlotMetaMap(meta);
        setTamilVerifiedMap(vMap);
      }
    }

    const rawHtml = exam.htmlContent || '';
    const tableMatch = rawHtml.match(/<table[\s\S]*<\/table>/i);
    const tableHtml = tableMatch ? tableMatch[0] : rawHtml;
    if (tableHtml) {
      suppressDirtyRef.current = true;
      editor.commands.setContent(prepareExamHtmlForEditor(tableHtml));
      if (String(exam.examType || '').toUpperCase() === 'QUIZ') {
        setPartQHtml(tableHtml);
      } else if (String(parsedPlan?.pattern || '') === '3' || parsedPlan?.slots?.some((s) => s.part === 'MAIN')) {
        setPartMHtml(tableHtml);
      } else {
        setPartAHtml(tableHtml);
      }
    }
    hasUnsavedRef.current = false;
    setHasUnsavedChanges(false);

    const targetStage = (exam.stage || '').toUpperCase();
    if (targetStage === 'FINISHED' || exam.status === 'COMPLETED') {
      setResumedIntoReview(true);
      setWizardStep(4);
    } else if (targetStage === 'CONFIGURE' || !tableHtml.trim()) {
      setResumedIntoReview(false);
      setWizardStep(1);
    } else {
      // Requirement 9g: Reopening a draft whose stage is REVIEW goes straight to Review
      setResumedIntoReview(true);
      setWizardStep(3);
    }
  }, [editor, authHeaders, todayLocalStr]);

  useEffect(() => {
    if (!resumeExamId || !editor) return;
    let cancelled = false;
    loadSavedExamById(resumeExamId).catch((err) => {
      if (!cancelled) {
        console.error(err);
        toast?.(err.message || 'Failed to load draft paper.', 'error');
      }
    });
    return () => { cancelled = true; };
  }, [resumeExamId, editor, loadSavedExamById, toast]);

  useEffect(() => () => {
    if (pollTimerRef.current) clearTimeout(pollTimerRef.current);
    if (complianceTimerRef.current) clearTimeout(complianceTimerRef.current);
    if (retryingAutosaveTimerRef.current) clearTimeout(retryingAutosaveTimerRef.current);
  }, []);

  // Dropdown outside click
  useEffect(() => {
    const handler = (e) => {
      if (wrapperRef.current && !wrapperRef.current.contains(e.target)) setShowDropdown(false);
      if (deptWrapperRef.current && !deptWrapperRef.current.contains(e.target)) setShowDeptDropdown(false);
    };
    document.addEventListener('mousedown', handler);
    return () => document.removeEventListener('mousedown', handler);
  }, []);

  const activeQpCode = useMemo(() => cleanDisplayStr(config.paperCode), [config.paperCode]);

  const isDateSunday = useMemo(() => {
    const dt = parseLocalYyyyMmDd(config.date);
    return dt ? dt.getDay() === 0 : false;
  }, [config.date]);

  const isExamDateValid = useMemo(() => {
    if (!config.date) return false;
    if (savedExamId && initialLoadedExamDate && config.date === initialLoadedExamDate) {
      return Boolean(parseLocalYyyyMmDd(config.date));
    }
    const parsed = parseLocalYyyyMmDd(config.date);
    return Boolean(parsed && config.date >= todayLocalStr);
  }, [config.date, savedExamId, initialLoadedExamDate, todayLocalStr]);

  const validateAndSetExamDate = (rawVal, { isBlur = false } = {}) => {
    const val = (rawVal || '').trim();
    if (!val) {
      setConfig((prev) => ({ ...prev, date: '' }));
      setDateError('Pick today or a future date');
      return;
    }
    const parsed = parseLocalYyyyMmDd(val);
    const unchangedExisting = Boolean(savedExamId && initialLoadedExamDate && val === initialLoadedExamDate);
    if (!parsed || (!unchangedExisting && val < todayLocalStr)) {
      if (isBlur) {
        setConfig((prev) => ({ ...prev, date: val }));
      } else {
        setConfig((prev) => ({ ...prev, date: val }));
      }
      setDateError('Pick today or a future date');
      return;
    }
    setConfig((prev) => ({ ...prev, date: val }));
    setDateError('');
  };

  // ResizeObserver for A4 210mm paper scaling + Step 3 scrollTop=0 at page 1 top
  useEffect(() => {
    if (wizardStep !== 3) return;
    const desk = leftDeskRef.current;
    if (!desk) return;

    const updateSize = () => {
      const m = measureMmGeometry();
      const avail = desk.clientWidth - 40;
      const scale = avail > 0 ? Math.min(1, avail / m.pageWidthPx) : 1;
      setPaperScale(scale);
    };
    updateSize();
    const ro = new ResizeObserver(updateSize);
    ro.observe(desk);
    if (stageRef.current) ro.observe(stageRef.current);
    return () => ro.disconnect();
  }, [wizardStep, viewMode, railCollapsed, partAHtml, partBHtml, partCHtml]);

  // Ensure Step 3 scroll starts at the very top of Page 1
  useEffect(() => {
    if (wizardStep === 3 && leftDeskRef.current) {
      leftDeskRef.current.scrollTop = 0;
    }
  }, [wizardStep]);

  // Keep whole-group selection outline `(a) + Or + (b)` synced to selectedSlotId & layout
  useEffect(() => {
    if (wizardStep !== 3 || viewMode !== 'editor' || !selectedSlotId || !stageRef.current) {
      setGroupOutlineRect(null);
      return;
    }
    const computeOutline = () => {
      const stage = stageRef.current;
      if (!stage) {
        setGroupOutlineRect(null);
        return;
      }
      const m = selectedSlotId.match(/^[ABCQ](\d+)/i);
      const grp = m ? `Q${m[1]}` : null;
      const rows = grp
        ? Array.from(stage.querySelectorAll(`tr[data-slot-group="${grp}"]`)).filter(
            (el) => !el.classList.contains('nx-pm-page-spacer')
          )
        : Array.from(stage.querySelectorAll(`tr[data-slot="${selectedSlotId}"]`));

      if (rows.length === 0) {
        setGroupOutlineRect(null);
        return;
      }
      const sRect = stage.getBoundingClientRect();
      const scale = paperScale || 1;
      let minTop = Infinity;
      let minLeft = Infinity;
      let maxBottom = -Infinity;
      let maxRight = -Infinity;
      rows.forEach((r) => {
        const rr = r.getBoundingClientRect();
        minTop = Math.min(minTop, (rr.top - sRect.top) / scale);
        minLeft = Math.min(minLeft, (rr.left - sRect.left) / scale);
        maxBottom = Math.max(maxBottom, (rr.bottom - sRect.top) / scale);
        maxRight = Math.max(maxRight, (rr.right - sRect.left) / scale);
      });
      if (!Number.isFinite(minTop)) {
        setGroupOutlineRect(null);
        return;
      }
      setGroupOutlineRect({
        top: Math.round(minTop),
        left: Math.round(minLeft),
        width: Math.round(maxRight - minLeft),
        height: Math.round(maxBottom - minTop),
      });
    };
    const tId = setTimeout(computeOutline, 40);
    return () => clearTimeout(tId);
  }, [wizardStep, viewMode, selectedSlotId, paginationInfo, liveCompliance, paperScale]);

  const handleConfigChange = (e) => {
    const { name, value } = e.target;
    setConfig((prev) => {
      const next = { ...prev, [name]: value };
      if (name === 'examType' || name === 'pattern') {
        const isQuiz = String(next.examType || '').toUpperCase() === 'QUIZ';
        if (!isQuiz && String(next.examType || '').toUpperCase() !== 'END_SEM' && String(next.pattern) === '3') {
          next.pattern = 1;
        }
        const pat = Number(next.pattern);
        if (isQuiz) {
          next.maxMarks = pat === 2 ? '20' : '10';
          if (name === 'examType' && (!next.duration || next.duration === '3 Hours')) {
            next.duration = '30 Mins';
          }
        } else {
          next.maxMarks = '100';
          if (name === 'examType' && next.duration === '30 Mins') {
            next.duration = '3 Hours';
          }
        }
      }
      return next;
    });
  };

  const handleSubjectChange = (e) => {
    const val = e.target.value;
    setServerConfigErrors([]);
    const token = val.trim().split(/\s+/)[0];
    const exactMatch = courses.find(
      (c) => `${c.courseId} ${c.courseName}`.toLowerCase() === val.trim().toLowerCase()
        || c.courseId?.toLowerCase() === token.toLowerCase()
    );
    setConfig((prev) => ({ ...prev, subject: val, courseId: exactMatch ? exactMatch.courseId : '' }));
    if (!val.trim()) { setFilteredCourses([]); setShowDropdown(false); return; }
    const filtered = courses.filter((c) =>
      (c.courseId && c.courseId.toLowerCase().includes(val.toLowerCase())) ||
      (c.courseName && c.courseName.toLowerCase().includes(val.toLowerCase()))
    );
    setFilteredCourses(filtered);
    setShowDropdown(true);
  };

  const handleSelectCourse = (course) => {
    setServerConfigErrors([]);
    setConfig((prev) => ({ ...prev, subject: `${course.courseId} ${course.courseName}`, courseId: course.courseId }));
    setShowDropdown(false);
  };

  const getShortName = (name) => {
    const map = {
      'Computer Science and Engineering': 'CSE', 'Electrical and Electronics Engineering': 'EEE',
      'Electronics and Communication Engineering': 'ECE', 'Information Technology': 'IT',
      'Artificial Intelligence and Data Science': 'AIDS', 'Mechanical Engineering': 'MECH', 'Civil Engineering': 'CIVIL',
    };
    if (map[name]) return map[name];
    return name.split(' ').filter((w) => !['and', 'of', 'the', 'for'].includes(w.toLowerCase())).map((w) => w[0].toUpperCase()).join('');
  };

  const handleDeptToggle = (dept) => {
    if (dept === 'Common to All') { setConfig({ ...config, department: 'Common to All' }); return; }
    const sn = getShortName(dept.departmentName);
    let cur = config.department.split(', ').filter(Boolean);
    if (cur.includes('Common to All')) cur = [];
    if (cur.includes(sn)) cur = cur.filter((d) => d !== sn); else cur.push(sn);
    setConfig({ ...config, department: cur.join(', ') });
  };

  const isDeptSelected = (sn) => config.department.split(', ').filter(Boolean).includes(sn);

  const formatDate = (ds) => {
    const clean = cleanDisplayStr(ds);
    if (!clean) return '';
    const m = clean.match(/^(\d{4})-(\d{2})-(\d{2})$/);
    if (m) return `${m[3]}-${m[2]}-${m[1]}`;
    return clean;
  };

  const buildHeaderHtml = (st, cfg) => {
    const instName = cleanDisplayStr(st?.institutionName) || 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)';
    const affText = cleanDisplayStr(st?.affiliationText);
    const logoUrl = cleanDisplayStr(st?.logoUrl);
    const rollNoBoxes = Math.max(1, Math.min(15, parseInt(st?.rollNoBoxes, 10) || 13));
    const fmtDate = formatDate(cfg.date);
    const cleanSession = cleanDisplayStr(cfg.session);
    const degTitle = cleanDisplayStr(cfg.degreeExamTitle) || 'B.E. / B.Tech. DEGREE EXAMINATIONS';
    const cleanExamType = cleanDisplayStr(cfg.examType);
    const regText = cleanDisplayStr(cfg.regulations) || 'Regulations 2021';
    const deptSem = [cleanDisplayStr(cfg.department), cleanDisplayStr(cfg.yearSem)].filter(Boolean).join(' — ');
    const cleanSubject = cleanDisplayStr(cfg.subject);
    const cleanDuration = cleanDisplayStr(cfg.duration) || 'Three Hours';
    const cleanMaxMarks = cleanDisplayStr(cfg.maxMarks) || '100';
    const paperCodeVal = cleanDisplayStr(cfg.paperCode);

    const dateDisplay = fmtDate
      ? (cleanSession ? `${fmtDate} (${cleanSession})` : fmtDate)
      : (cleanSession || '—');

    let boxesHtml = '<span class="nx-hdr-boxes">';
    for (let i = 0; i < rollNoBoxes; i++) boxesHtml += '<span class="nx-char-box"></span>';
    boxesHtml += '</span>';

    const qpRowHtml = paperCodeVal
      ? `<div class="nx-hdr-box-row"><span class="nx-hdr-box-lbl">Question Paper Code :</span><span class="nx-hdr-qp-box">${escHtml(paperCodeVal)}</span></div>`
      : '';

    return `
      <div class="nx-paper-header" data-block="header" spellcheck="false">
        ${logoUrl ? `<div class="nx-hdr-logo-corner"><img class="nx-hdr-logo" src="${escHtml(logoUrl)}" alt="Institution Logo" /></div>` : ''}
        <div class="nx-hdr-top-meta">
          <div class="nx-hdr-boxes-col">
            <div class="nx-hdr-box-row"><span class="nx-hdr-box-lbl">Reg. No. :</span>${boxesHtml}</div>
            ${qpRowHtml}
          </div>
        </div>
        <div class="nx-hdr-center">
          <div class="nx-hdr-inst">${escHtml(instName)}</div>
          ${affText ? `<div class="nx-hdr-aff">${escHtml(affText)}</div>` : ''}
          <div class="nx-hdr-exam">${escHtml(degTitle)}${cleanExamType ? `, ${escHtml(cleanExamType)}` : ''}</div>
          ${deptSem ? `<div class="nx-hdr-dept">${escHtml(deptSem)}</div>` : ''}
          ${cleanSubject ? `<div class="nx-hdr-subj">${escHtml(cleanSubject)}</div>` : ''}
          <div class="nx-hdr-reg">(${escHtml(regText)})</div>
        </div>
        <div class="nx-hdr-meta-line">
          <span class="nx-hdr-meta-left">Date : ${escHtml(dateDisplay)}</span>
          <span class="nx-hdr-meta-center">Time : ${escHtml(cleanDuration)}</span>
          <span class="nx-hdr-meta-right">Maximum : ${escHtml(cleanMaxMarks)} Marks</span>
        </div>
        <div class="nx-hdr-ans-all">Answer ALL questions.</div>
      </div>
    `;
  };

  const updateEditorContent = useCallback((a, b, c, q = '', m = '') => {
    const cleanRows = (h) => {
      if (!h) return '';
      let cleaned = h.trim()
        .replace(/^<table[^>]*>\s*(?:<tbody>)?/i, '')
        .replace(/(?:<\/tbody>)?\s*<\/table>$/i, '');
      cleaned = cleaned.replace(/<tr[^>]*>\s*<th[\s\S]*?<\/tr>/gi, '');
      cleaned = cleaned.replace(/<tr[^>]*>\s*<td[^>]*>\s*(?:PART\s+[ABC]|QUIZ\b)[\s\S]*?<\/td>\s*<\/tr>/gi, '');
      return cleaned;
    };

    let t = `<table class="nx-exam-table" border="1" cellpadding="5" cellspacing="0">`;
    t += `<colgroup><col style="width:9%" /><col style="width:64%" /><col style="width:9%" /><col style="width:9%" /><col style="width:9%" /></colgroup><tbody>`;
    t += `<tr data-row-kind="col-header" spellcheck="false"><th>Q.No</th><th>Question</th><th>CO</th><th>K</th><th>Marks</th></tr>`;

    if (String(config.examType || '').toUpperCase() === 'QUIZ' || q) {
      const qTotal = config.pattern.toString() === '2' ? 20 : 10;
      t += `<tr data-row-kind="part-heading"><td colspan="5" class="nx-part-heading">QUIZ (MCQ) - (${qTotal} x 1 = ${qTotal} marks)</td></tr>`;
      t += cleanRows(q);
    } else if (String(config.pattern) === '3' || m) {
      // Engineering Graphics 5x20: no Part A/B/C heading rows
      t += cleanRows(m);
    } else {
      if (a || (!a && !b && !c)) {
        t += `<tr data-row-kind="part-heading"><td colspan="5" class="nx-part-heading">PART A - (10 x 2 = 20 marks)</td></tr>`;
        t += cleanRows(a);
      }

      if (b) {
        const pTotal = config.pattern.toString() === '1' ? '16 = 80' : '13 = 65';
        t += `<tr data-row-kind="part-heading"><td colspan="5" class="nx-part-heading">PART B - (5 x ${pTotal} marks)</td></tr>`;
        t += cleanRows(b);
      }

      if (c && config.pattern.toString() === '2') {
        t += `<tr data-row-kind="part-heading"><td colspan="5" class="nx-part-heading">PART C - (1 x 15 = 15 marks)</td></tr>`;
        t += cleanRows(c);
      }
    }

    t += '</tbody></table>';
    const prepared = prepareExamHtmlForEditor(t);
    if (editor) {
      suppressDirtyRef.current = true;
      editor.commands.setContent(prepared);
    }
  }, [config.examType, config.pattern, editor]);

  // Step 2: Single-part generation (gated by config rules + backend 422 check)
  const handleGeneratePart = async (part) => {
    if (!configValidation.valid) {
      toast?.(configValidation.missingTooltip || 'Complete all configuration fields first.', 'error');
      return;
    }
    setServerConfigErrors([]);
    setGeneratingPart(part);
    setJobProgress(null);
    setPartGenPercent(8);

    // Smooth slot-paced percentage ramp while Ollama crafts this part
    const expectedSlots = part === 'C' ? 2 : 10;
    const stepMs = expectedSlots <= 2 ? 450 : 900;
    const progressTimer = setInterval(() => {
      setPartGenPercent((prev) => {
        if (prev >= 93) return prev;
        const inc = Math.max(2, Math.round((94 - prev) * 0.14));
        return Math.min(93, prev + inc);
      });
    }, stepMs);

    try {
      const title = `${config.examType} - ${config.subject || 'Untitled Subject'}`;
      const res = await fetch('http://localhost:8080/api/exam/generate', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          examType: config.examType,
          units: '',
          subject: config.subject,
          courseId: config.courseId || '',
          pattern: parseInt(config.pattern, 10),
          patternCode: String(config.pattern) === '3' ? 'EG_5x20_EITHER_OR' : null,
          maxMarks: config.maxMarks,
          part,
          examId: savedExamId,
          teacherId: resolvedTeacherId,
          title,
          examDate: config.date,
          session: config.session,
          paperLanguage: config.paperLanguage || 'EN',
        }),
      });
      if (res.status === 422) {
        const err422 = await res.json().catch(() => ({}));
        setServerConfigErrors(Array.isArray(err422.details) ? err422.details : []);
        toast?.(err422.details?.[0]?.message || 'Configuration incomplete — fix errors before generating.', 'error');
        return;
      }
      if (!res.ok) {
        const errObj = await res.json().catch(() => ({}));
        throw new Error(errObj.error || `Failed to generate Part ${part}.`);
      }
      const hdrExamId = res.headers.get('X-Exam-Id');
      const hdrPaperCode = res.headers.get('X-Paper-Code');
      const hdrExamVer = res.headers.get('X-Exam-Version');
      const effectiveExamId = hdrExamId ? parseInt(hdrExamId, 10) : savedExamId;
      if (effectiveExamId && !savedExamId) setSavedExamId(effectiveExamId);
      if (hdrPaperCode) {
        setConfig((prev) => ({ ...prev, paperCode: hdrPaperCode }));
      }
      if (hdrExamVer && !Number.isNaN(Number(hdrExamVer))) {
        syncExamVersion(Number(hdrExamVer));
      }
      const aiHtml = await res.text();
      setPartGenPercent(100);

      let nA = partAHtml, nB = partBHtml, nC = partCHtml, nQ = partQHtml, nM = partMHtml;
      if (part === 'A') { nA = aiHtml; setPartAHtml(aiHtml); }
      if (part === 'B') { nB = aiHtml; setPartBHtml(aiHtml); }
      if (part === 'C') { nC = aiHtml; setPartCHtml(aiHtml); }
      if (part === 'Q') { nQ = aiHtml; setPartQHtml(aiHtml); }
      if (part === 'MAIN') { nM = aiHtml; setPartMHtml(aiHtml); }
      updateEditorContent(nA, nB, nC, nQ, nM);

      if (effectiveExamId) {
        fetch(`http://localhost:8080/api/exam/${effectiveExamId}/plan`).then((r) => r.ok ? r.json() : null).then((p) => { if (p) setExamPlan(p); }).catch(() => {});
        fetch(`http://localhost:8080/api/exam/${effectiveExamId}/compliance`).then((r) => r.ok ? r.json() : null).then((c) => { if (c) setBackendCompliance(c); }).catch(() => {});
        fetch(`http://localhost:8080/api/exams/${effectiveExamId}`, { headers: authHeaders })
          .then((r) => r.ok ? r.json() : null)
          .then((ex) => { if (ex && typeof ex.version === 'number') syncExamVersion(ex.version); })
          .catch(() => {});
      }
    } catch (err) {
      console.error(err);
      toast?.(err.message || `Failed to generate Part ${part}.`, 'error');
    } finally {
      clearInterval(progressTimer);
      setGeneratingPart(null);
    }
  };

  // Mark failed slot manually so Step 3 Review unlocks cleanly
  const handleMarkSlotManual = async (slotId) => {
    if (!slotId) return;
    if (!activeJobId) {
      setManualFallbackSlots((prev) => (prev.includes(slotId) ? prev : [...prev, slotId]));
      toast?.(`Marked ${slotId} as manual edit.`, 'info');
      return;
    }
    try {
      const res = await fetch(`http://localhost:8080/api/exam/jobs/${activeJobId}/slots/${encodeURIComponent(slotId)}/manual-fallback`, {
        method: 'POST',
        headers: authHeaders,
      });
      if (res.ok) {
        const d = await res.json();
        setManualFallbackSlots(Array.isArray(d.manualFallbackSlots) ? d.manualFallbackSlots : [...manualFallbackSlots, slotId]);
        if (d.partProgress) {
          setJobProgress((prev) => prev ? { ...prev, partProgress: d.partProgress } : prev);
        }
        toast?.(`Marked ${slotId} as manual edit.`, 'info');
      }
    } catch {
      toast?.('Could not mark slot as manual.', 'error');
    }
  };

  // Step 2: Full-paper async job via POST /api/exam/generate-paper + GET /api/exam/jobs/{id}
  const handleGenerateFullPaper = async () => {
    if (!configValidation.valid) {
      toast?.(configValidation.missingTooltip || 'Complete all configuration rules before generating.', 'error');
      return;
    }
    setServerConfigErrors([]);
    setManualFallbackSlots([]);
    setFinishedSlotsList([]);
    setGeneratingPart('ALL');
    setExamStage('GENERATING');
    setJobProgress({ completed: 0, total: parseInt(config.pattern, 10) === 2 ? 22 : 20, partProgress: {} });
    try {
      const title = `${config.examType} - ${config.subject || 'Untitled Subject'}`;
      const res = await fetch('http://localhost:8080/api/exam/generate-paper', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          courseId: config.courseId || '',
          subject: config.subject,
          examType: config.examType,
          pattern: parseInt(config.pattern, 10),
          patternCode: String(config.pattern) === '3' ? 'EG_5x20_EITHER_OR' : null,
          maxMarks: config.maxMarks,
          examId: savedExamId,
          teacherId: resolvedTeacherId,
          title,
          examDate: config.date,
          session: config.session,
          paperLanguage: config.paperLanguage || 'EN',
        }),
      });
      if (res.status === 422) {
        const err422 = await res.json().catch(() => ({}));
        setServerConfigErrors(Array.isArray(err422.details) ? err422.details : []);
        setGeneratingPart(null);
        setJobProgress(null);
        toast?.(err422.details?.[0]?.message || 'Configuration incomplete.', 'error');
        return;
      }
      if (!res.ok) {
        const errData = await res.json().catch(() => ({}));
        throw new Error(errData.error || 'Failed to start paper generation job.');
      }
      const startData = await res.json();
      const jobId = startData.jobId;
      setActiveJobId(jobId);
      if (startData.examId) setSavedExamId(startData.examId);
      if (typeof startData.version === 'number') setExamVersion(startData.version);
      if (startData.examDate) setInitialLoadedExamDate(startData.examDate);
      if (startData.paperCode) {
        setConfig((prev) => ({
          ...prev,
          paperCode: startData.paperCode,
          date: startData.examDate || prev.date,
          session: startData.session || prev.session,
        }));
      }
      if (startData.plan) setExamPlan(startData.plan);
      setJobProgress({
        completed: 0,
        total: startData.totalSlots || 20,
        partProgress: startData.partProgress || {},
      });

      const poll = async () => {
        try {
          const jr = await fetch(`http://localhost:8080/api/exam/jobs/${jobId}`, { headers: authHeaders });
          if (!jr.ok) throw new Error('Polling failed.');
          const jd = await jr.json();
          setJobProgress({
            completed: jd.completedSlots || 0,
            total: jd.totalSlots || 20,
            partProgress: jd.partProgress || {},
          });
          if (jd.examId && !savedExamId) setSavedExamId(jd.examId);
          if (jd.paperCode) {
            setConfig((prev) => prev.paperCode === jd.paperCode ? prev : ({ ...prev, paperCode: jd.paperCode }));
          }
          if (jd.plan) setExamPlan(jd.plan);
          if (Array.isArray(jd.manualFallbackSlots)) setManualFallbackSlots(jd.manualFallbackSlots);

          // Incrementally fill finished slot rows into TipTap as they finish
          if (jd.plan && Array.isArray(jd.finishedSlots)) {
            setFinishedSlotsList(jd.finishedSlots);
            const { aHtml, bHtml, cHtml, qHtml, mHtml } = buildRowsFromPlanAndFinishedSlots(jd.plan, jd.finishedSlots);
            setPartAHtml(aHtml);
            setPartBHtml(bHtml);
            setPartCHtml(cHtml);
            setPartQHtml(qHtml || '');
            setPartMHtml(mHtml || '');
            updateEditorContent(aHtml, bHtml, cHtml, qHtml || '', mHtml || '');

            const nextMeta = {};
            jd.finishedSlots.forEach((fs) => {
              if (!fs?.slot?.id) return;
              const lastAttempt = fs.attemptLogs?.[fs.attemptLogs.length - 1];
              nextMeta[fs.slot.id] = {
                unit: fs.slot.unit,
                topic: fs.slot.topic,
                attempts: fs.totalAttempts,
                needsReview: fs.needsReview,
                maxSimilarity: fs.maxSimilarity,
                matchedDuplicate: fs.matchedDuplicate,
                violations: lastAttempt?.violations || [],
              };
            });
            setSlotMetaMap(nextMeta);
          }

          if (jd.status === 'COMPLETED') {
            if (jd.complianceReport) {
              setBackendCompliance(jd.complianceReport);
              setLiveCompliance(jd.complianceReport);
            }
            if (typeof jd.version === 'number') {
              syncExamVersion(jd.version);
            }
            if (jd.examId) {
              fetch(`http://localhost:8080/api/exams/${jd.examId}`, { headers: authHeaders })
                .then((r) => r.ok ? r.json() : null)
                .then((ex) => {
                  if (ex && typeof ex.version === 'number') syncExamVersion(ex.version);
                  if (ex?.stage) setExamStage(ex.stage);
                })
                .catch(() => {});
            }
            setGeneratingPart(null);
            hasUnsavedRef.current = false;
            setHasUnsavedChanges(false);
            setLastAutosaveAt(new Date().toISOString());
            setAutosaveStatus('saved');
            toast?.('Full question paper generated! Opening Review Studio.', 'success');
            setWizardStep(3);
            return;
          }
          if (jd.status === 'FAILED') {
            throw new Error(jd.error || 'Paper generation job failed.');
          }
          pollTimerRef.current = setTimeout(poll, 900);
        } catch (err) {
          console.error(err);
          setGeneratingPart(null);
          toast?.(err.message || 'Generation job polling error.', 'error');
        }
      };

      poll();
    } catch (err) {
      console.error(err);
      setGeneratingPart(null);
      setJobProgress(null);
      toast?.(err.message || 'Error launching full paper generation.', 'error');
    }
  };

  const buildFullPaperHtml = () => {
    if (!editor) return '';
    return buildHeaderHtml(settings, config) + editor.getHTML();
  };

  const handleSwitchViewMode = useCallback(async (nextMode) => {
    if (nextMode === 'preview') {
      if (stageRef.current) {
        await waitForImagesInContainer(stageRef.current);
        const { pagesHtml } = getPaginatedPageCardsFromEditorStage(stageRef.current, {
          qpCode: activeQpCode,
          includeGapPill: true,
          layoutDensity,
        });
        setPreviewPagesHtml(pagesHtml);
      } else {
        const raw = buildFullPaperHtml();
        const { pagesHtml } = buildPaginatedCardsFromRawHtml(raw, {
          qpCode: activeQpCode,
          includeGapPill: true,
          layoutDensity,
        });
        setPreviewPagesHtml(pagesHtml);
      }
      if (leftDeskRef.current) leftDeskRef.current.scrollTop = 0;
    } else if (nextMode === 'answerKey' && savedExamId) {
      setAkLoading(true);
      fetch(`http://localhost:8080/api/exams/${savedExamId}/answer-key`, { headers: authHeaders })
        .then((r) => (r.ok ? r.json() : null))
        .then((data) => {
          if (data) {
            setAnswerKeyItems(Array.isArray(data.items) ? data.items : []);
            setAnswerKeyIsQuiz(Boolean(data.isQuiz));
            setCompactQuizKey(data.compactKeySummary || '');
            if (data.aiDraftNotice) setAnswerKeyNotice(data.aiDraftNotice);
          }
        })
        .catch(() => {})
        .finally(() => setAkLoading(false));
    }
    setViewMode(nextMode);
  }, [activeQpCode, editor, settings, config, savedExamId, authHeaders]);

  const isTamilMode = (config.paperLanguage || 'EN') !== 'EN';
  const tamilSlotsList = useMemo(() => (examPlan?.slots || []).map((s) => s.id), [examPlan]);
  const unverifiedTamilSlots = useMemo(() => {
    if (!isTamilMode) return [];
    return tamilSlotsList.filter((sid) => !tamilVerifiedMap[sid]);
  }, [isTamilMode, tamilSlotsList, tamilVerifiedMap]);

  const toggleTamilVerified = useCallback((slotId) => {
    setTamilVerifiedMap((prev) => ({ ...prev, [slotId]: !prev[slotId] }));
    setHasUnsavedChanges(true);
  }, []);

  const confirmIfUnverifiedTamil = useCallback(async (actionLabel) => {
    if (!isTamilMode || unverifiedTamilSlots.length === 0) return true;
    const proceed = await confirm?.({
      title: 'Unverified Tamil Translations Remaining',
      message: `${unverifiedTamilSlots.length} Tamil translation(s) have not been verified (${unverifiedTamilSlots.slice(0, 6).join(', ')}${unverifiedTamilSlots.length > 6 ? '…' : ''}). Proceed with ${actionLabel} anyway?`,
    });
    return Boolean(proceed);
  }, [isTamilMode, unverifiedTamilSlots, confirm]);

  const handleChangeLayoutDensity = useCallback((nextDensity, { fromFit = false } = {}) => {
    const norm = ['NORMAL', 'COMPACT', 'TIGHT'].includes(String(nextDensity).toUpperCase())
      ? String(nextDensity).toUpperCase()
      : 'NORMAL';
    setLayoutDensity(norm);
    if (!fromFit) setFitStatusNote('');
    hasUnsavedRef.current = true;
    setHasUnsavedChanges(true);

    setTimeout(() => {
      if (viewMode === 'preview') {
        const raw = buildFullPaperHtml();
        const { pagesHtml, pageCount } = buildPaginatedCardsFromRawHtml(raw, {
          qpCode: activeQpCode,
          includeGapPill: true,
          layoutDensity: norm,
        });
        setPreviewPagesHtml(pagesHtml);
        setPaginationInfo((prev) => ({ ...(prev || {}), pageCount }));
      } else if (stageRef.current) {
        const res = computeLivePagination(stageRef.current, { layoutDensity: norm });
        setPaginationInfo(res);
      }
    }, 50);
  }, [viewMode, activeQpCode, buildFullPaperHtml]);

  const handleTightenLayout = useCallback(() => {
    const next = layoutDensity === 'NORMAL' ? 'COMPACT' : 'TIGHT';
    handleChangeLayoutDensity(next);
  }, [layoutDensity, handleChangeLayoutDensity]);

  const handleFitToTargetPages = useCallback(() => {
    const target = parseInt(fitPagesInput, 10);
    if (Number.isNaN(target) || target < 1) {
      toast?.('Enter a valid target page count (1 or more).', 'warning');
      return;
    }
    let result;
    if (stageRef.current && viewMode === 'editor') {
      result = findLayoutDensityForTargetPages(stageRef.current, target);
    } else {
      const levels = ['NORMAL', 'COMPACT', 'TIGHT'];
      const raw = buildFullPaperHtml();
      result = { density: 'TIGHT', pageCount: 1, reached: false };
      for (const lvl of levels) {
        const r = buildPaginatedCardsFromRawHtml(raw, { qpCode: activeQpCode, includeGapPill: false, layoutDensity: lvl });
        result = { density: lvl, pageCount: r.pageCount, reached: r.pageCount <= target };
        if (result.reached) break;
      }
    }
    handleChangeLayoutDensity(result.density, { fromFit: true });
    if (result.reached) {
      setFitStatusNote(`Fitted into ${result.pageCount} page(s) using ${result.density.toLowerCase()} layout.`);
    } else {
      setFitStatusNote(`Needs ${result.pageCount} pages even at Tight layout`);
    }
  }, [fitPagesInput, viewMode, activeQpCode, buildFullPaperHtml, handleChangeLayoutDensity, toast]);

  const handleDownloadPdf = async () => {
    const okProceed = await confirmIfUnverifiedTamil('PDF export');
    if (!okProceed) return;
    const pdfFilenameTitle = activeQpCode || `${config.examType || 'Exam'} - ${config.subject || 'Question Paper'}`;
    const footerOpt = (approvalStatus === 'APPROVED' && includeApprovalFooter && approvedFooter)
      ? approvedFooter : '';
    const confOpt = sealedConfidentialHeader || '';
    let opened = false;
    if (viewMode === 'editor' && stageRef.current) {
      await waitForImagesInContainer(stageRef.current);
      opened = downloadExamPdfFromStage(stageRef.current, pdfFilenameTitle, {
        qpCode: activeQpCode,
        approvalFooter: footerOpt,
        confidentialHeader: confOpt,
        layoutDensity,
      });
    } else if (viewMode === 'preview' && previewPagesHtml.length > 0) {
      opened = exportPaginatedPagesToPdf(previewPagesHtml, pdfFilenameTitle, {
        approvalFooter: footerOpt,
        confidentialHeader: confOpt,
      });
    } else {
      const content = buildFullPaperHtml();
      if (!content) {
        toast?.('Nothing to export yet.', 'error');
        return;
      }
      opened = downloadExamPdf(content, pdfFilenameTitle, {
        qpCode: activeQpCode,
        approvalFooter: footerOpt,
        confidentialHeader: confOpt,
        layoutDensity,
      });
    }
    if (!opened) {
      toast?.('Pop-up blocked. Please allow pop-ups to download the PDF.', 'error');
    } else if (savedExamId || config.courseId) {
      fetch('http://localhost:8080/api/activity/client', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          action: 'EXAM_EXPORTED_PDF',
          entityId: savedExamId ? String(savedExamId) : '0',
          courseId: config.courseId || '',
          paperCode: activeQpCode || pdfFilenameTitle,
        }),
      }).catch(() => {});
    }
  };

  const handleDownloadWord = async ({ vaultReason, vaultReasonText } = {}) => {
    if (!vaultReason) {
      const okProceed = await confirmIfUnverifiedTamil('Word (.docx) export');
      if (!okProceed) return;
    }
    if (!savedExamId) {
      toast?.('Save a draft or complete the paper first before exporting Word (.docx).', 'info');
      return;
    }
    setDownloadingWord(true);
    try {
      await downloadExamDocxWithVault({
        examId: savedExamId,
        authHeaders,
        toast,
        vaultReason,
        vaultReasonText,
        fallbackFilename: `${activeQpCode || 'question-paper'}.docx`,
        onVaultGate: (challenge) => setVaultChallenge(challenge),
      });
    } catch (err) {
      toast?.(err.message || 'Word (.docx) export failed.', 'error');
    } finally {
      setDownloadingWord(false);
    }
  };

  const handleSealPaper = async () => {
    if (!savedExamId) return;
    setSealingPaper(true);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/seal`, {
        method: 'POST',
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not seal exam paper.');
      setVaultState(data.vaultState || 'SEALED');
      if (data.releaseAtDisplay) setReleaseAtDisplay(data.releaseAtDisplay);
      setSealModalOpen(false);
      toast?.(`Paper sealed and encrypted until ${data.releaseAtDisplay || 'exam start'} IST.`, 'success');
    } catch (err) {
      toast?.(err.message || 'Sealing paper failed.', 'error');
    } finally {
      setSealingPaper(false);
    }
  };

  const handleVaultUnlock = async (reason, reasonText, challenge) => {
    if (challenge.targetAction === 'EXPORT_DOCX') {
      setVaultChallenge(null);
      await handleDownloadWord({ vaultReason: reason, vaultReasonText: reasonText });
      return;
    }
    setVaultChallenge(null);
    await loadSavedExamById(challenge.examId || savedExamId, { vaultReason: reason, vaultReasonText: reasonText });
  };

  const handleEmergencyUnseal = async (examIdToUnseal, reason) => {
    const res = await fetch(`http://localhost:8080/api/exams/${examIdToUnseal}/emergency-unseal`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', ...authHeaders },
      body: JSON.stringify({ reason }),
    });
    const d = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(d.error || 'Emergency unseal failed.');
    setVaultChallenge(null);
    setVaultState('RELEASED');
    toast?.('Paper emergency-unsealed and HOD notified.', 'success');
    await loadSavedExamById(examIdToUnseal);
  };

  const openHistoryDrawer = useCallback(async () => {
    if (!savedExamId) {
      toast?.('Save a draft first to view version history.', 'info');
      return;
    }
    setHistoryDrawerOpen(true);
    setVersionsLoading(true);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/versions`, {
        headers: authHeaders,
      });
      if (!res.ok) throw new Error('Could not load version history.');
      const data = await res.json();
      setVersionsList(Array.isArray(data) ? data : []);
    } catch (err) {
      toast?.(err.message || 'Could not load version history.', 'error');
    } finally {
      setVersionsLoading(false);
    }
  }, [savedExamId, authHeaders, toast]);

  const handleRestoreVersion = useCallback(async (versionNo) => {
    if (!savedExamId) return;
    const ok = await confirm?.({
      title: `Restore version v${versionNo}?`,
      message: 'Your current state will be saved automatically as a BEFORE_RESTORE snapshot before reverting.',
    });
    if (!ok) return;
    setRestoringVersion(versionNo);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/versions/${versionNo}/restore`, {
        method: 'POST',
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Could not restore version.');
      if (data.htmlContent && editor) {
        const tableMatch = data.htmlContent.match(/<table[\s\S]*<\/table>/i);
        suppressDirtyRef.current = true;
        editor.commands.setContent(prepareExamHtmlForEditor(tableMatch ? tableMatch[0] : data.htmlContent));
      }
      if (data.planJson) {
        try { setExamPlan(JSON.parse(data.planJson)); } catch {}
      }
      if (data.layoutDensity) setLayoutDensity(data.layoutDensity);
      if (typeof data.version === 'number') syncExamVersion(data.version);
      if (data.lastAutosaveAt) setLastAutosaveAt(data.lastAutosaveAt);
      setVersionsList(Array.isArray(data.versions) ? data.versions : []);
      hasUnsavedRef.current = false;
      setHasUnsavedChanges(false);
      setVersionConflict(false);
      setConflictDetails(null);
      setAutosaveStatus('saved');
      clearConflictBackupFromSession(savedExamId);
      toast?.(`Restored version v${versionNo}.`, 'success');
    } catch (err) {
      toast?.(err.message || 'Restore failed.', 'error');
    } finally {
      setRestoringVersion(null);
    }
  }, [savedExamId, confirm, authHeaders, editor, toast]);

  const releaseLockNow = useCallback(async (id = savedExamId) => {
    if (!id) return;
    await fetch(`http://localhost:8080/api/exams/${id}/lock?userId=${resolvedTeacherId}`, {
      method: 'DELETE',
      headers: authHeaders,
      keepalive: true,
    }).catch(() => {});
  }, [savedExamId, resolvedTeacherId, authHeaders]);

  const handleSave = async (status, { asCopy = false, exitAfter = false, moveToFinish = false, forceOverwrite = false } = {}) => {
    if (!editor) return false;
    if (lockState.readOnly) {
      toast?.(lockState.sameUserOtherTab
        ? 'Open in another tab — click Take over here first.'
        : `Draft is locked by ${lockState.lockedByName || 'another user'}.`, 'warning');
      return false;
    }
    if (status === 'COMPLETED' && !asCopy) {
      const okFinish = await confirmIfUnverifiedTamil('completing and saving');
      if (!okFinish) return false;
    }
    const content = buildFullPaperHtml();
    const title = `${config.examType} - ${config.subject || 'Untitled Subject'}`;
    const targetStage = asCopy ? 'REVIEW' : (status === 'COMPLETED' ? 'FINISHED' : 'REVIEW');
    const reportToSave = liveCompliance ? {
      ...liveCompliance,
      slotLogs: Array.isArray(liveCompliance.slotLogs)
        ? liveCompliance.slotLogs.map((sl) => ({
            ...sl,
            translationVerified: Boolean(tamilVerifiedMap[sl.slotId]),
          }))
        : [],
    } : null;
    setSavingStatus(asCopy ? 'COPY' : status);
    try {
      const sendAdd = async (verToSend, overwriteFlag) => fetch('http://localhost:8080/api/exams/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          examId: asCopy ? null : savedExamId,
          saveAsCopy: asCopy,
          version: asCopy ? null : verToSend,
          forceOverwrite: Boolean(overwriteFlag),
          teacherId: resolvedTeacherId,
          courseId: config.courseId || '',
          examType: config.examType,
          examDate: config.date,
          session: config.session,
          paperLanguage: config.paperLanguage || 'EN',
          layoutDensity,
          htmlContent: content,
          title,
          status: asCopy ? 'DRAFT' : status,
          stage: targetStage,
          planJson: examPlan ? JSON.stringify({ ...examPlan, paperLanguage: config.paperLanguage || 'EN' }) : null,
          generationReportJson: reportToSave ? JSON.stringify(reportToSave) : null,
          needsReview: Boolean(liveCompliance?.overallNeedsReview),
        }),
      });

      let res = await sendAdd(examVersionRef.current, forceOverwrite);
      if (res.status === 409) {
        const d409 = await res.json().catch(() => ({}));
        const sameTab = d409?.lastSavedBy?.clientSessionId
          && d409.lastSavedBy.clientSessionId === TAB_CLIENT_SESSION_ID;
        if (sameTab && typeof d409.currentVersion === 'number') {
          syncExamVersion(d409.currentVersion);
          res = await sendAdd(d409.currentVersion, false);
        } else {
          const who = d409?.lastSavedBy?.userName || 'another user';
          const whenStr = formatTimeHhMm(d409?.lastSavedBy?.savedAt) || 'just now';
          saveConflictBackupToSession(savedExamId, {
            htmlContent: content,
            planJson: examPlan ? JSON.stringify(examPlan) : null,
            title,
            paperCode: config.paperCode || '',
            currentVersion: d409?.currentVersion ?? null,
            lastSavedBy: d409?.lastSavedBy || null,
          });
          setConflictDetails({
            currentVersion: d409?.currentVersion ?? null,
            lastSavedBy: d409?.lastSavedBy || null,
          });
          setVersionConflict(true);
          setAutosaveStatus('conflict');
          if (typeof d409.currentVersion === 'number') {
            syncExamVersion(d409.currentVersion);
          }
          const okOverwrite = confirm ? await confirm({
            title: 'Overwrite Newer Changes?',
            message: `This draft was saved by ${who} at ${whenStr}. Keep yours and overwrite their changes?`,
          }) : false;
          if (!okOverwrite) {
            return false;
          }
          res = await sendAdd(d409?.currentVersion ?? examVersionRef.current, true);
        }
      }
      if (!res.ok) {
        const errData = await res.json().catch(() => ({}));
        throw new Error(errData.message || errData.error || 'Failed to save exam.');
      }
      const saved = await res.json();
      const nextCode = saved?.paperCode || activeQpCode;
      if (saved?.id) setSavedExamId(saved.id);
      if (saved?.status) setExamStatus(saved.status);
      if (saved?.stage) setExamStage(saved.stage);
      if (typeof saved?.version === 'number') syncExamVersion(saved.version);
      if (saved?.lastAutosaveAt) setLastAutosaveAt(saved.lastAutosaveAt);
      else setLastAutosaveAt(new Date().toISOString());
      if (saved?.examDate) setInitialLoadedExamDate(saved.examDate);
      setConfig((prev) => ({
        ...prev,
        paperCode: saved?.paperCode || prev.paperCode,
        date: saved?.examDate || prev.date,
        session: saved?.session || prev.session,
      }));
      hasUnsavedRef.current = false;
      setHasUnsavedChanges(false);
      setVersionConflict(false);
      setConflictDetails(null);
      setPendingRestoreBackup(null);
      clearConflictBackupFromSession(saved?.id || savedExamId);
      setAutosaveStatus('saved');

      if (asCopy) {
        toast?.(`Saved as new copy (${nextCode})!`, 'success');
      } else if (status === 'DRAFT') {
        toast?.(`Draft saved (${nextCode || 'Draft'})!`, 'success');
      } else {
        toast?.(`Exam completed and saved (${nextCode})!`, 'success');
      }

      if (exitAfter) {
        clearWizardSessionConfig();
        await releaseLockNow(saved?.id || savedExamId);
        setReviewFocusMode?.(false);
        if (onExit) onExit();
        else setWizardStep(1);
        return true;
      }

      if (moveToFinish || status === 'COMPLETED') {
        clearWizardSessionConfig();
        await releaseLockNow(saved?.id || savedExamId);
        setWizardStep(4);
      }
      return true;
    } catch (err) {
      console.error(err);
      toast?.(err.message || 'Error saving exam.', 'error');
      return false;
    } finally {
      setSavingStatus(null);
    }
  };

  // Explicit "Save draft" inside Step 1 Configure (only when valid course & date/session exist — never creates Untitled drafts)
  const handleSaveConfigureDraft = async () => {
    if (!configValidation.valid) {
      toast?.(configValidation.missingTooltip || 'Select a course and valid configuration before saving draft.', 'warning');
      return;
    }
    const title = `${config.examType} - ${config.subject}`;
    setSavingStatus('CONFIG_DRAFT');
    try {
      const res = await fetch('http://localhost:8080/api/exams/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          examId: savedExamId,
          teacherId: resolvedTeacherId,
          courseId: config.courseId,
          examType: config.examType,
          examDate: config.date,
          session: config.session,
          htmlContent: '',
          title,
          status: 'DRAFT',
          stage: 'CONFIGURE',
        }),
      });
      if (!res.ok) {
        const errData = await res.json().catch(() => ({}));
        throw new Error(errData.error || 'Failed to save configuration draft.');
      }
      const saved = await res.json();
      if (saved?.id) setSavedExamId(saved.id);
      if (saved?.paperCode) setConfig((prev) => ({ ...prev, paperCode: saved.paperCode }));
      if (typeof saved?.version === 'number') syncExamVersion(saved.version);
      if (saved?.lastAutosaveAt) setLastAutosaveAt(saved.lastAutosaveAt);
      toast?.(`Draft saved (${saved?.paperCode || title}).`, 'success');
    } catch (err) {
      toast?.(err.message || 'Could not save draft.', 'error');
    } finally {
      setSavingStatus(null);
    }
  };

  const handleSaveAndExit = async () => {
    await handleSave('DRAFT', { exitAfter: true });
  };

  const handleDiscardDraft = async () => {
    const ok = await confirm?.({
      title: 'Discard Review Session?',
      message: savedExamId
        ? 'Discard unsaved edits and exit this review session? (The saved draft remains on your dashboard, or you can delete it there.)'
        : 'Discard this unsaved question paper and return to Dashboard?',
    });
    if (!ok) return;
    clearWizardSessionConfig();
    if (savedExamId) {
      await releaseLockNow(savedExamId);
    }
    hasUnsavedRef.current = false;
    setHasUnsavedChanges(false);
    setReviewFocusMode?.(false);
    if (pollTimerRef.current) clearTimeout(pollTimerRef.current);
    if (complianceTimerRef.current) clearTimeout(complianceTimerRef.current);
    if (onExit) onExit();
    else setWizardStep(1);
  };

  const handleReloadDraft = async ({ keepBackup = false } = {}) => {
    if (!savedExamId) return;
    if (keepBackup && editor) {
      saveConflictBackupToSession(savedExamId, {
        htmlContent: buildFullPaperHtml(),
        planJson: examPlan ? JSON.stringify(examPlan) : null,
        title: `${config.examType} - ${config.subject || 'Untitled'}`,
        paperCode: config.paperCode || '',
        currentVersion: conflictDetails?.currentVersion ?? examVersionRef.current,
        lastSavedBy: conflictDetails?.lastSavedBy || null,
      });
    }
    try {
      await loadSavedExamById(savedExamId);
      await sendLockHeartbeat(false);
      toast?.('Reloaded latest saved version from server.', 'info');
    } catch (err) {
      toast?.(err.message || 'Could not reload draft.', 'error');
    }
  };

  const handleKeepMineConflict = async () => {
    if (!savedExamId) return;
    const who = conflictDetails?.lastSavedBy?.userName || 'another user';
    const whenStr = formatTimeHhMm(conflictDetails?.lastSavedBy?.savedAt) || 'recently';
    const okOverwrite = confirm ? await confirm({
      title: 'Keep My Edits & Overwrite?',
      message: `Saved by ${who} at ${whenStr}. Overwrite their changes with your current edits?`,
    }) : true;
    if (!okOverwrite) return;
    if (typeof conflictDetails?.currentVersion === 'number') {
      syncExamVersion(conflictDetails.currentVersion);
    }
    await handleSave('DRAFT', { forceOverwrite: true });
  };

  const handleRestoreBackedUpEdits = async () => {
    if (!pendingRestoreBackup || !editor) return;
    const rawHtml = pendingRestoreBackup.htmlContent || '';
    const tableMatch = rawHtml.match(/<table[\s\S]*<\/table>/i);
    const tableHtml = tableMatch ? tableMatch[0] : rawHtml;
    if (tableHtml) {
      suppressDirtyRef.current = false;
      editor.commands.setContent(prepareExamHtmlForEditor(tableHtml));
    }
    if (pendingRestoreBackup.planJson) {
      try { setExamPlan(JSON.parse(pendingRestoreBackup.planJson)); } catch {}
    }
    hasUnsavedRef.current = true;
    setHasUnsavedChanges(true);
    setPendingRestoreBackup(null);
    clearConflictBackupFromSession(savedExamId);
    toast?.('Restored your backed-up unsaved edits.', 'success');
  };

  const handleDiscardBackup = () => {
    setPendingRestoreBackup(null);
    clearConflictBackupFromSession(savedExamId);
  };

  const handleClearChat = useCallback(async () => {
    if (chatMessages.length === 0) return;
    const ok = await confirm?.({
      title: 'Clear AI Chat History?',
      message: 'Remove all AI chat messages and proposals for this exam paper?',
    });
    if (!ok) return;
    if (savedExamId) {
      try {
        const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/chat?userId=${resolvedTeacherId}`, {
          method: 'DELETE',
          headers: authHeaders,
        });
        if (!res.ok) throw new Error('Failed to clear server chat history.');
      } catch (err) {
        toast?.(err.message || 'Could not clear chat history.', 'error');
        return;
      }
    }
    persistMessages([]);
    toast?.('Chat history cleared for this paper.', 'info');
  }, [chatMessages.length, confirm, savedExamId, resolvedTeacherId, authHeaders, persistMessages, toast]);

  // Focus & select slot row (including scrolling to it when clicked in Compliance panel)
  const handleSelectSlot = useCallback((slotId, { scroll = false } = {}) => {
    if (!slotId || slotId.endsWith('-or')) return;
    setSelectedSlotId(slotId);
    setSelectionBubble(null);
    if (scroll && viewMode !== 'editor') setViewMode('editor');
    if (scroll) {
      setTimeout(() => {
        const el = stageRef.current?.querySelector(`tr[data-slot="${slotId}"]`);
        if (el) el.scrollIntoView({ behavior: 'smooth', block: 'center' });
      }, 40);
    }
  }, [viewMode]);

  const selectedSlotInfo = useMemo(() => {
    if (!selectedSlotId || !editor) return null;
    return extractSlotFromEditor(editor, selectedSlotId, examPlan);
  }, [selectedSlotId, editor, examPlan, liveCompliance]);

  const editorSlotsList = useMemo(() => {
    if (!editor || wizardStep !== 3) return [];
    return listEditorQuestionSlots(editor);
  }, [editor, wizardStep, liveCompliance]);

  const paperFigureCount = useMemo(() => {
    if (!editor || wizardStep !== 3) return 0;
    return countFiguresInEditor(editor);
  }, [editor, wizardStep, liveCompliance]);

  useEffect(() => {
    if (wizardStep !== 3 || !config.courseId) return;
    fetch(`http://localhost:8080/api/figures/course/${encodeURIComponent(config.courseId)}`, { headers: authHeaders })
      .then((r) => (r.ok ? r.json() : null))
      .then((d) => {
        if (d) {
          setCourseFigurePolicy({
            policy: d.figurePolicy || 'ALLOW',
            cap: d.courseCap || 4,
          });
        }
      })
      .catch(() => {});
  }, [wizardStep, config.courseId, authHeaders]);

  const openFigureDrawer = useCallback((tabName = 'library', overrideSlotForDrawer = null, diagramIdea = null) => {
    if (overrideSlotForDrawer) {
      setSelectedSlotId(overrideSlotForDrawer);
    }
    setPrefillDiagramIdea(diagramIdea || null);
    setFigureDrawerTab(tabName);
    setFigureDrawerOpen(true);
  }, []);

  const handleInsertFigureIntoSlot = useCallback((slotId, figAttrs) => {
    if (!editor || !slotId) {
      toast?.('Select a question on the paper first.', 'warning');
      return;
    }
    const ok = insertFigureIntoSlot(editor, slotId, figAttrs);
    if (ok) {
      setSelectedSlotId(slotId);
      setHasUnsavedChanges(true);
    } else {
      toast?.('Could not insert figure into the selected question row.', 'error');
    }
  }, [editor, toast]);

  const handleRemoveFigureFromSelected = useCallback(() => {
    if (!editor || !selectedSlotId) return;
    const ok = removeFigureFromSlot(editor, selectedSlotId);
    if (ok) {
      setHasUnsavedChanges(true);
      toast?.(`Removed figure from ${formatSlotChipLabel(selectedSlotId)}.`, 'info');
    }
  }, [editor, selectedSlotId, toast]);

  const handleWriteQuestionFromFigure = useCallback(async () => {
    if (!selectedSlotInfo?.slotId) {
      toast?.('Select a question on the paper first.', 'warning');
      return;
    }
    const attachedFig = selectedSlotInfo?.currentSlot?.figure;
    if (!attachedFig?.figureId) {
      toast?.('Attach or draw a figure for this question first.', 'info');
      openFigureDrawer('library');
      return;
    }
    if (!attachedFig.factsConfirmed) {
      toast?.('Facts not confirmed - AI cannot use this yet. Confirm facts in the Figures library first.', 'warning');
      return;
    }

    setWritingFromFigure(true);
    setRailCollapsed(false);
    setRightTab('chat');
    try {
      const res = await fetch(`http://localhost:8080/api/figures/${attachedFig.figureId}/generate-question`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          examId: savedExamId,
          slotId: selectedSlotInfo.slotId,
          courseId: config.courseId,
          co: selectedSlotInfo.co,
          bloomLevel: selectedSlotInfo.bloomLevel,
          marks: selectedSlotInfo.marks,
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        throw new Error(data.message || data.error || 'Could not generate question from figure.');
      }

      const prop = {
        slotId: selectedSlotInfo.slotId,
        status: 'PENDING',
        beforeSlot: selectedSlotInfo.currentSlot,
        proposal: data.proposal,
        renderedHtml: data.renderedHtml,
        valid: Boolean(data.valid),
        violations: Array.isArray(data.violations) ? data.violations : [],
        targetBloom: selectedSlotInfo.bloomLevel,
        effectiveMarks: selectedSlotInfo.marks,
        changedChips: ['From figure'],
        attemptCount: 1,
      };
      const labelStr = formatSlotChipLabel(selectedSlotInfo.slotId);
      persistMessages([
        ...chatMessages,
        {
          id: `msg_${Date.now()}_fu`,
          role: 'user',
          slotLabel: labelStr,
          text: `Write question for attached figure (${attachedFig.title || `#${attachedFig.figureId}`})`,
        },
        {
          id: `msg_${Date.now()}_fa`,
          role: 'assistant',
          slotLabel: labelStr,
          text: 'Prepared question proposal using verified diagram facts:',
          proposals: [prop],
        },
      ]);
    } catch (err) {
      toast?.(err.message || 'Could not generate question from figure.', 'error');
    } finally {
      setWritingFromFigure(false);
    }
  }, [selectedSlotInfo, authHeaders, savedExamId, config.courseId, chatMessages, persistMessages, openFigureDrawer, toast]);

  // Paper-wide Repeat Radar scan (POST /api/exams/{id}/repeat-scan, capped at 40 slots)
  const runRepeatScan = useCallback(async () => {
    if (!savedExamId || !editor) return;
    const slots = extractAllSlotsForScan(editor, 40);
    if (slots.length === 0) return;
    setScanningPaperRadar(true);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/repeat-scan`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ slots }),
      });
      if (res.ok) {
        const data = await res.json();
        setRepeatScanSummary(data);
      }
    } catch {
      // Reference-only; ignore errors silently
    } finally {
      setScanningPaperRadar(false);
    }
  }, [savedExamId, editor, authHeaders]);

  useEffect(() => {
    if (wizardStep === 3 && savedExamId && editor) {
      const t = setTimeout(() => {
        runRepeatScan();
      }, 250);
      return () => clearTimeout(t);
    }
  }, [wizardStep, savedExamId, editor, runRepeatScan]);

  // Debounced (600ms) single-slot Repeat Radar check whenever a question is selected or edited
  const selectedSlotRadarText = selectedSlotInfo?.currentPlainText || '';
  useEffect(() => {
    if (wizardStep !== 3 || !savedExamId || !selectedSlotId || !selectedSlotRadarText) {
      setSlotRadarResult(null);
      return;
    }
    let cancelled = false;
    const timer = setTimeout(async () => {
      setCheckingSlotRadar(true);
      try {
        const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/slots/${encodeURIComponent(selectedSlotId)}/repeat-check`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', ...authHeaders },
          body: JSON.stringify({ slotText: selectedSlotRadarText }),
        });
        if (!cancelled && res.ok) {
          const data = await res.json();
          setSlotRadarResult(data);
        }
      } catch {
        // Reference-only; never blocks editor
      } finally {
        if (!cancelled) setCheckingSlotRadar(false);
      }
    }, 600);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [wizardStep, savedExamId, selectedSlotId, selectedSlotRadarText, authHeaders]);

  const [chatDrawioTarget, setChatDrawioTarget] = useState(null);

  useEffect(() => {
    const onVerifyFigure = (ev) => {
      const fid = ev?.detail?.figureId;
      const verified = Boolean(ev?.detail?.verified);
      if (!fid) return;
      fetch(`http://localhost:8080/api/figures/${fid}/verify`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ verified }),
      })
        .then((r) => {
          if (r.ok) {
            setHasUnsavedChanges(true);
            toast?.(verified ? 'Diagram marked verified.' : 'Verification cleared.', 'success');
          }
        })
        .catch(() => {});
    };
    window.addEventListener('nx-verify-figure', onVerifyFigure);
    return () => window.removeEventListener('nx-verify-figure', onVerifyFigure);
  }, [authHeaders, toast]);

  // Send single-slot, multi-slot, figure, or clarifying chat edit request to POST /api/exam/slot/edit
  const sendSlotEdit = useCallback(async ({
    instruction,
    isPair = false,
    isCheckOnly = false,
    overrideSlotId = null,
    variationSeed = null,
    selectedFigureId = null,
    diagramType = null,
    diagramTemplateId = null,
    diagramDifficulty = null,
    extraAvoidProposals = [],
  }) => {
    if (!editor) return;
    const targetId = overrideSlotId || selectedSlotId;
    const slotSnapshot = targetId ? extractSlotFromEditor(editor, targetId, examPlan) : null;

    // Build fallback plan on the fly if faculty didn't start via generate-paper
    let activePlan = examPlan;
    if (!activePlan && targetId && slotSnapshot) {
      activePlan = {
        examType: config.examType,
        pattern: parseInt(config.pattern, 10),
        courseId: config.courseId || 'CUSTOM',
        courseName: config.subject || 'Subject',
        totalMarks: parseInt(config.maxMarks, 10) || 100,
        slots: [
          {
            id: targetId,
            part: targetId.startsWith('A') ? 'A' : (targetId.startsWith('C') ? 'C' : (targetId.startsWith('M') ? 'MAIN' : 'B')),
            qNo: slotSnapshot.qNo,
            marks: slotSnapshot.marks || (targetId.startsWith('A') ? 2 : 13),
            unit: slotSnapshot.unit || 1,
            co: slotSnapshot.co || 'CO1',
            bloomLevel: slotSnapshot.bloomLevel || (targetId.startsWith('A') ? 'K1' : 'K3'),
            subMarks: slotSnapshot.currentSlot?.subparts?.length
              ? slotSnapshot.currentSlot.subparts.map((s) => s.marks)
              : [slotSnapshot.marks || (targetId.startsWith('A') ? 2 : 13)],
            topic: slotSnapshot.topic || slotSnapshot.currentPlainText.slice(0, 60),
            unitTitle: config.subject || 'Syllabus Unit',
          },
        ],
      };
    }

    // Extract current paper texts + SlotContent snapshots for every row in TipTap
    const scannedRows = extractAllSlotsForScan(editor, 40);
    const paperSlotTexts = {};
    const slotContentsById = {};
    scannedRows.forEach((row) => {
      if (row.slotId) {
        paperSlotTexts[row.slotId] = row.text;
        const ext = extractSlotFromEditor(editor, row.slotId, activePlan);
        if (ext?.currentSlot) slotContentsById[row.slotId] = ext.currentSlot;
      }
    });

    // Collect up to last 5 proposals per slot (accepted or discarded) so "Try again" never repeats them
    const avoidProposalsBySlot = {};
    const pushAvoid = (sid, slotObj) => {
      if (!sid || !slotObj) return;
      const flat = [slotObj.stem || '', ...(slotObj.subparts || []).map((s) => s.text || '')].join(' ').trim();
      if (!flat) return;
      avoidProposalsBySlot[sid] = avoidProposalsBySlot[sid] || [];
      if (!avoidProposalsBySlot[sid].includes(flat)) {
        avoidProposalsBySlot[sid].push(flat);
      }
    };
    chatMessages.forEach((m) => {
      (m.proposals || []).forEach((p) => pushAvoid(p.slotId, p.proposal));
    });
    (extraAvoidProposals || []).forEach((item) => pushAvoid(item.slotId, item.proposal));
    Object.keys(avoidProposalsBySlot).forEach((sid) => {
      if (avoidProposalsBySlot[sid].length > 5) {
        avoidProposalsBySlot[sid] = avoidProposalsBySlot[sid].slice(-5);
      }
    });

    const explicitTargetSlots = [];
    if (isPair && targetId && /^[BCM]\d+[ab]$/i.test(targetId)) {
      const base = targetId.slice(0, -1);
      explicitTargetSlots.push(`${base}a`, `${base}b`);
    } else if (overrideSlotId) {
      explicitTargetSlots.push(overrideSlotId);
    }

    const slotLabelStr = explicitTargetSlots.length > 0
      ? explicitTargetSlots.map(formatSlotChipLabel).join(' & ')
      : (targetId ? formatSlotChipLabel(targetId) : 'Paper');
    let userDbId = null;
    if (savedExamId) {
      try {
        const pRes = await fetch(`http://localhost:8080/api/exams/${savedExamId}/chat`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', ...authHeaders },
          body: JSON.stringify({
            role: 'USER',
            content: instruction,
            slotLabel: slotLabelStr,
            userId: resolvedTeacherId,
          }),
        });
        if (pRes.ok) {
          const pData = await pRes.json();
          userDbId = pData?.id || null;
        }
      } catch { /* non-blocking */ }
    }

    const userMsg = {
      id: userDbId ? `db_${userDbId}` : `msg_${Date.now()}_u`,
      dbId: userDbId,
      role: 'user',
      slotLabel: slotLabelStr,
      text: instruction,
      targetSlotId: targetId,
      isPair,
      isCheckOnly,
    };
    const nextWithUser = [...chatMessages, userMsg];
    persistMessages(nextWithUser);
    setChatSending(true);
    setChatAttemptText('Trying again (1 of 4)…');
    let attemptTick = 1;
    const attemptTimer = setInterval(() => {
      attemptTick = Math.min(4, attemptTick + 1);
      setChatAttemptText(`Trying again (${attemptTick} of 4)…`);
    }, 3500);
    setRailCollapsed(false);
    setRightTab('chat');

    try {
      const res = await fetch('http://localhost:8080/api/exam/slot/edit', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          examId: savedExamId,
          plan: activePlan,
          slotId: targetId || null,
          instruction,
          currentSlot: slotSnapshot?.currentSlot || null,
          selectedText: selectedText || null,
          otherSlotTexts: slotSnapshot?.otherSlotTexts || Object.values(paperSlotTexts),
          checkOnly: Boolean(isCheckOnly),
          variationSeed,
          selectedFigureId: selectedFigureId || null,
          diagramType: diagramType || null,
          diagramTemplateId: diagramTemplateId || null,
          diagramDifficulty: diagramDifficulty || null,
          explicitTargetSlots: explicitTargetSlots.length > 0 ? explicitTargetSlots : null,
          slotContentsById,
          paperSlotTexts,
          avoidProposalsBySlot,
        }),
      });
      if (res.status === 422) {
        const err422 = await res.json().catch(() => ({}));
        if (err422.code === 'TARGET_REQUIRED') {
          persistMessages([...nextWithUser, {
            id: `msg_${Date.now()}_tr`,
            role: 'assistant',
            kind: 'TARGET_REQUIRED',
            slotLabel: 'Paper',
            text: err422.message || 'Which question?',
            originalInstruction: instruction,
            availableSlots: Array.isArray(err422.availableSlots) ? err422.availableSlots : [],
            proposals: [],
          }]);
          setSelectedText('');
          setSelectionBubble(null);
          return;
        }
        if (err422.code === 'TYPE_REQUIRED') {
          persistMessages([...nextWithUser, {
            id: `msg_${Date.now()}_ty`,
            role: 'assistant',
            kind: 'TYPE_REQUIRED',
            slotId: err422.slotId || targetId || null,
            slotLabel: (err422.slotId || targetId) ? formatSlotChipLabel(err422.slotId || targetId) : 'Paper',
            text: err422.message || 'Pick a diagram type to generate:',
            originalInstruction: err422.originalInstruction || instruction,
            choices: Array.isArray(err422.choices) ? err422.choices : ['CIRCUIT', 'FLOWCHART', 'TREE'],
            proposals: [],
          }]);
          setSelectedText('');
          setSelectionBubble(null);
          return;
        }
        throw new Error(err422.message || err422.error || 'Chat edit could not run.');
      }
      if (!res.ok) {
        const errObj = await res.json().catch(() => ({}));
        throw new Error(errObj.message || errObj.error || 'Chat edit request failed.');
      }
      const data = await res.json();

      if (data.status === 'FIGURE_OPTIONS' || data.status === 'NO_FIGURE_MATCH' || data.status === 'PAPER_FIGURE_SCAN') {
        const richMsg = {
          id: `msg_${Date.now()}_fig`,
          role: 'assistant',
          kind: data.status,
          action: data.action || null,
          slotId: data.slotId || targetId || null,
          slotLabel: data.slotId ? formatSlotChipLabel(data.slotId) : 'Paper',
          slotMeta: data.slotMeta || null,
          originalInstruction: data.originalInstruction || instruction,
          figures: Array.isArray(data.figures) ? data.figures : [],
          matchingSlots: Array.isArray(data.matchingSlots) ? data.matchingSlots : [],
          text: data.message || '',
          proposals: [],
        };
        persistMessages([...nextWithUser, richMsg]);
        setSelectedText('');
        setSelectionBubble(null);
        return;
      }

      if (data.clarify || data.status === 'CLARIFY') {
        const clarifyText = data.clarifyingQuestion || 'Which question or change would you like?';
        let aiDbId = null;
        if (savedExamId) {
          try {
            const aRes = await fetch(`http://localhost:8080/api/exams/${savedExamId}/chat`, {
              method: 'POST',
              headers: { 'Content-Type': 'application/json', ...authHeaders },
              body: JSON.stringify({
                role: 'ASSISTANT',
                content: clarifyText,
                slotLabel: slotLabelStr,
                userId: resolvedTeacherId,
              }),
            });
            if (aRes.ok) {
              const aData = await aRes.json();
              aiDbId = aData?.id || null;
            }
          } catch { /* non-blocking */ }
        }
        persistMessages([...nextWithUser, {
          id: aiDbId ? `db_${aiDbId}` : `msg_${Date.now()}_c`,
          dbId: aiDbId,
          role: 'assistant',
          slotLabel: slotLabelStr,
          text: clarifyText,
          proposals: [],
        }]);
        setSelectedText('');
        setSelectionBubble(null);
        return;
      }

      const rawList = Array.isArray(data.proposals) && data.proposals.length > 0 ? data.proposals : [data];
      const proposals = rawList.map((p) => {
        const failed = p.status === 'FAILED';
        return {
          slotId: p.slotId,
          status: failed ? 'FAILED' : 'PENDING',
          honestMessage: p.honestMessage || null,
          secondOpinionNote: p.secondOpinionNote || null,
          beforeSlot: p.beforeSlot || slotContentsById[p.slotId] || slotSnapshot?.currentSlot || null,
          proposal: p.proposal || null,
          renderedHtml: p.renderedHtml || '',
          valid: Boolean(p.valid),
          needsReview: Boolean(p.needsReview),
          reviewReason: p.reviewReason || null,
          violations: p.violations || [],
          warningCodes: Array.isArray(p.warningCodes) ? p.warningCodes : [],
          warnings: Array.isArray(p.warnings) ? p.warnings : [],
          checks: Array.isArray(p.checks) ? p.checks : [],
          failedCheckCodes: Array.isArray(p.failedCheckCodes) ? p.failedCheckCodes : [],
          changedChips: Array.isArray(p.changedChips) ? p.changedChips : [],
          coverageImpact: p.coverageImpact || null,
          requiresConfirmation: Boolean(p.requiresConfirmation),
          coverageWarning: p.coverageWarning || null,
          similarity: p.similarity || 0,
          matchedDuplicate: p.matchedDuplicate || null,
          attemptLogs: p.attemptLogs || [],
          attemptCount: p.attemptCount || 1,
          seed: p.seed || 0,
          targetBloom: p.effectiveBloom || null,
          effectiveMarks: p.effectiveMarks ?? null,
          effectiveSubMarks: p.effectiveSubMarks ?? null,
          effectiveShape: p.effectiveShape || null,
          shapeChanged: Boolean(p.shapeChanged),
          updatedSlot: p.updatedSlot || null,
          instructionSummary: p.instructionSummary || null,
          action: p.action || data.action || null,
          generated: Boolean(p.generated || p.action === 'GENERATE_DIAGRAM'),
          figureId: p.figureId || p.proposal?.figure?.figureId || null,
          generatorType: p.generatorType || null,
          verifiedByFaculty: Boolean(p.verifiedByFaculty),
          drawioXml: p.drawioXml || null,
          computed: p.computed || null,
          answerText: p.answerText || null,
          quickActions: Array.isArray(p.quickActions) ? p.quickActions : [],
          isCheckOnly: Boolean(isCheckOnly || p.isCheckOnly),
        };
      });

      const capNotice = data.requestedMoreThanCap ? ' (capped at 6 slots per message)' : '';
      const aiText = isCheckOnly
        ? 'Validation inspection complete:'
        : (proposals.length > 1
          ? `Prepared ${proposals.length} slot proposals for your review${capNotice}:`
          : (proposals[0]?.status === 'FAILED'
            ? (proposals[0].honestMessage || 'Could not produce a compliant replacement.')
            : 'Prepared proposal for your review:'));
      let aiDbId = null;
      if (savedExamId) {
        try {
          const aRes = await fetch(`http://localhost:8080/api/exams/${savedExamId}/chat`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', ...authHeaders },
            body: JSON.stringify({
              role: 'ASSISTANT',
              content: aiText,
              slotLabel: proposals.map((p) => formatSlotChipLabel(p.slotId)).join(', '),
              proposalJson: JSON.stringify(proposals),
              userId: resolvedTeacherId,
            }),
          });
          if (aRes.ok) {
            const aData = await aRes.json();
            aiDbId = aData?.id || null;
          }
        } catch { /* non-blocking */ }
      }

      const aiMsg = {
        id: aiDbId ? `db_${aiDbId}` : `msg_${Date.now()}_a`,
        dbId: aiDbId,
        role: 'assistant',
        slotLabel: proposals.map((p) => formatSlotChipLabel(p.slotId)).join(', '),
        text: aiText,
        instruction,
        isPair,
        isCheckOnly,
        proposals,
      };
      persistMessages([...nextWithUser, aiMsg]);
      setSelectedText('');
      setSelectionBubble(null);
    } catch (err) {
      console.error(err);
      toast?.(err.message || 'AI slot edit failed.', 'error');
      const errText = `Could not generate proposal: ${err.message || 'Network or Ollama error.'}`;
      if (savedExamId) {
        fetch(`http://localhost:8080/api/exams/${savedExamId}/chat`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', ...authHeaders },
          body: JSON.stringify({ role: 'ASSISTANT', content: errText, slotLabel: slotLabelStr, userId: resolvedTeacherId }),
        }).catch(() => {});
      }
      const errMsg = {
        id: `msg_${Date.now()}_err`,
        role: 'assistant',
        text: errText,
      };
      persistMessages([...nextWithUser, errMsg]);
    } finally {
      clearInterval(attemptTimer);
      setChatSending(false);
      setChatAttemptText('');
    }
  }, [selectedSlotId, editor, examPlan, config, savedExamId, selectedText, chatMessages, persistMessages, toast, authHeaders, resolvedTeacherId]);

  const handlePickTargetSlot = useCallback((msg, chosenSlotId) => {
    if (!chosenSlotId) return;
    setSelectedSlotId(chosenSlotId);
    sendSlotEdit({
      instruction: msg.originalInstruction || 'Replace this question',
      overrideSlotId: chosenSlotId,
    });
  }, [sendSlotEdit]);

  const handleSelectChatFigure = useCallback((msg, fig) => {
    const sid = msg.slotId || selectedSlotId;
    if (!sid || !fig?.id) return;
    setSelectedSlotId(sid);
    sendSlotEdit({
      instruction: msg.originalInstruction || (msg.action === 'ADD_FIGURE' ? 'Attach this figure to the question' : 'Write a question from this diagram'),
      overrideSlotId: sid,
      selectedFigureId: fig.id,
    });
  }, [selectedSlotId, sendSlotEdit]);

  const handlePickDiagramType = useCallback((msg, chosenType) => {
    const sid = msg?.slotId || selectedSlotId;
    if (!sid || !chosenType) return;
    setSelectedSlotId(sid);
    sendSlotEdit({
      instruction: msg.originalInstruction || `Generate a ${chosenType.toLowerCase()} diagram question`,
      overrideSlotId: sid,
      diagramType: chosenType,
    });
  }, [selectedSlotId, sendSlotEdit]);

  const handleRegenerateDiagram = useCallback(async (msgId, propIdx, prop) => {
    const fid = prop?.figureId || prop?.proposal?.figure?.figureId;
    if (!fid) return;
    setChatSending(true);
    setChatAttemptText('Generating new diagram values…');
    try {
      const res = await fetch(`http://localhost:8080/api/figures/${fid}/regenerate`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ examId: savedExamId || null, slotId: prop.slotId || null }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.message || data.error || 'Could not regenerate diagram.');
      const updatedMsgs = chatMessages.map((m) => {
        if (m.id !== msgId) return m;
        return {
          ...m,
          proposals: (m.proposals || []).map((p, i) => i === propIdx ? {
            ...p,
            proposal: data.proposal || p.proposal,
            renderedHtml: data.renderedHtml || p.renderedHtml,
            valid: Boolean(data.valid),
            checks: Array.isArray(data.checks) ? data.checks : p.checks,
            violations: Array.isArray(data.violations) ? data.violations : [],
            seed: data.seed || p.seed,
            figureId: data.figureId || p.figureId,
            drawioXml: data.drawioXml || p.drawioXml,
            computed: data.computed || p.computed,
            answerText: data.answerText || p.answerText,
          } : p),
        };
      });
      persistMessages(updatedMsgs);
      toast?.('Generated new diagram values and recomputed answers.', 'success');
    } catch (err) {
      toast?.(err.message || 'Regeneration failed.', 'error');
    } finally {
      setChatSending(false);
      setChatAttemptText('');
    }
  }, [authHeaders, savedExamId, chatMessages, persistMessages, toast]);

  const handleOpenGeneratedInDrawio = useCallback(async (msgId, propIdx, prop) => {
    const fid = prop?.figureId || prop?.proposal?.figure?.figureId;
    if (!fid) return;
    try {
      const res = await fetch(`http://localhost:8080/api/figures/${fid}/drawio`, { headers: authHeaders });
      const data = await res.json().catch(() => ({}));
      setChatDrawioTarget({
        msgId,
        propIdx,
        figureId: fid,
        xml: data.drawioXml || prop.drawioXml || '',
        title: data.title || prop.proposal?.figure?.caption || 'Generated Diagram',
        generatorType: prop.generatorType || data.generatorType || 'FLOWCHART',
      });
    } catch {
      toast?.('Could not load diagram XML for Draw.io.', 'error');
    }
  }, [authHeaders, toast]);

  const handleSaveChatDrawio = useCallback(async ({ xml, pngBase64 }) => {
    if (!chatDrawioTarget) return;
    const { figureId, title, generatorType } = chatDrawioTarget;
    setChatDrawioTarget(null);
    try {
      const res = await fetch(`http://localhost:8080/api/figures/${figureId}/drawio`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          title,
          caption: title,
          figureType: generatorType === 'TREE' ? 'DATA_STRUCTURE' : (generatorType || 'FLOWCHART'),
          pngBase64,
          drawioXml: xml,
        }),
      });
      if (!res.ok) throw new Error('Could not update diagram.');
      toast?.('Diagram changed - recheck the facts', 'warning');
    } catch (err) {
      toast?.(err.message || 'Failed to save diagram edits.', 'error');
    }
  }, [chatDrawioTarget, authHeaders, toast]);

  const handleSuggestDiagramIdea = useCallback(async (msg) => {
    const sid = msg?.slotId || selectedSlotId;
    const slotInfo = sid && editor ? extractSlotFromEditor(editor, sid, examPlan) : selectedSlotInfo;
    setChatSending(true);
    setChatAttemptText('Designing diagram idea…');
    try {
      const res = await fetch('http://localhost:8080/api/figures/suggest-idea', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          courseId: config.courseId,
          slotId: sid || null,
          unit: msg?.slotMeta?.unit || slotInfo?.unit || 1,
          topic: msg?.slotMeta?.topic || slotInfo?.topic || config.subject,
          co: msg?.slotMeta?.co || slotInfo?.co || 'CO1',
          bloomLevel: msg?.slotMeta?.bloomLevel || slotInfo?.bloomLevel || 'K3',
          marks: msg?.slotMeta?.marks || slotInfo?.marks || 13,
          instruction: msg?.originalInstruction || '',
        }),
      });
      const idea = await res.json().catch(() => ({}));
      if (!res.ok) {
        throw new Error(idea.message || idea.error || 'Could not suggest a diagram idea.');
      }
      persistMessages([
        ...chatMessages,
        {
          id: `msg_${Date.now()}_idea`,
          role: 'assistant',
          kind: 'DIAGRAM_IDEA',
          slotId: sid,
          slotLabel: sid ? formatSlotChipLabel(sid) : 'Paper',
          slotMeta: msg?.slotMeta || null,
          text: 'Here is a suggested diagram you can draw and confirm facts for:',
          diagramIdea: {
            ...idea,
            slotId: sid,
            unit: msg?.slotMeta?.unit || slotInfo?.unit || 1,
            co: msg?.slotMeta?.co || slotInfo?.co || 'CO1',
            bloomLevel: msg?.slotMeta?.bloomLevel || slotInfo?.bloomLevel || 'K3',
          },
          proposals: [],
        },
      ]);
    } catch (err) {
      toast?.(err.message || 'Could not suggest a diagram idea.', 'error');
    } finally {
      setChatSending(false);
      setChatAttemptText('');
    }
  }, [selectedSlotId, editor, examPlan, selectedSlotInfo, authHeaders, config.courseId, config.subject, chatMessages, persistMessages, toast]);

  const handleFixWithFigure = useCallback((slotId) => {
    if (!slotId) return;
    handleSelectSlot(slotId, { scroll: true });
    openFigureDrawer('library', slotId);
  }, [handleSelectSlot, openFigureDrawer]);

  const handleRegenerateWithData = useCallback((slotId) => {
    if (!slotId) return;
    handleSelectSlot(slotId, { scroll: true });
    setRailCollapsed(false);
    setRightTab('chat');
    sendSlotEdit({
      instruction: 'Regenerate this calculation question with all required numerical values and units (or a concrete data table) needed to solve it.',
      overrideSlotId: slotId,
    });
  }, [handleSelectSlot, sendSlotEdit]);

  const handleAcceptProposal = useCallback(async (msgId, propIdx, applyToSibling = true) => {
    if (!editor) return;
    const msg = chatMessages.find((m) => m.id === msgId);
    const prop = msg?.proposals?.[propIdx];
    if (!prop || prop.status === 'FAILED' || !prop.renderedHtml) return;

    if ((prop.requiresConfirmation || prop.coverageImpact?.breaksCoverage) && confirm) {
      const okConfirm = await confirm({
        title: 'Confirm Coverage Change',
        message: prop.coverageWarning || prop.coverageImpact?.warning || 'This edit modifies locked CO or Bloom distribution. Apply anyway?',
      });
      if (!okConfirm) return;
    }

    const ok = replaceSlotInEditor(
      editor,
      prop.slotId,
      prop.renderedHtml,
      prop.targetBloom,
      prop.effectiveMarks,
      prop.updatedSlot?.co || null
    );
    if (!ok) {
      toast?.(`Could not apply changes to ${formatSlotChipLabel(prop.slotId)} row.`, 'error');
      return;
    }

    let nextPlan = examPlan;
    if (examPlan) {
      nextPlan = {
        ...examPlan,
        slots: examPlan.slots.map((s) => s.id === prop.slotId ? {
          ...s,
          ...(prop.updatedSlot || {}),
          bloomLevel: prop.targetBloom || s.bloomLevel,
          marks: prop.effectiveMarks ?? s.marks,
          subMarks: prop.effectiveSubMarks || s.subMarks,
        } : s),
      };
      setExamPlan(nextPlan);
    }

    let nextMeta = {
      ...slotMetaMap,
      [prop.slotId]: {
        ...(slotMetaMap[prop.slotId] || {}),
        attempts: prop.attemptCount || prop.attemptLogs?.length || 1,
        needsReview: !prop.valid,
        maxSimilarity: prop.similarity || 0,
        matchedDuplicate: prop.matchedDuplicate || null,
        violations: prop.valid ? [] : (prop.violations || []),
        warningCodes: prop.warningCodes || [],
        warnings: prop.warnings || [],
      },
    };

    const isPaired = /^[BCM]\d+[ab]$/i.test(prop.slotId || '');
    const siblingId = isPaired
      ? `${prop.slotId.slice(0, -1)}${prop.slotId.toLowerCase().endsWith('a') ? 'b' : 'a'}`
      : null;

    if (siblingId && prop.shapeChanged && !msg?.isPair) {
      if (applyToSibling) {
        const siblingSnap = extractSlotFromEditor(editor, siblingId, nextPlan);
        if (siblingSnap) {
          setChatSending(true);
          try {
            const syncInstr = prop.effectiveShape === 'SINGLE'
              ? `Change to a single ${prop.effectiveMarks || siblingSnap.marks} mark question with no subparts, keeping this unit's K-level`
              : `Split into ${(prop.effectiveSubMarks || [8, 8]).join('+')} (${prop.effectiveMarks || siblingSnap.marks} marks) subparts`;
            const sRes = await fetch('http://localhost:8080/api/exam/slot/edit', {
              method: 'POST',
              headers: { 'Content-Type': 'application/json', ...authHeaders },
              body: JSON.stringify({
                examId: savedExamId,
                plan: nextPlan,
                slotId: siblingId,
                instruction: syncInstr,
                currentSlot: siblingSnap.currentSlot,
                otherSlotTexts: siblingSnap.otherSlotTexts,
              }),
            });
            if (sRes.ok) {
              const sData = await sRes.json();
              if (sData.renderedHtml) {
                replaceSlotInEditor(editor, siblingId, sData.renderedHtml, sData.effectiveBloom, sData.effectiveMarks);
              }
              if (nextPlan) {
                nextPlan = {
                  ...nextPlan,
                  slots: nextPlan.slots.map((s) => s.id === siblingId ? {
                    ...s,
                    bloomLevel: sData.effectiveBloom || s.bloomLevel,
                    marks: sData.effectiveMarks ?? s.marks,
                    subMarks: sData.effectiveSubMarks || s.subMarks,
                  } : s),
                };
                setExamPlan(nextPlan);
              }
              nextMeta = {
                ...nextMeta,
                [siblingId]: {
                  ...(nextMeta[siblingId] || {}),
                  attempts: sData.attemptCount || sData.attemptLogs?.length || 1,
                  needsReview: !sData.valid,
                  maxSimilarity: sData.similarity || 0,
                  matchedDuplicate: sData.matchedDuplicate || null,
                  violations: sData.valid ? [] : (sData.violations || []),
                },
              };
            }
          } catch (syncErr) {
            console.warn('Could not sync sibling slot shape:', syncErr);
          } finally {
            setChatSending(false);
          }
        }
      } else {
        const mismatchMsg = `Pair shape mismatch between (${prop.slotId.slice(-1)}) and (${siblingId.slice(-1)}).`;
        nextMeta = {
          ...nextMeta,
          [prop.slotId]: {
            ...nextMeta[prop.slotId],
            needsReview: true,
            violations: Array.from(new Set([...(nextMeta[prop.slotId]?.violations || []), mismatchMsg])),
          },
          [siblingId]: {
            ...(nextMeta[siblingId] || {}),
            needsReview: true,
            violations: Array.from(new Set([...(nextMeta[siblingId]?.violations || []), mismatchMsg])),
          },
        };
      }
    }

    setSlotMetaMap(nextMeta);

    const updatedProposals = msg.proposals.map((p, idx) => idx === propIdx ? { ...p, status: 'ACCEPTED' } : p);
    const updatedMsgs = chatMessages.map((m) => {
      if (m.id !== msgId) return m;
      return {
        ...m,
        proposals: updatedProposals,
      };
    });
    persistMessages(updatedMsgs);
    if (savedExamId && msg.dbId) {
      fetch(`http://localhost:8080/api/exams/${savedExamId}/chat/${msg.dbId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ proposalJson: JSON.stringify(updatedProposals), userId: resolvedTeacherId }),
      }).catch(() => {});
    }

    if (savedExamId) {
      fetch('http://localhost:8080/api/exam/slot/apply', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          examId: savedExamId,
          slotId: prop.slotId,
          updatedSlot: prop.updatedSlot || null,
          action: prop.action || null,
          seed: prop.seed || null,
          attemptCount: prop.attemptCount || 1,
          failedCheckCodes: prop.failedCheckCodes || [],
        }),
      })
        .then((r) => r.ok ? r.json() : null)
        .then((d) => {
          if (d && typeof d.version === 'number') syncExamVersion(d.version);
        })
        .catch(() => {});
    }

    // Refresh live compliance immediately
    setLiveCompliance((prev) => computeLiveCompliance(editor, nextPlan, nextMeta, prev || backendCompliance));
    if (savedExamId) {
      fetch(`http://localhost:8080/api/exam/${savedExamId}/compliance`)
        .then((r) => r.ok ? r.json() : null)
        .then((c) => { if (c) setBackendCompliance(c); })
        .catch(() => {});
    }
    toast?.(`Applied update to ${formatSlotChipLabel(prop.slotId)} (Ctrl+Z to undo).`, 'success');
  }, [editor, chatMessages, examPlan, slotMetaMap, persistMessages, backendCompliance, savedExamId, toast, confirm, authHeaders, resolvedTeacherId]);

  const handleRejectProposal = useCallback((msgId, propIdx) => {
    const msg = chatMessages.find((m) => m.id === msgId);
    const updated = chatMessages.map((m) => {
      if (m.id !== msgId) return m;
      return {
        ...m,
        proposals: m.proposals.map((p, idx) => idx === propIdx ? { ...p, status: 'REJECTED' } : p),
      };
    });
    persistMessages(updated);
    if (savedExamId && msg?.dbId) {
      const nextProps = msg.proposals.map((p, idx) => idx === propIdx ? { ...p, status: 'REJECTED' } : p);
      fetch(`http://localhost:8080/api/exams/${savedExamId}/chat/${msg.dbId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ proposalJson: JSON.stringify(nextProps), userId: resolvedTeacherId }),
      }).catch(() => {});
    }
  }, [chatMessages, persistMessages, savedExamId, authHeaders, resolvedTeacherId]);

  const handleRetryProposal = useCallback((msgId, propIdx = 0) => {
    const msg = chatMessages.find((m) => m.id === msgId);
    if (!msg?.instruction) return;
    const targetProp = msg.proposals?.[propIdx] || msg.proposals?.[0];
    const nextSeed = (Number(targetProp?.seed || 100) + 17) || Date.now();
    sendSlotEdit({
      instruction: msg.instruction,
      isPair: Boolean(msg.isPair),
      isCheckOnly: Boolean(msg.isCheckOnly),
      overrideSlotId: targetProp?.slotId || null,
      variationSeed: nextSeed,
      extraAvoidProposals: targetProp?.proposal ? [{ slotId: targetProp.slotId, proposal: targetProp.proposal }] : [],
    });
  }, [chatMessages, sendSlotEdit]);

  const handleTryDifferentTopic = useCallback((msgId, prop) => {
    if (!prop?.slotId) return;
    sendSlotEdit({
      instruction: 'Replace this question with a fresh question on a different concept within the same syllabus unit.',
      overrideSlotId: prop.slotId,
      variationSeed: (Number(prop.seed || 200) + 29) || Date.now(),
    });
  }, [sendSlotEdit]);

  const handleEditManually = useCallback((slotId) => {
    if (!slotId) return;
    setSelectedSlotId(slotId);
    setViewMode('editor');
    editor?.commands?.focus?.();
    toast?.(`Click inside ${formatSlotChipLabel(slotId)} in the editor to type manually.`, 'info');
  }, [editor, toast]);

  const handleExitWizard = useCallback(async () => {
    if ((hasUnsavedChanges || wizardStep === 3) && confirm) {
      const ok = await confirm({
        title: 'Exit Exam Wizard?',
        message: 'You have unsaved edits to this question paper. Leave without saving?',
      });
      if (!ok) return;
    }
    if (savedExamId) await releaseLockNow(savedExamId);
    setReviewFocusMode?.(false);
    if (pollTimerRef.current) clearTimeout(pollTimerRef.current);
    if (complianceTimerRef.current) clearTimeout(complianceTimerRef.current);
    if (onExit) {
      onExit();
    } else {
      setWizardStep(1);
    }
  }, [hasUnsavedChanges, wizardStep, confirm, savedExamId, releaseLockNow, setReviewFocusMode, onExit]);

  const isQuizMode = String(config.examType || '').toUpperCase() === 'QUIZ';
  const isEgMode = !isQuizMode && (
    String(config.pattern) === '3'
    || Boolean(examPlan?.slots?.some((s) => s.part === 'MAIN'))
  );
  const partsList = isQuizMode
    ? ['Q']
    : (isEgMode ? ['MAIN'] : ['A', 'B', ...(config.pattern.toString() === '2' ? ['C'] : [])]);

  // Step gating logic: Step k clickable ONLY if previous steps are complete
  const manualSet = useMemo(() => new Set(manualFallbackSlots), [manualFallbackSlots]);
  const failedOrUnreadySlots = useMemo(() => {
    if (!examPlan?.slots) return [];
    const byId = new Map();
    finishedSlotsList.forEach((fs) => { if (fs?.slot?.id) byId.set(fs.slot.id, fs); });
    const partHtmlMap = { A: partAHtml, B: partBHtml, C: partCHtml, Q: partQHtml, MAIN: partMHtml };
    return examPlan.slots.filter((s) => {
      const partHtml = partHtmlMap[s.part] || '';
      const slotRegex = new RegExp(`data-slot=["']${s.id}["']`, 'i');
      if (partHtml && slotRegex.test(partHtml) && !partHtml.includes(`Manual edit needed for ${s.id}`)) {
        return false;
      }
      const fs = byId.get(s.id);
      if (fs && fs.content) return false;
      if (manualSet.has(s.id)) return false;
      // Only flag missing/failed slots after that part has been generated
      return Boolean(partHtml && partHtml.trim());
    });
  }, [examPlan, finishedSlotsList, manualSet, partAHtml, partBHtml, partCHtml, partQHtml, partMHtml]);

  const partsGenerated = isQuizMode
    ? Boolean(partQHtml && partQHtml.trim())
    : (isEgMode
      ? Boolean(partMHtml && partMHtml.trim())
      : Boolean(
          (partAHtml && partAHtml.trim()) &&
          (partBHtml && partBHtml.trim()) &&
          (config.pattern.toString() !== '2' || (partCHtml && partCHtml.trim()))
        ));
  const reviewUnlocked = Boolean(
    resumedIntoReview ||
    (generatingPart === null && partsGenerated && failedOrUnreadySlots.length === 0)
  );
  const finishUnlocked = Boolean(savedExamId && (examStage === 'FINISHED' || examStatus === 'COMPLETED' || reviewUnlocked));

  const isStepClickable = (stepId) => {
    if (wizardStep === 3) return false; // Review uses focus mode (exit via Save & Exit / Complete / Discard)
    if (stepId === 1) return true;
    if (stepId === 2) return configValidation.valid;
    if (stepId === 3) return configValidation.valid && reviewUnlocked;
    if (stepId === 4) return finishUnlocked;
    return false;
  };

  const stepsMeta = [
    { id: 1, label: '1 Configure', desc: 'Metadata & validation' },
    { id: 2, label: '2 Generate', desc: isQuizMode ? 'MCQ Quiz slots' : (isEgMode ? '5×20 Either-Or Groups' : ('Parts A, B' + (config.pattern.toString() === '2' ? ' & C' : ''))) },
    { id: 3, label: '3 Review', desc: 'Locked AI studio' },
    { id: 4, label: '4 Finish', desc: 'Export & archive' },
  ];

  const activeReqCtx = loadedRequestCtx || requestContext || null;
  const lockedFieldsSet = useMemo(() => new Set(activeReqCtx?.lockedFields || []), [activeReqCtx]);
  const isApprovedFrozen = approvalStatus === 'APPROVED';

  const loadSwapCandidates = useCallback(async (coolingFlag = showCoolingSwap) => {
    if (!selectedSlotInfo?.slot || !config.courseId) return;
    setBankDrawerOpen(true);
    setBankLoading(true);
    try {
      const sl = selectedSlotInfo.slot;
      const params = new URLSearchParams({
        course: config.courseId,
        part: sl.part || 'A',
        unit: String(sl.unit || 1),
        co: sl.co || 'CO1',
        kLevel: sl.bloomLevel || 'K2',
        marks: String(sl.marks || 2),
        status: 'APPROVED',
        examType: config.examType || 'CAT1',
        showCooling: String(coolingFlag),
        size: '30',
      });
      const res = await fetch(`http://localhost:8080/api/question-bank?${params.toString()}`, {
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      setBankCandidates(Array.isArray(data.items) ? data.items : []);
    } catch {
      setBankCandidates([]);
    } finally {
      setBankLoading(false);
    }
  }, [selectedSlotInfo, config.courseId, config.examType, showCoolingSwap, authHeaders]);

  const handleApplyBankSwap = useCallback((bq) => {
    if (!editor || !selectedSlotInfo?.slot || !bq?.renderedHtml) return;
    if (isApprovedFrozen) {
      toast?.('Paper is approved and frozen. Reopen via HOD before editing.', 'warning');
      return;
    }
    const sl = selectedSlotInfo.slot;
    replaceSlotInEditor(editor, sl.id, bq.renderedHtml, sl.bloomLevel, sl.marks);
    setHasUnsavedChanges(true);
    setBankDrawerOpen(false);
    setLiveCompliance((prev) => computeLiveCompliance(editor, examPlan, slotMetaMap, prev || backendCompliance));
    toast?.(`Swapped ${formatSlotChipLabel(sl.id)} from Question Bank (validation updated).`, 'success');
  }, [editor, selectedSlotInfo, isApprovedFrozen, examPlan, slotMetaMap, backendCompliance, toast]);

  const handleGenerateAnswerKey = async (slotId = null) => {
    if (!savedExamId) {
      toast?.('Save a draft first before generating the answer key.', 'info');
      return;
    }
    if (slotId) setAkRegenSlotId(slotId);
    else setAkGenerating(true);
    try {
      const url = slotId
        ? `http://localhost:8080/api/exams/${savedExamId}/answer-key/generate?slotId=${encodeURIComponent(slotId)}`
        : `http://localhost:8080/api/exams/${savedExamId}/answer-key/generate`;
      const res = await fetch(url, { method: 'POST', headers: authHeaders });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not generate answer key.');
      setAnswerKeyItems(Array.isArray(data.items) ? data.items : []);
      setAnswerKeyIsQuiz(Boolean(data.isQuiz));
      setCompactQuizKey(data.compactKeySummary || '');
      if (data.aiDraftNotice) setAnswerKeyNotice(data.aiDraftNotice);
      toast?.(slotId ? `Regenerated key for ${slotId}.` : 'AI answer key generated. Review and verify each slot.', 'success');
    } catch (err) {
      toast?.(err.message || 'Answer key generation failed.', 'error');
    } finally {
      setAkGenerating(false);
      setAkRegenSlotId(null);
    }
  };

  const handleSaveSlotAnswerKey = async (item, nextVerified = null) => {
    if (!savedExamId || !item?.slotId) return;
    setAkSavingSlotId(item.slotId);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/answer-key/${encodeURIComponent(item.slotId)}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          answerText: item.answerText,
          scheme: item.scheme,
          verified: nextVerified !== null ? nextVerified : item.verified,
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not save answer key item.');
      setAnswerKeyItems((prev) => prev.map((it) => (it.slotId === item.slotId ? data : it)));
      toast?.(`Saved answer key for ${item.slotId}.`, 'success');
    } catch (err) {
      toast?.(err.message || 'Failed to update answer key slot.', 'error');
    } finally {
      setAkSavingSlotId(null);
    }
  };

  const handleDownloadAnswerKeyPdf = async () => {
    if (!savedExamId) {
      toast?.('Save exam first before exporting answer key.', 'info');
      return;
    }
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/answer-key/export`, { headers: authHeaders });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Not authorized or unable to export answer key.');
      const opened = downloadAnswerKeyPdf(data);
      if (!opened) toast?.('Pop-up blocked. Allow pop-ups to print the Answer Key PDF.', 'error');
    } catch (err) {
      toast?.(err.message || 'Answer key export failed.', 'error');
    }
  };

  const handleSubmitForApproval = async () => {
    if (!savedExamId) return;
    setSubmittingApproval(true);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/approval/submit`, {
        method: 'POST',
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Submission failed.');
      setApprovalStatus(data.approvalStatus || 'PENDING_APPROVAL');
      toast?.('Submitted to department HOD for approval.', 'success');
    } catch (err) {
      toast?.(err.message || 'Could not submit for approval.', 'error');
    } finally {
      setSubmittingApproval(false);
    }
  };

  useEffect(() => {
    if (!initialCourseId || resumeExamId || !Array.isArray(courses) || courses.length === 0) return;
    const match = courses.find((c) => c.courseId === initialCourseId);
    if (match) {
      setConfig((prev) => ({
        ...prev,
        courseId: match.courseId,
        subject: `${match.courseId} ${match.courseName}`,
      }));
    }
  }, [initialCourseId, resumeExamId, courses]);

  const geom = paginationInfo?.metrics || measureMmGeometry();
  const totalPages = Math.max(1, paginationInfo?.pageCount || 1);
  const totalStageHeightPx = totalPages * geom.pageHeightPx + Math.max(0, totalPages - 1) * PAGE_GAP_PX;

  return (
    <>
      <style>{STYLES}</style>

      {/* ── STEPS 1, 2 & 4 LAYOUT ── */}
      {wizardStep !== 3 && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', width: '100%' }}>
          <div style={{ display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', gap: '20px', flexWrap: 'wrap' }}>
            <div>
              <h1 style={{ fontFamily: 'var(--font-serif)', fontSize: 'clamp(28px, 3vw, 36px)', fontWeight: 600, color: 'var(--text)', lineHeight: 1.15, letterSpacing: '-0.025em', margin: 0 }}>
                Exam Generation Wizard
              </h1>
              <div className="page-title-rule" />
              <p style={{ fontSize: '15px', color: 'var(--text-muted)', marginTop: '8px' }}>
                Complete validated configuration, generate each part, review inside the locked studio, and finish for PDF export.
              </p>
            </div>
            <button
              type="button"
              onClick={handleExitWizard}
              disabled={generatingPart !== null || savingStatus !== null}
              className="btn btn-secondary btn-sm"
              style={{ display: 'inline-flex', alignItems: 'center', gap: '6px' }}
              title="Exit wizard and return to Dashboard"
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
                <polyline points="16 17 21 12 16 7" />
                <line x1="21" y1="12" x2="9" y2="12" />
              </svg>
              <span>Exit to Dashboard</span>
            </button>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: '12px' }} role="tablist" aria-label="Exam wizard steps">
            {stepsMeta.map((s) => {
              const active = wizardStep === s.id;
              const done = wizardStep > s.id;
              const clickable = isStepClickable(s.id);
              return (
                <button
                  key={s.id}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  disabled={!clickable && !active}
                  title={!clickable && !active ? 'Complete previous steps first' : s.desc}
                  onClick={() => {
                    if (!clickable) return;
                    if (s.id === 3 && !editor?.getHTML()?.includes('<table')) {
                      updateEditorContent(partAHtml, partBHtml, partCHtml, partQHtml, partMHtml);
                    }
                    setWizardStep(s.id);
                  }}
                  style={{
                    padding: '14px 16px',
                    borderRadius: '16px',
                    border: `1.5px solid ${active ? 'var(--primary)' : 'var(--border)'}`,
                    background: active ? 'var(--tint)' : 'var(--surface)',
                    textAlign: 'left',
                    cursor: clickable ? 'pointer' : 'not-allowed',
                    opacity: (clickable || active) ? 1 : 0.55,
                    display: 'flex',
                    alignItems: 'center',
                    gap: '12px',
                    transition: 'all 160ms ease',
                  }}
                >
                  <div style={{
                    width: 30, height: 30, borderRadius: '9999px',
                    background: active ? 'var(--primary)' : done ? 'var(--success-surface)' : 'var(--canvas)',
                    color: active ? '#FFFFFF' : done ? 'var(--success)' : 'var(--text-muted)',
                    border: `1px solid ${active ? 'var(--primary)' : done ? 'var(--success-border)' : 'var(--border)'}`,
                    display: 'flex', alignItems: 'center', justifyContent: 'center',
                    fontFamily: 'var(--font-mono)', fontSize: '12px', fontWeight: 700, flexShrink: 0,
                  }}>
                    {done ? '✓' : s.id}
                  </div>
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontSize: '14px', fontWeight: 600, color: active ? 'var(--primary)' : 'var(--text)' }}>{s.label}</div>
                    <div style={{ fontSize: '12px', color: 'var(--text-muted)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{s.desc}</div>
                  </div>
                </button>
              );
            })}
          </div>

          {/* ── STEP 1: CONFIGURE ── */}
          {wizardStep === 1 && (
            <div className="card nx-fade-in" style={{ padding: '32px', maxWidth: '920px', width: '100%', margin: '0 auto' }}>
              <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
                {activeReqCtx?.bannerText && (
                  <div style={{
                    padding: '12px 16px',
                    borderRadius: '12px',
                    background: '#E8EDF7',
                    border: '1px solid #C2D3FA',
                    color: '#142766',
                    fontSize: '13.5px',
                    fontWeight: 600,
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '4px',
                  }}>
                    <span>{activeReqCtx.bannerText}</span>
                    {activeReqCtx.reviewComment && (
                      <span style={{ fontSize: '12.5px', color: '#991B1B' }}>
                        Revision feedback: {activeReqCtx.reviewComment}
                      </span>
                    )}
                  </div>
                )}
                <div ref={wrapperRef} style={{ position: 'relative' }}>
                  <Field label={lockedFieldsSet.has('courseId') ? 'Subject Name / Code * (Locked by Request)' : 'Subject Name / Code *'}>
                    <input
                      type="text" name="subject" value={config.subject}
                      disabled={lockedFieldsSet.has('courseId')}
                      onChange={handleSubjectChange}
                      onFocus={() => { if (!lockedFieldsSet.has('courseId') && config.subject.trim() && filteredCourses.length > 0) setShowDropdown(true); }}
                      placeholder="Select a course (e.g. CS3351 Digital Principles and Computer Organization)"
                      style={{
                        ...inputStyle,
                        background: lockedFieldsSet.has('courseId') ? 'var(--canvas)' : inputStyle.background,
                        borderColor: (configValidation.errorsByField.courseId || configValidation.errorsByField.subject || configValidation.errorsByField.units)
                          ? 'var(--danger-edge, #B42318)' : 'var(--border-default)',
                      }}
                    />
                  </Field>
                  {(configValidation.errorsByField.courseId || configValidation.errorsByField.subject || configValidation.errorsByField.units) && (
                    <div role="alert" style={{ fontSize: '12px', fontWeight: 600, color: 'var(--danger-edge, #B42318)', marginTop: '6px' }}>
                      {configValidation.errorsByField.courseId || configValidation.errorsByField.subject || configValidation.errorsByField.units}
                    </div>
                  )}
                  {selectedCourse && archiveReadiness && (archiveReadiness.level === 'EMPTY' || archiveReadiness.level === 'LOW') ? (
                    <div style={{
                      marginTop: '8px',
                      padding: '8px 12px',
                      borderRadius: '10px',
                      background: 'var(--warning-bg, #FFF0C2)',
                      color: 'var(--warning-text, #6A4600)',
                      fontSize: '12.5px',
                      fontWeight: 600,
                    }}>
                      {archiveReadiness.level === 'EMPTY'
                        ? 'Archive readiness: EMPTY — No papers archived yet; the AI will have no style examples or repeat baseline.'
                        : `Archive readiness: LOW (${Math.round(archiveReadiness.percentConfirmed || 0)}% confirmed — ${archiveReadiness.confirmed} of ${archiveReadiness.questionsTotal}). Confirm pending archive questions for better style examples.`}
                    </div>
                  ) : (selectedCourse && courseReadiness && courseReadiness.confirmedQuestionCount === 0 && (
                    <div style={{
                      marginTop: '8px',
                      padding: '8px 12px',
                      borderRadius: '10px',
                      background: 'var(--warning-bg, #FFF0C2)',
                      color: 'var(--warning-text, #6A4600)',
                      fontSize: '12.5px',
                      fontWeight: 600,
                    }}>
                      No old papers confirmed - the AI will have no style examples
                    </div>
                  ))}
                  {showDropdown && filteredCourses.length > 0 && (
                    <ul style={{
                      position: 'absolute', top: '100%', left: 0, right: 0, zIndex: 50,
                      background: '#FFFFFF', border: '1px solid var(--border)',
                      borderRadius: '14px', marginTop: '6px', padding: '6px 0',
                      listStyle: 'none', maxHeight: '220px', overflowY: 'auto',
                      boxShadow: 'var(--shadow-3)',
                    }}>
                      {filteredCourses.map((c, i) => (
                        <li key={i}
                          onClick={() => handleSelectCourse(c)}
                          style={{ padding: '10px 16px', cursor: 'pointer', borderBottom: i < filteredCourses.length - 1 ? '1px solid var(--border-subtle)' : 'none', fontSize: '14px', color: 'var(--text)' }}
                          onMouseEnter={(e) => { e.currentTarget.style.background = 'var(--tint)'; }}
                          onMouseLeave={(e) => { e.currentTarget.style.background = 'transparent'; }}
                        >
                          <span style={{ fontWeight: 700, color: 'var(--primary)', fontFamily: 'var(--font-mono)', marginRight: 8 }}>{c.courseId}</span>
                          {c.courseName}
                        </li>
                      ))}
                    </ul>
                  )}
                </div>

                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '16px' }}>
                  <Field label="Degree / Examination Header">
                    <input
                      type="text"
                      name="degreeExamTitle"
                      value={config.degreeExamTitle}
                      onChange={handleConfigChange}
                      placeholder="e.g. B.E. / B.Tech. DEGREE EXAMINATIONS"
                      style={inputStyle}
                    />
                  </Field>
                  <Field label="Regulations">
                    <input
                      type="text"
                      name="regulations"
                      value={config.regulations}
                      onChange={handleConfigChange}
                      placeholder="e.g. Regulations 2021"
                      style={inputStyle}
                    />
                  </Field>
                  <Field label="Paper Code (Auto)">
                    <div style={{
                      ...inputStyle,
                      background: 'var(--canvas)',
                      fontFamily: 'var(--font-mono)',
                      fontWeight: 600,
                      color: activeQpCode ? 'var(--primary)' : 'var(--text-muted)',
                    }}>
                      {activeQpCode || 'Assigned automatically on Generate'}
                    </div>
                  </Field>
                </div>

                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '16px' }}>
                  <div>
                    <Field label={lockedFieldsSet.has('examType') ? 'Exam Type * (Locked)' : 'Exam Type *'}>
                      <select
                        name="examType"
                        value={config.examType}
                        disabled={lockedFieldsSet.has('examType')}
                        onChange={handleConfigChange}
                        style={{ ...selectStyle, borderColor: configValidation.errorsByField.examType ? 'var(--danger-edge, #B42318)' : 'var(--border-default)' }}
                      >
                        <option value="CAT-1">CAT-1</option>
                        <option value="CAT-2">CAT-2</option>
                        <option value="END_SEM">End Semester (ESE)</option>
                        <option value="QUIZ">Quiz (MCQ Class Test)</option>
                      </select>
                    </Field>
                    {configValidation.errorsByField.examType && (
                      <div role="alert" style={{ fontSize: '12px', fontWeight: 600, color: 'var(--danger-edge, #B42318)', marginTop: '4px' }}>
                        {configValidation.errorsByField.examType}
                      </div>
                    )}
                  </div>
                  <div>
                    <Field label="Blueprint Pattern *">
                      <select name="pattern" value={config.pattern} onChange={handleConfigChange} style={{ ...selectStyle, borderColor: configValidation.errorsByField.pattern ? 'var(--danger-edge, #B42318)' : 'var(--border-default)' }}>
                        {isQuizMode ? (
                          <>
                            <option value="1">Pattern 1 — 10 MCQs (10 Total)</option>
                            <option value="2">Pattern 2 — 20 MCQs (20 Total)</option>
                          </>
                        ) : (
                          <>
                            <option value="1">Pattern 1 — Part B: 16 marks (100 Total)</option>
                            <option value="2">Pattern 2 — Part B: 13 + Part C: 15 (100 Total)</option>
                            {String(config.examType || '').toUpperCase() === 'END_SEM' && (
                              <option value="3">Pattern 3 — EG 5×20 Either-Or (100 Total)</option>
                            )}
                          </>
                        )}
                      </select>
                    </Field>
                    {configValidation.errorsByField.pattern && (
                      <div role="alert" style={{ fontSize: '12px', fontWeight: 600, color: 'var(--danger-edge, #B42318)', marginTop: '4px' }}>
                        {configValidation.errorsByField.pattern}
                      </div>
                    )}
                  </div>
                  <div>
                    <Field label="Paper Language *">
                      <select
                        name="paperLanguage"
                        value={config.paperLanguage || 'EN'}
                        onChange={handleConfigChange}
                        style={selectStyle}
                      >
                        <option value="EN">English (EN)</option>
                        <option value="TA">Tamil Only (தமிழ்)</option>
                        <option value="BILINGUAL">Bilingual (English + தமிழ்)</option>
                      </select>
                    </Field>
                  </div>
                </div>

                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '16px' }}>
                  <div ref={deptWrapperRef} style={{ position: 'relative' }}>
                    <Field label="Department">
                      <div onClick={() => setShowDeptDropdown(!showDeptDropdown)} style={{
                        ...inputStyle, cursor: 'pointer', minHeight: '44px', display: 'flex', alignItems: 'center', color: config.department ? 'var(--text)' : 'var(--text-muted)',
                      }}>
                        {config.department || 'Select departments…'}
                      </div>
                      {showDeptDropdown && (
                        <div style={{
                          position: 'absolute', top: '100%', left: 0, right: 0, zIndex: 50,
                          background: '#FFFFFF', border: '1px solid var(--border)',
                          borderRadius: '14px', marginTop: '6px', padding: '6px 0',
                          maxHeight: '200px', overflowY: 'auto',
                          boxShadow: 'var(--shadow-3)',
                        }}>
                          <label style={{ display: 'flex', alignItems: 'center', padding: '10px 16px', cursor: 'pointer', fontSize: '13px', color: 'var(--text)', gap: '10px', borderBottom: '1px solid var(--border-subtle)' }}>
                            <input type="checkbox" checked={isDeptSelected('Common to All')} onChange={() => handleDeptToggle('Common to All')} style={{ accentColor: 'var(--primary)' }}/>
                            <strong>Common to All</strong>
                          </label>
                          {departments.map((d) => {
                            const sn = getShortName(d.departmentName);
                            return (
                              <label key={d.departmentCode} style={{ display: 'flex', alignItems: 'center', padding: '10px 16px', cursor: 'pointer', fontSize: '13px', color: 'var(--text)', gap: '10px', borderBottom: '1px solid var(--border-subtle)' }}>
                                <input type="checkbox" checked={isDeptSelected(sn)} onChange={() => handleDeptToggle(d)} style={{ accentColor: 'var(--primary)' }}/>
                                {d.departmentName} <span style={{ color: 'var(--primary)', fontFamily: 'var(--font-mono)', fontSize: '11px', fontWeight: 600 }}>({sn})</span>
                              </label>
                            );
                          })}
                        </div>
                      )}
                    </Field>
                  </div>

                  <Field label="Year / Sem">
                    <input type="text" name="yearSem" value={config.yearSem} onChange={handleConfigChange} placeholder="e.g. II / III" style={inputStyle} />
                  </Field>
                </div>

                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: '16px', alignItems: 'start' }}>
                  <div>
                    <Field label={lockedFieldsSet.has('examDate') ? 'Exam date * (Locked by Request)' : 'Exam date *'}>
                      <input
                        id="input-exam-date"
                        type="date"
                        name="date"
                        required
                        disabled={lockedFieldsSet.has('examDate')}
                        min={todayLocalStr}
                        value={config.date}
                        onChange={(e) => validateAndSetExamDate(e.target.value, { isBlur: false })}
                        onBlur={(e) => validateAndSetExamDate(e.target.value, { isBlur: true })}
                        style={{
                          ...inputStyle,
                          background: lockedFieldsSet.has('examDate') ? 'var(--canvas)' : inputStyle.background,
                          borderColor: (dateError || !isExamDateValid) ? 'var(--danger-edge, #B42318)' : 'var(--border-default)',
                        }}
                      />
                    </Field>
                    {!lockedFieldsSet.has('examDate') && (
                    <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', marginTop: '8px' }}>
                      {[
                        { label: 'Today', val: todayLocalStr },
                        {
                          label: 'Tomorrow',
                          val: (() => {
                            const d = new Date();
                            d.setDate(d.getDate() + 1);
                            return formatLocalYyyyMmDd(d);
                          })(),
                        },
                        { label: 'Next Monday', val: getNextMondayStr() },
                      ].map((chip) => (
                        <button
                          key={chip.label}
                          type="button"
                          className={config.date === chip.val ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                          style={{ padding: '3px 9px', fontSize: '11px', borderRadius: '9999px' }}
                          onClick={() => validateAndSetExamDate(chip.val)}
                        >
                          {chip.label}
                        </button>
                      ))}
                    </div>
                    )}
                    {(dateError || !isExamDateValid) && (
                      <div role="alert" style={{ fontSize: '12px', fontWeight: 600, color: 'var(--danger-edge, #B42318)', marginTop: '6px' }}>
                        Pick today or a future date
                      </div>
                    )}
                    {isExamDateValid && isDateSunday && (
                      <div style={{
                        fontSize: '12px',
                        fontWeight: 600,
                        color: 'var(--warning-text, #6A4600)',
                        background: 'var(--warning-bg, #FFF0C2)',
                        padding: '4px 8px',
                        borderRadius: '8px',
                        marginTop: '6px',
                        display: 'inline-block',
                      }}>
                        This is a Sunday
                      </div>
                    )}
                  </div>

                  <div>
                    <Field label={lockedFieldsSet.has('session') ? 'Session * (Locked)' : 'Session *'}>
                      <select
                        id="select-exam-session"
                        name="session"
                        value={config.session}
                        disabled={lockedFieldsSet.has('session')}
                        onChange={handleConfigChange}
                        style={{ ...selectStyle, borderColor: configValidation.errorsByField.session ? 'var(--danger-edge, #B42318)' : 'var(--border-default)' }}
                      >
                        <option value="FN">FN (Forenoon)</option>
                        <option value="AN">AN (Afternoon)</option>
                      </select>
                    </Field>
                    {configValidation.errorsByField.session && (
                      <div role="alert" style={{ fontSize: '12px', fontWeight: 600, color: 'var(--danger-edge, #B42318)', marginTop: '4px' }}>
                        {configValidation.errorsByField.session}
                      </div>
                    )}
                  </div>
                  <div>
                    <Field label="Max Marks *">
                      <input type="text" name="maxMarks" value={config.maxMarks} onChange={handleConfigChange} style={{ ...inputStyle, borderColor: configValidation.errorsByField.maxMarks ? 'var(--danger-edge, #B42318)' : 'var(--border-default)' }} />
                    </Field>
                    {configValidation.errorsByField.maxMarks && (
                      <div role="alert" style={{ fontSize: '12px', fontWeight: 600, color: 'var(--danger-edge, #B42318)', marginTop: '4px' }}>
                        {configValidation.errorsByField.maxMarks}
                      </div>
                    )}
                  </div>
                  <Field label="Duration">
                    <input type="text" name="duration" value={config.duration} onChange={handleConfigChange} style={inputStyle} />
                  </Field>
                </div>

                {(!configValidation.valid || serverConfigErrors.length > 0) && (
                  <div style={{
                    padding: '10px 14px',
                    borderRadius: '12px',
                    background: '#FDECEB',
                    border: '1px solid #F5C2BE',
                    color: '#B42318',
                    fontSize: '12.5px',
                  }}>
                    <strong>Complete required settings before generating:</strong>
                    <ul style={{ margin: '4px 0 0 18px', padding: 0 }}>
                      {(serverConfigErrors.length > 0 ? serverConfigErrors : configValidation.errors).map((err, i) => (
                        <li key={i}>{err.message}</li>
                      ))}
                    </ul>
                  </div>
                )}

                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px', paddingTop: '8px', flexWrap: 'wrap' }}>
                  <span title={!configValidation.valid ? configValidation.missingTooltip : 'Save configuration as draft'}>
                    <button
                      type="button"
                      className="btn btn-secondary"
                      disabled={!configValidation.valid || savingStatus !== null}
                      onClick={handleSaveConfigureDraft}
                    >
                      {savingStatus === 'CONFIG_DRAFT' ? 'Saving draft…' : 'Save draft'}
                    </button>
                  </span>
                  <span title={!configValidation.valid ? configValidation.missingTooltip : 'Proceed to Generate step'}>
                    <button
                      id="btn-proceed-to-generation"
                      type="button"
                      className="btn btn-primary btn-lg"
                      disabled={!configValidation.valid}
                      onClick={() => setWizardStep(2)}
                    >
                      Continue to Generate →
                    </button>
                  </span>
                </div>
              </div>
            </div>
          )}

          {/* ── STEP 2: GENERATE ── */}
          {wizardStep === 2 && (
            <div className="card nx-fade-in" style={{ padding: '32px', maxWidth: '920px', width: '100%', margin: '0 auto', position: 'relative', display: 'flex', flexDirection: 'column', gap: '24px' }}>
              {generatingPart !== null && (
                <AuroraOrb
                  part={generatingPart}
                  percent={partGenPercent}
                />
              )}

              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px', flexWrap: 'wrap', paddingBottom: '16px', borderBottom: '1px solid var(--border)' }}>
                <div>
                  <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', margin: 0 }}>
                    Generate Question Paper Parts
                  </h2>
                  <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginTop: '4px' }}>
                    {config.subject || 'Select a course'} · {config.examType} · Pattern {config.pattern}
                    {activeQpCode ? ` · ${activeQpCode}` : ''}
                  </p>
                </div>
                <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
                  <button type="button" className="btn btn-secondary btn-sm" onClick={() => setWizardStep(1)}>
                    ← Edit Config
                  </button>
                </div>
              </div>

              {selectedCourse && archiveReadiness && (archiveReadiness.level === 'EMPTY' || archiveReadiness.level === 'LOW') ? (
                <div style={{
                  padding: '9px 14px',
                  borderRadius: '10px',
                  background: 'var(--warning-bg, #FFF0C2)',
                  color: 'var(--warning-text, #6A4600)',
                  fontSize: '12.5px',
                  fontWeight: 600,
                }}>
                  {archiveReadiness.level === 'EMPTY'
                    ? 'Archive readiness: EMPTY — No papers archived yet; the AI will have no style examples or repeat baseline.'
                    : `Archive readiness: LOW (${Math.round(archiveReadiness.percentConfirmed || 0)}% confirmed — ${archiveReadiness.confirmed} of ${archiveReadiness.questionsTotal}). Confirm pending archive questions for better style examples.`}
                </div>
              ) : (selectedCourse && courseReadiness && courseReadiness.confirmedQuestionCount === 0 && (
                <div style={{
                  padding: '9px 14px',
                  borderRadius: '10px',
                  background: 'var(--warning-bg, #FFF0C2)',
                  color: 'var(--warning-text, #6A4600)',
                  fontSize: '12.5px',
                  fontWeight: 600,
                }}>
                  No old papers confirmed - the AI will have no style examples
                </div>
              ))}

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '16px' }}>
                {partsList.map((part) => {
                  const content = part === 'Q' ? partQHtml : (part === 'MAIN' ? partMHtml : (part === 'A' ? partAHtml : part === 'B' ? partBHtml : partCHtml));
                  const ready = Boolean(content && content.trim());
                  const pp = jobProgress?.partProgress?.[part];
                  const partPct = pp && pp.total > 0 ? Math.round((pp.completed / pp.total) * 100) : (ready ? 100 : 0);
                  const partHeading = part === 'Q' ? 'MCQ Quiz' : (part === 'MAIN' ? 'EG 5×20 Either-Or' : `Part ${part}`);
                  return (
                    <div key={part} style={{
                      padding: '22px',
                      borderRadius: '18px',
                      border: `1px solid ${ready ? 'var(--success-border)' : 'var(--border)'}`,
                      background: ready ? 'var(--success-surface)' : 'var(--canvas)',
                      display: 'flex',
                      flexDirection: 'column',
                      gap: '12px',
                    }}>
                      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                        <span style={{ fontFamily: 'var(--font-serif)', fontSize: '20px', fontWeight: 600, color: 'var(--text)' }}>
                          {partHeading}
                        </span>
                        <span className={ready ? 'badge badge-green' : (pp?.failed > 0 ? 'badge badge-red' : 'badge badge-gray')}>
                          {ready ? 'Generated' : (pp && pp.total > 0 ? `${pp.completed}/${pp.total}` : 'Pending')}
                        </span>
                      </div>
                      <div style={{ width: '100%', height: '6px', borderRadius: '9999px', background: '#DCE2EC', overflow: 'hidden' }}>
                        <div style={{ width: `${partPct}%`, height: '100%', background: ready ? '#2F6B35' : '#1D4ED8', transition: 'width 200ms ease' }} />
                      </div>
                      <p style={{ fontSize: '13px', color: 'var(--text-muted)', lineHeight: 1.5, margin: 0 }}>
                        {part === 'Q' ? '1-mark conceptual MCQs balanced across Units I–V with seeded option shuffling.' :
                          part === 'MAIN' ? '5 unit-mapped (a) Or (b) drawing groups (5 × 20 = 100 marks) from verified templates.' :
                          part === 'A' ? 'Short-answer questions mapped to COs and Bloom levels.' :
                            part === 'B' ? 'Either-or analytical questions across syllabus units.' :
                              'Higher-order case/design question for Pattern 2.'}
                      </p>
                      <span title={!configValidation.valid ? configValidation.missingTooltip : ''}>
                        <button
                          type="button"
                          onClick={() => handleGeneratePart(part)}
                          disabled={generatingPart !== null || !configValidation.valid}
                          className="btn btn-primary btn-sm"
                          style={{ marginTop: 'auto', width: '100%' }}
                        >
                          {ready ? `Regenerate ${partHeading}` : `Generate ${partHeading}`}
                        </button>
                      </span>
                    </div>
                  );
                })}
              </div>

              {examPlan?.slots && failedOrUnreadySlots.length > 0 && generatingPart === null && (
                <div style={{ padding: '12px 16px', borderRadius: '12px', background: 'var(--warning-bg, #FFF0C2)', border: '1px solid #E5CE85', color: 'var(--warning-text, #6A4600)', fontSize: '12.5px' }}>
                  <div style={{ fontWeight: 700, marginBottom: '6px' }}>
                    {failedOrUnreadySlots.length} slot(s) incomplete — Review unlocks once all slots are generated or marked manual:
                  </div>
                  <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                    {failedOrUnreadySlots.map((s) => (
                      <button
                        key={s.id}
                        type="button"
                        onClick={() => handleMarkSlotManual(s.id)}
                        className="btn btn-secondary btn-sm"
                        style={{ fontSize: '11px', padding: '4px 10px' }}
                      >
                        Mark {s.id} failed - will edit manually
                      </button>
                    ))}
                  </div>
                </div>
              )}

              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', paddingTop: '8px', flexWrap: 'wrap', gap: '12px' }}>
                <button type="button" className="btn btn-secondary" onClick={() => setWizardStep(1)}>
                  ← Back to Configure
                </button>
                <span title={!reviewUnlocked ? 'Generate all parts first to unlock Review Studio' : ''}>
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={!reviewUnlocked}
                    onClick={() => {
                      updateEditorContent(partAHtml, partBHtml, partCHtml, partQHtml, partMHtml);
                      setWizardStep(3);
                    }}
                  >
                    {reviewUnlocked ? 'Open Review Studio →' : 'Open Locked Review Studio →'}
                  </button>
                </span>
              </div>
            </div>
          )}

          {/* ── STEP 4: FINISH SUMMARY ── */}
          {wizardStep === 4 && (
            <div className="card nx-fade-in" style={{ padding: '36px', maxWidth: '760px', width: '100%', margin: '0 auto', display: 'flex', flexDirection: 'column', gap: '20px' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '12px', flexWrap: 'wrap' }}>
                <div>
                  <span className="badge badge-green" style={{ marginBottom: '10px' }}>Exam Paper Finalized</span>
                  <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '26px', fontWeight: 600, color: 'var(--text)', margin: 0 }}>
                    {config.subject || 'Question Paper'}
                  </h2>
                  <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginTop: '6px' }}>
                    Paper Code: <strong style={{ fontFamily: 'var(--font-mono)', color: 'var(--primary)' }}>{activeQpCode || 'Assigned'}</strong> · Date: {config.date} ({config.session})
                  </p>
                </div>
                {liveCompliance && (
                  <span className={liveCompliance.overallNeedsReview ? 'badge badge-amber' : 'badge badge-green'}>
                    {liveCompliance.overallNeedsReview ? `${liveCompliance.needsReviewCount || 0} slot notices` : 'All checks passed'}
                  </span>
                )}
              </div>

              <div style={{ display: 'flex', gap: '12px', flexWrap: 'wrap', paddingTop: '8px', alignItems: 'center' }}>
                <button type="button" className="btn btn-primary" onClick={handleDownloadPdf}>
                  Download Printable PDF
                </button>
                <button type="button" className="btn btn-secondary" onClick={() => handleDownloadWord()} disabled={downloadingWord || !savedExamId}>
                  {downloadingWord ? 'Preparing Word…' : 'Download Word (.docx)'}
                </button>
                {savedExamId && examStatus === 'COMPLETED' && vaultState !== 'SEALED' && (
                  <button
                    type="button"
                    className="btn btn-secondary"
                    style={{ borderColor: '#C9D2E4', fontWeight: 600 }}
                    onClick={() => setSealModalOpen(true)}
                  >
                    🔒 Seal Paper
                  </button>
                )}
                {vaultState === 'SEALED' && (
                  <span className="badge badge-red">
                    🔒 Sealed {releaseAtDisplay ? `until ${releaseAtDisplay} IST` : 'in Vault'}
                  </span>
                )}
                {vaultState === 'RELEASED' && (
                  <span className="badge badge-green">Vault Released</span>
                )}
                {savedExamId && examStatus === 'COMPLETED' && (approvalStatus === 'NOT_SUBMITTED' || approvalStatus === 'CHANGES_REQUESTED') && (
                  <button
                    type="button"
                    className="btn btn-success"
                    disabled={submittingApproval}
                    onClick={handleSubmitForApproval}
                  >
                    {submittingApproval ? 'Submitting…' : 'Submit for Approval'}
                  </button>
                )}
                {approvalStatus === 'PENDING_APPROVAL' && (
                  <span className="badge badge-amber">Pending HOD Approval</span>
                )}
                {approvalStatus === 'APPROVED' && (
                  <span className="badge badge-green">Approved &amp; Frozen</span>
                )}
                <button type="button" className="btn btn-secondary" onClick={() => setWizardStep(3)}>
                  Re-open Review Studio
                </button>
                <button type="button" className="btn btn-secondary" onClick={() => (onExit ? onExit() : setWizardStep(1))}>
                  Return to Dashboard
                </button>
              </div>
              {approvalStatus === 'APPROVED' && approvedFooter && (
                <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '13px', color: 'var(--text-muted)', cursor: 'pointer' }}>
                  <input
                    type="checkbox"
                    checked={includeApprovalFooter}
                    onChange={(e) => setIncludeApprovalFooter(e.target.checked)}
                    style={{ accentColor: 'var(--primary)' }}
                  />
                  <span>Include PDF approval stamp: <strong>{approvedFooter}</strong></span>
                </label>
              )}
            </div>
          )}
        </div>
      )}

      {/* ── STEP 3: FULL-HEIGHT TWO-PANE LOCKED REVIEW WORKSPACE (NO PAGE SCROLL) ── */}
      {wizardStep === 3 && (
        <div
          style={{
            position: 'fixed',
            top: '86px',
            left: 0,
            right: 0,
            bottom: 0,
            zIndex: 45,
            background: 'var(--canvas)',
            display: 'flex',
            flexDirection: 'column',
            padding: '10px 20px 14px',
            gap: '10px',
            overflow: 'hidden',
          }}
        >
          {/* Read-Only Foreign / Same-User Other-Tab Lock Banner */}
          {lockState.readOnly && (
            <div style={{
              background: 'var(--warning-bg, #FFF0C2)',
              border: '1px solid #E5CE85',
              color: 'var(--warning-text, #6A4600)',
              borderRadius: '12px',
              padding: '8px 14px',
              fontSize: '13px',
              fontWeight: 600,
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'center',
              gap: '10px',
              flexWrap: 'wrap',
              flexShrink: 0,
            }}>
              <span>
                {lockState.sameUserOtherTab
                  ? 'Open in another tab — read-only here until you take over editing.'
                  : `Being edited by ${lockState.lockedByName} — opened in read-only mode.`}
              </span>
              <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
                {lockState.sameUserOtherTab && (
                  <button type="button" className="btn btn-primary btn-sm" onClick={handleTakeOverLock}>
                    Take over here
                  </button>
                )}
                <button type="button" className="btn btn-secondary btn-sm" onClick={() => handleReloadDraft({ keepBackup: false })}>
                  Refresh Lock Status
                </button>
              </div>
            </div>
          )}

          {/* Optimistic Version Conflict Banner (409) with 3 actions */}
          {versionConflict && (
            <div style={{
              background: '#FDECEB',
              border: '1px solid #F5C2BE',
              color: '#B42318',
              borderRadius: '12px',
              padding: '8px 14px',
              fontSize: '13px',
              fontWeight: 600,
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'center',
              gap: '10px',
              flexWrap: 'wrap',
              flexShrink: 0,
            }}>
              <span>
                This draft was changed in another window
                {conflictDetails?.lastSavedBy?.userName
                  ? ` by ${conflictDetails.lastSavedBy.userName}${conflictDetails.lastSavedBy.savedAt ? ` at ${formatTimeHhMm(conflictDetails.lastSavedBy.savedAt)}` : ''}.`
                  : '.'}
              </span>
              <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => handleReloadDraft({ keepBackup: true })}
                >
                  Reload
                </button>
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  onClick={handleKeepMineConflict}
                >
                  Keep mine
                </button>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={handleDownloadPdf}
                >
                  Download my copy
                </button>
              </div>
            </div>
          )}

          {/* Post-Reload / Post-Refresh Local Conflict Backup Restore Offer */}
          {pendingRestoreBackup && !versionConflict && (
            <div style={{
              background: '#EEF4FF',
              border: '1px solid #C2D3FA',
              color: '#1D4ED8',
              borderRadius: '12px',
              padding: '8px 14px',
              fontSize: '13px',
              fontWeight: 600,
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'center',
              gap: '10px',
              flexWrap: 'wrap',
              flexShrink: 0,
            }}>
              <span>A local backup of your unsaved edits was preserved before reload.</span>
              <div style={{ display: 'flex', gap: '8px' }}>
                <button type="button" className="btn btn-primary btn-sm" onClick={handleRestoreBackedUpEdits}>
                  Restore backed-up copy
                </button>
                <button type="button" className="btn btn-secondary btn-sm" onClick={handleDiscardBackup}>
                  Dismiss
                </button>
              </div>
            </div>
          )}

          {/* Step 3 Focus Review Bar */}
          <div style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: '12px',
            flexWrap: 'wrap',
            flexShrink: 0,
            background: 'var(--surface)',
            border: '1px solid var(--border)',
            borderRadius: '14px',
            padding: '8px 14px',
            boxShadow: 'var(--shadow-1)',
          }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
              <span className="badge badge-blue" style={{ fontSize: '10.5px', fontWeight: 700 }}>
                Step 3 · Review Session
              </span>
              <div style={{ fontSize: '13px', fontWeight: 700, color: 'var(--text)', fontFamily: 'var(--font-serif)' }}>
                {config.subject || 'Untitled Paper'}
              </div>
              {activeQpCode && (
                <span className="badge badge-code" style={{ fontSize: '11px', fontFamily: 'var(--font-mono)', fontWeight: 700 }}>
                  {activeQpCode}
                </span>
              )}
              <span style={{ fontSize: '12px', color: autosaveStatus === 'retrying' || autosaveStatus === 'error' ? '#B42318' : 'var(--text-muted)', fontWeight: 600 }}>
                {autosaveStatus === 'saving'
                  ? 'Saving…'
                  : autosaveStatus === 'retrying' || autosaveStatus === 'error'
                    ? 'Not saved - retrying'
                    : autosaveStatus === 'conflict'
                      ? 'Version conflict — choose action'
                      : hasUnsavedChanges
                        ? 'Unsaved changes · Autosave every 30s'
                        : lastAutosaveAt
                          ? `Saved at ${formatTimeHhMm(lastAutosaveAt)}`
                          : 'Saved'}
              </span>
            </div>

            {/* Editor / PDF preview toggle */}
            <div style={{
              display: 'inline-flex',
              background: 'var(--canvas)',
              border: '1px solid var(--border)',
              borderRadius: '9999px',
              padding: '3px',
              gap: '3px',
            }}>
              <button
                type="button"
                onClick={() => handleSwitchViewMode('editor')}
                className={viewMode === 'editor' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                style={{ borderRadius: '9999px', padding: '4px 12px', fontSize: '11.5px', border: 'none', boxShadow: viewMode === 'editor' ? undefined : 'none' }}
              >
                Editor
              </button>
              <button
                type="button"
                onClick={() => handleSwitchViewMode('preview')}
                className={viewMode === 'preview' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                style={{ borderRadius: '9999px', padding: '4px 12px', fontSize: '11.5px', border: 'none', boxShadow: viewMode === 'preview' ? undefined : 'none' }}
              >
                PDF preview ({totalPages}p)
              </button>
              <button
                type="button"
                onClick={() => handleSwitchViewMode('answerKey')}
                className={viewMode === 'answerKey' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                style={{ borderRadius: '9999px', padding: '4px 12px', fontSize: '11.5px', border: 'none', boxShadow: viewMode === 'answerKey' ? undefined : 'none' }}
              >
                Answer key
              </button>
            </div>

            {/* Paper Layout Density & Fit-to-N-Pages Controls */}
            <div style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', flexWrap: 'wrap' }}>
              <span style={{ fontSize: '11.5px', fontWeight: 700, color: 'var(--text-muted)' }}>Layout:</span>
              <div style={{
                display: 'inline-flex',
                background: 'var(--canvas)',
                border: '1px solid var(--border)',
                borderRadius: '9999px',
                padding: '2px',
                gap: '2px',
              }}>
                {[
                  { id: 'NORMAL', label: 'Normal' },
                  { id: 'COMPACT', label: 'Compact' },
                  { id: 'TIGHT', label: 'Tight' },
                ].map((lvl) => (
                  <button
                    key={lvl.id}
                    type="button"
                    aria-label={`Layout density ${lvl.label}`}
                    onClick={() => handleChangeLayoutDensity(lvl.id)}
                    className={layoutDensity === lvl.id ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                    style={{ borderRadius: '9999px', padding: '3px 9px', fontSize: '11px', border: 'none', boxShadow: layoutDensity === lvl.id ? undefined : 'none' }}
                  >
                    {lvl.label}
                  </button>
                ))}
              </div>
              <div style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                <input
                  type="number"
                  min={1}
                  max={20}
                  value={fitPagesInput}
                  onChange={(e) => setFitPagesInput(e.target.value)}
                  placeholder="N"
                  aria-label="Target page count"
                  className="form-input"
                  style={{ width: '48px', padding: '3px 6px', fontSize: '11.5px', height: '28px', textAlign: 'center' }}
                />
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  style={{ padding: '3px 9px', fontSize: '11px' }}
                  onClick={handleFitToTargetPages}
                >
                  Fit to N pages
                </button>
              </div>
              {fitStatusNote && (
                <span style={{
                  fontSize: '11px',
                  fontWeight: 600,
                  color: fitStatusNote.startsWith('Needs') ? '#6A4600' : '#2F6B35',
                  background: fitStatusNote.startsWith('Needs') ? '#FFF0C2' : '#EDF5EE',
                  padding: '2px 8px',
                  borderRadius: '9999px',
                }}>
                  {fitStatusNote}
                </span>
              )}
            </div>

            {/* Locked Review Actions: History, Save & Exit, Complete & Finish, Discard */}
            <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
              {activeReqCtx?.bannerText && (
                <span className="badge badge-blue" style={{ alignSelf: 'center', fontSize: '11px' }}>
                  {activeReqCtx.bannerText}
                </span>
              )}
              {isApprovedFrozen && (
                <span className="badge badge-green" style={{ alignSelf: 'center', fontSize: '11px' }}>
                  {approvedFooter || 'Approved & Frozen'}
                </span>
              )}
              {selectedSlotInfo && !isApprovedFrozen && (
                <button
                  type="button"
                  onClick={() => loadSwapCandidates(showCoolingSwap)}
                  className="btn btn-secondary btn-sm"
                  title="Swap selected slot from Question Bank"
                >
                  Swap from bank
                </button>
              )}
              <button
                type="button"
                onClick={openHistoryDrawer}
                disabled={generatingPart !== null || savingStatus !== null}
                className="btn btn-secondary btn-sm"
                title="View saved version snapshots and restore"
              >
                History
              </button>
              <button
                type="button"
                onClick={handleDownloadPdf}
                disabled={generatingPart !== null || savingStatus !== null}
                className="btn btn-secondary btn-sm"
              >
                Download PDF
              </button>
              <button
                type="button"
                onClick={() => handleDownloadWord()}
                disabled={generatingPart !== null || savingStatus !== null || downloadingWord || !savedExamId}
                className="btn btn-secondary btn-sm"
                title={savedExamId ? 'Download Word (.docx)' : 'Save draft first to export Word (.docx)'}
              >
                {downloadingWord ? 'Word…' : 'Download Word'}
              </button>
              <button
                type="button"
                onClick={() => handleSave('DRAFT', { asCopy: true })}
                disabled={generatingPart !== null || savingStatus !== null || lockState.readOnly}
                className="btn btn-secondary btn-sm"
              >
                {savingStatus === 'COPY' ? 'Copying...' : 'Save as Copy'}
              </button>
              <button
                type="button"
                onClick={handleDiscardDraft}
                disabled={generatingPart !== null || savingStatus !== null}
                className="btn btn-danger btn-sm"
              >
                Discard
              </button>
              <button
                type="button"
                onClick={handleSaveAndExit}
                disabled={generatingPart !== null || savingStatus !== null || lockState.readOnly || isApprovedFrozen}
                className="btn btn-secondary btn-sm"
              >
                {savingStatus === 'DRAFT' ? 'Saving...' : 'Save and Exit'}
              </button>
              <button
                type="button"
                onClick={() => handleSave('COMPLETED', { moveToFinish: true })}
                disabled={generatingPart !== null || savingStatus !== null || lockState.readOnly || isApprovedFrozen}
                className="btn btn-success btn-sm"
              >
                {savingStatus === 'COMPLETED' ? 'Finishing...' : 'Finish & Save'}
              </button>
            </div>
          </div>

          {/* Two-Pane Body */}
          <div style={{ flex: 1, minHeight: 0, display: 'flex', gap: '12px', overflow: 'hidden' }}>
            {/* ── LEFT PANE (70% or expanded) ── */}
            <div
              style={{
                flex: railCollapsed ? '1 1 auto' : '0 0 70%',
                minWidth: 0,
                minHeight: 0,
                display: 'flex',
                flexDirection: 'column',
                gap: '8px',
                overflow: 'hidden',
              }}
            >
              {/* TipTap Table/Formatting Toolbar stays above paper */}
              {isEgMode && (
                <div style={{
                  background: '#FFFFFF',
                  border: '1px solid var(--border)',
                  borderRadius: '10px',
                  padding: '8px 12px',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  gap: '10px',
                  flexWrap: 'wrap',
                  flexShrink: 0,
                  fontSize: '12px',
                }}>
                  <span style={{ fontWeight: 700, color: 'var(--text)' }}>Unit coverage</span>
                  <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', alignItems: 'center' }}>
                    {[1, 2, 3, 4, 5].map((uNum) => {
                      const unitSlots = (examPlan?.slots || []).filter((s) => Number(s.unit) === uNum);
                      const covered = unitSlots.length >= 2 && (liveCompliance?.unitCoverage?.[uNum] || 0) >= 1;
                      const hasWarn = unitSlots.some((s) => Boolean(s.templateCooldownWarning || s.difficultyParityWarning));
                      const okGreen = covered && !hasWarn;
                      return (
                        <span
                          key={uNum}
                          style={{
                            padding: '2px 10px',
                            borderRadius: '9999px',
                            fontSize: '11.5px',
                            fontWeight: 700,
                            border: `1px solid ${okGreen ? '#B8D9BC' : '#E5CE85'}`,
                            background: okGreen ? '#EDF5EE' : '#FFF0C2',
                            color: okGreen ? '#2F6B35' : '#6A4600',
                          }}
                          title={hasWarn ? unitSlots.map((s) => s.templateCooldownWarning || s.difficultyParityWarning).filter(Boolean).join(' ') : `Unit ${uNum} covered`}
                        >
                          {okGreen ? `✓ Unit ${uNum}` : `Unit ${uNum}`}
                        </span>
                      );
                    })}
                  </div>
                </div>
              )}
              {isQuizMode && liveCompliance?.needsReviewCount > 0 && (
                <div style={{
                  background: 'var(--warning-bg, #FFF0C2)',
                  border: '1px solid #F6D88C',
                  color: 'var(--warning-text, #6A4600)',
                  borderRadius: '10px',
                  padding: '7px 14px',
                  fontSize: '12.5px',
                  fontWeight: 700,
                  flexShrink: 0,
                }}>
                  AI quality warning: {liveCompliance.needsReviewCount} MCQ question(s) failed quality rules after 3 retries — review Compliance &amp; click &ldquo;Edit MCQ&rdquo; to refine options before completing.
                </div>
              )}
              {isTamilMode && tamilSlotsList.length > 0 && (
                <div style={{
                  background: unverifiedTamilSlots.length > 0 ? '#FFF8E1' : '#EDF5EE',
                  border: `1px solid ${unverifiedTamilSlots.length > 0 ? '#F6D88C' : '#B8D9BC'}`,
                  borderRadius: '10px',
                  padding: '8px 12px',
                  fontSize: '12px',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  gap: '10px',
                  flexWrap: 'wrap',
                  flexShrink: 0,
                }}>
                  <div style={{ fontWeight: 700, color: unverifiedTamilSlots.length > 0 ? '#6A4600' : '#2F6B35' }}>
                    {config.paperLanguage === 'TA' ? 'Tamil' : 'Bilingual'} Translation Verification:{' '}
                    {tamilSlotsList.length - unverifiedTamilSlots.length}/{tamilSlotsList.length} verified
                  </div>
                  <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', alignItems: 'center' }}>
                    {tamilSlotsList.map((sid) => {
                      const verified = Boolean(tamilVerifiedMap[sid]);
                      const flagged = Boolean(slotMetaMap[sid]?.translationNeedsReview);
                      return (
                        <button
                          key={sid}
                          type="button"
                          onClick={() => toggleTamilVerified(sid)}
                          title={flagged ? (slotMetaMap[sid]?.translationReason || 'translation needs manual review') : `Toggle Tamil verification for ${sid}`}
                          style={{
                            padding: '2px 8px',
                            borderRadius: '9999px',
                            fontSize: '11px',
                            fontWeight: 700,
                            cursor: 'pointer',
                            border: `1px solid ${verified ? '#B8D9BC' : (flagged ? '#F5C2BE' : '#E5CE85')}`,
                            background: verified ? '#FFFFFF' : (flagged ? '#FDECEB' : '#FFFDF5'),
                            color: verified ? '#2F6B35' : (flagged ? '#B42318' : '#6A4600'),
                          }}
                        >
                          {verified ? `✓ ${sid}` : (flagged ? `⚠ ${sid} (Review)` : `Verify ${sid}`)}
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}
              {viewMode === 'editor' && (
                <div style={{
                  background: 'var(--surface)',
                  border: '1px solid var(--border)',
                  borderRadius: '14px',
                  padding: '8px 12px',
                  flexShrink: 0,
                  boxShadow: 'var(--shadow-1)',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '6px',
                }}>
                  <MenuBar editor={editor} onOpenFigureDrawer={lockState.readOnly ? null : openFigureDrawer} />
                  {Array.isArray(paginationInfo?.scaledFigures) && paginationInfo.scaledFigures.length > 0 && (
                    <div className="nx-editor-only" style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      alignSelf: 'flex-start',
                      gap: '6px',
                      padding: '2px 9px',
                      borderRadius: '9999px',
                      background: '#EEF4FF',
                      border: '1px solid #C2D3FA',
                      color: '#1D4ED8',
                      fontSize: '11px',
                      fontWeight: 600,
                    }}>
                      Figure scaled to fit ({paginationInfo.scaledFigures.map((sf) => `${sf.fromSize}→${sf.toSize}`).join(', ')})
                    </div>
                  )}
                  {selectedSlotInfo && !lockState.readOnly && (
                    <div style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: '6px',
                      flexWrap: 'wrap',
                      paddingTop: '6px',
                      borderTop: '1px solid var(--border-subtle, #E2E8F2)',
                      fontSize: '11.5px',
                    }}>
                      <span className="badge badge-blue" style={{ fontSize: '10.5px' }}>
                        {formatSlotChipLabel(selectedSlotInfo.slotId)} Diagram
                      </span>
                      <button type="button" className="btn btn-secondary btn-sm" style={{ padding: '2px 9px', fontSize: '11px' }} onClick={() => openFigureDrawer('library')}>
                        Attach figure
                      </button>
                      <button type="button" className="btn btn-secondary btn-sm" style={{ padding: '2px 9px', fontSize: '11px' }} onClick={() => openFigureDrawer('draw')}>
                        Draw
                      </button>
                      <button type="button" className="btn btn-secondary btn-sm" style={{ padding: '2px 9px', fontSize: '11px' }} onClick={() => openFigureDrawer('upload')}>
                        Upload
                      </button>
                      <button type="button" className="btn btn-primary btn-sm" style={{ padding: '2px 9px', fontSize: '11px' }} onClick={() => openFigureDrawer('generate')}>
                        Generate diagram
                      </button>
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        style={{ padding: '2px 9px', fontSize: '11px', color: '#B42318' }}
                        disabled={!selectedSlotInfo.currentSlot?.figure}
                        onClick={handleRemoveFigureFromSelected}
                      >
                        Remove figure
                      </button>
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        style={{ padding: '2px 9px', fontSize: '11px' }}
                        disabled={!selectedSlotInfo.currentSlot?.figure || !selectedSlotInfo.currentSlot?.figure?.factsConfirmed || writingFromFigure}
                        onClick={handleWriteQuestionFromFigure}
                        title={selectedSlotInfo.currentSlot?.figure && !selectedSlotInfo.currentSlot?.figure?.factsConfirmed ? 'Confirm diagram facts first' : 'Generate question from verified diagram facts'}
                      >
                        {writingFromFigure ? 'Writing…' : 'Write question for this figure'}
                      </button>
                      {selectedSlotInfo.currentSlot?.figure && !selectedSlotInfo.currentSlot?.figure?.factsConfirmed && (
                        <span style={{
                          padding: '2px 8px',
                          borderRadius: '9999px',
                          background: '#FFF0C2',
                          border: '1px solid #E5CE85',
                          color: '#6A4600',
                          fontSize: '10.5px',
                          fontWeight: 600,
                        }}>
                          Facts not confirmed - AI cannot use this yet
                        </span>
                      )}
                      {(paperFigureCount > courseFigurePolicy.cap || courseFigurePolicy.policy === 'PREFER_NONE') && (
                        <span style={{
                          marginLeft: 'auto',
                          padding: '2px 8px',
                          borderRadius: '9999px',
                          background: '#FFF8E1',
                          border: '1px solid #F6D88C',
                          color: '#6A4600',
                          fontSize: '10.5px',
                          fontWeight: 600,
                        }}>
                          {courseFigurePolicy.policy === 'PREFER_NONE'
                            ? 'Policy note: figures optional/manual'
                            : `Policy cap note: ${paperFigureCount}/${courseFigurePolicy.cap} figures`}
                        </span>
                      )}
                    </div>
                  )}
                </div>
              )}

              {/* Independently scrollable paginated A4 workspace desk (or Answer Key view) */}
              <div
                ref={leftDeskRef}
                className="nx-paper-workspace-desk"
                style={{
                  flex: 1,
                  minHeight: 0,
                  overflowY: 'auto',
                  overflowX: 'hidden',
                  border: '1px solid var(--border)',
                  borderRadius: '16px',
                  padding: '20px',
                  position: 'relative',
                }}
              >
                {viewMode === 'answerKey' ? (
                  <div style={{ maxWidth: '840px', margin: '0 auto', display: 'flex', flexDirection: 'column', gap: '14px' }}>
                    <div style={{
                      background: '#FFF8E1',
                      border: '1px solid #F6D88C',
                      color: '#6A4600',
                      borderRadius: '12px',
                      padding: '10px 14px',
                      fontSize: '13px',
                      fontWeight: 700,
                      display: 'flex',
                      justifyContent: 'space-between',
                      alignItems: 'center',
                      flexWrap: 'wrap',
                      gap: '8px',
                    }}>
                      <span>{answerKeyNotice}</span>
                      <div style={{ display: 'flex', gap: '8px' }}>
                        <button
                          type="button"
                          className="btn btn-primary btn-sm"
                          disabled={akGenerating}
                          onClick={() => handleGenerateAnswerKey(null)}
                        >
                          {akGenerating ? 'Generating Key…' : 'Generate Answer Key'}
                        </button>
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={handleDownloadAnswerKeyPdf}
                        >
                          Export CONFIDENTIAL PDF
                        </button>
                      </div>
                    </div>

                    {(answerKeyIsQuiz || compactQuizKey) && compactQuizKey && (
                      <div className="card" style={{ padding: '14px 18px', borderColor: 'var(--primary)', background: '#F8FAFF' }}>
                        <div style={{ fontSize: '12px', fontWeight: 700, color: 'var(--primary)', textTransform: 'uppercase', letterSpacing: '0.04em', marginBottom: '6px' }}>
                          Compact Quiz Answer Key
                        </div>
                        <div style={{ fontFamily: 'var(--font-mono)', fontSize: '14px', fontWeight: 700, color: 'var(--text)', lineHeight: 1.6 }}>
                          {compactQuizKey}
                        </div>
                      </div>
                    )}

                    {akLoading ? (
                      <div className="card" style={{ padding: '20px', fontSize: '13px' }}>Loading answer key…</div>
                    ) : answerKeyItems.length === 0 ? (
                      <div className="card" style={{ padding: '24px', fontSize: '13.5px', color: 'var(--text-muted)' }}>
                        No answer key items yet. Click &ldquo;Generate Answer Key&rdquo; above to generate slot-by-slot marking schemes via AI.
                      </div>
                    ) : (
                      answerKeyItems.map((ak) => {
                        const schemeSum = (ak.scheme || []).reduce((acc, s) => acc + (Number(s.marks) || 0), 0);
                        return (
                          <div key={ak.slotId} className="card" style={{ padding: '16px 18px', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                                <span className="badge badge-code">{ak.slotId}</span>
                                <span className="badge badge-blue">{ak.marks} Marks</span>
                                {ak.needsManualEntry && <span className="badge badge-amber">Needs manual entry</span>}
                                {ak.verified && <span className="badge badge-green">Verified</span>}
                              </div>
                              <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
                                <label style={{ display: 'flex', alignItems: 'center', gap: '5px', fontSize: '12.5px', fontWeight: 600, cursor: 'pointer' }}>
                                  <input
                                    type="checkbox"
                                    checked={Boolean(ak.verified)}
                                    onChange={(e) => handleSaveSlotAnswerKey(ak, e.target.checked)}
                                  />
                                  <span>Verified</span>
                                </label>
                                <button
                                  type="button"
                                  className="btn btn-secondary btn-sm"
                                  disabled={akRegenSlotId === ak.slotId}
                                  onClick={() => handleGenerateAnswerKey(ak.slotId)}
                                >
                                  {akRegenSlotId === ak.slotId ? 'Regenerating…' : 'Regenerate'}
                                </button>
                                <button
                                  type="button"
                                  className="btn btn-primary btn-sm"
                                  disabled={akSavingSlotId === ak.slotId}
                                  onClick={() => handleSaveSlotAnswerKey(ak)}
                                >
                                  {akSavingSlotId === ak.slotId ? 'Saving…' : 'Save'}
                                </button>
                              </div>
                            </div>

                            {ak.questionText && (
                              <div style={{ fontSize: '12.5px', color: 'var(--text-muted)', background: 'var(--canvas)', padding: '6px 10px', borderRadius: '8px' }}>
                                <strong>Q:</strong> {ak.questionText}
                              </div>
                            )}

                            {ak.validationError && (
                              <div style={{ fontSize: '12px', color: ak.generatedBy === 'SYSTEM_COMPUTED' ? '#6A4600' : '#B42318', fontWeight: 600 }}>
                                {ak.validationError}
                              </div>
                            )}

                            <div>
                              <label className="form-label">Answer Text</label>
                              <textarea
                                className="form-input"
                                rows={3}
                                value={ak.answerText || ''}
                                onChange={(e) => {
                                  const val = e.target.value;
                                  setAnswerKeyItems((prev) => prev.map((it) => it.slotId === ak.slotId ? { ...it, answerText: val } : it));
                                }}
                              />
                            </div>

                            <div style={{ display: 'flex', flexDirection: 'column', gap: '6px' }}>
                              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '12px', fontWeight: 700 }}>
                                <span>Marking Scheme (Sum: {schemeSum} / {ak.marks})</span>
                                <button
                                  type="button"
                                  className="btn btn-secondary btn-sm"
                                  style={{ fontSize: '11px', padding: '2px 8px' }}
                                  onClick={() => {
                                    setAnswerKeyItems((prev) => prev.map((it) => it.slotId === ak.slotId
                                      ? { ...it, scheme: [...(it.scheme || []), { point: '', marks: 1 }] }
                                      : it));
                                  }}
                                >
                                  + Add Point
                                </button>
                              </div>
                              {(ak.scheme || []).map((sp, spIdx) => (
                                <div key={spIdx} style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
                                  <input
                                    className="form-input"
                                    style={{ flex: 1 }}
                                    value={sp.point || ''}
                                    placeholder="Key evaluation point…"
                                    onChange={(e) => {
                                      const val = e.target.value;
                                      setAnswerKeyItems((prev) => prev.map((it) => it.slotId === ak.slotId ? {
                                        ...it,
                                        scheme: it.scheme.map((p, idx) => idx === spIdx ? { ...p, point: val } : p),
                                      } : it));
                                    }}
                                  />
                                  <input
                                    type="number"
                                    min={1}
                                    className="form-input"
                                    style={{ width: '74px' }}
                                    value={sp.marks ?? 1}
                                    onChange={(e) => {
                                      const val = Number(e.target.value);
                                      setAnswerKeyItems((prev) => prev.map((it) => it.slotId === ak.slotId ? {
                                        ...it,
                                        scheme: it.scheme.map((p, idx) => idx === spIdx ? { ...p, marks: val } : p),
                                      } : it));
                                    }}
                                  />
                                  <button
                                    type="button"
                                    className="btn btn-secondary btn-sm"
                                    style={{ color: '#B42318', padding: '4px 8px' }}
                                    onClick={() => {
                                      setAnswerKeyItems((prev) => prev.map((it) => it.slotId === ak.slotId ? {
                                        ...it,
                                        scheme: it.scheme.filter((_, idx) => idx !== spIdx),
                                      } : it));
                                    }}
                                  >
                                    ×
                                  </button>
                                </div>
                              ))}
                            </div>
                          </div>
                        );
                      })
                    )}
                  </div>
                ) : viewMode === 'preview' ? (
                  <div
                    style={{
                      width: `${Math.round(geom.pageWidthPx * paperScale)}px`,
                      height: `${Math.round(totalStageHeightPx * paperScale)}px`,
                      margin: '0 auto',
                      position: 'relative',
                    }}
                  >
                    <div
                      data-layout-density={layoutDensity}
                      style={{
                        width: '210mm',
                        transform: `scale(${paperScale})`,
                        transformOrigin: 'top left',
                      }}
                      dangerouslySetInnerHTML={{ __html: previewPagesHtml.join('\n') }}
                    />
                  </div>
                ) : (
                  <div
                    style={{
                      width: `${Math.round(geom.pageWidthPx * paperScale)}px`,
                      height: `${Math.round(totalStageHeightPx * paperScale)}px`,
                      margin: '0 auto',
                      position: 'relative',
                    }}
                  >
                    <div
                      ref={stageRef}
                      className="nx-paper-pages-stage"
                      data-layout-density={layoutDensity}
                      style={{
                        minHeight: `${totalStageHeightPx}px`,
                        transform: `scale(${paperScale})`,
                        transformOrigin: 'top left',
                      }}
                    >
                      {/* Separate white A4 page cards on the grey desk with page footers */}
                      <div className="nx-paper-bg-layer" aria-hidden="true">
                        {Array.from({ length: totalPages }).map((_, idx) => (
                          <div key={idx} className="nx-paper-bg-card">
                            <div className="nx-page-footer">
                              <span className="nx-page-footer-num">
                                Page {idx + 1} of {totalPages}
                              </span>
                              {activeQpCode && (
                                <span className="nx-page-footer-code">{activeQpCode}</span>
                              )}
                            </div>
                          </div>
                        ))}
                      </div>

                      {/* Whole-group selection outline spanning (a) + Or + (b) */}
                      {groupOutlineRect && (
                        <div
                          className="nx-slot-group-outline"
                          aria-hidden="true"
                          style={{
                            top: `${groupOutlineRect.top}px`,
                            left: `${groupOutlineRect.left}px`,
                            width: `${groupOutlineRect.width}px`,
                            height: `${groupOutlineRect.height}px`,
                          }}
                        />
                      )}

                      {/* Editable Paper Content Flow (18mm top/side margins) */}
                      <div className="nx-paper-flow-layer">
                        <div spellCheck={false} dangerouslySetInnerHTML={{ __html: buildHeaderHtml(settings, config) }} />
                        <div
                          onClick={() => {
                            const sid = findSlotIdAtSelection(editor);
                            if (sid) setSelectedSlotId(sid);
                          }}
                        >
                          <EditorContent editor={editor} />
                        </div>
                      </div>
                    </div>
                  </div>
                )}

                {/* Floating selection bubble ("Edit with AI") */}
                {selectionBubble && viewMode === 'editor' && (
                  <button
                    type="button"
                    onMouseDown={(e) => e.preventDefault()}
                    onClick={() => {
                      setSelectedSlotId(selectionBubble.slotId);
                      setSelectedText(selectionBubble.text);
                      setRailCollapsed(false);
                      setRightTab('chat');
                      setSelectionBubble(null);
                    }}
                    className="btn btn-primary btn-sm"
                    style={{
                      position: 'fixed',
                      top: `${selectionBubble.top}px`,
                      left: `${selectionBubble.left}px`,
                      zIndex: 100,
                      padding: '4px 10px',
                      fontSize: '11px',
                      borderRadius: '9999px',
                      boxShadow: '0 6px 18px rgba(29, 78, 216, 0.35)',
                    }}
                  >
                    Edit with AI
                  </button>
                )}
              </div>
            </div>

            {/* ── RIGHT PANE (30% width, collapsible to 56px rail) ── */}
            <div
              style={{
                flex: railCollapsed ? '0 0 56px' : '0 0 calc(30% - 12px)',
                minWidth: railCollapsed ? '56px' : '290px',
                minHeight: 0,
                background: 'var(--surface)',
                border: '1px solid var(--border)',
                borderRadius: '16px',
                boxShadow: 'var(--shadow-1)',
                display: 'flex',
                flexDirection: 'column',
                overflow: 'hidden',
                transition: 'flex-basis 160ms ease',
              }}
            >
              {railCollapsed ? (
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', padding: '12px 6px', gap: '12px', height: '100%' }}>
                  <button
                    type="button"
                    onClick={() => setRailCollapsed(false)}
                    title="Expand AI & Compliance panel"
                    className="btn btn-secondary btn-sm"
                    style={{ padding: '6px 8px', fontSize: '12px' }}
                  >
                    ←
                  </button>
                  <button
                    type="button"
                    onClick={() => { setRailCollapsed(false); setRightTab('chat'); }}
                    title="AI Chat"
                    className={rightTab === 'chat' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                    style={{ padding: '8px', fontSize: '11px', writingMode: 'vertical-rl' }}
                  >
                    AI Chat
                  </button>
                  <button
                    type="button"
                    onClick={() => { setRailCollapsed(false); setRightTab('compliance'); }}
                    title="Compliance"
                    className={rightTab === 'compliance' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                    style={{ padding: '8px', fontSize: '11px', writingMode: 'vertical-rl' }}
                  >
                    Compliance
                  </button>
                  <button
                    type="button"
                    onClick={() => { setRailCollapsed(false); setRightTab('radar'); }}
                    title="Repeat Radar"
                    className={rightTab === 'radar' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                    style={{ padding: '8px', fontSize: '11px', writingMode: 'vertical-rl' }}
                  >
                    Radar
                  </button>
                </div>
              ) : (
                <>
                  {/* Tabs Header + Collapse Button */}
                  <div style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    padding: '8px 10px',
                    borderBottom: '1px solid var(--border)',
                    background: 'var(--canvas)',
                    flexShrink: 0,
                    gap: '6px',
                  }}>
                    <div style={{ display: 'flex', gap: '5px', flexWrap: 'wrap' }}>
                      <button
                        type="button"
                        onClick={() => setRightTab('chat')}
                        className={rightTab === 'chat' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                        style={{ padding: '5px 10px', fontSize: '11.5px' }}
                      >
                        AI Chat
                      </button>
                      <button
                        type="button"
                        onClick={() => setRightTab('compliance')}
                        className={rightTab === 'compliance' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                        style={{ padding: '5px 10px', fontSize: '11.5px', display: 'inline-flex', alignItems: 'center', gap: '5px' }}
                      >
                        <span>Compliance</span>
                        {liveCompliance?.needsReviewCount > 0 && (
                          <span style={{
                            background: '#F59E0B',
                            color: '#111827',
                            borderRadius: '9999px',
                            padding: '0 6px',
                            fontSize: '10px',
                            fontWeight: 700,
                          }}>
                            {liveCompliance.needsReviewCount}
                          </span>
                        )}
                      </button>
                      <button
                        type="button"
                        onClick={() => setRightTab('radar')}
                        className={rightTab === 'radar' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                        style={{ padding: '5px 10px', fontSize: '11.5px', display: 'inline-flex', alignItems: 'center', gap: '5px' }}
                      >
                        <span>Repeat Radar</span>
                        {repeatScanSummary && (repeatScanSummary.repeatsCount > 0 || repeatScanSummary.nearRepeatsCount > 0) && (
                          <span style={{
                            background: repeatScanSummary.repeatsCount > 0 ? '#FDECEB' : '#FFF0C2',
                            color: repeatScanSummary.repeatsCount > 0 ? '#B42318' : '#6A4600',
                            borderRadius: '9999px',
                            padding: '0 6px',
                            fontSize: '10px',
                            fontWeight: 700,
                          }}>
                            {(repeatScanSummary.repeatsCount || 0) + (repeatScanSummary.nearRepeatsCount || 0)}
                          </span>
                        )}
                      </button>
                    </div>

                    <button
                      type="button"
                      onClick={() => setRailCollapsed(true)}
                      title="Collapse panel to 56px rail"
                      className="btn btn-secondary btn-sm"
                      style={{ padding: '4px 8px', fontSize: '12px' }}
                    >
                      →
                    </button>
                  </div>

                  {/* Active Right Tab Body */}
                  <div style={{ flex: 1, minHeight: 0, overflow: 'hidden' }}>
                    {rightTab === 'chat' ? (
                      <ExamChatPanel
                        examId={savedExamId}
                        readOnly={lockState.readOnly}
                        selectedSlotInfo={selectedSlotInfo}
                        selectedText={selectedText}
                        onClearSlot={() => { setSelectedSlotId(null); setSelectedText(''); }}
                        onClearSelectedText={() => setSelectedText('')}
                        onClearChat={handleClearChat}
                        messages={chatMessages}
                        sending={chatSending}
                        attemptStatusText={chatAttemptText}
                        onSendPrompt={sendSlotEdit}
                        onAcceptProposal={handleAcceptProposal}
                        onRejectProposal={handleRejectProposal}
                        onRetryProposal={handleRetryProposal}
                        onTryDifferentTopic={handleTryDifferentTopic}
                        onEditManually={handleEditManually}
                        onOpenFigureDrawer={openFigureDrawer}
                        onQuestionFromFigure={handleWriteQuestionFromFigure}
                        onPickTargetSlot={handlePickTargetSlot}
                        onSelectChatFigure={handleSelectChatFigure}
                        onSuggestDiagramIdea={handleSuggestDiagramIdea}
                        onPickDiagramType={handlePickDiagramType}
                        onRegenerateDiagram={handleRegenerateDiagram}
                        onOpenGeneratedInDrawio={handleOpenGeneratedInDrawio}
                        inputRef={chatInputFocusRef}
                      />
                    ) : rightTab === 'compliance' ? (
                      <ExamCompliancePanel
                        compliance={liveCompliance}
                        paginationInfo={paginationInfo}
                        layoutDensity={layoutDensity}
                        onTightenLayout={handleTightenLayout}
                        selectedSlotId={selectedSlotId}
                        onSelectSlot={handleSelectSlot}
                        onFixWithFigure={handleFixWithFigure}
                        onRegenerateWithData={handleRegenerateWithData}
                      />
                    ) : (
                      <ExamRepeatRadarPanel
                        scanSummary={repeatScanSummary}
                        scanningPaper={scanningPaperRadar}
                        onRescanPaper={runRepeatScan}
                        selectedSlotInfo={selectedSlotInfo}
                        slotResult={slotRadarResult}
                        checkingSlot={checkingSlotRadar}
                        onSelectSlot={handleSelectSlot}
                      />
                    )}
                  </div>
                </>
              )}
            </div>
          </div>

          {/* Version History Drawer */}
          {historyDrawerOpen && (
            <div
              style={{
                position: 'fixed',
                inset: 0,
                background: 'rgba(15, 23, 42, 0.45)',
                zIndex: 450,
                display: 'flex',
                justifyContent: 'flex-end',
              }}
              onClick={(e) => { if (e.target === e.currentTarget) setHistoryDrawerOpen(false); }}
            >
              <div
                style={{
                  width: '400px',
                  maxWidth: '94vw',
                  height: '100%',
                  background: 'var(--surface)',
                  borderLeft: '1px solid var(--border)',
                  padding: '22px',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '14px',
                  boxShadow: 'var(--shadow-3)',
                }}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <div>
                    <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px', color: 'var(--text)' }}>
                      Version History
                    </h3>
                    <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                      Saved checkpoints (up to 20 snapshots kept)
                    </div>
                  </div>
                  <button type="button" className="btn btn-secondary btn-sm" onClick={() => setHistoryDrawerOpen(false)}>
                    Close
                  </button>
                </div>

                <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                  {versionsLoading ? (
                    <div style={{ padding: '20px', fontSize: '13px', color: 'var(--text-muted)' }}>Loading versions…</div>
                  ) : versionsList.length === 0 ? (
                    <div style={{ padding: '20px', fontSize: '13px', color: 'var(--text-muted)', background: 'var(--canvas)', borderRadius: '12px', border: '1px solid var(--border)' }}>
                      No snapshots saved yet. Click Save and Exit or Finish & Save to create a snapshot.
                    </div>
                  ) : (
                    versionsList.map((v) => (
                      <div
                        key={v.id || v.versionNo}
                        style={{
                          padding: '12px 14px',
                          borderRadius: '12px',
                          border: '1px solid var(--border)',
                          background: 'var(--canvas)',
                          display: 'flex',
                          flexDirection: 'column',
                          gap: '6px',
                        }}
                      >
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px' }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
                            <span className="badge badge-code" style={{ fontFamily: 'var(--font-mono)' }}>v{v.versionNo}</span>
                            <span className={v.reason === 'COMPLETED' ? 'badge badge-green' : v.reason === 'BEFORE_RESTORE' ? 'badge badge-amber' : 'badge badge-blue'}>
                              {v.reason}
                            </span>
                          </div>
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            disabled={restoringVersion !== null || lockState.readOnly}
                            onClick={() => handleRestoreVersion(v.versionNo)}
                          >
                            {restoringVersion === v.versionNo ? 'Restoring…' : 'Restore'}
                          </button>
                        </div>
                        <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                          By {v.createdBy} · {v.createdAt ? new Date(v.createdAt).toLocaleString('en-IN') : ''}
                        </div>
                      </div>
                    ))
                  )}
                </div>
              </div>
            </div>
          )}

          {/* Swap from Question Bank Drawer */}
          {bankDrawerOpen && selectedSlotInfo?.slot && (
            <div
              style={{
                position: 'fixed',
                inset: 0,
                background: 'rgba(15, 23, 42, 0.45)',
                zIndex: 455,
                display: 'flex',
                justifyContent: 'flex-end',
              }}
              onClick={(e) => { if (e.target === e.currentTarget) setBankDrawerOpen(false); }}
            >
              <div
                style={{
                  width: '460px',
                  maxWidth: '94vw',
                  height: '100%',
                  background: 'var(--surface)',
                  borderLeft: '1px solid var(--border)',
                  padding: '22px',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '12px',
                  boxShadow: 'var(--shadow-3)',
                }}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <div>
                    <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px' }}>
                      Swap {formatSlotChipLabel(selectedSlotInfo.slot.id)} from Bank
                    </h3>
                    <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                      Approved {config.courseId} · Part {selectedSlotInfo.slot.part} · Unit {selectedSlotInfo.slot.unit} · {selectedSlotInfo.slot.co} · {selectedSlotInfo.slot.bloomLevel} · {selectedSlotInfo.slot.marks}m
                    </div>
                  </div>
                  <button type="button" className="btn btn-secondary btn-sm" onClick={() => setBankDrawerOpen(false)}>
                    Close
                  </button>
                </div>

                <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '12.5px', cursor: 'pointer' }}>
                  <input
                    type="checkbox"
                    checked={showCoolingSwap}
                    onChange={(e) => {
                      const next = e.target.checked;
                      setShowCoolingSwap(next);
                      loadSwapCandidates(next);
                    }}
                  />
                  <span>Show cooling questions (used in recent exams)</span>
                </label>

                <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                  {bankLoading ? (
                    <div style={{ padding: '20px', fontSize: '13px', color: 'var(--text-muted)' }}>Finding matching questions…</div>
                  ) : bankCandidates.length === 0 ? (
                    <div style={{ padding: '20px', fontSize: '13px', color: 'var(--text-muted)', background: 'var(--canvas)', borderRadius: '12px', border: '1px solid var(--border)' }}>
                      No approved Question Bank items match this exact slot specification.
                    </div>
                  ) : (
                    bankCandidates.map((bq) => (
                      <div
                        key={bq.id}
                        style={{
                          padding: '12px 14px',
                          borderRadius: '12px',
                          border: '1px solid var(--border)',
                          background: 'var(--canvas)',
                          display: 'flex',
                          flexDirection: 'column',
                          gap: '8px',
                        }}
                      >
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '6px', flexWrap: 'wrap' }}>
                          <span style={{ fontSize: '11.5px', color: 'var(--text-muted)', fontFamily: 'var(--font-mono)' }}>
                            {bq.usageSummary}
                          </span>
                          {bq.cooling && <span className="badge badge-amber">Cooling</span>}
                        </div>
                        <div style={{ fontSize: '13.5px', lineHeight: 1.5, color: 'var(--text)' }}>
                          {bq.subparts && bq.subparts.length > 0
                            ? bq.subparts.map((s, idx) => `(${idx + 1}) ${s.text} (${s.marks})`).join(' / ')
                            : bq.stem}
                        </div>
                        <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
                          <button
                            type="button"
                            className="btn btn-primary btn-sm"
                            onClick={() => handleApplyBankSwap(bq)}
                          >
                            Use This Question
                          </button>
                        </div>
                      </div>
                    ))
                  )}
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      <InsertFigureDrawer
        open={figureDrawerOpen}
        initialTab={figureDrawerTab}
        examId={savedExamId}
        courseId={config.courseId}
        selectedSlotInfo={selectedSlotInfo}
        availableSlots={editorSlotsList}
        paperFigureCount={paperFigureCount}
        prefillDiagramIdea={prefillDiagramIdea}
        onPrefillConsumed={() => setPrefillDiagramIdea(null)}
        authHeaders={authHeaders}
        toast={toast}
        onClose={() => { setFigureDrawerOpen(false); setPrefillDiagramIdea(null); }}
        onInsertFigure={handleInsertFigureIntoSlot}
        onApplyGeneratedProposal={(targetSlotId, genData) => {
          if (!editor || !targetSlotId || !genData?.renderedHtml) return;
          const ok = replaceSlotInEditor(
            editor,
            targetSlotId,
            genData.renderedHtml,
            genData.effectiveBloom || null,
            genData.effectiveMarks || null,
            null
          );
          if (ok) {
            setHasUnsavedChanges(true);
            toast?.('Inserted generated diagram & question (Answer Key pre-filled for verification).', 'success');
          }
        }}
      />

      <DrawioModal
        open={Boolean(chatDrawioTarget)}
        title={chatDrawioTarget?.title || 'Edit Generated Diagram'}
        initialXml={chatDrawioTarget?.xml || ''}
        onSave={handleSaveChatDrawio}
        onClose={() => setChatDrawioTarget(null)}
      />

      <VaultSealConfirmModal
        open={sealModalOpen}
        paperCode={activeQpCode}
        releaseAtDisplay={releaseAtDisplay || `${config.date} (${config.session === 'AN' ? '14:00' : '09:30'})`}
        sealing={sealingPaper}
        onCancel={() => setSealModalOpen(false)}
        onConfirm={handleSealPaper}
      />

      {vaultChallenge && !vaultChallenge.authorizedForReasonUnlock && (
        <VaultLockedModal sealedInfo={vaultChallenge} onClose={() => setVaultChallenge(null)} />
      )}
      {vaultChallenge && vaultChallenge.authorizedForReasonUnlock && (
        <VaultReasonModal
          sealedInfo={vaultChallenge}
          isAdmin={String(currentUser?.role || '').toUpperCase() === 'ROLE_ADMIN'}
          onClose={() => setVaultChallenge(null)}
          onUnlockWithReason={handleVaultUnlock}
          onEmergencyUnseal={handleEmergencyUnseal}
        />
      )}
    </>
  );
};

export default ExamWizard;
