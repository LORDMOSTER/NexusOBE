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
import { useToast, useConfirm } from './Notifications';

/* ── TipTap Paper Styling ── */
const TIPTAP_PAPER_CSS = `
.replica-container .ProseMirror {
  outline: none;
  font-family: 'Times New Roman', serif;
  font-size: 13.5px;
  color: #111;
  line-height: 1.45;
}
.replica-container .ProseMirror table {
  border-collapse: collapse;
  width: 100%;
  margin: 12px 0;
}
.replica-container .ProseMirror table.obe-paper-grid {
  table-layout: fixed !important;
  width: 100% !important;
}
.replica-container .ProseMirror table.obe-paper-grid colgroup col:nth-child(1),
.replica-container .ProseMirror table.obe-paper-grid th:nth-child(1) {
  width: 8% !important;
  max-width: 8% !important;
  text-align: center !important;
}
.replica-container .ProseMirror table.obe-paper-grid colgroup col:nth-child(2),
.replica-container .ProseMirror table.obe-paper-grid th:nth-child(2) {
  width: 62% !important;
  max-width: 62% !important;
  text-align: left !important;
  word-break: normal;
  overflow-wrap: break-word;
}
.replica-container .ProseMirror table.obe-paper-grid colgroup col:nth-child(3),
.replica-container .ProseMirror table.obe-paper-grid th:nth-child(3) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
}
.replica-container .ProseMirror table.obe-paper-grid colgroup col:nth-child(4),
.replica-container .ProseMirror table.obe-paper-grid th:nth-child(4) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
}
.replica-container .ProseMirror table.obe-paper-grid colgroup col:nth-child(5),
.replica-container .ProseMirror table.obe-paper-grid th:nth-child(5) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
}

.replica-container .ProseMirror table td,
.replica-container .ProseMirror table th {
  border: 1px solid #222;
  padding: 6px 8px;
  vertical-align: middle;
  box-sizing: border-box;
}
.replica-container .ProseMirror table th {
  background-color: #f1f3f6;
  font-weight: 700;
  text-align: center;
}

.replica-container .ProseMirror table.obe-paper-grid tr > td:first-child:not([colspan]) {
  width: 8% !important;
  max-width: 8% !important;
  text-align: center !important;
}
.replica-container .ProseMirror table.obe-paper-grid tr > td:nth-child(2):not([colspan]) {
  width: 62% !important;
  max-width: 62% !important;
  text-align: left !important;
  word-break: normal;
  overflow-wrap: break-word;
  white-space: normal;
}
.replica-container .ProseMirror table.obe-paper-grid tr > td:nth-child(3):not([colspan]) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
  white-space: nowrap;
}
.replica-container .ProseMirror table.obe-paper-grid tr > td:nth-child(4):not([colspan]) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
  white-space: nowrap;
}
.replica-container .ProseMirror table.obe-paper-grid tr > td:nth-child(5):not([colspan]) {
  width: 10% !important;
  max-width: 10% !important;
  text-align: center !important;
  white-space: nowrap;
}
.replica-container .ProseMirror table.obe-paper-grid td[colspan],
.replica-container .ProseMirror table.obe-paper-grid th[colspan] {
  width: 100% !important;
  max-width: none !important;
  text-align: center !important;
}
`;

