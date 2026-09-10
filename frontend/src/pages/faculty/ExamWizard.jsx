import React, { useState, useRef, useEffect } from 'react';
import { Editor } from '@tinymce/tinymce-react';

/* ── Aurora spin keyframes injected once ── */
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
`;

/* ── Field component ── */
const Field = ({ label, children }) => (
  <div>
    <label style={{ display: 'block', fontSize: '12px', fontWeight: 500, color: '#718096', marginBottom: '6px', fontFamily: "'Inter', sans-serif" }}>
      {label}
    </label>
    {children}
  </div>
);

/* ── Dark input styles ── */
const inputStyle = {
  width: '100%', padding: '11px 14px',
  border: '1px solid rgba(163,177,198,0.40)',
  borderRadius: '8px', background: '#EEF2F7',
  color: '#2D3748', fontSize: '14px',
  fontFamily: "'Inter', sans-serif",
  outline: 'none', transition: 'all 0.18s ease',
  boxSizing: 'border-box',
};
const selectStyle = {
  ...inputStyle,
  cursor: 'pointer',
  WebkitAppearance: 'none',
  backgroundImage: `url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='14' height='14' viewBox='0 0 24 24' fill='none' stroke='%238896B0' stroke-width='2'%3E%3Cpolyline points='6 9 12 15 18 9'/%3E%3C/svg%3E")`,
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
          background: '#EEF2F7',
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
        color: '#2D3748', marginBottom: '8px',
      }}>
        AI crafting Part {part} questions
      </div>
      <div style={{ fontFamily: "'Inter', sans-serif", fontSize: '13px', color: '#718096' }}>
        Analysing syllabus and generating questions…
      </div>
    </div>
  </div>
);

/* ─────────────────────────────────────────────────────────────
   MAIN COMPONENT
   ───────────────────────────────────────────────────────────── */
