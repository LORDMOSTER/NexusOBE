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

/* ── Aurora spin keyframes & TipTap styles injected once ── */
const STYLES = `
@keyframes aurora-spin { to { transform: rotate(360deg); } }
@keyframes aurora-orb-glow {
  0%   { box-shadow: 0 0 40px rgba(59,130,246,0.6), 0 0 80px rgba(59,130,246,0.3), inset 0 0 20px rgba(59,130,246,0.2); }
  33%  { box-shadow: 0 0 50px rgba(139,92,246,0.7), 0 0 90px rgba(139,92,246,0.3), inset 0 0 20px rgba(139,92,246,0.2); }
  66%  { box-shadow: 0 0 45px rgba(6,182,212,0.6), 0 0 80px rgba(6,182,212,0.3), inset 0 0 20px rgba(6,182,212,0.2); }
  100% { box-shadow: 0 0 40px rgba(59,130,246,0.6), 0 0 80px rgba(59,130,246,0.3), inset 0 0 20px rgba(59,130,246,0.2); }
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
  table-layout: fixed !important;
  width: 100% !important;
  margin: 0;
  overflow: hidden;
}
.tiptap-editor-container .ProseMirror table colgroup col:nth-child(1),
.tiptap-editor-container .ProseMirror table th:nth-child(1) {
  width: 8% !important;
  max-width: 8% !important;
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror table colgroup col:nth-child(2),
.tiptap-editor-container .ProseMirror table th:nth-child(2) {
  width: 62% !important;
  max-width: 62% !important;
  text-align: left !important;
  word-break: normal;
  overflow-wrap: break-word;
}
.tiptap-editor-container .ProseMirror table colgroup col:nth-child(3),
.tiptap-editor-container .ProseMirror table th:nth-child(3) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror table colgroup col:nth-child(4),
.tiptap-editor-container .ProseMirror table th:nth-child(4) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror table colgroup col:nth-child(5),
.tiptap-editor-container .ProseMirror table th:nth-child(5) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
}

.tiptap-editor-container .ProseMirror table td,
.tiptap-editor-container .ProseMirror table th {
  min-width: 1em;
  border: 1px solid black;
  padding: 4px 6px;
  vertical-align: top;
  box-sizing: border-box;
  position: relative;
}
.tiptap-editor-container .ProseMirror table th {
  font-weight: bold;
}
.tiptap-editor-container .ProseMirror table tr > td:first-child:not([colspan]) {
  width: 8% !important;
  max-width: 8% !important;
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror table tr > td:nth-child(2):not([colspan]) {
  width: 62% !important;
  max-width: 62% !important;
  text-align: left !important;
  word-break: normal;
  overflow-wrap: break-word;
}
.tiptap-editor-container .ProseMirror table tr > td:nth-child(3):not([colspan]) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror table tr > td:nth-child(4):not([colspan]) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
}
.tiptap-editor-container .ProseMirror table tr > td:nth-child(5):not([colspan]) {
  width: 10% !important;
  max-width: 10% !important;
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
  background: rgba(200, 200, 255, 0.4);
  pointer-events: none;
}
.tiptap-editor-container .ProseMirror .column-resize-handle {
  position: absolute;
  right: -2px;
  top: 0;
  bottom: -2px;
  width: 4px;
  background-color: #adf;
  pointer-events: none;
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
    background: 'rgba(232,237,243,0.88)',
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
        border: '1px solid rgba(139,92,246,0.25)',
        animation: 'aurora-ring-2 4s linear infinite',
      }}/>
      {/* Outer ring 1 */}
      <div style={{
        position: 'absolute', inset: -10, borderRadius: '50%',
        border: '1px solid rgba(59,130,246,0.35)',
        animation: 'aurora-ring-1 3s linear infinite',
      }}/>
      {/* Main orb */}
      <div style={{
        position: 'absolute', inset: 0, borderRadius: '50%',
        background: 'conic-gradient(from 0deg, #3B82F6, #8B5CF6, #06B6D4, #3B82F6)',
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
                <stop offset="0%" stopColor="#3B82F6"/>
                <stop offset="100%" stopColor="#8B5CF6"/>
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
        color: '#0F172A', marginBottom: '8px',
      }}>
        AI crafting Part {part} questions
      </div>
      <div style={{ fontFamily: "'Inter', sans-serif", fontSize: '13px', color: '#64748B' }}>
        Analysing syllabus and generating questions…
      </div>
    </div>
  </div>
);

/* ── TipTap Toolbar ── */
const MenuBar = ({ editor }) => {
  if (!editor) return null;

  return (
    <div style={{ padding: '8px 16px', borderBottom: '1px solid #E2E8F0', display: 'flex', gap: '8px', flexWrap: 'wrap', background: '#F8FAFC' }}>
      <button onClick={() => editor.chain().focus().toggleBold().run()} disabled={!editor.can().chain().focus().toggleBold().run()} className={`neo-button ${editor.isActive('bold') ? 'active' : ''}`}>Bold</button>
      <button onClick={() => editor.chain().focus().toggleItalic().run()} disabled={!editor.can().chain().focus().toggleItalic().run()} className={`neo-button ${editor.isActive('italic') ? 'active' : ''}`}>Italic</button>
      <button onClick={() => editor.chain().focus().setTextAlign('left').run()} className={`neo-button ${editor.isActive({ textAlign: 'left' }) ? 'active' : ''}`}>Left</button>
      <button onClick={() => editor.chain().focus().setTextAlign('center').run()} className={`neo-button ${editor.isActive({ textAlign: 'center' }) ? 'active' : ''}`}>Center</button>
      <button onClick={() => editor.chain().focus().setTextAlign('right').run()} className={`neo-button ${editor.isActive({ textAlign: 'right' }) ? 'active' : ''}`}>Right</button>
      
      <div style={{ width: '1px', background: '#E2E8F0', margin: '0 4px' }}></div>
      
      <button onClick={() => editor.chain().focus().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run()} className="neo-button">Insert Table</button>
      <button onClick={() => editor.chain().focus().addColumnBefore().run()} disabled={!editor.can().addColumnBefore()} className="neo-button">Add Col Before</button>
      <button onClick={() => editor.chain().focus().addColumnAfter().run()} disabled={!editor.can().addColumnAfter()} className="neo-button">Add Col After</button>
      <button onClick={() => editor.chain().focus().deleteColumn().run()} disabled={!editor.can().deleteColumn()} className="neo-button">Delete Col</button>
      <button onClick={() => editor.chain().focus().addRowBefore().run()} disabled={!editor.can().addRowBefore()} className="neo-button">Add Row Before</button>
      <button onClick={() => editor.chain().focus().addRowAfter().run()} disabled={!editor.can().addRowAfter()} className="neo-button">Add Row After</button>
      <button onClick={() => editor.chain().focus().deleteRow().run()} disabled={!editor.can().deleteRow()} className="neo-button">Delete Row</button>
      <button onClick={() => editor.chain().focus().deleteTable().run()} disabled={!editor.can().deleteTable()} className="neo-button">Delete Table</button>
    </div>
  );
};

/* ─────────────────────────────────────────────────────────────
   MAIN COMPONENT
   ───────────────────────────────────────────────────────────── */
const ExamWizard = () => {
  const [isSessionActive, setIsSessionActive] = useState(false);

  const [config, setConfig] = useState({
    subject: '', examType: 'CAT-1', pattern: 1,
    teacherId: 1, courseId: 101,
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

        <!-- Strict 2-column Grid Metadata Boxes (Clean Alignment) -->
        <div style="display: grid; grid-template-columns: 1.12fr 0.88fr; gap: 1.25rem; font-size: 11.5px; font-weight: bold; color: black; margin-bottom: 12px;">
          <!-- Left Column -->
          <div style="display: flex; flex-direction: column; gap: 0.6rem;">
            <div style="display: flex; align-items: center; justify-content: space-between; height: 24px;">
              <span style="white-space: nowrap; margin-right: 6px; min-width: 105px;">REGISTER No. :</span>
              <div style="display: flex; gap: 2px; margin-left: auto;">
                ${Array(rollNoBoxes).fill(`<div style="width: ${rollBoxWidth}; height: 22px; border: 1px solid black; box-sizing: border-box;"></div>`).join('')}
              </div>
            </div>
            <div style="display: flex; align-items: center; justify-content: space-between; height: 24px;">
              <span style="white-space: nowrap; margin-right: 6px; min-width: 105px;">ACADEMIC YEAR :</span>
              <div style="flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">2024–2025</div>
            </div>
            <div style="display: flex; align-items: center; justify-content: space-between; height: 24px;">
              <span style="white-space: nowrap; margin-right: 6px; min-width: 105px;">EXAM TYPE :</span>
              <div style="flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.examType || ''}</div>
            </div>
            <div style="display: flex; align-items: center; justify-content: space-between; height: 24px;">
              <span style="white-space: nowrap; margin-right: 6px; min-width: 105px;">DEPARTMENT :</span>
              <div style="flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.department || ''}</div>
            </div>
            <div style="display: flex; align-items: center; justify-content: space-between; height: 24px;">
              <span style="white-space: nowrap; margin-right: 6px; min-width: 105px;">DATE :</span>
              <div style="flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${fmtDate || ''}</div>
            </div>
          </div>

          <!-- Right Column -->
          <div style="display: flex; flex-direction: column; gap: 0.6rem;">
            <div style="display: flex; align-items: center; justify-content: space-between; height: 24px;">
              <span style="white-space: nowrap; margin-right: 6px; min-width: 160px;">QUESTION PAPER CODE :</span>
              <div style="display: flex; gap: 2px; margin-left: auto;">
                ${Array(qpCodeBoxes).fill(`<div style="width: ${qpBoxWidth}; height: 22px; border: 1px solid black; box-sizing: border-box;"></div>`).join('')}
              </div>
            </div>
            <div style="display: flex; align-items: center; justify-content: space-between; height: 24px;">
              <span style="white-space: nowrap; margin-right: 6px; min-width: 160px;">YEAR / SEM :</span>
              <div style="flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.yearSem || ''}</div>
            </div>
            <div style="display: flex; align-items: center; justify-content: space-between; height: 24px;">
              <span style="white-space: nowrap; margin-right: 6px; min-width: 160px;">MAX MARKS :</span>
              <div style="flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.maxMarks || ''}</div>
            </div>
            <div style="display: flex; align-items: center; justify-content: space-between; height: 24px;">
              <span style="white-space: nowrap; margin-right: 6px; min-width: 160px;">DURATION :</span>
              <div style="flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;">${cfg.duration || ''}</div>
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
        <th style="width: 5%; text-align: center;">Q.No</th>
        <th style="width: 65%; text-align: left;">Questions</th>
        <th style="width: 10%; text-align: center;">CO</th>
        <th style="width: 10%; text-align: center;">K1 - K6</th>
        <th style="width: 10%; text-align: center;">Marks</th>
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
    const final = headerHtml + t;
    if (editor) editor.commands.setContent(final);
  };

  const handleGeneratePart = async part => {
    setGeneratingPart(part);
    try {
      const res = await fetch('http://localhost:8080/api/exam/generate', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ examType: config.examType, units: '', subject: config.subject, pattern: parseInt(config.pattern), part }),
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

  const handleSave = async (status) => {
    if (!editor) return;
    const content = editor.getHTML();
    try {
      const res = await fetch('http://localhost:8080/api/exams/add', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ teacherId: config.teacherId, courseId: config.courseId, htmlContent: content, title: `${config.examType} - ${config.subject}`, status }),
      });
      if (res.ok) {
        alert('Exam saved successfully!');
        setIsSessionActive(false); // Close session on successful save
      } else {
        alert('Failed to save exam.');
      }
    } catch (err) { console.error(err); alert('Error saving exam.'); }
  };

  const neoCard = { 
    background: 'var(--surface-card)', 
    border: '1px solid var(--border-subtle)', 
    borderRadius: 'var(--radius-xl)', 
    boxShadow: 'var(--shadow-1)' 
  };

  return (
    <>
      <style>{STYLES}</style>

      {/* ══════════════════════════════════════════
          CONFIGURATION VIEW (Standard Page)
         ══════════════════════════════════════════ */}
      {!isSessionActive && (
        <div style={{ padding: '28px', maxWidth: '960px', margin: '0 auto', display: 'flex', flexDirection: 'column', gap: '28px' }}>
          <div className="stagger-primary">
            <div style={{ display: 'flex', alignItems: 'center', gap: '12px', marginBottom: '8px' }}>
              <div style={{
                width: 40, height: 40, borderRadius: '10px',
                background: 'linear-gradient(135deg, #3B82F6, #8B5CF6)',
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                boxShadow: '0 0 16px rgba(59,130,246,0.30)',
              }}>
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="white" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>
                </svg>
              </div>
              <h1 style={{ fontFamily: "'Space Grotesk', sans-serif", fontSize: '26px', fontWeight: 700, color: '#2D3748', margin: 0 }}>
                Exam Generation Wizard
              </h1>
            </div>
            <p style={{ fontSize: '14px', color: '#718096', fontFamily: "'Inter', sans-serif", marginLeft: '52px' }}>
              Configure your exam parameters and start a generation session.
            </p>
          </div>

          <div className="stagger-secondary" style={{ ...neoCard, padding: '32px' }}>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '22px' }}>
              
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
                    background: 'var(--surface-card)', border: '1px solid var(--border-default)',
                    borderRadius: 'var(--radius-md)', marginTop: '6px', padding: '6px 0',
                    listStyle: 'none', maxHeight: '220px', overflowY: 'auto',
                    boxShadow: 'var(--shadow-3)',
                  }}>
                    {filteredCourses.map((c, i) => (
                      <li key={i}
                        onClick={() => handleSelectCourse(c)}
                        style={{ padding: '10px 16px', cursor: 'pointer', borderBottom: i < filteredCourses.length-1 ? '1px solid var(--border-subtle)' : 'none', fontFamily: "var(--font-body)", fontSize: '13px', color: 'var(--text-primary)' }}
                        onMouseEnter={e => e.currentTarget.style.background = 'var(--neutral-50)'}
                        onMouseLeave={e => e.currentTarget.style.background = 'transparent'}
                      >
                        <span style={{ fontWeight: 700, color: 'var(--primary-600)', fontFamily: "var(--font-mono)", marginRight: 8 }}>{c.courseId}</span>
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

              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '16px' }}>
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

              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '16px' }}>
                <div ref={deptWrapperRef} style={{ position: 'relative' }}>
                  <Field label="Department">
                    <div onClick={() => setShowDeptDropdown(!showDeptDropdown)} style={{
                      ...inputStyle, cursor: 'pointer', minHeight: '44px', display: 'flex', alignItems: 'center', color: config.department ? '#2D3748' : '#A0AEC0'
                    }}>
                      {config.department || 'Select departments…'}
                    </div>
                    {showDeptDropdown && (
                      <div style={{
                        position: 'absolute', top: '100%', left: 0, right: 0, zIndex: 50,
                        background: '#FFFFFF', border: '1px solid #CBD5E1',
                        borderRadius: '12px', marginTop: '6px', padding: '6px 0',
                        maxHeight: '200px', overflowY: 'auto',
                        boxShadow: '0 10px 25px -5px rgba(0,0,0,0.1), 0 8px 10px -6px rgba(0,0,0,0.05)',
                      }}>
                        <label style={{ display: 'flex', alignItems: 'center', padding: '10px 16px', cursor: 'pointer', fontFamily: "var(--font-body, 'Inter', sans-serif)", fontSize: '13px', color: '#0F172A', gap: '10px', borderBottom: '1px solid #F1F5F9' }}>
                          <input type="checkbox" checked={isDeptSelected('Common to All')} onChange={() => handleDeptToggle('Common to All')} style={{ accentColor: '#2563EB' }}/>
                          <strong>Common to All</strong>
                        </label>
                        {departments.map(d => {
                          const sn = getShortName(d.departmentName);
                          return (
                            <label key={d.departmentCode} style={{ display: 'flex', alignItems: 'center', padding: '10px 16px', cursor: 'pointer', fontFamily: "var(--font-body, 'Inter', sans-serif)", fontSize: '13px', color: '#0F172A', gap: '10px', borderBottom: '1px solid #F1F5F9' }}>
                              <input type="checkbox" checked={isDeptSelected(sn)} onChange={() => handleDeptToggle(d)} style={{ accentColor: '#2563EB' }}/>
                              {d.departmentName} <span style={{ color: '#2563EB', fontFamily: "var(--font-mono, 'JetBrains Mono', monospace)", fontSize: '11px', fontWeight: 600 }}>({sn})</span>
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

              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '16px' }}>
                <Field label="Date">
                  <input type="date" name="date" value={config.date} onChange={handleConfigChange} style={{ ...inputStyle, colorScheme: 'dark' }} />
                </Field>
                <Field label="Max Marks">
                  <input type="text" name="maxMarks" value={config.maxMarks} onChange={handleConfigChange} style={inputStyle} />
                </Field>
                <Field label="Duration">
                  <input type="text" name="duration" value={config.duration} onChange={handleConfigChange} style={inputStyle} />
                </Field>
              </div>

              <button
                id="btn-proceed-to-generation"
                className="btn btn-primary btn-lg"
                onClick={() => { setIsSessionActive(true); updateEditorContent('', '', ''); }}
                style={{ alignSelf: 'flex-start', marginTop: '12px' }}
              >
                Start Session
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="5" y1="12" x2="19" y2="12"/><polyline points="12 5 19 12 12 19"/></svg>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ══════════════════════════════════════════
          FULLSCREEN SESSION VIEW
         ══════════════════════════════════════════ */}
      {isSessionActive && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 1000, background: 'var(--surface)', display: 'flex', flexDirection: 'column' }}>
          {/* Header */}
          <header style={{ height: '60px', background: 'var(--surface-card)', borderBottom: '1px solid var(--border-subtle)', display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 24px', boxShadow: 'var(--shadow-1)' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
              <div style={{
                width: 32, height: 32, borderRadius: 'var(--radius-sm)',
                background: 'var(--primary-600)',
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                boxShadow: '0 2px 6px rgba(37,99,235,0.35)',
              }}>
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="white" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
                  <polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>
                </svg>
              </div>
              <h2 style={{ margin: 0, fontFamily: "var(--font-headline)", fontSize: '18px', color: 'var(--text-primary)', fontWeight: 700 }}>
                Exam Generation Session — {config.subject || 'Untitled'}
              </h2>
            </div>
            <button 
              className="btn btn-secondary btn-sm"
              onClick={() => {
                if(window.confirm('Are you sure you want to exit? Unsaved progress will be lost.')) {
                  setIsSessionActive(false);
                }
              }} 
              style={{ color: 'var(--error-text)', borderColor: 'var(--error-border)' }}
            >
              Exit Session
            </button>
          </header>

          {/* Split View */}
          <div style={{ flex: 1, display: 'flex', overflow: 'hidden' }}>
            
            {/* Left: TipTap Editor */}
            <div style={{ flex: 1, display: 'flex', flexDirection: 'column', background: 'var(--surface-card)', margin: '20px', borderRadius: 'var(--radius-xl)', border: '1px solid var(--border-subtle)', boxShadow: 'var(--shadow-1)', overflow: 'hidden' }}>
              <MenuBar editor={editor} />
              <div style={{ flex: 1, overflowY: 'auto', padding: '24px' }} className="tiptap-editor-container">
                 <EditorContent editor={editor} />
              </div>
            </div>

            {/* Right: AI Controls */}
            <div style={{ width: '320px', background: 'var(--surface-card)', borderLeft: '1px solid var(--border-subtle)', padding: '24px', display: 'flex', flexDirection: 'column', gap: '16px', overflowY: 'auto', position: 'relative' }}>
              <h3 style={{ margin: '0 0 8px', fontSize: '16px', fontFamily: "var(--font-headline)", fontWeight: 700, color: 'var(--text-primary)' }}>AI Assistant</h3>
              
              {generatingPart !== null && <AuroraOrb part={generatingPart} />}

              {['A', 'B', ...(config.pattern.toString() === '2' ? ['C'] : [])].map(part => (
                <button 
                  key={part} 
                  onClick={() => handleGeneratePart(part)} 
                  disabled={generatingPart !== null} 
                  className="btn btn-primary" 
                  style={{ width: '100%', padding: '12px' }}
                >
                   Generate Part {part}
                </button>
              ))}

              <div style={{ flex: 1 }} />

              <div style={{ borderTop: '1px solid var(--border-subtle)', paddingTop: '20px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
                 <button onClick={() => handleSave('DRAFT')} disabled={generatingPart !== null} className="btn btn-secondary" style={{ width: '100%', padding: '12px' }}>
                    Save as Draft
                 </button>
                 <button onClick={() => handleSave('COMPLETED')} disabled={generatingPart !== null} className="btn btn-success" style={{ width: '100%', padding: '12px' }}>
                    Complete & Save
                 </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </>
  );
};

export default ExamWizard;
