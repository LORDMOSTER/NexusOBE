import React, { useState, useEffect, useRef } from 'react';
import { useEditor, EditorContent } from '@tiptap/react';
import StarterKit from '@tiptap/starter-kit';
import { Table } from '@tiptap/extension-table';
import { TableRow } from '@tiptap/extension-table-row';
import { TableCell } from '@tiptap/extension-table-cell';
import { TableHeader } from '@tiptap/extension-table-header';
import { TextAlign } from '@tiptap/extension-text-align';
import { Color } from '@tiptap/extension-color';
import { TextStyle } from '@tiptap/extension-text-style';
import { useToast } from '../../components/Notifications';
import { downloadExamPdf } from '../../utils/examPdf';

/* ── Aurora spin keyframes & TipTap styles injected once ── */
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

.tiptap-editor-container .ProseMirror {
  outline: none;
  min-height: 100%;
  font-family: 'Times New Roman', serif;
  font-size: 14px;
  color: black;
}
.tiptap-editor-container .ProseMirror table {
  border-collapse: collapse;
  table-layout: fixed;
  width: 100%;
  margin: 0;
  overflow: hidden;
}
.tiptap-editor-container .ProseMirror table th:nth-child(1) {
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror table th:nth-child(2) {
  text-align: left !important;
  word-break: normal;
  overflow-wrap: break-word;
}
.tiptap-editor-container .ProseMirror table th:nth-child(3),
.tiptap-editor-container .ProseMirror table th:nth-child(4),
.tiptap-editor-container .ProseMirror table th:nth-child(5) {
  text-align: center !important;
}

.tiptap-editor-container .ProseMirror table td,
.tiptap-editor-container .ProseMirror table th {
  min-width: 1em;
  border: 1px solid black;
  padding: 6px 8px;
  vertical-align: top;
  box-sizing: border-box;
  position: relative;
}
.tiptap-editor-container .ProseMirror table th {
  font-weight: bold;
}
.tiptap-editor-container .ProseMirror table tr > td:first-child:not([colspan]) {
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror table tr > td:nth-child(2):not([colspan]) {
  text-align: left !important;
  word-break: normal;
  overflow-wrap: break-word;
}
.tiptap-editor-container .ProseMirror table tr > td:nth-child(3):not([colspan]),
.tiptap-editor-container .ProseMirror table tr > td:nth-child(4):not([colspan]),
.tiptap-editor-container .ProseMirror table tr > td:nth-child(5):not([colspan]) {
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror table td[colspan],
.tiptap-editor-container .ProseMirror table th[colspan] {
  width: 100% !important;
  max-width: none !important;
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror .selectedCell:after {
  z-index: 2;
  position: absolute;
  content: "";
  left: 0; right: 0; top: 0; bottom: 0;
  background: rgba(29, 78, 216, 0.4);
  pointer-events: none;
}
.tiptap-editor-container .ProseMirror.resize-cursor {
  cursor: col-resize;
}
.tiptap-editor-container .ProseMirror .column-resize-handle {
  position: absolute;
  right: -2px;
  top: 0;
  bottom: -2px;
  width: 5px;
  background-color: rgba(29, 78, 216, 0.5);
  cursor: col-resize;
  pointer-events: auto;
  z-index: 20;
}
`;

/* ── Field component ── */
const Field = ({ label, children }) => (
  <div>
    <label style={{ display: 'block', fontSize: '12px', fontWeight: 600, color: 'var(--text-secondary)', marginBottom: '6px', fontFamily: "var(--font-body)" }}>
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
  fontFamily: "var(--font-body)",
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

/* ── AI Orb loading animation ── */
const AuroraOrb = ({ part }) => (
  <div style={{
    position: 'absolute', inset: 0, zIndex: 10,
    background: 'rgba(248,243,241,0.88)',
    backdropFilter: 'blur(8px)',
    display: 'flex', flexDirection: 'column',
    alignItems: 'center', justifyContent: 'center',
    borderRadius: '14px', gap: '24px',
  }}>
    {/* Orb */}
    <div style={{ position: 'relative', width: 120, height: 120, animation: 'float-pulse 2.5s ease-in-out infinite' }}>
      {/* Outer ring 2 */}
      <div style={{
        position: 'absolute', inset: -20, borderRadius: '50%',
        border: '1px solid rgba(29,78,216,0.25)',
        animation: 'aurora-ring-2 4s linear infinite',
      }}/>
      {/* Outer ring 1 */}
      <div style={{
        position: 'absolute', inset: -10, borderRadius: '50%',
        border: '1px solid rgba(29,78,216,0.35)',
        animation: 'aurora-ring-1 3s linear infinite',
      }}/>
      {/* Main orb */}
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

    <div style={{ textAlign: 'center' }}>
      <div style={{
        fontFamily: "'Space Grotesk', sans-serif", fontSize: '18px', fontWeight: 700,
        color: '#0B1324', marginBottom: '8px',
      }}>
        AI crafting Part {part} questions
      </div>
      <div style={{ fontFamily: "'Inter', sans-serif", fontSize: '13px', color: '#526079' }}>
        Analysing syllabus and generating questions…
      </div>
    </div>
  </div>
);

/* ── TipTap Toolbar (seamless inside floating pill/card) ── */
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

/* ─────────────────────────────────────────────────────────────
   MAIN COMPONENT
   ───────────────────────────────────────────────────────────── */
const ExamWizard = ({ currentUser }) => {
  const toast = useToast();
  const [wizardStep, setWizardStep] = useState(1); // 1: Configure, 2: Generate, 3: Edit
  const [savedExamId, setSavedExamId] = useState(null);
  const [savingStatus, setSavingStatus] = useState(null);

  const resolvedTeacherId = (() => {
    if (currentUser?.id) return currentUser.id;
    try {
      const stored = JSON.parse(localStorage.getItem('user') || '{}');
      return stored?.id || 1;
    } catch {
      return 1;
    }
  })();

  const [config, setConfig] = useState({
    subject: '', examType: 'CAT-1', pattern: 1,
    teacherId: resolvedTeacherId, courseId: '',
    date: '', department: '', yearSem: '',
    maxMarks: '100', duration: '3 Hours',
    degreeExamTitle: 'B.E. / B.Tech. DEGREE EXAMINATIONS',
  });

  const [settings, setSettings]             = useState(null);
  const [courses, setCourses]               = useState([]);
  const [filteredCourses, setFilteredCourses] = useState([]);
  const [showDropdown, setShowDropdown]     = useState(false);
  const [departments, setDepartments]       = useState([]);
  const [showDeptDropdown, setShowDeptDropdown] = useState(false);
  const [partAHtml, setPartAHtml]           = useState('');
  const [partBHtml, setPartBHtml]           = useState('');
  const [partCHtml, setPartCHtml]           = useState('');
  const [generatingPart, setGeneratingPart] = useState(null);

  const wrapperRef   = useRef(null);
  const deptWrapperRef = useRef(null);

  // Initialize TipTap
  const editor = useEditor({
    extensions: [
      StarterKit,
      TextAlign.configure({ types: ['heading', 'paragraph'] }),
      TextStyle,
      Color,
      Table.configure({ resizable: true }),
      TableRow,
      TableHeader,
      TableCell,
    ],
    content: '',
  });

  useEffect(() => {
    fetch('http://localhost:8080/api/settings').then(r => r.json()).then(setSettings).catch(console.error);
    fetch('http://localhost:8080/api/courses/all').then(r => r.json()).then(setCourses).catch(console.error);
    fetch('http://localhost:8080/api/department/all').then(r => r.json()).then(setDepartments).catch(console.error);
  }, []);

  useEffect(() => {
    const handler = e => {
      if (wrapperRef.current && !wrapperRef.current.contains(e.target)) setShowDropdown(false);
      if (deptWrapperRef.current && !deptWrapperRef.current.contains(e.target)) setShowDeptDropdown(false);
    };
    document.addEventListener('mousedown', handler);
    return () => document.removeEventListener('mousedown', handler);
  }, []);

  const handleConfigChange = e => setConfig({ ...config, [e.target.name]: e.target.value });

  const handleSubjectChange = e => {
    const val = e.target.value;
    setConfig({ ...config, subject: val });
    if (!val.trim()) { setFilteredCourses([]); setShowDropdown(false); return; }
    const filtered = courses.filter(c =>
      (c.courseId && c.courseId.toLowerCase().includes(val.toLowerCase())) ||
      (c.courseName && c.courseName.toLowerCase().includes(val.toLowerCase()))
    );
    setFilteredCourses(filtered);
    setShowDropdown(true);
  };

  const handleSelectCourse = course => {
    setConfig({ ...config, subject: `${course.courseId} ${course.courseName}`, courseId: course.courseId });
    setShowDropdown(false);
  };

  const getShortName = name => {
    const map = {
      'Computer Science and Engineering': 'CSE', 'Electrical and Electronics Engineering': 'EEE',
      'Electronics and Communication Engineering': 'ECE', 'Information Technology': 'IT',
      'Artificial Intelligence and Data Science': 'AIDS', 'Mechanical Engineering': 'MECH', 'Civil Engineering': 'CIVIL',
    };
    if (map[name]) return map[name];
    return name.split(' ').filter(w => !['and','of','the','for'].includes(w.toLowerCase())).map(w => w[0].toUpperCase()).join('');
  };

  const handleDeptToggle = dept => {
    if (dept === 'Common to All') { setConfig({ ...config, department: 'Common to All' }); return; }
    const sn = getShortName(dept.departmentName);
    let cur = config.department.split(', ').filter(Boolean);
    if (cur.includes('Common to All')) cur = [];
    if (cur.includes(sn)) cur = cur.filter(d => d !== sn); else cur.push(sn);
    setConfig({ ...config, department: cur.join(', ') });
  };

  const isDeptSelected = sn => config.department.split(', ').filter(Boolean).includes(sn);

  const generateQPCode = cfg => {
    let code = cfg.examType === 'CAT-1' ? 'C1' : cfg.examType === 'CAT-2' ? 'C2' : cfg.examType === 'END_SEM' ? 'ES' : 'XX';
    if (cfg.department) { code += cfg.department.includes('Common to All') ? 'CM' : cfg.department.split(',')[0].trim().substring(0,2).toUpperCase(); } else code += 'XX';
    if (cfg.date) { const p = cfg.date.split('-'); code += p.length === 3 ? p[2] : 'XX'; } else code += 'XX';
    return code.replace(/[^A-Z0-9]/gi, '').toUpperCase();
  };

  const formatDate = d => { if (!d) return ''; const p = d.split('-'); return p.length === 3 ? `${p[2]}-${p[1]}-${p[0]}` : d; };

  const buildHeaderHtml = (st, cfg) => {
    const instName = st?.institutionName || 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)';
    const affText = st?.affiliationText || '(Approved by AICTE, New Delhi | Affiliated to Anna University)';
    const rollNoBoxes = Math.max(1, Math.min(15, parseInt(st?.rollNoBoxes, 10) || 13));
    const qpCodeBoxes = Math.max(1, Math.min(7, parseInt(st?.qpCodeBoxes, 10) || 5));
    const qpCode = generateQPCode(cfg);
    const fmtDate = formatDate(cfg.date);
    const degreeTitleHtml = cfg.degreeExamTitle && cfg.degreeExamTitle.trim() ? `
      <div style="margin-top: 5px; font-size: 13px; font-weight: bold; font-family: 'Times New Roman', serif;">${cfg.degreeExamTitle.trim()}</div>` : '';
    const logoHtml = st?.logoUrl ? `
      <div style="position: absolute; left: 0; top: 50%; transform: translateY(-50%); width: 80px; height: 80px; display: flex; align-items: center; justify-content: center;">
        <img src="${st.logoUrl}" alt="Logo" style="width: 80px; height: 80px; object-fit: contain;" />
      </div>` : '';
    const rollBoxWidth = rollNoBoxes > 12 ? '13px' : '15px';
    const qpBoxWidth = qpCodeBoxes > 5 ? '13px' : '15px';

    return `
      <div style="border: 1.5px solid black; padding: 24px 28px; background: white; color: black; margin-bottom: 20px; font-family: 'Times New Roman', serif; box-sizing: border-box;">
        
        <!-- Header Top: Flexbox with Absolute Left Logo and Centered Text -->
        <div style="position: relative; display: flex; align-items: center; justify-content: center; min-height: 85px; margin-bottom: 14px; border-bottom: 1.5px solid black; padding-bottom: 12px;">
          ${logoHtml}
          <div style="text-align: center; width: 100%; padding-left: ${st?.logoUrl ? '90px' : '0'}; padding-right: ${st?.logoUrl ? '90px' : '0'}; box-sizing: border-box;">
            <h1 style="font-size: 16px; font-weight: bold; margin: 0 0 4px 0; text-transform: uppercase; letter-spacing: 0.02em;">${instName}</h1>
            <p style="font-size: 12px; margin: 2px 0 0 0; font-style: italic;">${affText}</p>
            ${degreeTitleHtml}
          </div>
        </div>

        <!-- Strict 2-column Grid Metadata Boxes (Clean Alignment, non-overflowing) -->
        <div style="display: grid; grid-template-columns: minmax(0, 1.08fr) minmax(0, 0.92fr); gap: 18px; font-size: 11.5px; font-weight: bold; color: black; margin-bottom: 12px;">
          <!-- Left Column -->
          <div style="display: flex; flex-direction: column; gap: 9px; min-width: 0;">
            <div style="display: flex; align-items: center; gap: 6px; min-width: 0; height: 24px;">
              <span style="white-space: nowrap; flex-shrink: 0; width: 108px;">REGISTER No. :</span>
              <div style="display: flex; gap: 2px; flex: 1; min-width: 0; justify-content: flex-end; overflow: hidden;">
                ${Array(rollNoBoxes).fill(`<div style="flex: 0 1 ${rollBoxWidth}; min-width: 10px; max-width: ${rollBoxWidth}; height: 22px; border: 1px solid black; box-sizing: border-box;"></div>`).join('')}
              </div>
            </div>
            <div style="display: flex; align-items: center; gap: 6px; min-width: 0; height: 24px;">
              <span style="white-space: nowrap; flex-shrink: 0; width: 108px;">ACADEMIC YEAR :</span>
              <div style="flex: 1; min-width: 0; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">2024–2025</div>
            </div>
            <div style="display: flex; align-items: center; gap: 6px; min-width: 0; height: 24px;">
              <span style="white-space: nowrap; flex-shrink: 0; width: 108px;">EXAM TYPE :</span>
              <div style="flex: 1; min-width: 0; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.examType || ''}</div>
            </div>
            <div style="display: flex; align-items: center; gap: 6px; min-width: 0; height: 24px;">
              <span style="white-space: nowrap; flex-shrink: 0; width: 108px;">DEPARTMENT :</span>
              <div style="flex: 1; min-width: 0; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.department || ''}</div>
            </div>
            <div style="display: flex; align-items: center; gap: 6px; min-width: 0; height: 24px;">
              <span style="white-space: nowrap; flex-shrink: 0; width: 108px;">DATE :</span>
              <div style="flex: 1; min-width: 0; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${fmtDate || ''}</div>
            </div>
          </div>

          <!-- Right Column -->
          <div style="display: flex; flex-direction: column; gap: 9px; min-width: 0;">
            <div style="display: flex; align-items: center; gap: 6px; min-width: 0; height: 24px;">
              <span style="white-space: nowrap; flex-shrink: 0;">QUESTION PAPER CODE :</span>
              <div style="display: flex; gap: 2px; flex: 1; min-width: 0; justify-content: flex-end; overflow: hidden;">
                ${Array(qpCodeBoxes).fill(`<div style="flex: 0 1 ${qpBoxWidth}; min-width: 11px; max-width: ${qpBoxWidth}; height: 22px; border: 1px solid black; box-sizing: border-box;"></div>`).join('')}
              </div>
            </div>
            <div style="display: flex; align-items: center; gap: 6px; min-width: 0; height: 24px;">
              <span style="white-space: nowrap; flex-shrink: 0; width: 102px;">YEAR / SEM :</span>
              <div style="flex: 1; min-width: 0; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.yearSem || ''}</div>
            </div>
            <div style="display: flex; align-items: center; gap: 6px; min-width: 0; height: 24px;">
              <span style="white-space: nowrap; flex-shrink: 0; width: 102px;">MAX MARKS :</span>
              <div style="flex: 1; min-width: 0; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.maxMarks || ''}</div>
            </div>
            <div style="display: flex; align-items: center; gap: 6px; min-width: 0; height: 24px;">
              <span style="white-space: nowrap; flex-shrink: 0; width: 102px;">DURATION :</span>
              <div style="flex: 1; min-width: 0; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.duration || ''}</div>
            </div>
          </div>
        </div>

        <!-- Subject Code & Name -->
        <div style="border-top: 1px solid black; padding-top: 8px; display: flex; align-items: center; gap: 10px; font-family: 'Times New Roman', serif; font-size: 11.5px; font-weight: bold; color: black;">
          <span style="white-space: nowrap;">SUBJECT CODE &amp; NAME :</span>
          <div style="flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; padding: 2px 8px; line-height: 18px;">${cfg.subject || ''}</div>
        </div>
      </div>`;
  };

  const updateEditorContent = (a, b, c) => {
    const headerHtml = buildHeaderHtml(settings, config);
    
    const cleanRows = h => {
        if (!h) return '';
        let cleaned = h.replace(/<table[^>]*>[\s\S]*?<tbody>/gi, ''); 
        cleaned = cleaned.replace(/<\/tbody>[\s\S]*?<\/table>/gi, '');
        cleaned = cleaned.replace(/<table[^>]*>/gi, '').replace(/<\/table>/gi, '');
        cleaned = cleaned.replace(/<tr>[\s\S]*?<th[\s\S]*?<\/tr>/gi, ''); 
        cleaned = cleaned.replace(/<tr>[\s\S]*?<td[^>]*>PART A[\s\S]*?<\/td>[\s\S]*?<\/tr>/gi, '');
        cleaned = cleaned.replace(/<tr>[\s\S]*?<td[^>]*>PART B[\s\S]*?<\/td>[\s\S]*?<\/tr>/gi, '');
        cleaned = cleaned.replace(/<tr>[\s\S]*?<td[^>]*>PART C[\s\S]*?<\/td>[\s\S]*?<\/tr>/gi, '');
        return cleaned;
    };

    let t = `<table border="1" cellpadding="5" cellspacing="0" style="width:100%;border-collapse:collapse;font-family:'Times New Roman',Times,serif;"><tbody>`;
    
    t += `
      <tr>
        <th data-colwidth="56" style="text-align: center;">Q.No</th>
        <th data-colwidth="640" style="text-align: left;">Questions</th>
        <th data-colwidth="72" style="text-align: center;">CO</th>
        <th data-colwidth="78" style="text-align: center;">K1 - K6</th>
        <th data-colwidth="68" style="text-align: center;">Marks</th>
      </tr>
    `;

    if (a || (!a && !b && !c)) {
        t += `<tr><td colspan="5" style="text-align: center; font-weight: bold; background: #f9f9f9;">PART A (10 x 2 = 20 Marks)</td></tr>`;
        t += cleanRows(a);
    }
    
    if (b) {
        const pTotal = config.pattern.toString() === '1' ? '16 = 80' : '13 = 65';
        t += `<tr><td colspan="5" style="text-align: center; font-weight: bold; background: #f9f9f9;">PART B (5 x ${pTotal} Marks)</td></tr>`;
        t += cleanRows(b);
    }

    if (c && config.pattern.toString() === '2') {
        t += `<tr><td colspan="5" style="text-align: center; font-weight: bold; background: #f9f9f9;">PART C (1 x 15 = 15 Marks)</td></tr>`;
        t += cleanRows(c);
    }

    t += '</tbody></table>';
    if (editor) editor.commands.setContent(t);
  };

  const handleGeneratePart = async part => {
    setGeneratingPart(part);
    try {
      const res = await fetch('http://localhost:8080/api/exam/generate', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          examType: config.examType,
          units: '',
          subject: config.subject,
          courseId: config.courseId || '',
          pattern: parseInt(config.pattern),
          part,
        }),
      });
      const aiHtml = await res.text();
      let nA = partAHtml, nB = partBHtml, nC = partCHtml;
      if (part === 'A') { nA = aiHtml; setPartAHtml(aiHtml); }
      if (part === 'B') { nB = aiHtml; setPartBHtml(aiHtml); }
      if (part === 'C') { nC = aiHtml; setPartCHtml(aiHtml); }
      updateEditorContent(nA, nB, nC);
    } catch (err) {
      console.error(err); alert(`Failed to generate Part ${part}.`);
    } finally {
      setGeneratingPart(null);
    }
  };

  const buildFullPaperHtml = () => {
    if (!editor) return '';
    return buildHeaderHtml(settings, config) + editor.getHTML();
  };

  const handleDownloadPdf = () => {
    const content = buildFullPaperHtml();
    if (!content) {
      toast?.('Nothing to export yet.', 'error');
      return;
    }
    const title = `${config.examType || 'Exam'} - ${config.subject || 'Question Paper'}`;
    const opened = downloadExamPdf(content, title);
    if (!opened) {
      toast?.('Pop-up blocked. Please allow pop-ups to download the PDF.', 'error');
    }
  };

  const handleSave = async (status) => {
    if (!editor) return;
    const content = buildFullPaperHtml();
    const title = `${config.examType} - ${config.subject || 'Untitled Subject'}`;
    setSavingStatus(status);
    try {
      const res = await fetch('http://localhost:8080/api/exams/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          examId: savedExamId,
          teacherId: resolvedTeacherId,
          courseId: config.courseId || '',
          htmlContent: content,
          title,
          status,
        }),
      });
      if (!res.ok) {
        const errData = await res.json().catch(() => ({}));
        throw new Error(errData.error || 'Failed to save exam.');
      }
      const saved = await res.json();
      if (saved?.id) setSavedExamId(saved.id);

      if (status === 'DRAFT') {
        toast?.('Draft saved! You can continue editing anytime.', 'success');
      } else {
        toast?.('Exam completed and saved!', 'success');
        const opened = downloadExamPdf(content, title);
        if (!opened) {
          toast?.('Exam saved. Allow pop-ups to open the PDF download.', 'info');
        }
      }
    } catch (err) {
      console.error(err);
      toast?.(err.message || 'Error saving exam.', 'error');
    } finally {
      setSavingStatus(null);
    }
  };

  const partsList = ['A', 'B', ...(config.pattern.toString() === '2' ? ['C'] : [])];
  const stepsMeta = [
    { id: 1, label: 'Configure', desc: 'Metadata & pattern' },
    { id: 2, label: 'Generate',  desc: 'Draft Parts A, B' + (config.pattern.toString() === '2' ? ' & C' : '') },
    { id: 3, label: 'Edit',      desc: 'Full-width paper' },
  ];

  return (
    <>
      <style>{STYLES}</style>

      <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', width: '100%' }}>
        {/* ── 3-STEP FLOW HEADER ── */}
        <div style={{ display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', gap: '20px', flexWrap: 'wrap' }}>
          <div>
            <h1 style={{ fontFamily: 'var(--font-serif)', fontSize: 'clamp(28px, 3vw, 36px)', fontWeight: 600, color: 'var(--text)', lineHeight: 1.15, letterSpacing: '-0.025em', margin: 0 }}>
              Exam Generation Wizard
            </h1>
            <div className="page-title-rule" />
            <p style={{ fontSize: '15px', color: 'var(--text-muted)', marginTop: '8px' }}>
              Configure parameters, generate each part, and refine the printable paper. Switching steps preserves all content.
            </p>
          </div>
          {wizardStep === 3 && (
            <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
              <button
                type="button"
                onClick={handleDownloadPdf}
                disabled={generatingPart !== null || savingStatus !== null}
                className="btn btn-secondary"
              >
                Download PDF
              </button>
              <button
                type="button"
                onClick={() => handleSave('DRAFT')}
                disabled={generatingPart !== null || savingStatus !== null}
                className="btn btn-secondary"
              >
                {savingStatus === 'DRAFT' ? 'Saving Draft...' : 'Save as Draft'}
              </button>
              <button
                type="button"
                onClick={() => handleSave('COMPLETED')}
                disabled={generatingPart !== null || savingStatus !== null}
                className="btn btn-success"
              >
                {savingStatus === 'COMPLETED' ? 'Saving...' : 'Complete & Save'}
              </button>
            </div>
          )}
        </div>

        {/* Stepper Bar */}
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: '12px' }} role="tablist" aria-label="Exam wizard steps">
          {stepsMeta.map(s => {
            const active = wizardStep === s.id;
            const done = wizardStep > s.id;
            return (
              <button
                key={s.id}
                type="button"
                role="tab"
                aria-selected={active}
                onClick={() => {
                  if (s.id === 3 && !editor?.getHTML()?.includes('<table')) {
                    updateEditorContent(partAHtml, partBHtml, partCHtml);
                  }
                  setWizardStep(s.id);
                }}
                style={{
                  padding: '14px 18px',
                  borderRadius: '16px',
                  border: `1.5px solid ${active ? 'var(--primary)' : 'var(--border)'}`,
                  background: active ? 'var(--tint)' : 'var(--surface)',
                  textAlign: 'left',
                  cursor: 'pointer',
                  display: 'flex',
                  alignItems: 'center',
                  gap: '12px',
                  transition: 'all 160ms ease',
                }}
              >
                <div style={{
                  width: 30,
                  height: 30,
                  borderRadius: '9999px',
                  background: active ? 'var(--primary)' : done ? 'var(--success-surface)' : 'var(--canvas)',
                  color: active ? '#FFFFFF' : done ? 'var(--success)' : 'var(--text-muted)',
                  border: `1px solid ${active ? 'var(--primary)' : done ? 'var(--success-border)' : 'var(--border)'}`,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  fontFamily: 'var(--font-mono)',
                  fontSize: '12px',
                  fontWeight: 700,
                  flexShrink: 0,
                }}>
                  {s.id}
                </div>
                <div style={{ minWidth: 0 }}>
                  <div style={{ fontSize: '14px', fontWeight: 600, color: active ? 'var(--primary)' : 'var(--text)' }}>{s.label}</div>
                  <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>{s.desc}</div>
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
                <Field label="Subject Name / Code">
                  <input
                    type="text" name="subject" value={config.subject}
                    onChange={handleSubjectChange}
                    onFocus={() => { if (config.subject.trim() && filteredCourses.length > 0) setShowDropdown(true); }}
                    placeholder="e.g. CS8492 Database Management Systems"
                    style={inputStyle}
                  />
                </Field>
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
                        onMouseEnter={e => { e.currentTarget.style.background = 'var(--tint)'; }}
                        onMouseLeave={e => { e.currentTarget.style.background = 'transparent'; }}
                      >
                        <span style={{ fontWeight: 700, color: 'var(--primary)', fontFamily: 'var(--font-mono)', marginRight: 8 }}>{c.courseId}</span>
                        {c.courseName}
                      </li>
                    ))}
                  </ul>
                )}
              </div>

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

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '16px' }}>
                <Field label="Exam Type">
                  <select name="examType" value={config.examType} onChange={handleConfigChange} style={selectStyle}>
                    <option value="CAT-1">CAT-1</option>
                    <option value="CAT-2">CAT-2</option>
                    <option value="END_SEM">End Semester</option>
                  </select>
                </Field>
                <Field label="Blueprint Pattern">
                  <select name="pattern" value={config.pattern} onChange={handleConfigChange} style={selectStyle}>
                    <option value="1">Pattern 1 — Part B: 16 marks</option>
                    <option value="2">Pattern 2 — Part B: 13 + Part C: 15</option>
                  </select>
                </Field>
              </div>

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '16px' }}>
                <div ref={deptWrapperRef} style={{ position: 'relative' }}>
                  <Field label="Department">
                    <div onClick={() => setShowDeptDropdown(!showDeptDropdown)} style={{
                      ...inputStyle, cursor: 'pointer', minHeight: '44px', display: 'flex', alignItems: 'center', color: config.department ? 'var(--text)' : 'var(--text-muted)'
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
                        {departments.map(d => {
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

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: '16px' }}>
                <Field label="Date">
                  <input type="date" name="date" value={config.date} onChange={handleConfigChange} style={inputStyle} />
                </Field>
                <Field label="Max Marks">
                  <input type="text" name="maxMarks" value={config.maxMarks} onChange={handleConfigChange} style={inputStyle} />
                </Field>
                <Field label="Duration">
                  <input type="text" name="duration" value={config.duration} onChange={handleConfigChange} style={inputStyle} />
                </Field>
              </div>

              <div style={{ display: 'flex', justifyContent: 'flex-end', paddingTop: '8px' }}>
                <button
                  id="btn-proceed-to-generation"
                  type="button"
                  className="btn btn-primary btn-lg"
                  onClick={() => setWizardStep(2)}
                >
                  Continue to Generate →
                </button>
              </div>
            </div>
          </div>
        )}

        {/* ── STEP 2: GENERATE ── */}
        {wizardStep === 2 && (
          <div className="card nx-fade-in" style={{ padding: '32px', maxWidth: '920px', width: '100%', margin: '0 auto', position: 'relative', display: 'flex', flexDirection: 'column', gap: '24px' }}>
            {generatingPart !== null && <AuroraOrb part={generatingPart} />}

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px', flexWrap: 'wrap', paddingBottom: '16px', borderBottom: '1px solid var(--border)' }}>
              <div>
                <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', margin: 0 }}>
                  Generate Question Paper Parts
                </h2>
                <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginTop: '4px' }}>
                  {config.subject || 'Untitled Subject'} · {config.examType} · Pattern {config.pattern}
                </p>
              </div>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setWizardStep(1)}>
                ← Edit Config
              </button>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '16px' }}>
              {partsList.map(part => {
                const content = part === 'A' ? partAHtml : part === 'B' ? partBHtml : partCHtml;
                const ready = Boolean(content && content.trim());
                return (
                  <div key={part} style={{
                    padding: '22px',
                    borderRadius: '18px',
                    border: `1px solid ${ready ? 'var(--success-border)' : 'var(--border)'}`,
                    background: ready ? 'var(--success-surface)' : 'var(--canvas)',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '14px',
                  }}>
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                      <span style={{ fontFamily: 'var(--font-serif)', fontSize: '20px', fontWeight: 600, color: 'var(--text)' }}>
                        Part {part}
                      </span>
                      <span className={ready ? 'badge badge-green' : 'badge badge-gray'}>
                        {ready ? 'Generated' : 'Pending'}
                      </span>
                    </div>
                    <p style={{ fontSize: '13px', color: 'var(--text-muted)', lineHeight: 1.5, margin: 0 }}>
                      {part === 'A' ? 'Short-answer questions mapped to COs and Bloom levels.' :
                       part === 'B' ? 'Either-or analytical questions across syllabus units.' :
                       'Higher-order case/design question for Pattern 2.'}
                    </p>
                    <button
                      type="button"
                      onClick={() => handleGeneratePart(part)}
                      disabled={generatingPart !== null}
                      className="btn btn-primary btn-sm"
                      style={{ marginTop: 'auto' }}
                    >
                      {ready ? `Regenerate Part ${part}` : `Generate Part ${part}`}
                    </button>
                  </div>
                );
              })}
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', paddingTop: '8px', flexWrap: 'wrap', gap: '12px' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setWizardStep(1)}>
                ← Back to Configure
              </button>
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => {
                  updateEditorContent(partAHtml, partBHtml, partCHtml);
                  setWizardStep(3);
                }}
              >
                Open Full-Width Editor →
              </button>
            </div>
          </div>
        )}

        {/* ── STEP 3: FULL-WIDTH EDIT WITH FLOATING TABLE TOOLBAR ── */}
        {wizardStep === 3 && (
          <div className="nx-fade-in" style={{ display: 'flex', flexDirection: 'column', gap: '16px', width: '100%', position: 'relative' }}>
            {generatingPart !== null && <AuroraOrb part={generatingPart} />}

            {/* Floating toolbar card above the full-width paper */}
            <div style={{
              position: 'sticky',
              top: '92px',
              zIndex: 30,
              display: 'flex',
              justifyContent: 'center',
              pointerEvents: 'none',
            }}>
              <div style={{
                pointerEvents: 'auto',
                background: 'rgba(255, 255, 255, 0.96)',
                backdropFilter: 'blur(12px)',
                border: '1px solid var(--border-strong)',
                borderRadius: '18px',
                boxShadow: 'var(--shadow-3)',
                padding: '10px 14px',
                display: 'flex',
                alignItems: 'center',
                gap: '10px',
                flexWrap: 'wrap',
                maxWidth: '100%',
              }}>
                <button type="button" className="btn btn-secondary btn-sm" onClick={() => setWizardStep(2)}>
                  ← Generate
                </button>
                <div style={{ width: '1px', height: '20px', background: 'var(--border)' }} />
                <MenuBar editor={editor} />
              </div>
            </div>

            {/* Full-width printable white sheet on tinted desk */}
            <div style={{
              background: 'var(--tint)',
              border: '1px solid var(--border)',
              borderRadius: '24px',
              padding: '28px 20px',
            }}>
              <div style={{
                maxWidth: '980px',
                width: '100%',
                margin: '0 auto',
                background: '#FFFFFF',
                color: '#000000',
                border: '1px solid #E5E7EB',
                boxShadow: '0 8px 30px rgba(11, 19, 36, 0.10)',
                padding: '32px',
                minHeight: '600px',
              }}>
                {/* Exact College Header (rendered outside TipTap so boxes/borders are preserved) */}
                <div dangerouslySetInnerHTML={{ __html: buildHeaderHtml(settings, config) }} />
                <div className="tiptap-editor-container">
                  <EditorContent editor={editor} />
                </div>
              </div>
            </div>
          </div>
        )}
      </div>
    </>
  );
};

export default ExamWizard;