const ExamWizard = () => {
  const [step, setStep] = useState(1);
  const [loading, setLoading] = useState(false);

  const [config, setConfig] = useState({
    subject: '', examType: 'CAT-1', pattern: 1,
    teacherId: 1, courseId: 101,
    date: '', department: '', yearSem: '',
    maxMarks: '100', duration: '3 Hours',
  });

  const [settings, setSettings]             = useState(null);
  const [courses, setCourses]               = useState([]);
  const [filteredCourses, setFilteredCourses] = useState([]);
  const [showDropdown, setShowDropdown]     = useState(false);
  const [departments, setDepartments]       = useState([]);
  const [showDeptDropdown, setShowDeptDropdown] = useState(false);
  const [editorContent, setEditorContent]   = useState('');
  const [partAHtml, setPartAHtml]           = useState('');
  const [partBHtml, setPartBHtml]           = useState('');
  const [partCHtml, setPartCHtml]           = useState('');
  const [generatingPart, setGeneratingPart] = useState(null);

  const editorRef    = useRef(null);
  const wrapperRef   = useRef(null);
  const deptWrapperRef = useRef(null);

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
    const instName = st?.institutionName || 'INSTITUTION NAME';
    const affText = st?.affiliationText || 'Affiliation Text';
    const qpCode = generateQPCode(cfg);
    const fmtDate = formatDate(cfg.date);
    return `
      <div style="border: 1px solid black; padding: 2rem; background: white; margin-bottom: 2rem;">
        <div style="text-align: center; margin-bottom: 2rem; font-family: 'Times New Roman', serif;">
          <h1 style="font-size: 1.25rem; font-weight: bold; margin: 0 0 0.5rem 0;">${instName}</h1>
          <p style="font-size: 1rem; margin: 0;">${affText}</p>
        </div>
        <table style="width: 100%; font-family: 'Times New Roman', serif; font-size: 14px; font-weight: bold; border-collapse: separate; border-spacing: 0 10px;">
          <tr><td style="width:15%">REGISTER No. :</td><td style="width:35%"><div style="display:flex;gap:2px">${[...Array(12)].map(()=>'<div style="width:20px;height:24px;border:1px solid black"></div>').join('')}</div></td>
          <td style="width:15%">CODE :</td><td style="width:35%"><div style="display:flex;gap:2px">${qpCode.length>0?qpCode.split('').map(c=>`<div style="width:20px;height:24px;border:1px solid black;display:flex;align-items:center;justify-content:center">${c}</div>`).join(''):''}</div></td></tr>
          <tr><td>ACADEMIC YEAR :</td><td><div style="width:200px;height:24px;border:1px solid black"></div></td><td>YEAR / SEM :</td><td><div style="width:150px;height:24px;border:1px solid black;padding-left:5px">${cfg.yearSem}</div></td></tr>
          <tr><td>EXAM TYPE :</td><td><div style="width:200px;height:24px;border:1px solid black;padding-left:5px">${cfg.examType}</div></td><td>MAX MARKS :</td><td><div style="width:150px;height:24px;border:1px solid black;padding-left:5px">${cfg.maxMarks}</div></td></tr>
          <tr><td>DEPARTMENT :</td><td><div style="width:200px;height:24px;border:1px solid black;padding-left:5px">${cfg.department}</div></td><td>DURATION :</td><td><div style="width:150px;height:24px;border:1px solid black;padding-left:5px">${cfg.duration}</div></td></tr>
          <tr><td>DATE :</td><td><div style="width:200px;height:24px;border:1px solid black;padding-left:5px">${fmtDate}</div></td><td colspan="2"></td></tr>
        </table>
        <div style="margin-top:1rem;border-top:1px solid black;padding-top:1rem;display:flex;align-items:center;gap:1rem;font-family:'Times New Roman',serif;font-size:14px;font-weight:bold">
          <span>SUBJECT CODE &amp; NAME :</span><div style="flex:1;height:24px;border:1px solid black;padding-left:5px">${cfg.subject}</div>
        </div>
      </div>`;
  };

  const updateEditorContent = (a, b, c) => {
    const headerHtml = buildHeaderHtml(settings, config);
    const extractRows = h => h ? h.replace(/<table[^>]*>/i,'').replace(/<\/table>/i,'') : '';
    let t = `<table border="1" cellpadding="5" cellspacing="0" style="width:100%;border-collapse:collapse;font-family:'Times New Roman',Times,serif;">`;
    t += extractRows(a) + extractRows(b);
    if (config.pattern.toString() === '2') t += extractRows(c);
    t += '</table>';
    const final = headerHtml + t;
    setEditorContent(final);
    if (editorRef.current) editorRef.current.setContent(final);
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

  const handleSave = async () => {
    if (!editorRef.current) return;
    const content = editorRef.current.getContent();
    try {
      const res = await fetch('http://localhost:8080/api/exams/add', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ teacherId: config.teacherId, courseId: config.courseId, htmlContent: content, title: `${config.examType} - ${config.subject}`, status: 'DRAFT' }),
      });
      if (res.ok) alert('Exam saved successfully!'); else alert('Failed to save exam.');
    } catch (err) { console.error(err); alert('Error saving exam.'); }
  };

  /* ── Step indicator ── */
  const steps = ['Configuration', 'Generate & Edit'];
  const neoCard = { background: '#EEF2F7', border: 'none', borderRadius: '16px', boxShadow: '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)' };

  return (
    <div style={{ padding: '28px', maxWidth: '960px', margin: '0 auto', display: 'flex', flexDirection: 'column', gap: '28px' }}>
      <style>{STYLES}</style>

      {/* ── PAGE HEADER ── */}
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
          Configure your exam parameters and generate AI-powered questions.
        </p>
      </div>

      {/* ── STEP INDICATOR ── */}
      <div style={{ display: 'flex', alignItems: 'center', gap: '0' }}>
        {steps.map((label, i) => {
          const n = i + 1;
          const isActive = step === n;
          const isDone = step > n;
          const accentColor = isActive || isDone ? '#3B82F6' : '#A0AEC0';
          return (
            <React.Fragment key={n}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                <div style={{
                  width: 32, height: 32, borderRadius: '50%',
                  background: isDone ? '#3B82F6' : isActive ? 'rgba(59,130,246,0.15)' : 'rgba(74,85,104,0.15)',
                  border: `2px solid ${accentColor}`,
                  display: 'flex', alignItems: 'center', justifyContent: 'center',
                  transition: 'all 0.2s ease',
                  boxShadow: isActive ? '0 0 12px rgba(59,130,246,0.30)' : 'none',
                }}>
                  {isDone ? (
                    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="white" strokeWidth="2.5"><polyline points="20 6 9 17 4 12"/></svg>
                  ) : (
                    <span style={{ fontSize: '13px', fontWeight: 700, color: accentColor, fontFamily: "'JetBrains Mono', monospace" }}>{n}</span>
                  )}
                </div>
                <span style={{ fontSize: '13px', fontWeight: isActive ? 600 : 400, color: isActive ? '#2D3748' : '#718096', fontFamily: "'Inter', sans-serif", whiteSpace: 'nowrap' }}>
                  {label}
                </span>
              </div>
              {i < steps.length - 1 && (
                <div style={{ flex: 1, height: '1px', background: step > n ? '#3B82F6' : 'rgba(99,179,237,0.12)', margin: '0 16px', transition: 'background 0.3s ease' }}/>
              )}
            </React.Fragment>
          );
        })}
      </div>

      {/* ══════════════════════════════════════════
          STEP 1 — CONFIGURATION
         ══════════════════════════════════════════ */}
      {step === 1 && (
        <div className="stagger-secondary" style={{ ...neoCard, padding: '32px' }}>

          <div style={{ display: 'flex', flexDirection: 'column', gap: '22px' }}>

            {/* Subject + autocomplete */}
            <div ref={wrapperRef} style={{ position: 'relative' }}>
              <Field label="Subject Name / Code">
                <input
                  type="text" name="subject" value={config.subject}
                  onChange={handleSubjectChange}
                  onFocus={() => { if (config.subject.trim() && filteredCourses.length > 0) setShowDropdown(true); }}
                  placeholder="e.g. CS8492 Database Management Systems"
                  style={inputStyle}
                  onFocus2={e => { e.currentTarget.style.borderColor = '#3B82F6'; e.currentTarget.style.boxShadow = '0 0 0 3px rgba(59,130,246,0.12)'; }}
                  onBlur={e => { e.currentTarget.style.borderColor = 'rgba(163,177,198,0.40)'; e.currentTarget.style.boxShadow = 'none'; }}
                />
              </Field>
              {showDropdown && filteredCourses.length > 0 && (
                <ul style={{
                  position: 'absolute', top: '100%', left: 0, right: 0, zIndex: 50,
                  background: '#EEF2F7', border: '1px solid rgba(99,179,237,0.18)',
                  borderRadius: '10px', marginTop: '6px', padding: '6px 0',
                  listStyle: 'none', maxHeight: '220px', overflowY: 'auto',
                  boxShadow: '8px 8px 20px rgba(163,177,198,0.65), -8px -8px 20px rgba(255,255,255,0.90)',
                }}>
                  {filteredCourses.map((c, i) => (
                    <li key={i}
                      onClick={() => handleSelectCourse(c)}
                      style={{ padding: '10px 16px', cursor: 'pointer', borderBottom: i < filteredCourses.length-1 ? '1px solid rgba(163,177,198,0.20)' : 'none', transition: 'background 0.12s ease', fontFamily: "'Inter', sans-serif", fontSize: '13px', color: '#2D3748' }}
                      onMouseEnter={e => e.currentTarget.style.background = 'rgba(59,130,246,0.08)'}
                      onMouseLeave={e => e.currentTarget.style.background = 'transparent'}
                    >
                      <span style={{ fontWeight: 600, color: '#3B82F6', fontFamily: "'JetBrains Mono', monospace", marginRight: 8 }}>{c.courseId}</span>
                      {c.courseName}
                    </li>
                  ))}
                </ul>
              )}
            </div>

            {/* Exam type + pattern */}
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

            {/* Department + Year/Sem */}
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '16px' }}>
              <div ref={deptWrapperRef} style={{ position: 'relative' }}>
                <Field label="Department">
                  <div onClick={() => setShowDeptDropdown(!showDeptDropdown)} style={{
                    ...inputStyle, cursor: 'pointer', minHeight: '44px',
                    display: 'flex', alignItems: 'center',
                    color: config.department ? '#2D3748' : '#A0AEC0',
                  }}>
                    {config.department || 'Select departments…'}
                  </div>
                  {showDeptDropdown && (
                    <div style={{
                      position: 'absolute', top: '100%', left: 0, right: 0, zIndex: 50,
                      background: '#EEF2F7', border: '1px solid rgba(99,179,237,0.18)',
                      borderRadius: '10px', marginTop: '6px', padding: '6px 0',
                      maxHeight: '200px', overflowY: 'auto',
                      boxShadow: '8px 8px 20px rgba(163,177,198,0.65), -8px -8px 20px rgba(255,255,255,0.90)',
                    }}>
                      <label style={{ display: 'flex', alignItems: 'center', padding: '10px 16px', cursor: 'pointer', fontFamily: "'Inter', sans-serif", fontSize: '13px', color: '#2D3748', gap: '10px', borderBottom: '1px solid rgba(163,177,198,0.20)' }}>
                        <input type="checkbox" checked={isDeptSelected('Common to All')} onChange={() => handleDeptToggle('Common to All')} style={{ accentColor: '#3B82F6' }}/>
                        <strong>Common to All</strong>
                      </label>
                      {departments.map(d => {
                        const sn = getShortName(d.departmentName);
                        return (
                          <label key={d.departmentCode} style={{ display: 'flex', alignItems: 'center', padding: '10px 16px', cursor: 'pointer', fontFamily: "'Inter', sans-serif", fontSize: '13px', color: '#2D3748', gap: '10px', borderBottom: '1px solid rgba(163,177,198,0.20)' }}
                            onMouseEnter={e => e.currentTarget.style.background = 'rgba(59,130,246,0.06)'}
                            onMouseLeave={e => e.currentTarget.style.background = 'transparent'}
                          >
                            <input type="checkbox" checked={isDeptSelected(sn)} onChange={() => handleDeptToggle(d)} style={{ accentColor: '#3B82F6' }}/>
                            {d.departmentName} <span style={{ color: '#3B82F6', fontFamily: "'JetBrains Mono', monospace", fontSize: '11px' }}>({sn})</span>
                          </label>
                        );
                      })}
                    </div>
                  )}
                </Field>
              </div>

              <Field label="Year / Sem">
                <input type="text" name="yearSem" value={config.yearSem} onChange={handleConfigChange} placeholder="e.g. II / III" style={inputStyle}
                  onFocus={e => { e.currentTarget.style.borderColor = '#3B82F6'; e.currentTarget.style.boxShadow = '0 0 0 3px rgba(59,130,246,0.12)'; }}
                  onBlur={e => { e.currentTarget.style.borderColor = 'rgba(163,177,198,0.40)'; e.currentTarget.style.boxShadow = 'none'; }}
                />
              </Field>
            </div>

            {/* Date + Max Marks + Duration */}
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '16px' }}>
              <Field label="Date">
                <input type="date" name="date" value={config.date} onChange={handleConfigChange} style={{ ...inputStyle, colorScheme: 'dark' }}
                  onFocus={e => { e.currentTarget.style.borderColor = '#3B82F6'; e.currentTarget.style.boxShadow = '0 0 0 3px rgba(59,130,246,0.12)'; }}
                  onBlur={e => { e.currentTarget.style.borderColor = 'rgba(163,177,198,0.40)'; e.currentTarget.style.boxShadow = 'none'; }}
                />
              </Field>
              <Field label="Max Marks">
                <input type="text" name="maxMarks" value={config.maxMarks} onChange={handleConfigChange} style={inputStyle}
                  onFocus={e => { e.currentTarget.style.borderColor = '#3B82F6'; e.currentTarget.style.boxShadow = '0 0 0 3px rgba(59,130,246,0.12)'; }}
                  onBlur={e => { e.currentTarget.style.borderColor = 'rgba(163,177,198,0.40)'; e.currentTarget.style.boxShadow = 'none'; }}
                />
              </Field>
              <Field label="Duration">
                <input type="text" name="duration" value={config.duration} onChange={handleConfigChange} style={inputStyle}
                  onFocus={e => { e.currentTarget.style.borderColor = '#3B82F6'; e.currentTarget.style.boxShadow = '0 0 0 3px rgba(59,130,246,0.12)'; }}
                  onBlur={e => { e.currentTarget.style.borderColor = 'rgba(163,177,198,0.40)'; e.currentTarget.style.boxShadow = 'none'; }}
                />
              </Field>
            </div>

            {/* CTA */}
            <button
              id="btn-proceed-to-generation"
              onClick={() => { setStep(2); updateEditorContent('', '', ''); }}
              style={{
                alignSelf: 'flex-start', marginTop: '8px',
                background: 'linear-gradient(135deg, #3B82F6, #8B5CF6)',
                color: '#fff', border: 'none', borderRadius: '10px',
                padding: '12px 28px', fontSize: '14px', fontWeight: 600,
                cursor: 'pointer', fontFamily: "'Inter', sans-serif",
                display: 'flex', alignItems: 'center', gap: '8px',
                transition: 'all 0.18s ease',
                boxShadow: '0 0 20px rgba(59,130,246,0.25)',
              }}
              onMouseEnter={e => e.currentTarget.style.boxShadow = '0 0 36px rgba(59,130,246,0.45)'}
              onMouseLeave={e => e.currentTarget.style.boxShadow = '0 0 20px rgba(59,130,246,0.25)'}
            >
              Proceed to Generation
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><line x1="5" y1="12" x2="19" y2="12"/><polyline points="12 5 19 12 12 19"/></svg>
            </button>
          </div>
        </div>
      )}

      {/* ══════════════════════════════════════════
          STEP 2 — GENERATE & EDIT
         ══════════════════════════════════════════ */}
      {step === 2 && (
        <div className="stagger-secondary" style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>

          {/* Action bar */}
          <div style={{ ...neoCard, padding: '16px 24px', display: 'flex', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>

            {/* Back */}
            <button onClick={() => setStep(1)} style={{
              background: 'transparent', border: '1px solid rgba(163,177,198,0.40)',
              color: '#718096', borderRadius: '8px', padding: '9px 16px',
              fontSize: '13px', fontWeight: 500, cursor: 'pointer',
              fontFamily: "'Inter', sans-serif", display: 'flex', alignItems: 'center', gap: '6px',
              transition: 'all 0.18s ease',
            }}
            onMouseEnter={e => { e.currentTarget.style.borderColor = '#718096'; e.currentTarget.style.color = '#2D3748'; }}
            onMouseLeave={e => { e.currentTarget.style.borderColor = 'rgba(163,177,198,0.40)'; e.currentTarget.style.color = '#718096'; }}>
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><line x1="19" y1="12" x2="5" y2="12"/><polyline points="12 19 5 12 12 5"/></svg>
              Back
            </button>

            <div style={{ width: '1px', height: '28px', background: 'rgba(99,179,237,0.12)' }}/>

            {/* Generate buttons */}
            {['A', 'B', ...(config.pattern.toString() === '2' ? ['C'] : [])].map(part => (
              <button key={part} onClick={() => handleGeneratePart(part)} disabled={generatingPart !== null}
                style={{
                  background: generatingPart === part ? 'rgba(59,130,246,0.15)' : 'rgba(59,130,246,0.10)',
                  border: `1px solid ${generatingPart === part ? 'rgba(59,130,246,0.50)' : 'rgba(59,130,246,0.25)'}`,
                  color: '#3B82F6', borderRadius: '8px', padding: '9px 16px',
                  fontSize: '13px', fontWeight: 600, cursor: generatingPart !== null ? 'not-allowed' : 'pointer',
                  fontFamily: "'Inter', sans-serif", display: 'flex', alignItems: 'center', gap: '6px',
                  transition: 'all 0.18s ease', opacity: generatingPart !== null && generatingPart !== part ? 0.5 : 1,
                }}
                onMouseEnter={e => { if (!generatingPart) { e.currentTarget.style.background = 'rgba(59,130,246,0.20)'; e.currentTarget.style.borderColor = 'rgba(59,130,246,0.50)'; }}}
                onMouseLeave={e => { if (!generatingPart) { e.currentTarget.style.background = 'rgba(59,130,246,0.10)'; e.currentTarget.style.borderColor = 'rgba(59,130,246,0.25)'; }}}
              >
                {generatingPart === part ? (
                  <>
                    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ animation: 'aurora-spin 0.8s linear infinite' }}>
                      <path d="M21 12a9 9 0 11-18 0 9 9 0 0118 0z" strokeOpacity="0.3"/><path d="M21 12a9 9 0 00-9-9"/>
                    </svg>
                    Part {part}…
                  </>
                ) : (
                  <>
                    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                      <polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>
                    </svg>
                    Gen Part {part}
                  </>
                )}
              </button>
            ))}

            <div style={{ flex: 1 }}/>

            {/* Save */}
            <button onClick={handleSave} disabled={generatingPart !== null}
              style={{
                background: generatingPart ? 'rgba(16,185,129,0.10)' : 'rgba(16,185,129,0.90)',
                border: '1px solid transparent', color: '#fff',
                borderRadius: '8px', padding: '9px 20px',
                fontSize: '13px', fontWeight: 600,
                cursor: generatingPart ? 'not-allowed' : 'pointer',
                fontFamily: "'Inter', sans-serif", display: 'flex', alignItems: 'center', gap: '6px',
                transition: 'all 0.18s ease', opacity: generatingPart ? 0.6 : 1,
              }}
              onMouseEnter={e => { if (!generatingPart) e.currentTarget.style.opacity = '0.88'; }}
              onMouseLeave={e => e.currentTarget.style.opacity = '1'}
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <polyline points="20 6 9 17 4 12"/>
              </svg>
              Save Final Exam
            </button>
          </div>

          {/* Editor area */}
          <div style={{ position: 'relative', borderRadius: '14px', overflow: 'hidden', minHeight: '400px' }}>
            {generatingPart !== null && <AuroraOrb part={generatingPart} />}
            <Editor
              apiKey="qqc9q8kjyuvcqlqebbogiin20lpr9el6kct9ygmfwb8dhfej"
              onInit={(evt, editor) => editorRef.current = editor}
              initialValue={editorContent}
              init={{
                height: 800, menubar: true,
                plugins: ['advlist autolink lists link image charmap print preview anchor', 'searchreplace visualblocks code fullscreen', 'insertdatetime media table paste code help wordcount'],
                toolbar: 'undo redo | formatselect | bold italic backcolor | alignleft aligncenter alignright alignjustify | bullist numlist outdent indent | removeformat | table | help',
                content_style: "body { font-family: 'Times New Roman', serif; font-size: 14px; }",
                skin: 'oxide-dark', content_css: 'dark',
              }}
            />
          </div>
        </div>
      )}
    </div>
  );
};

export default ExamWizard;

