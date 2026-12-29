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
} from '../../utils/examPdf';
import {
  SlotTableRow,
  SlotTableCell,
  SlotTableHeader,
  SubPart,
  InlineMath,
  SlotDataTable,
  prepareExamHtmlForEditor,
  createPaperPaginationExtension,
} from '../../components/exam/tiptapSlotExtensions';
import {
  extractSlotFromEditor,
  replaceSlotInEditor,
  computeLiveCompliance,
  resolveRowSlotId,
  formatSlotChipLabel,
} from '../../components/exam/slotHelpers';
import { measureMmGeometry, PAGE_GAP_PX } from '../../components/exam/paperPagination';
import ExamChatPanel from '../../components/exam/ExamChatPanel';
import ExamCompliancePanel from '../../components/exam/ExamCompliancePanel';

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
const MenuBar = ({ editor }) => {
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

function renderSlotContentToCellHtml(content) {
  if (!content) return '';
  let out = '';
  const hasSubparts = Array.isArray(content.subparts) && content.subparts.length > 0;
  if (!hasSubparts && content.stem) out += `<p>${escHtml(content.stem)}</p>`;
  if (hasSubparts) {
    const romans = ['i', 'ii', 'iii'];
    content.subparts.forEach((sp, i) => {
      const code = romans[i] || String(i + 1);
      out += `<div class="nx-subpart-row" data-subpart="true" data-label="${code}" data-marks="${sp.marks}" data-text-align="left" style="text-align:left"><span class="nx-subpart-label" data-subpart-label="true">(${code})</span><span class="nx-subpart-text" data-subpart-text="true">${escHtml(sp.text)}</span><span class="nx-subpart-marks" data-subpart-marks="true">(${sp.marks})</span></div>`;
    });
  }
  if (content.table && Array.isArray(content.table.rows) && content.table.rows.length > 0) {
    out += `<table class="nx-slot-subtable" border="1" cellpadding="3" cellspacing="0"><tbody>`;
    if (Array.isArray(content.table.headers) && content.table.headers.length > 0) {
      out += `<tr>${content.table.headers.map((h) => `<th>${escHtml(h)}</th>`).join('')}</tr>`;
    }
    content.table.rows.forEach((row) => {
      out += `<tr>${(row || []).map((c) => `<td>${escHtml(c)}</td>`).join('')}</tr>`;
    });
    out += `</tbody></table>`;
  }
  return out;
}

function buildRowsFromPlanAndFinishedSlots(plan, finishedSlots) {
  if (!plan?.slots) return { aHtml: '', bHtml: '', cHtml: '' };
  const byId = {};
  (finishedSlots || []).forEach((r) => {
    if (r?.slot?.id) byId[r.slot.id] = r;
  });

  const groupForSlot = (s) => {
    const m = String(s?.id || '').match(/^[ABC](\d+)/i);
    if (m) return `Q${m[1]}`;
    const mq = String(s?.qNo || '').match(/(\d+)/);
    return mq ? `Q${mq[1]}` : (s?.id || '');
  };

  const buildPart = (part) => {
    const partSlots = plan.slots.filter((s) => s.part === part);
    if (partSlots.length === 0) return '';
    if (part === 'A') {
      return partSlots.map((s) => {
        const res = byId[s.id];
        const grp = groupForSlot(s);
        const cellHtml = res ? renderSlotContentToCellHtml(res.content) : `<p style="color:#64748B;">Generating ${s.qNo} (${s.topic})…</p>`;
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
      const aCell = aRes ? renderSlotContentToCellHtml(aRes.content) : `<p style="color:#64748B;">Generating ${a.qNo} (${a.topic})…</p>`;
      let html = `<tr data-slot="${a.id}" data-slot-group="${grp}" data-slot-role="a"><td>${escHtml(a.qNo)}</td><td>${aCell}</td><td rowspan="3">${escHtml(a.co)}</td><td rowspan="3">${escHtml(a.bloomLevel)}</td><td rowspan="3">${a.marks}</td></tr>`;
      if (b) {
        const bCell = bRes ? renderSlotContentToCellHtml(bRes.content) : `<p style="color:#64748B;">Generating ${b.qNo} (${b.topic})…</p>`;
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

function formatTimeHhMm(val) {
  if (!val) return '';
  const dt = val instanceof Date ? val : new Date(val);
  if (Number.isNaN(dt.getTime())) return '';
  return dt.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false });
}

/* ─────────────────────────────────────────────────────────────
   MAIN COMPONENT
   ───────────────────────────────────────────────────────────── */
const ExamWizard = ({ currentUser, resumeExamId, onExit }) => {
  const toast = useToast();
  const confirm = useConfirm();
  const { setReviewFocusMode } = useContext(SettingsContext) || {};
  const [wizardStep, setWizardStep] = useState(1); // 1: Configure, 2: Generate, 3: Review, 4: Finish
  const [savedExamId, setSavedExamId] = useState(null);
  const [examStatus, setExamStatus] = useState('DRAFT');
  const [examStage, setExamStage] = useState('CONFIGURE');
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
  const [autosaveStatus, setAutosaveStatus] = useState('idle'); // idle | saving | saved | conflict | error
  const [versionConflict, setVersionConflict] = useState(false);
  const [lockState, setLockState] = useState({ acquired: false, readOnly: false, lockedByName: '' });
  const [initialLoadedExamDate, setInitialLoadedExamDate] = useState(null);
  const [savingStatus, setSavingStatus] = useState(null);
  const [hasUnsavedChanges, setHasUnsavedChanges] = useState(false);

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
    const h = {};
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
  const [serverConfigErrors, setServerConfigErrors] = useState([]);
  const [filteredCourses, setFilteredCourses] = useState([]);
  const [showDropdown, setShowDropdown] = useState(false);
  const [departments, setDepartments] = useState([]);
  const [showDeptDropdown, setShowDeptDropdown] = useState(false);
  const [partAHtml, setPartAHtml] = useState('');
  const [partBHtml, setPartBHtml] = useState('');
  const [partCHtml, setPartCHtml] = useState('');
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
  const [viewMode, setViewMode] = useState('editor'); // 'editor' | 'preview'
  const [rightTab, setRightTab] = useState('chat'); // 'chat' | 'compliance'
  const [railCollapsed, setRailCollapsed] = useState(false);

  // Slot Selection & Inline Bubble
  const [selectedSlotId, setSelectedSlotId] = useState(null);
  const [selectedText, setSelectedText] = useState('');
  const [selectionBubble, setSelectionBubble] = useState(null); // { top, left, text, slotId }

  // Chat History keyed strictly by examId (server DB source of truth)
  const [chatByExamId, setChatByExamId] = useState({});
  const [chatMessages, setChatMessages] = useState([]);
  const [chatSending, setChatSending] = useState(false);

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
      paginationExtension,
    ],
    content: '',
    onUpdate: ({ editor: ed }) => {
      if (suppressDirtyRef.current) {
        suppressDirtyRef.current = false;
      } else {
        setHasUnsavedChanges(true);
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

  // Check archived confirmed style-example count whenever a valid course is selected
  useEffect(() => {
    const cid = selectedCourse?.courseId || config.courseId;
    if (!cid) {
      setCourseReadiness(null);
      return;
    }
    let cancelled = false;
    fetch(`http://localhost:8080/api/exam/course-readiness/${encodeURIComponent(cid)}`, { headers: authHeaders })
      .then((r) => r.ok ? r.json() : null)
      .then((data) => { if (!cancelled && data) setCourseReadiness(data); })
      .catch(() => { if (!cancelled) setCourseReadiness(null); });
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

  // Acquire & heartbeat 90s edit lock every 30s in Step 3 Review; release on exit
  useEffect(() => {
    if (wizardStep !== 3 || !savedExamId) {
      setLockState({ acquired: false, readOnly: false, lockedByName: '' });
      return;
    }
    let active = true;
    const sendHeartbeat = async () => {
      try {
        const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/lock`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', ...authHeaders },
          body: JSON.stringify({
            userId: resolvedTeacherId,
            userName: currentUser?.fullName || '',
          }),
        });
        if (!active) return;
        const data = await res.json().catch(() => ({}));
        if (res.status === 423 || data.readOnly) {
          setLockState({
            acquired: false,
            readOnly: true,
            lockedByName: data.lockedByName || 'another user',
          });
        } else if (res.ok) {
          if (typeof data.version === 'number') {
            syncExamVersion(data.version);
          }
          setLockState({
            acquired: true,
            readOnly: false,
            lockedByName: data.lockedByName || '',
          });
        }
      } catch {
        // Ignore transient heartbeat errors
      }
    };
    sendHeartbeat();
    const hbTimer = setInterval(sendHeartbeat, 30000);
    return () => {
      active = false;
      clearInterval(hbTimer);
      fetch(`http://localhost:8080/api/exams/${savedExamId}/lock?userId=${resolvedTeacherId}`, {
        method: 'DELETE',
        headers: authHeaders,
        keepalive: true,
      }).catch(() => {});
    };
  }, [wizardStep, savedExamId, resolvedTeacherId, currentUser?.fullName, authHeaders]);

  // Helper to build full HTML inside effects/handlers
  const buildFullPaperHtmlString = useCallback(() => {
    if (!editor) return '';
    return buildHeaderHtml(settings, config) + editor.getHTML();
  }, [editor, settings, config]);

  // 30-second autosave when dirty in Step 3 Review
  useEffect(() => {
    if (wizardStep !== 3 || !savedExamId || !hasUnsavedChanges || lockState.readOnly || versionConflict) {
      return;
    }
    const timer = setInterval(async () => {
      if (!editor) return;
      setAutosaveStatus('saving');
      try {
        const res = await fetch(`http://localhost:8080/api/exams/${savedExamId}/autosave`, {
          method: 'PUT',
          headers: { 'Content-Type': 'application/json', ...authHeaders },
          body: JSON.stringify({
            version: examVersionRef.current,
            htmlContent: buildFullPaperHtmlString(),
            title: `${config.examType} - ${config.subject || 'Untitled'}`,
            stage: 'REVIEW',
            planJson: examPlan ? JSON.stringify(examPlan) : null,
            generationReportJson: liveCompliance ? JSON.stringify(liveCompliance) : null,
            needsReview: Boolean(liveCompliance?.overallNeedsReview),
            userId: resolvedTeacherId,
          }),
        });
        if (res.status === 409) {
          setVersionConflict(true);
          setAutosaveStatus('conflict');
          toast?.('This draft was changed in another window.', 'warning');
          return;
        }
        if (res.status === 423) {
          const d = await res.json().catch(() => ({}));
          setLockState({ acquired: false, readOnly: true, lockedByName: d.lockedByName || 'another user' });
          setAutosaveStatus('error');
          return;
        }
        if (!res.ok) throw new Error('Autosave failed');
        const saved = await res.json();
        if (typeof saved.version === 'number') syncExamVersion(saved.version);
        setLastAutosaveAt(saved.lastAutosaveAt || new Date().toISOString());
        setHasUnsavedChanges(false);
        setAutosaveStatus('saved');
      } catch {
        setAutosaveStatus('error');
      }
    }, 30000);
    return () => clearInterval(timer);
  }, [
    wizardStep, savedExamId, hasUnsavedChanges, lockState.readOnly, versionConflict,
    editor, examVersion, buildFullPaperHtmlString, config.examType, config.subject,
    examPlan, liveCompliance, resolvedTeacherId, authHeaders, toast,
  ]);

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
  const loadSavedExamById = useCallback(async (idToLoad) => {
    if (!idToLoad || !editor) return;
    const res = await fetch(`http://localhost:8080/api/exams/${idToLoad}`, { headers: authHeaders });
    if (!res.ok) throw new Error('Could not load saved exam.');
    const exam = await res.json();

    setSavedExamId(exam.id);
    setExamStatus(exam.status || 'DRAFT');
    setExamStage(exam.stage || (exam.status === 'COMPLETED' ? 'FINISHED' : 'REVIEW'));
    syncExamVersion(typeof exam.version === 'number' ? exam.version : 0);
    setLastAutosaveAt(exam.lastAutosaveAt || exam.updatedAt || null);
    setVersionConflict(false);
    setAutosaveStatus(exam.lastAutosaveAt ? 'saved' : 'idle');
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
      paperCode: exam.paperCode || '',
    }));
    setDateError('');

    if (parsedPlan) setExamPlan(parsedPlan);
    if (parsedReport) {
      setBackendCompliance(parsedReport);
      setLiveCompliance(parsedReport);
      if (Array.isArray(parsedReport.slotLogs)) {
        const meta = {};
        parsedReport.slotLogs.forEach((sl) => {
          meta[sl.slotId] = {
            unit: sl.unit,
            topic: sl.topic,
            attempts: sl.attempts,
            needsReview: sl.needsReview,
            maxSimilarity: sl.maxSimilarity,
            matchedDuplicate: sl.matchedDuplicate,
            violations: sl.violations || [],
          };
        });
        setSlotMetaMap(meta);
      }
    }

    const rawHtml = exam.htmlContent || '';
    const tableMatch = rawHtml.match(/<table[\s\S]*<\/table>/i);
    const tableHtml = tableMatch ? tableMatch[0] : rawHtml;
    if (tableHtml) {
      suppressDirtyRef.current = true;
      editor.commands.setContent(prepareExamHtmlForEditor(tableHtml));
      setPartAHtml(tableHtml);
    }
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
      const m = selectedSlotId.match(/^[ABC](\d+)/i);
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

  const handleConfigChange = (e) => setConfig({ ...config, [e.target.name]: e.target.value });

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

  const updateEditorContent = useCallback((a, b, c) => {
    const cleanRows = (h) => {
      if (!h) return '';
      let cleaned = h.trim()
        .replace(/^<table[^>]*>\s*(?:<tbody>)?/i, '')
        .replace(/(?:<\/tbody>)?\s*<\/table>$/i, '');
      cleaned = cleaned.replace(/<tr[^>]*>\s*<th[\s\S]*?<\/tr>/gi, '');
      cleaned = cleaned.replace(/<tr[^>]*>\s*<td[^>]*>\s*PART\s+[ABC][\s\S]*?<\/td>\s*<\/tr>/gi, '');
      return cleaned;
    };

    let t = `<table class="nx-exam-table" border="1" cellpadding="5" cellspacing="0">`;
    t += `<colgroup><col style="width:9%" /><col style="width:64%" /><col style="width:9%" /><col style="width:9%" /><col style="width:9%" /></colgroup><tbody>`;
    t += `<tr data-row-kind="col-header" spellcheck="false"><th>Q.No</th><th>Question</th><th>CO</th><th>K</th><th>Marks</th></tr>`;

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

    t += '</tbody></table>';
    const prepared = prepareExamHtmlForEditor(t);
    if (editor) {
      suppressDirtyRef.current = true;
      editor.commands.setContent(prepared);
    }
  }, [config.pattern, editor]);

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
          maxMarks: config.maxMarks,
          part,
          examId: savedExamId,
          teacherId: resolvedTeacherId,
          title,
          examDate: config.date,
          session: config.session,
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

      let nA = partAHtml, nB = partBHtml, nC = partCHtml;
      if (part === 'A') { nA = aiHtml; setPartAHtml(aiHtml); }
      if (part === 'B') { nB = aiHtml; setPartBHtml(aiHtml); }
      if (part === 'C') { nC = aiHtml; setPartCHtml(aiHtml); }
      updateEditorContent(nA, nB, nC);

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
          maxMarks: config.maxMarks,
          examId: savedExamId,
          teacherId: resolvedTeacherId,
          title,
          examDate: config.date,
          session: config.session,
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
            const { aHtml, bHtml, cHtml } = buildRowsFromPlanAndFinishedSlots(jd.plan, jd.finishedSlots);
            setPartAHtml(aHtml);
            setPartBHtml(bHtml);
            setPartCHtml(cHtml);
            updateEditorContent(aHtml, bHtml, cHtml);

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
            if (jd.examId) {
              fetch(`http://localhost:8080/api/exams/${jd.examId}`, { headers: authHeaders })
                .then((r) => r.ok ? r.json() : null)
                .then((ex) => {
                  if (ex && typeof ex.version === 'number') setExamVersion(ex.version);
                  if (ex?.stage) setExamStage(ex.stage);
                })
                .catch(() => {});
            }
            setGeneratingPart(null);
            setHasUnsavedChanges(false);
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

  const handleSwitchViewMode = useCallback((nextMode) => {
    if (nextMode === 'preview') {
      if (stageRef.current) {
        const { pagesHtml } = getPaginatedPageCardsFromEditorStage(stageRef.current, {
          qpCode: activeQpCode,
          includeGapPill: true,
        });
        setPreviewPagesHtml(pagesHtml);
      } else {
        const raw = buildFullPaperHtml();
        const { pagesHtml } = buildPaginatedCardsFromRawHtml(raw, {
          qpCode: activeQpCode,
          includeGapPill: true,
        });
        setPreviewPagesHtml(pagesHtml);
      }
      if (leftDeskRef.current) leftDeskRef.current.scrollTop = 0;
    }
    setViewMode(nextMode);
  }, [activeQpCode, editor, settings, config]);

  const handleDownloadPdf = () => {
    const pdfFilenameTitle = activeQpCode || `${config.examType || 'Exam'} - ${config.subject || 'Question Paper'}`;
    let opened = false;
    if (viewMode === 'editor' && stageRef.current) {
      opened = downloadExamPdfFromStage(stageRef.current, pdfFilenameTitle, { qpCode: activeQpCode });
    } else if (viewMode === 'preview' && previewPagesHtml.length > 0) {
      opened = exportPaginatedPagesToPdf(previewPagesHtml, pdfFilenameTitle);
    } else {
      const content = buildFullPaperHtml();
      if (!content) {
        toast?.('Nothing to export yet.', 'error');
        return;
      }
      opened = downloadExamPdf(content, pdfFilenameTitle, { qpCode: activeQpCode });
    }
    if (!opened) {
      toast?.('Pop-up blocked. Please allow pop-ups to download the PDF.', 'error');
    }
  };

  const releaseLockNow = useCallback(async (id = savedExamId) => {
    if (!id) return;
    await fetch(`http://localhost:8080/api/exams/${id}/lock?userId=${resolvedTeacherId}`, {
      method: 'DELETE',
      headers: authHeaders,
      keepalive: true,
    }).catch(() => {});
  }, [savedExamId, resolvedTeacherId, authHeaders]);

  const handleSave = async (status, { asCopy = false, exitAfter = false, moveToFinish = false } = {}) => {
    if (!editor) return false;
    if (lockState.readOnly) {
      toast?.(`Draft is locked by ${lockState.lockedByName || 'another user'}.`, 'warning');
      return false;
    }
    const content = buildFullPaperHtml();
    const title = `${config.examType} - ${config.subject || 'Untitled Subject'}`;
    const targetStage = asCopy ? 'REVIEW' : (status === 'COMPLETED' ? 'FINISHED' : 'REVIEW');
    setSavingStatus(asCopy ? 'COPY' : status);
    try {
      const res = await fetch('http://localhost:8080/api/exams/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({
          examId: asCopy ? null : savedExamId,
          saveAsCopy: asCopy,
          teacherId: resolvedTeacherId,
          courseId: config.courseId || '',
          examType: config.examType,
          examDate: config.date,
          session: config.session,
          htmlContent: content,
          title,
          status: asCopy ? 'DRAFT' : status,
          stage: targetStage,
          planJson: examPlan ? JSON.stringify(examPlan) : null,
          generationReportJson: liveCompliance ? JSON.stringify(liveCompliance) : null,
          needsReview: Boolean(liveCompliance?.overallNeedsReview),
        }),
      });
      if (!res.ok) {
        const errData = await res.json().catch(() => ({}));
        throw new Error(errData.error || 'Failed to save exam.');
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
      setHasUnsavedChanges(false);
      setVersionConflict(false);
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
    setHasUnsavedChanges(false);
    setReviewFocusMode?.(false);
    if (pollTimerRef.current) clearTimeout(pollTimerRef.current);
    if (complianceTimerRef.current) clearTimeout(complianceTimerRef.current);
    if (onExit) onExit();
    else setWizardStep(1);
  };

  const handleReloadDraft = async () => {
    if (!savedExamId) return;
    try {
      await loadSavedExamById(savedExamId);
      toast?.('Reloaded latest saved version from server.', 'info');
    } catch (err) {
      toast?.(err.message || 'Could not reload draft.', 'error');
    }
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

  // Send single-slot or pair edit request to POST /api/exam/slot/edit
  const sendSlotEdit = useCallback(async ({ instruction, isPair = false, isCheckOnly = false, overrideSlotId = null }) => {
    const targetId = overrideSlotId || selectedSlotId;
    if (!targetId || !editor) return;

    const slotSnapshot = extractSlotFromEditor(editor, targetId, examPlan);
    if (!slotSnapshot) {
      toast?.('Could not locate selected question row in editor.', 'error');
      return;
    }

    // Build fallback plan on the fly if faculty didn't start via generate-paper
    let activePlan = examPlan;
    if (!activePlan) {
      activePlan = {
        examType: config.examType,
        pattern: parseInt(config.pattern, 10),
        courseId: config.courseId || 'CUSTOM',
        courseName: config.subject || 'Subject',
        totalMarks: parseInt(config.maxMarks, 10) || 100,
        slots: [
          {
            id: targetId,
            part: targetId.startsWith('A') ? 'A' : targetId.startsWith('C') ? 'C' : 'B',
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

    const targets = [];
    if (isPair && /^[BC]\d+[ab]$/i.test(targetId)) {
      const base = targetId.slice(0, -1);
      targets.push(`${base}a`, `${base}b`);
    } else {
      targets.push(targetId);
    }

    const slotLabelStr = targets.map(formatSlotChipLabel).join(' & ');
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
    setRailCollapsed(false);
    setRightTab('chat');

    try {
      const proposals = [];
      for (const sid of targets) {
        const snap = extractSlotFromEditor(editor, sid, activePlan) || slotSnapshot;
        // Infer requested K-level hint if user asked "make this a K4..."
        let updatedPlan = activePlan;
        const kReq = instruction.match(/\b(K[1-6])\b/i);
        if (kReq) {
          const wantedK = kReq[1].toUpperCase();
          updatedPlan = {
            ...activePlan,
            slots: activePlan.slots.map((s) => s.id === sid ? { ...s, bloomLevel: wantedK } : s),
          };
        }

        const res = await fetch('http://localhost:8080/api/exam/slot/edit', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            examId: savedExamId,
            plan: updatedPlan,
            slotId: sid,
            instruction,
            currentSlot: snap.currentSlot,
            selectedText: selectedText || null,
            otherSlotTexts: snap.otherSlotTexts,
            checkOnly: Boolean(isCheckOnly),
          }),
        });
        if (!res.ok) {
          const errObj = await res.json().catch(() => ({}));
          throw new Error(errObj.error || `Slot edit failed for ${sid}`);
        }
        const data = await res.json();
        proposals.push({
          slotId: sid,
          beforeSlot: snap.currentSlot,
          proposal: data.proposal,
          renderedHtml: data.renderedHtml,
          valid: Boolean(data.valid),
          needsReview: Boolean(data.needsReview),
          reviewReason: data.reviewReason,
          violations: data.violations || [],
          similarity: data.similarity || 0,
          matchedDuplicate: data.matchedDuplicate,
          attemptLogs: data.attemptLogs || [],
          targetBloom: data.effectiveBloom || (kReq ? kReq[1].toUpperCase() : null),
          effectiveMarks: data.effectiveMarks ?? null,
          effectiveSubMarks: data.effectiveSubMarks ?? null,
          effectiveShape: data.effectiveShape || null,
          shapeChanged: Boolean(data.shapeChanged),
          instructionSummary: data.instructionSummary || null,
          status: 'PENDING',
          isCheckOnly,
        });
      }

      const aiText = isCheckOnly ? 'Validation inspection complete:' : 'Prepared proposal for your review:';
      let aiDbId = null;
      if (savedExamId) {
        try {
          const aRes = await fetch(`http://localhost:8080/api/exams/${savedExamId}/chat`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', ...authHeaders },
            body: JSON.stringify({
              role: 'ASSISTANT',
              content: aiText,
              slotLabel: slotLabelStr,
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
        slotLabel: slotLabelStr,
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
      setChatSending(false);
    }
  }, [selectedSlotId, editor, examPlan, config, savedExamId, selectedText, chatMessages, persistMessages, toast, authHeaders, resolvedTeacherId]);

  const handleAcceptProposal = useCallback(async (msgId, propIdx, applyToSibling = true) => {
    if (!editor) return;
    const msg = chatMessages.find((m) => m.id === msgId);
    const prop = msg?.proposals?.[propIdx];
    if (!prop) return;

    const ok = replaceSlotInEditor(
      editor,
      prop.slotId,
      prop.renderedHtml,
      prop.targetBloom,
      prop.effectiveMarks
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
        attempts: prop.attemptLogs?.length || 1,
        needsReview: !prop.valid,
        maxSimilarity: prop.similarity || 0,
        matchedDuplicate: prop.matchedDuplicate || null,
        violations: prop.valid ? [] : (prop.violations || []),
      },
    };

    const isPaired = /^[BC]\d+[ab]$/i.test(prop.slotId || '');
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
              headers: { 'Content-Type': 'application/json' },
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
              replaceSlotInEditor(editor, siblingId, sData.renderedHtml, sData.effectiveBloom, sData.effectiveMarks);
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
                  attempts: sData.attemptLogs?.length || 1,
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

    // Refresh live compliance immediately
    setLiveCompliance((prev) => computeLiveCompliance(editor, examPlan, nextMeta, prev || backendCompliance));
    if (savedExamId) {
      fetch(`http://localhost:8080/api/exam/${savedExamId}/compliance`)
        .then((r) => r.ok ? r.json() : null)
        .then((c) => { if (c) setBackendCompliance(c); })
        .catch(() => {});
    }
    toast?.(`Applied update to ${formatSlotChipLabel(prop.slotId)} (Ctrl+Z to undo).`, 'success');
  }, [editor, chatMessages, examPlan, slotMetaMap, persistMessages, backendCompliance, savedExamId, toast]);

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

  const handleRetryProposal = useCallback((msgId) => {
    const msg = chatMessages.find((m) => m.id === msgId);
    if (!msg?.instruction) return;
    const firstSlot = msg.proposals?.[0]?.slotId;
    sendSlotEdit({ instruction: msg.instruction, isPair: Boolean(msg.isPair), isCheckOnly: Boolean(msg.isCheckOnly), overrideSlotId: firstSlot });
  }, [chatMessages, sendSlotEdit]);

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

  const partsList = ['A', 'B', ...(config.pattern.toString() === '2' ? ['C'] : [])];

  // Step gating logic: Step k clickable ONLY if previous steps are complete
  const manualSet = useMemo(() => new Set(manualFallbackSlots), [manualFallbackSlots]);
  const failedOrUnreadySlots = useMemo(() => {
    if (!examPlan?.slots) return [];
    const byId = new Map();
    finishedSlotsList.forEach((fs) => { if (fs?.slot?.id) byId.set(fs.slot.id, fs); });
    const partHtmlMap = { A: partAHtml, B: partBHtml, C: partCHtml };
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
  }, [examPlan, finishedSlotsList, manualSet, partAHtml, partBHtml, partCHtml]);

  const partsGenerated = Boolean(
    (partAHtml && partAHtml.trim()) &&
    (partBHtml && partBHtml.trim()) &&
    (config.pattern.toString() !== '2' || (partCHtml && partCHtml.trim()))
  );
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
    { id: 2, label: '2 Generate', desc: 'Parts A, B' + (config.pattern.toString() === '2' ? ' & C' : '') },
    { id: 3, label: '3 Review', desc: 'Locked AI studio' },
    { id: 4, label: '4 Finish', desc: 'Export & archive' },
  ];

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
                      updateEditorContent(partAHtml, partBHtml, partCHtml);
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
                <div ref={wrapperRef} style={{ position: 'relative' }}>
                  <Field label="Subject Name / Code *">
                    <input
                      type="text" name="subject" value={config.subject}
                      onChange={handleSubjectChange}
                      onFocus={() => { if (config.subject.trim() && filteredCourses.length > 0) setShowDropdown(true); }}
                      placeholder="Select a course (e.g. CS3351 Digital Principles and Computer Organization)"
                      style={{
                        ...inputStyle,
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
                  {selectedCourse && courseReadiness && courseReadiness.confirmedQuestionCount === 0 && (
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
                  )}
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
                    <Field label="Exam Type *">
                      <select name="examType" value={config.examType} onChange={handleConfigChange} style={{ ...selectStyle, borderColor: configValidation.errorsByField.examType ? 'var(--danger-edge, #B42318)' : 'var(--border-default)' }}>
                        <option value="CAT-1">CAT-1</option>
                        <option value="CAT-2">CAT-2</option>
                        <option value="END_SEM">End Semester (ESE)</option>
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
                        <option value="1">Pattern 1 — Part B: 16 marks (100 Total)</option>
                        <option value="2">Pattern 2 — Part B: 13 + Part C: 15 (100 Total)</option>
                      </select>
                    </Field>
                    {configValidation.errorsByField.pattern && (
                      <div role="alert" style={{ fontSize: '12px', fontWeight: 600, color: 'var(--danger-edge, #B42318)', marginTop: '4px' }}>
                        {configValidation.errorsByField.pattern}
                      </div>
                    )}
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
                    <Field label="Exam date *">
                      <input
                        id="input-exam-date"
                        type="date"
                        name="date"
                        required
                        min={todayLocalStr}
                        value={config.date}
                        onChange={(e) => validateAndSetExamDate(e.target.value, { isBlur: false })}
                        onBlur={(e) => validateAndSetExamDate(e.target.value, { isBlur: true })}
                        style={{
                          ...inputStyle,
                          borderColor: (dateError || !isExamDateValid) ? 'var(--danger-edge, #B42318)' : 'var(--border-default)',
                        }}
                      />
                    </Field>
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
                    <Field label="Session *">
                      <select id="select-exam-session" name="session" value={config.session} onChange={handleConfigChange} style={{ ...selectStyle, borderColor: configValidation.errorsByField.session ? 'var(--danger-edge, #B42318)' : 'var(--border-default)' }}>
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

              {selectedCourse && courseReadiness && courseReadiness.confirmedQuestionCount === 0 && (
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
              )}

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '16px' }}>
                {partsList.map((part) => {
                  const content = part === 'A' ? partAHtml : part === 'B' ? partBHtml : partCHtml;
                  const ready = Boolean(content && content.trim());
                  const pp = jobProgress?.partProgress?.[part];
                  const partPct = pp && pp.total > 0 ? Math.round((pp.completed / pp.total) * 100) : (ready ? 100 : 0);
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
                          Part {part}
                        </span>
                        <span className={ready ? 'badge badge-green' : (pp?.failed > 0 ? 'badge badge-red' : 'badge badge-gray')}>
                          {ready ? 'Generated' : (pp && pp.total > 0 ? `${pp.completed}/${pp.total}` : 'Pending')}
                        </span>
                      </div>
                      <div style={{ width: '100%', height: '6px', borderRadius: '9999px', background: '#DCE2EC', overflow: 'hidden' }}>
                        <div style={{ width: `${partPct}%`, height: '100%', background: ready ? '#2F6B35' : '#1D4ED8', transition: 'width 200ms ease' }} />
                      </div>
                      <p style={{ fontSize: '13px', color: 'var(--text-muted)', lineHeight: 1.5, margin: 0 }}>
                        {part === 'A' ? 'Short-answer questions mapped to COs and Bloom levels.' :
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
                          {ready ? `Regenerate Part ${part}` : `Generate Part ${part}`}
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
                      updateEditorContent(partAHtml, partBHtml, partCHtml);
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

              <div style={{ display: 'flex', gap: '12px', flexWrap: 'wrap', paddingTop: '8px' }}>
                <button type="button" className="btn btn-primary" onClick={handleDownloadPdf}>
                  Download Printable PDF
                </button>
                <button type="button" className="btn btn-secondary" onClick={() => setWizardStep(3)}>
                  Re-open Review Studio
                </button>
                <button type="button" className="btn btn-secondary" onClick={() => (onExit ? onExit() : setWizardStep(1))}>
                  Return to Dashboard
                </button>
              </div>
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
          {/* Read-Only Foreign Lock Banner */}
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
              flexShrink: 0,
            }}>
              <span>Being edited by {lockState.lockedByName} — opened in read-only mode.</span>
              <button type="button" className="btn btn-secondary btn-sm" onClick={handleReloadDraft}>
                Refresh Lock Status
              </button>
            </div>
          )}

          {/* Optimistic Version Conflict Banner (409) */}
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
              flexShrink: 0,
            }}>
              <span>This draft was changed in another window.</span>
              <button type="button" className="btn btn-primary btn-sm" onClick={handleReloadDraft}>
                Reload
              </button>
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
              <span style={{ fontSize: '12px', color: 'var(--text-muted)', fontWeight: 600 }}>
                {autosaveStatus === 'saving'
                  ? 'Autosaving…'
                  : (lastAutosaveAt
                    ? `Draft autosaved at ${formatTimeHhMm(lastAutosaveAt)}`
                    : (hasUnsavedChanges ? 'Unsaved changes · Autosave every 30s' : 'Draft ready · Autosave active'))}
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
            </div>

            {/* Locked Review Actions: Save & Exit, Complete & Finish, Discard */}
            <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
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
                disabled={generatingPart !== null || savingStatus !== null || lockState.readOnly}
                className="btn btn-secondary btn-sm"
              >
                {savingStatus === 'DRAFT' ? 'Saving...' : 'Save and Exit'}
              </button>
              <button
                type="button"
                onClick={() => handleSave('COMPLETED', { moveToFinish: true })}
                disabled={generatingPart !== null || savingStatus !== null || lockState.readOnly}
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
              {viewMode === 'editor' && (
                <div style={{
                  background: 'var(--surface)',
                  border: '1px solid var(--border)',
                  borderRadius: '14px',
                  padding: '8px 12px',
                  flexShrink: 0,
                  boxShadow: 'var(--shadow-1)',
                }}>
                  <MenuBar editor={editor} />
                </div>
              )}

              {/* Independently scrollable paginated A4 workspace desk */}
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
                {viewMode === 'preview' ? (
                  <div
                    style={{
                      width: `${Math.round(geom.pageWidthPx * paperScale)}px`,
                      height: `${Math.round(totalStageHeightPx * paperScale)}px`,
                      margin: '0 auto',
                      position: 'relative',
                    }}
                  >
                    <div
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
                    <div style={{ display: 'flex', gap: '6px' }}>
                      <button
                        type="button"
                        onClick={() => setRightTab('chat')}
                        className={rightTab === 'chat' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                        style={{ padding: '5px 12px', fontSize: '12px' }}
                      >
                        AI Chat
                      </button>
                      <button
                        type="button"
                        onClick={() => setRightTab('compliance')}
                        className={rightTab === 'compliance' ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                        style={{ padding: '5px 12px', fontSize: '12px', display: 'inline-flex', alignItems: 'center', gap: '5px' }}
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
                        onSendPrompt={sendSlotEdit}
                        onAcceptProposal={handleAcceptProposal}
                        onRejectProposal={handleRejectProposal}
                        onRetryProposal={handleRetryProposal}
                        inputRef={chatInputFocusRef}
                      />
                    ) : (
                      <ExamCompliancePanel
                        compliance={liveCompliance}
                        selectedSlotId={selectedSlotId}
                        onSelectSlot={handleSelectSlot}
                      />
                    )}
                  </div>
                </>
              )}
            </div>
          </div>
        </div>
      )}
    </>
  );
};

export default ExamWizard;