const HistoricalPapersArchive = ({ course, currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const [papers, setPapers] = useState([]);
  const [loading, setLoading] = useState(true);

  // Upload state
  const [selectedFile, setSelectedFile] = useState(null);
  const [examYear, setExamYear] = useState(new Date().getFullYear());
  const [examMonth, setExamMonth] = useState('April/May');
  const [qpCode, setQpCode] = useState('');
  const [isDragging, setIsDragging] = useState(false);
  const [isProcessing, setIsProcessing] = useState(false);
  const [processStep, setProcessStep] = useState('');

  // Modal / TipTap Preview
  const [activeExam, setActiveExam] = useState(null);
  const fileInputRef = useRef(null);

  /* ─ Fetch papers for current course ─ */
  const fetchPapers = async () => {
    if (!course?.courseId) return;
    setLoading(true);
    try {
      const res = await fetch(`http://localhost:8080/api/historical-exams/course/${encodeURIComponent(course.courseId)}`);
      if (res.ok) {
        const data = await res.json();
        setPapers(data);
      }
    } catch (err) {
      console.error('Failed to load historical papers:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchPapers();
  }, [course?.courseId]);

  /* ─ Drag & Drop Handlers ─ */
  const handleDragOver = (e) => {
    e.preventDefault();
    setIsDragging(true);
  };
  const handleDragLeave = (e) => {
    e.preventDefault();
    setIsDragging(false);
  };
  const handleDrop = (e) => {
    e.preventDefault();
    setIsDragging(false);
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      const file = e.dataTransfer.files[0];
      validateAndSetFile(file);
    }
  };

  const validateAndSetFile = (file) => {
    const valid = file.name.endsWith('.pdf') || file.type.startsWith('image/');
    if (!valid) {
      toast('Please upload a PDF document or scanned image.', 'warning');
      return;
    }
    setSelectedFile(file);
    toast(`Selected: ${file.name}`, 'info');
  };

  /* ─ Upload & Execute AI Extraction Pipeline ─ */
  const handleUpload = async (e) => {
    e.preventDefault();
    if (!selectedFile) {
      toast('Please select or drop a question paper PDF.', 'warning');
      return;
    }

    setIsProcessing(true);
    setProcessStep('1/4: Preprocessing & Eradicating Watermarks...');

    const formData = new FormData();
    formData.append('file', selectedFile);
    formData.append('courseId', course.courseId);
    if (examYear) formData.append('examYear', examYear);
    if (examMonth) formData.append('examMonth', examMonth);
    if (qpCode) formData.append('qpCode', qpCode);

    try {
      let timer1, timer2, timer3;
      timer1 = setTimeout(() => {
        setProcessStep('2/4: Running Tess4J OCR Engine on cleaned pages...');
      }, 3000);
      timer2 = setTimeout(() => {
        setProcessStep('3/4: Ollama Local LLM synthesizing OBE JSON structure...');
      }, 7000);
      timer3 = setTimeout(() => {
        setProcessStep('4/4: Persisting to PostgreSQL & ChromaDB vector index...');
      }, 15000);

      const res = await fetch('http://localhost:8080/api/historical-exams/upload', {
        method: 'POST',
        body: formData,
      });

      clearTimeout(timer1);
      clearTimeout(timer2);
      clearTimeout(timer3);

      if (res.ok) {
        const saved = await res.json();
        toast(`Successfully ingested historical paper: ${saved.title || saved.qpCode}`, 'success');
        setSelectedFile(null);
        setQpCode('');
        if (fileInputRef.current) fileInputRef.current.value = '';
        await fetchPapers();
      } else {
        let msg = 'Failed to ingest historical paper.';
        try {
          const errJson = await res.json();
          msg = errJson.error || msg;
        } catch {
          const raw = await res.text();
          if (raw) msg = raw;
        }
        toast(msg, 'error');
      }
    } catch (err) {
      console.error(err);
      toast('Network error connecting to backend ingestion service. Please ensure the backend server is running on http://localhost:8080.', 'error');
    } finally {
      setIsProcessing(false);
      setProcessStep('');
    }
  };

  /* ─ Delete Paper ─ */
  const handleDelete = async (paperId, title, e) => {
    e.stopPropagation();
    const ok = await confirm({
      title: 'Delete Historical Paper',
      message: `Are you sure you want to delete ${title}? All associated parsed questions will be removed.`,
    });
    if (!ok) return;

    try {
      const res = await fetch(`http://localhost:8080/api/historical-exams/${paperId}`, { method: 'DELETE' });
      if (res.ok) {
        toast('Historical paper deleted.', 'success');
        fetchPapers();
      } else {
        toast('Failed to delete paper.', 'error');
      }
    } catch {
      toast('Network error.', 'error');
    }
  };

  /* ─ Build Anna University HTML Replica ─ */
  const generateReplicaHtml = (exam) => {
    const questions = exam.questions || [];
    const partA = questions.filter(q => (q.part || '').toUpperCase() === 'A');
    const partB = questions.filter(q => (q.part || '').toUpperCase() === 'B');
    const partC = questions.filter(q => (q.part || '').toUpperCase() === 'C');

    const collegeName = course.college?.collegeName || 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)';
    const affText = '(Approved by AICTE, New Delhi | Affiliated to Anna University)';
    const qpCodeText = exam.qpCode || `${course.courseId}-${exam.examYear}`;
    const subjectTitle = `${course.courseId} — ${course.courseName}`;

    let html = `
      <div style="font-family:'Times New Roman',serif; color:#000; padding:10px;">
        <!-- Header -->
        <div style="text-align:center; margin-bottom:14px; border-bottom:1.5px solid #000; padding-bottom:10px;">
          <h2 style="margin:0; font-size:17px; font-weight:bold; text-transform:uppercase;">${collegeName}</h2>
          <p style="margin:3px 0 0 0; font-size:12px; font-style:italic;">${affText}</p>
          <div style="margin-top:6px; font-size:13px; font-weight:bold;">
            B.E. / B.Tech. DEGREE EXAMINATIONS, ${exam.examMonth?.toUpperCase() || 'APRIL/MAY'} ${exam.examYear || ''}
          </div>
        </div>

        <!-- Meta Table -->
        <table style="width:100%; border:none; margin-bottom:12px; font-size:13px; font-weight:bold;">
          <tbody>
            <tr>
              <td style="border:none; padding:3px 0; width:55%;">SUBJECT: ${subjectTitle}</td>
              <td style="border:none; padding:3px 0; width:45%; text-align:right;">QP CODE: ${qpCodeText}</td>
            </tr>
            <tr>
              <td style="border:none; padding:3px 0;">MAX. MARKS: 100</td>
              <td style="border:none; padding:3px 0; text-align:right;">DURATION: 3 HOURS</td>
            </tr>
          </tbody>
        </table>

        <!-- Questions Table -->
        <table class="obe-paper-grid" border="1" cellpadding="6" cellspacing="0" style="width:100%; border-collapse:collapse; table-layout:fixed; margin-top:8px;">
          <colgroup>
            <col style="width: 8%;" />
            <col style="width: 62%;" />
            <col style="width: 10%;" />
            <col style="width: 10%;" />
            <col style="width: 10%;" />
          </colgroup>
          <thead>
            <tr style="background:#f4f4f4;">
              <th style="width:8%; text-align:center;">Q.No</th>
              <th style="width:62%; text-align:left;">Questions</th>
              <th style="width:10%; text-align:center;">CO</th>
              <th style="width:10%; text-align:center;">Bloom</th>
              <th style="width:10%; text-align:center;">Marks</th>
            </tr>
          </thead>
          <tbody>
    `;

    // Part A
    if (partA.length > 0) {
      html += `<tr><td colspan="5" style="text-align:center; font-weight:bold; background:#fafafa; font-size:13px;">PART A — (10 x 2 = 20 Marks)</td></tr>`;
      partA.forEach((q, i) => {
        html += `
          <tr>
            <td style="width:8%; text-align:center; font-weight:bold;">${q.questionNumber || (i + 1)}</td>
            <td style="width:62%; text-align:left;">${q.text}</td>
            <td style="width:10%; text-align:center;">${q.co || 'CO1'}</td>
            <td style="width:10%; text-align:center;">${q.bloomLevel || 'K1'}</td>
            <td style="width:10%; text-align:center;">${q.marks || 2}</td>
          </tr>
        `;
      });
    }

    // Part B
    if (partB.length > 0) {
      const partBTotal = partC.length > 0 ? '5 x 13 = 65' : '5 x 16 = 80';
      html += `<tr><td colspan="5" style="text-align:center; font-weight:bold; background:#fafafa; font-size:13px;">PART B — (${partBTotal} Marks)</td></tr>`;
      partB.forEach((q, i) => {
        const isOr = (q.subChoice && q.subChoice.toLowerCase() === 'b') || 
                     (q.questionNumber && (q.questionNumber.toLowerCase().includes('(b)') || q.questionNumber.toLowerCase().endsWith('b'))) || 
                     q.text.startsWith('(OR)');
        const qNum = q.questionNumber || (11 + i);
        html += `
          <tr>
            <td style="width:8%; text-align:center; font-weight:bold;">${qNum}</td>
            <td style="width:62%; text-align:left;">${isOr ? `<div style="text-align:center; font-weight:bold; font-size:11px; margin-bottom:4px; color:#555;">(OR)</div>` : ''}${q.text}</td>
            <td style="width:10%; text-align:center;">${q.co || 'CO2'}</td>
            <td style="width:10%; text-align:center;">${q.bloomLevel || 'K2'}</td>
            <td style="width:10%; text-align:center;">${q.marks || (partC.length > 0 ? 13 : 16)}</td>
          </tr>
        `;
      });
    }

    // Part C
    if (partC.length > 0) {
      html += `<tr><td colspan="5" style="text-align:center; font-weight:bold; background:#fafafa; font-size:13px;">PART C — (1 x 15 = 15 Marks)</td></tr>`;
      partC.forEach((q, i) => {
        const isOr = (q.subChoice && q.subChoice.toLowerCase() === 'b') || 
                     (q.questionNumber && (q.questionNumber.toLowerCase().includes('(b)') || q.questionNumber.toLowerCase().endsWith('b'))) || 
                     q.text.startsWith('(OR)');
        const qNum = q.questionNumber || (16 + i);
        html += `
          <tr>
            <td style="width:8%; text-align:center; font-weight:bold;">${qNum}</td>
            <td style="width:62%; text-align:left;">${isOr ? `<div style="text-align:center; font-weight:bold; font-size:11px; margin-bottom:4px; color:#555;">(OR)</div>` : ''}${q.text}</td>
            <td style="width:10%; text-align:center;">${q.co || 'CO5'}</td>
            <td style="width:10%; text-align:center;">${q.bloomLevel || 'K4'}</td>
            <td style="width:10%; text-align:center;">${q.marks || 15}</td>
          </tr>
        `;
      });
    }

    html += `
          </tbody>
        </table>
      </div>
    `;

    return html;
  };

  /* Clean Design System v2.0 token objects */
  const neoCard = {
    background: '#FFFFFF',
    border: '1px solid var(--border-subtle, #E2E8F0)',
    borderRadius: '16px',
    boxShadow: '0 1px 3px rgba(0,0,0,0.06)',
  };

  const neoInset = {
    background: '#FFFFFF',
    border: '1px solid var(--border-default, #CBD5E1)',
    borderRadius: '10px',
    boxShadow: 'none',
    padding: '10px 14px',
    fontSize: '13px',
    color: '#0F172A',
    outline: 'none',
    boxSizing: 'border-box',
    width: '100%',
  };

  return (
    <div style={{ marginTop: '24px', display: 'flex', flexDirection: 'column', gap: '16px' }}>
      <style>{TIPTAP_PAPER_CSS}</style>

      {/* ── SECTION HEADER ── */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div>
          <h3 style={{ fontSize: '15px', fontWeight: '700', color: '#0F172A', margin: 0, fontFamily: "'Space Grotesk', sans-serif", display: 'flex', alignItems: 'center', gap: '8px' }}>
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#2563EB" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H20v20H6.5a2.5 2.5 0 0 1-2.5-2.5Z"/>
              <path d="M6 6h10"/>
              <path d="M6 10h10"/>
            </svg>
            Historical Papers Archive
          </h3>
          <p style={{ fontSize: '12px', color: '#64748B', margin: '3px 0 0 0', fontFamily: "'Inter', sans-serif" }}>
            Upload past exam papers (PDF/scanned). The AI pipeline eradicates watermarks, parses questions into OBE units, and indexes into ChromaDB.
          </p>
        </div>
        <span style={{ fontSize: '12px', fontWeight: 600, color: '#2563EB', background: '#EFF6FF', border: '1px solid #BFDBFE', padding: '4px 10px', borderRadius: '12px' }}>
          {papers.length} Papers Archived
        </span>
      </div>

      {/* ── DRAG & DROP UPLOAD ZONE ── */}
      <div style={{ ...neoCard, padding: '20px' }}>
        <form onSubmit={handleUpload} style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
          
          <div
            onDragOver={handleDragOver}
            onDragLeave={handleDragLeave}
            onDrop={handleDrop}
            onClick={() => fileInputRef.current?.click()}
            style={{
              border: isDragging ? '2px dashed #2563EB' : '2px dashed #CBD5E1',
              borderRadius: '12px',
              padding: '24px',
              textAlign: 'center',
              cursor: isProcessing ? 'wait' : 'pointer',
              background: isDragging ? '#EFF6FF' : '#F8FAFC',
              transition: 'all 0.2s ease',
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            <input
              type="file"
              ref={fileInputRef}
              accept=".pdf,image/*"
              style={{ display: 'none' }}
              disabled={isProcessing}
              onChange={(e) => e.target.files?.[0] && validateAndSetFile(e.target.files[0])}
            />
            
            <div style={{ marginBottom: '8px', color: '#2563EB' }}>
              {isProcessing ? (
                <svg width="34" height="34" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" style={{ animation: 'spin 1.5s linear infinite' }}>
                  <path d="M12 2v4M12 18v4M4.93 4.93l2.83 2.83M16.24 16.24l2.83 2.83M2 12h4M18 12h4M4.93 19.07l2.83-2.83M16.24 7.76l2.83-2.83"/>
                </svg>
              ) : selectedFile ? (
                <svg width="34" height="34" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
                  <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/>
                  <polyline points="14 2 14 8 20 8"/>
                  <line x1="16" y1="13" x2="8" y2="13"/>
                  <line x1="16" y1="17" x2="8" y2="17"/>
                </svg>
              ) : (
                <svg width="34" height="34" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
                  <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/>
                  <polyline points="17 8 12 3 7 8"/>
                  <line x1="12" y1="3" x2="12" y2="15"/>
                </svg>
              )}
            </div>
            
            {selectedFile ? (
              <div>
                <div style={{ fontWeight: '600', fontSize: '14px', color: '#2D3748' }}>
                  {selectedFile.name}
                </div>
                <div style={{ fontSize: '12px', color: '#718096', marginTop: '4px' }}>
                  {(selectedFile.size / (1024 * 1024)).toFixed(2)} MB • Ready for AI extraction
                </div>
              </div>
            ) : (
              <div>
                <div style={{ fontWeight: '600', fontSize: '14px', color: '#2D3748' }}>
                  Drag & Drop Past Year Question Paper PDF
                </div>
                <div style={{ fontSize: '12px', color: '#718096', marginTop: '4px' }}>
                  Supports scanned multi-page PDFs or high-res images (Watermarks automatically removed)
                </div>
              </div>
            )}
          </div>

          {/* Form Meta Inputs */}
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1.5fr auto', gap: '12px', alignItems: 'flex-end' }}>
            <div>
              <label style={{ display: 'block', fontSize: '11px', fontWeight: 600, color: '#718096', marginBottom: 4 }}>
                Exam Year
              </label>
              <input
                type="number"
                min="2010"
                max="2035"
                style={neoInset}
                value={examYear}
                onChange={e => setExamYear(parseInt(e.target.value) || 2024)}
                disabled={isProcessing}
              />
            </div>

            <div>
              <label style={{ display: 'block', fontSize: '11px', fontWeight: 600, color: '#718096', marginBottom: 4 }}>
                Month / Session
              </label>
              <select
                style={{ ...neoInset, cursor: 'pointer' }}
                value={examMonth}
                onChange={e => setExamMonth(e.target.value)}
                disabled={isProcessing}
              >
                <option value="April/May">April / May</option>
                <option value="Nov/Dec">Nov / Dec</option>
                <option value="Jan/Feb">Jan / Feb</option>
              </select>
            </div>

            <div>
              <label style={{ display: 'block', fontSize: '11px', fontWeight: 600, color: '#718096', marginBottom: 4 }}>
                QP Code (Optional)
              </label>
              <input
                type="text"
                placeholder="e.g. 41234 or CS3301-QP"
                style={neoInset}
                value={qpCode}
                onChange={e => setQpCode(e.target.value)}
                disabled={isProcessing}
              />
            </div>

            <button
              type="submit"
              disabled={!selectedFile || isProcessing}
              className="btn btn-primary"
              style={{
                padding: '10px 22px',
                height: '42px',
                fontSize: '13px',
                fontWeight: 600,
                opacity: (!selectedFile || isProcessing) ? 0.6 : 1,
                cursor: (!selectedFile || isProcessing) ? 'not-allowed' : 'pointer',
              }}
            >
              {isProcessing ? 'Processing…' : 'Ingest & Parse'}
            </button>
          </div>

          {/* Processing Status Banner */}
          {isProcessing && (
            <div style={{
              background: 'rgba(37,99,235,0.08)',
              border: '1px solid rgba(37,99,235,0.2)',
              borderRadius: '10px',
              padding: '12px 16px',
              display: 'flex',
              alignItems: 'center',
              gap: '12px',
            }}>
              <div style={{ width: 18, height: 18, border: '2px solid #2563EB', borderTopColor: 'transparent', borderRadius: '50%', animation: 'aurora-spin 1s linear infinite' }} />
              <div style={{ fontSize: '13px', color: '#1E40AF', fontWeight: 500 }}>
                {processStep}
              </div>
            </div>
          )}
        </form>
      </div>

      {/* ── PAPERS LIST ── */}
      {loading ? (
        <div style={{ textAlign: 'center', padding: '24px', color: '#64748B', fontSize: '13px' }}>
          Loading historical papers…
        </div>
      ) : papers.length === 0 ? (
        <div style={{ ...neoCard, padding: '36px', textAlign: 'center', color: '#64748B' }}>
          <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="#94A3B8" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" style={{ margin: '0 auto 10px', display: 'block' }}>
            <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/>
          </svg>
          <div style={{ fontSize: '15px', fontWeight: 600, color: '#0F172A' }}>No Historical Papers Uploaded Yet</div>
          <div style={{ fontSize: '13px', marginTop: '4px', color: '#64748B' }}>
            Upload previous university question papers above to build your question archive and enable anti-duplication AI checks.
          </div>
        </div>
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(320px, 1fr))', gap: '14px' }}>
          {papers.map((p) => {
            const qCount = p.questions?.length || 0;
            const partACount = p.questions?.filter(q => (q.part || '').toUpperCase() === 'A').length || 0;
            const partBCount = p.questions?.filter(q => (q.part || '').toUpperCase() === 'B').length || 0;
            const partCCount = p.questions?.filter(q => (q.part || '').toUpperCase() === 'C').length || 0;

            return (
              <div
                key={p.id}
                style={{
                  ...neoCard,
                  padding: '16px 18px',
                  display: 'flex',
                  flexDirection: 'column',
                  justifyContent: 'space-between',
                  gap: '12px',
                  transition: 'transform 0.15s ease',
                }}
              >
                <div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
                    <span style={{
                      fontSize: '11px', fontWeight: 700, letterSpacing: '0.05em',
                      background: 'linear-gradient(135deg, #5B8DEF, #7C6CF8)',
                      WebkitBackgroundClip: 'text', WebkitTextFillColor: 'transparent',
                    }}>
                      {p.examMonth} {p.examYear}
                    </span>
                    <span style={{ fontSize: '11px', fontFamily: "'JetBrains Mono', monospace", color: '#475569', background: '#F1F5F9', border: '1px solid #E2E8F0', padding: '2px 6px', borderRadius: '4px' }}>
                      {p.qpCode || 'NO-CODE'}
                    </span>
                  </div>

                  <div style={{ fontSize: '14px', fontWeight: '700', color: '#0F172A', marginTop: '6px' }}>
                    {p.title || `${p.examMonth} ${p.examYear}`}
                  </div>

                  <div style={{ display: 'flex', gap: '6px', marginTop: '10px', flexWrap: 'wrap' }}>
                    <span style={{ fontSize: '11px', background: '#EFF6FF', border: '1px solid #BFDBFE', color: '#1E40AF', padding: '2px 8px', borderRadius: '6px', fontWeight: 600 }}>
                      Total: {qCount} Qs
                    </span>
                    <span style={{ fontSize: '11px', background: '#EEF2FF', border: '1px solid #C7D2FE', color: '#4338CA', padding: '2px 8px', borderRadius: '6px' }}>
                      Part A: {partACount}
                    </span>
                    <span style={{ fontSize: '11px', background: '#ECFDF5', border: '1px solid #A7F3D0', color: '#065F46', padding: '2px 8px', borderRadius: '6px' }}>
                      Part B: {partBCount}
                    </span>
                    {partCCount > 0 && (
                      <span style={{ fontSize: '11px', background: '#FFFBEB', border: '1px solid #FDE68A', color: '#92400E', padding: '2px 8px', borderRadius: '6px' }}>
                        Part C: {partCCount}
                      </span>
                    )}
                  </div>
                </div>

                {/* Actions */}
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', borderTop: '1px solid #E2E8F0', paddingTop: '10px' }}>
                  <button
                    onClick={() => setActiveExam(p)}
                    className="btn btn-secondary btn-sm"
                    style={{
                      fontSize: '12px', fontWeight: 600, color: '#2563EB',
                      display: 'flex', alignItems: 'center', gap: '6px', padding: '6px 14px',
                    }}
                  >
                    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                      <path d="M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z"/>
                      <circle cx="12" cy="12" r="3"/>
                    </svg>
                    <span>View Structural Replica</span>
                  </button>

                  <button
                    onClick={(e) => handleDelete(p.id, p.title || p.qpCode, e)}
                    style={{
                      background: 'transparent', border: 'none', color: '#DC2626',
                      cursor: 'pointer', padding: '6px', borderRadius: '6px',
                      display: 'flex', alignItems: 'center', justifyContent: 'center',
                    }}
                    title="Delete paper"
                  >
                    <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                      <path d="M3 6h18m-2 0v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6m3 0V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2"/>
                    </svg>
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* ── TIPTAP READ-ONLY EXAM REPLICA MODAL ── */}
      {activeExam && (
        <ReplicaModal
          exam={activeExam}
          course={course}
          htmlContent={generateReplicaHtml(activeExam)}
          onClose={() => setActiveExam(null)}
        />
      )}
    </div>
  );
};

/* ─────────────────────────────────────────────────────────────
   TIPTAP READ-ONLY REPLICA MODAL
   ───────────────────────────────────────────────────────────── */
const ReplicaModal = ({ exam, course, htmlContent, onClose }) => {
  const editor = useEditor({
    extensions: [
      StarterKit,
      TextAlign.configure({ types: ['heading', 'paragraph'] }),
      TextStyle,
      Color,
      Table.configure({ resizable: false }),
      TableRow,
      TableHeader,
      TableCell,
    ],
    content: htmlContent,
    editable: false,
  });

  return (
    <div style={{
      position: 'fixed', inset: 0, zIndex: 9999,
      background: 'rgba(15, 23, 42, 0.65)',
      backdropFilter: 'blur(6px)',
      display: 'flex', alignItems: 'center', justifyContent: 'center',
      padding: '24px',
    }}>
      <div style={{
        background: '#FFFFFF',
        borderRadius: '20px',
        width: '100%',
        maxWidth: '900px',
        maxHeight: '90vh',
        display: 'flex',
        flexDirection: 'column',
        boxShadow: '0 25px 50px -12px rgba(0, 0, 0, 0.25)',
        overflow: 'hidden',
        border: '1px solid #E2E8F0',
      }}>
        {/* Modal Top Bar */}
        <div style={{
          padding: '16px 24px',
          borderBottom: '1px solid #E2E8F0',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          background: '#F8FAFC',
        }}>
          <div>
            <span style={{ fontSize: '11px', fontWeight: 700, color: '#2563EB', textTransform: 'uppercase', letterSpacing: '0.06em' }}>
              Historical Paper Structural Replica
            </span>
            <h2 style={{ fontSize: '16px', fontWeight: 700, color: '#0F172A', margin: '2px 0 0 0', fontFamily: "'Space Grotesk', sans-serif" }}>
              {exam.examMonth} {exam.examYear} — QP: {exam.qpCode} ({course.courseId})
            </h2>
          </div>

          <div style={{ display: 'flex', gap: '10px', alignItems: 'center' }}>
            <button
              onClick={() => window.print()}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '12px', padding: '7px 14px', fontWeight: 600, display: 'flex', alignItems: 'center', gap: '6px' }}
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <polyline points="6 9 6 2 18 2 18 9"/>
                <path d="M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2"/>
                <rect x="6" y="14" width="12" height="8"/>
              </svg>
              Print
            </button>
            <button
              onClick={onClose}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '14px', padding: '6px 12px', fontWeight: 700 }}
            >
              ✕
            </button>
          </div>
        </div>

        {/* Paper Container (White academic sheet effect) */}
        <div style={{ flex: 1, overflowY: 'auto', padding: '24px', background: '#F1F5F9' }}>
          <div style={{
            background: '#FFFFFF',
            padding: '40px 48px',
            borderRadius: '4px',
            boxShadow: '0 4px 20px rgba(0,0,0,0.08)',
            minHeight: '600px',
            border: '1px solid #CBD5E1',
          }} className="replica-container">
            <EditorContent editor={editor} />
          </div>
        </div>

        {/* Modal Footer */}
        <div style={{
          padding: '12px 24px',
          borderTop: '1px solid #E2E8F0',
          background: '#F8FAFC',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          fontSize: '12px',
          color: '#64748B',
        }}>
          <div>
            Extracted from scanned PDF via <strong>Tess4J OCR</strong> and structured into OBE format via <strong>Local Ollama</strong>.
          </div>
          <button onClick={onClose} className="neo-button neo-button-primary" style={{ padding: '6px 16px', fontSize: '12px' }}>
            Close Preview
          </button>
        </div>
      </div>
    </div>
  );
};

export default HistoricalPapersArchive;
