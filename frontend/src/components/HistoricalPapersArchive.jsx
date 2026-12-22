import React, { useState, useEffect, useRef } from 'react';
import { useToast, useConfirm } from './Notifications';
import CropReviewModal from './CropReviewModal';
import {
  subscribeUploadStore,
  getUploadState,
  getDraftState,
  setDraftState,
  startHistoricalUpload,
} from '../utils/historicalUploadStore';

const API_BASE = 'http://localhost:8080/api/historical-exams';

const parseCrops = (cropsJson) => {
  if (!cropsJson) return [];
  try {
    const arr = JSON.parse(cropsJson);
    return Array.isArray(arr) ? arr : [];
  } catch {
    return [];
  }
};

/* ── Read-Only Replica Paper Styling ── */
const REPLICA_PAPER_CSS = `
.replica-container {
  font-family: 'Times New Roman', serif;
  font-size: 13.5px;
  color: #111;
  line-height: 1.45;
}
.replica-container table.obe-paper-grid {
  border-collapse: collapse;
  table-layout: fixed;
  width: 100%;
  margin: 12px 0;
}
.replica-container table.obe-paper-grid td,
.replica-container table.obe-paper-grid th {
  border: 1px solid #222;
  padding: 6px 8px;
  vertical-align: middle;
  box-sizing: border-box;
}
.replica-container table.obe-paper-grid th {
  background-color: #f1f3f6;
  font-weight: 700;
  text-align: center;
}
.replica-container table.obe-paper-grid tr {
  break-inside: avoid;
  page-break-inside: avoid;
}
.replica-crop-img {
  display: block;
  width: 100%;
  height: auto;
  break-inside: avoid;
  page-break-inside: avoid;
}
`;

const HistoricalPapersArchive = ({ course, currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const [papers, setPapers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [isDragging, setIsDragging] = useState(false);

  // Synced per-course upload & draft state (survives switching subjects/tabs)
  const [, setStoreTick] = useState(0);
  useEffect(() => subscribeUploadStore(() => setStoreTick(t => t + 1)), []);

  const courseId = course?.courseId;
  const uploadState = getUploadState(courseId);
  const draftState = getDraftState(courseId);
  const selectedFile = draftState.selectedFile;
  const examYear = draftState.examYear;
  const examMonth = draftState.examMonth;
  const qpCode = draftState.qpCode;
  const isProcessing = uploadState.isProcessing;
  const processStep = uploadState.processStep;

  const setSelectedFile = (file) => setDraftState(courseId, { selectedFile: file });
  const setExamYear = (val) => setDraftState(courseId, { examYear: val });
  const setExamMonth = (val) => setDraftState(courseId, { examMonth: val });
  const setQpCode = (val) => setDraftState(courseId, { qpCode: val });

  // Modal state
  const [activeExam, setActiveExam] = useState(null);
  const [reviewExam, setReviewExam] = useState(null);
  const [imgBust, setImgBust] = useState(() => Date.now());
  const fileInputRef = useRef(null);

  /* ─ Fetch papers for current course ─ */
  const fetchPapers = async () => {
    if (!course?.courseId) return;
    setLoading(true);
    try {
      const res = await fetch(`${API_BASE}/course/${encodeURIComponent(course.courseId)}`);
      if (res.ok) {
        const data = await res.json();
        setPapers(data);
        setImgBust(Date.now());
        // Keep open modals synced with latest persisted state
        if (activeExam) {
          const updated = data.find(p => p.id === activeExam.id);
          if (updated) setActiveExam(updated);
        }
        if (reviewExam) {
          const updated = data.find(p => p.id === reviewExam.id);
          if (updated) setReviewExam(updated);
        }
      }
    } catch (err) {
      console.error('Failed to load historical papers:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchPapers();
  }, [course?.courseId, uploadState.lastCompletedAt]);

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
    if (fileInputRef.current) fileInputRef.current.value = '';
    await startHistoricalUpload({
      courseId: course.courseId,
      selectedFile,
      examYear,
      examMonth,
      qpCode,
      toast,
    });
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
    const qpCodeText = exam.paperCode || exam.qpCode || `${course.courseId}-${exam.examYear}`;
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
    border: '1px solid var(--border-subtle, #DCE2EC)',
    borderRadius: '16px',
    boxShadow: '0 1px 3px rgba(0,0,0,0.06)',
  };

  const neoInset = {
    background: '#FFFFFF',
    border: '1px solid var(--border-default, #DCE2EC)',
    borderRadius: '10px',
    boxShadow: 'none',
    padding: '10px 14px',
    fontSize: '13px',
    color: '#0B1324',
    outline: 'none',
    boxSizing: 'border-box',
    width: '100%',
  };

  return (
    <div style={{ marginTop: '24px', display: 'flex', flexDirection: 'column', gap: '16px' }}>
      <style>{REPLICA_PAPER_CSS}</style>

      {/* ── SECTION HEADER ── */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div>
          <h3 style={{ fontSize: '15px', fontWeight: '700', color: '#0B1324', margin: 0, fontFamily: "'Space Grotesk', sans-serif", display: 'flex', alignItems: 'center', gap: '8px' }}>
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#1D4ED8" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H20v20H6.5a2.5 2.5 0 0 1-2.5-2.5Z"/>
              <path d="M6 6h10"/>
              <path d="M6 10h10"/>
            </svg>
            Historical Papers Archive
          </h3>
          <p style={{ fontSize: '12px', color: '#526079', margin: '3px 0 0 0', fontFamily: "'Inter', sans-serif" }}>
            Upload past exam papers (PDF/scanned). The AI pipeline eradicates watermarks, parses questions into OBE units, and indexes into ChromaDB.
          </p>
        </div>
        <span style={{ fontSize: '12px', fontWeight: 600, color: '#1D4ED8', background: '#E3ECFD', border: '1px solid #C2D3FA', padding: '4px 12px', borderRadius: '999px', whiteSpace: 'nowrap', flexShrink: 0 }}>
          {papers.length} {papers.length === 1 ? 'Paper' : 'Papers'} Archived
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
              border: isDragging ? '2px dashed #1D4ED8' : '2px dashed #DCE2EC',
              borderRadius: '12px',
              padding: '24px',
              textAlign: 'center',
              cursor: isProcessing ? 'wait' : 'pointer',
              background: isDragging ? '#E3ECFD' : '#F4F6FA',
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
            
            <div style={{ marginBottom: '8px', color: '#1D4ED8' }}>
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
                <div style={{ fontWeight: '600', fontSize: '14px', color: '#0B1324' }}>
                  {selectedFile.name}
                </div>
                <div style={{ fontSize: '12px', color: '#526079', marginTop: '4px' }}>
                  {(selectedFile.size / (1024 * 1024)).toFixed(2)} MB • Ready for AI extraction
                </div>
              </div>
            ) : (
              <div>
                <div style={{ fontWeight: '600', fontSize: '14px', color: '#0B1324' }}>
                  Drag & Drop Past Year Question Paper PDF
                </div>
                <div style={{ fontSize: '12px', color: '#526079', marginTop: '4px' }}>
                  Supports scanned multi-page PDFs or high-res images (Watermarks automatically removed)
                </div>
              </div>
            )}
          </div>

          {/* Form Meta Inputs */}
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1.5fr auto', gap: '12px', alignItems: 'flex-end' }}>
            <div>
              <label style={{ display: 'block', fontSize: '11px', fontWeight: 600, color: '#526079', marginBottom: 4 }}>
                Exam Year (Optional)
              </label>
              <input
                type="number"
                min="2010"
                max="2035"
                placeholder="Auto from OCR"
                style={neoInset}
                value={examYear}
                onChange={e => setExamYear(e.target.value)}
                disabled={isProcessing}
              />
            </div>

            <div>
              <label style={{ display: 'block', fontSize: '11px', fontWeight: 600, color: '#526079', marginBottom: 4 }}>
                Month / Session
              </label>
              <select
                style={{ ...neoInset, cursor: 'pointer' }}
                value={examMonth}
                onChange={e => setExamMonth(e.target.value)}
                disabled={isProcessing}
              >
                <option value="">Auto (from OCR)</option>
                <option value="April/May">April / May</option>
                <option value="Nov/Dec">Nov / Dec</option>
                <option value="Jan/Feb">Jan / Feb</option>
              </select>
            </div>

            <div>
              <label style={{ display: 'block', fontSize: '11px', fontWeight: 600, color: '#526079', marginBottom: 4 }}>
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
              background: 'rgba(29,78,216,0.08)',
              border: '1px solid rgba(29,78,216,0.2)',
              borderRadius: '10px',
              padding: '12px 16px',
              display: 'flex',
              alignItems: 'center',
              gap: '12px',
            }}>
              <div style={{ width: 18, height: 18, border: '2px solid #1D4ED8', borderTopColor: 'transparent', borderRadius: '50%', animation: 'aurora-spin 1s linear infinite' }} />
              <div style={{ fontSize: '13px', color: '#142766', fontWeight: 500 }}>
                {processStep}
              </div>
            </div>
          )}
        </form>
      </div>

      {/* ── PAPERS LIST ── */}
      {loading ? (
        <div style={{ textAlign: 'center', padding: '24px', color: '#526079', fontSize: '13px' }}>
          Loading historical papers…
        </div>
      ) : papers.length === 0 ? (
        <div style={{ ...neoCard, padding: '36px', maxWidth: '640px', width: '100%', margin: '0 auto', textAlign: 'center', color: '#526079' }}>
          <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="#526079" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" style={{ margin: '0 auto 10px', display: 'block' }}>
            <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/>
          </svg>
          <div style={{ fontSize: '15px', fontWeight: 600, color: '#0B1324' }}>No Historical Papers Uploaded Yet</div>
          <div style={{ fontSize: '13px', marginTop: '4px', color: '#526079' }}>
            Upload previous university question papers above to build your question archive and enable anti-duplication AI checks.
          </div>
        </div>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '28px' }}>
          {Object.entries(
            papers.reduce((acc, p) => {
              const yr = p.examYear || 'Undated';
              if (!acc[yr]) acc[yr] = [];
              acc[yr].push(p);
              return acc;
            }, {})
          )
            .sort(([a], [b]) => {
              if (a === 'Undated') return 1;
              if (b === 'Undated') return -1;
              return Number(b) - Number(a);
            })
            .map(([year, group]) => (
              <section key={year} style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                  <h3 style={{ fontFamily: 'var(--font-serif)', fontSize: '22px', fontWeight: 600, color: 'var(--text)', margin: 0 }}>
                    {year}
                  </h3>
                  <span style={{ fontSize: '12px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
                    {group.length} {group.length === 1 ? 'paper' : 'papers'}
                  </span>
                  <span style={{ flex: 1, height: '1px', background: 'var(--border)' }} />
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(320px, 1fr))', gap: '16px' }}>
          {group.map((p) => {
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
                      background: 'linear-gradient(135deg, #1D4ED8, #142766)',
                      WebkitBackgroundClip: 'text', WebkitTextFillColor: 'transparent',
                    }}>
                      {p.examMonth} {p.examYear}
                    </span>
                    <span style={{ fontSize: '11px', fontFamily: "'JetBrains Mono', monospace", color: '#526079', background: '#E8EDF7', border: '1px solid #DCE2EC', padding: '2px 6px', borderRadius: '4px' }}>
                      {p.qpCode || 'NO-CODE'}
                    </span>
                  </div>

                  <div style={{ fontSize: '14px', fontWeight: '700', color: '#0B1324', marginTop: '6px' }}>
                    {p.title || `${p.examMonth} ${p.examYear}`}
                  </div>

                  <div style={{ display: 'flex', gap: '6px', marginTop: '10px', flexWrap: 'wrap' }}>
                    <span style={{ fontSize: '11px', background: '#E3ECFD', border: '1px solid #C2D3FA', color: '#142766', padding: '2px 8px', borderRadius: '6px', fontWeight: 600 }}>
                      Total: {qCount} Qs
                    </span>
                    <span style={{ fontSize: '11px', background: '#E3ECFD', border: '1px solid #C2D3FA', color: '#142766', padding: '2px 8px', borderRadius: '6px' }}>
                      Part A: {partACount}
                    </span>
                    <span style={{ fontSize: '11px', background: '#EDF5EE', border: '1px solid #B8D9BC', color: '#2F6B35', padding: '2px 8px', borderRadius: '6px' }}>
                      Part B: {partBCount}
                    </span>
                    {partCCount > 0 && (
                      <span style={{ fontSize: '11px', background: '#FFF0C2', border: '1px solid #E5CE85', color: '#6A4600', padding: '2px 8px', borderRadius: '6px' }}>
                        Part C: {partCCount}
                      </span>
                    )}
                    {p.needsReview && (
                      <span
                        title={p.reviewReason || 'This paper requires admin review'}
                        style={{
                          fontSize: '11px',
                          background: '#FFF0C2',
                          border: '1px solid #92600A',
                          color: '#6A4600',
                          padding: '2px 8px',
                          borderRadius: '6px',
                          fontWeight: 700,
                        }}
                      >
                        ⚠ Needs review
                      </span>
                    )}
                  </div>

                  {p.needsReview && p.reviewReason && (
                    <div style={{
                      marginTop: '8px',
                      fontSize: '11px',
                      color: '#6A4600',
                      background: '#FFF0C2',
                      border: '1px solid #E5CE85',
                      borderRadius: '6px',
                      padding: '5px 8px',
                      lineHeight: 1.4,
                    }}>
                      {p.reviewReason}
                    </div>
                  )}
                </div>

                {/* Actions */}
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', borderTop: '1px solid #DCE2EC', paddingTop: '10px', gap: '6px', flexWrap: 'wrap' }}>
                  <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                    <button
                      onClick={() => setActiveExam(p)}
                      className="btn btn-secondary btn-sm"
                      style={{
                        fontSize: '12px', fontWeight: 600, color: '#1D4ED8',
                        display: 'flex', alignItems: 'center', gap: '6px', padding: '6px 12px',
                      }}
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                        <path d="M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z"/>
                        <circle cx="12" cy="12" r="3"/>
                      </svg>
                      <span>View Replica</span>
                    </button>

                    <button
                      onClick={() => setReviewExam(p)}
                      className="btn btn-secondary btn-sm"
                      style={{
                        fontSize: '12px', fontWeight: 600, color: '#526079',
                        padding: '6px 12px',
                      }}
                    >
                      Review Crops
                    </button>
                  </div>

                  <button
                    onClick={(e) => handleDelete(p.id, p.title || p.qpCode, e)}
                    style={{
                      background: 'transparent', border: 'none', color: '#B42318',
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
              </section>
            ))}
        </div>
      )}

      {/* ── READ-ONLY EXAM REPLICA MODAL ── */}
      {activeExam && (
        <ReplicaModal
          exam={activeExam}
          course={course}
          imgBust={imgBust}
          onClose={() => setActiveExam(null)}
          onRefresh={fetchPapers}
          onReview={() => {
            const e = activeExam;
            setActiveExam(null);
            setReviewExam(e);
          }}
        />
      )}

      {/* ── ADMIN CROP & TAG REVIEW MODAL ── */}
      {reviewExam && (
        <CropReviewModal
          exam={reviewExam}
          course={course}
          onClose={() => setReviewExam(null)}
          onSaved={fetchPapers}
        />
      )}
    </div>
  );
};

const CO_SELECT_OPTIONS = ['', 'CO1', 'CO2', 'CO3', 'CO4', 'CO5', 'CO6'];
const BLOOM_SELECT_OPTIONS = ['', 'K1', 'K2', 'K3', 'K4', 'K5', 'K6'];

/* ─────────────────────────────────────────────────────────────
   READ-ONLY REACT TABLE REPLICA MODAL (WITH FULL MULTI-PAGE PRINT)
   ───────────────────────────────────────────────────────────── */
const ReplicaModal = ({ exam, course, imgBust, onClose, onReview, onRefresh }) => {
  const toast = useToast();
  const printRef = useRef(null);
  const [printing, setPrinting] = useState(false);
  const [retagging, setRetagging] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [localQuestions, setLocalQuestions] = useState(exam.questions || []);

  useEffect(() => {
    setLocalQuestions(exam.questions || []);
  }, [exam]);

  const hasSyllabusUnits = Array.isArray(course?.syllabusUnits) && course.syllabusUnits.length > 0;

  const questions = localQuestions;
  const partA = questions.filter(q => (q.part || '').toUpperCase() === 'A');
  const partB = questions.filter(q => (q.part || '').toUpperCase() === 'B');
  const partC = questions.filter(q => (q.part || '').toUpperCase() === 'C');

  const collegeName = course?.college?.collegeName || 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)';
  const affText = '(Approved by AICTE, New Delhi | Affiliated to Anna University)';
  const qpCodeText = exam.qpCode || `${course?.courseId}-${exam.examYear}`;
  const subjectTitle = `${course?.courseId || ''} — ${course?.courseName || ''}`;

  const suggestedCount = questions.filter(q => (q.tagStatus || 'SUGGESTED') !== 'CONFIRMED').length;

  const handleTagEdit = async (q, field, value) => {
    const nextCo = field === 'co' ? value : (q.co || '');
    const nextBloom = field === 'bloomLevel' ? value : (q.bloomLevel || '');
    setLocalQuestions(prev => prev.map(item =>
      item.id === q.id
        ? { ...item, [field]: value || null, tagStatus: 'CONFIRMED', needsReview: false, reviewReason: null }
        : item
    ));
    try {
      const res = await fetch(`${API_BASE}/questions/${q.id}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          co: nextCo,
          bloomLevel: nextBloom,
          tagStatus: 'CONFIRMED',
          needsReview: false,
          reviewReason: '',
        }),
      });
      if (!res.ok) throw new Error('Failed to save tag');
      toast(`Updated Q${q.questionNumber} (${field === 'co' ? 'CO' : 'Bloom'}) & confirmed.`, 'success');
      if (onRefresh) await onRefresh();
    } catch {
      toast('Could not save tag update.', 'error');
    }
  };

  const handleRetag = async () => {
    setRetagging(true);
    try {
      const res = await fetch(`${API_BASE}/${exam.id}/retag`, { method: 'POST' });
      if (!res.ok) throw new Error('Re-tag failed');
      const updated = await res.json();
      setLocalQuestions(updated.questions || []);
      toast('Re-tagged unconfirmed questions (CONFIRMED tags preserved).', 'success');
      if (onRefresh) await onRefresh();
    } catch {
      toast('Failed to re-tag paper.', 'error');
    } finally {
      setRetagging(false);
    }
  };

  const handleConfirmAll = async () => {
    setConfirming(true);
    try {
      const res = await fetch(`${API_BASE}/${exam.id}/confirm-all`, { method: 'POST' });
      if (!res.ok) throw new Error('Confirm all failed');
      const updated = await res.json();
      setLocalQuestions(updated.questions || []);
      toast('All question tags confirmed.', 'success');
      if (onRefresh) await onRefresh();
    } catch {
      toast('Failed to confirm tags.', 'error');
    } finally {
      setConfirming(false);
    }
  };

  const renderSectionHeading = (part, list) => {
    if (list.length === 0) return null;
    const sampleMarks = list.find(q => q.marks != null)?.marks;
    let label = `PART ${part}`;
    if (part === 'A' && sampleMarks) label += ` — (${list.length} × ${sampleMarks} = ${list.length * sampleMarks} Marks)`;
    else if (part === 'B' && sampleMarks) {
      const pairs = Math.ceil(list.length / 2);
      label += ` — (${pairs} × ${sampleMarks} = ${pairs * sampleMarks} Marks)`;
    } else if (part === 'C' && sampleMarks) {
      const pairs = Math.ceil(list.length / 2);
      label += ` — (${pairs} × ${sampleMarks} = ${pairs * sampleMarks} Marks)`;
    }
    return (
      <tr>
        <td colSpan={5} style={{ textAlign: 'center', fontWeight: 'bold', background: '#fafafa', fontSize: '13px' }}>
          {label}
        </td>
      </tr>
    );
  };

  const renderQuestionRow = (q, key) => {
    const crops = parseCrops(q.cropsJson);
    const isOr = (q.subChoice && q.subChoice.toLowerCase() === 'b') ||
      (q.questionNumber && (q.questionNumber.toLowerCase().includes('(b)') || q.questionNumber.toLowerCase().endsWith('b')));
    const isConfirmed = (q.tagStatus || '').toUpperCase() === 'CONFIRMED';

    const selectStyle = {
      width: '100%',
      padding: '3px 4px',
      fontSize: '11px',
      fontWeight: 600,
      borderRadius: '5px',
      cursor: 'pointer',
      outline: 'none',
      border: isConfirmed
        ? '1px solid #10B981'
        : (q.needsReview ? '1.5px dashed #B42318' : '1px dashed #92600A'),
      background: isConfirmed
        ? '#EDF5EE'
        : (q.needsReview ? '#FDECEB' : '#FFF0C2'),
      color: isConfirmed
        ? '#2F6B35'
        : (q.needsReview ? '#7A150E' : '#6A4600'),
    };

    return (
      <React.Fragment key={key}>
        {isOr && (
          <tr style={{ breakInside: 'avoid', pageBreakInside: 'avoid' }}>
            <td colSpan={5} style={{ textAlign: 'center', fontWeight: 'bold', fontSize: '11.5px', padding: '4px', background: '#fcfcfc', color: '#444' }}>
              (OR)
            </td>
          </tr>
        )}
        <tr style={{ breakInside: 'avoid', pageBreakInside: 'avoid' }}>
          <td style={{ width: '8%', textAlign: 'center', fontWeight: 'bold' }}>
            {q.questionNumber || ''}
            {q.needsReview && (
              <div
                title={q.reviewReason || 'Flagged for review'}
                style={{ fontSize: '10px', color: '#B42318', fontWeight: 700, marginTop: '2px' }}
              >
                ⚠
              </div>
            )}
          </td>
          <td style={{ width: '62%', textAlign: 'left', padding: crops.length > 0 ? '4px 6px' : '6px 8px' }}>
            {crops.length > 0 ? (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                {crops.map((_, ci) => (
                  <img
                    key={ci}
                    className="replica-crop-img"
                    src={`${API_BASE}/questions/${q.id}/images/${ci}?t=${imgBust}`}
                    alt={`Question ${q.questionNumber} part ${ci + 1}`}
                  />
                ))}
              </div>
            ) : (
              <span>{q.text || ''}</span>
            )}
          </td>
          <td style={{ width: '10%', textAlign: 'center', padding: '4px' }}>
            <span className="print-only-val" style={{ display: 'none' }}>{q.co || 'Unassigned'}</span>
            <select
              className="no-print"
              style={selectStyle}
              value={q.co || ''}
              title={q.reviewReason || (isConfirmed ? 'Confirmed' : 'Suggested')}
              onChange={e => handleTagEdit(q, 'co', e.target.value)}
            >
              {CO_SELECT_OPTIONS.map(opt => (
                <option key={opt || 'none'} value={opt}>{opt || 'Unassigned'}</option>
              ))}
            </select>
            <div className="no-print" style={{ fontSize: '9px', marginTop: '2px', color: isConfirmed ? '#2F6B35' : '#6A4600', fontWeight: 600 }}>
              {isConfirmed ? '✓' : 'Suggested'}
            </div>
          </td>
          <td style={{ width: '10%', textAlign: 'center', padding: '4px' }}>
            <span className="print-only-val" style={{ display: 'none' }}>{q.bloomLevel || 'Unassigned'}</span>
            <select
              className="no-print"
              style={selectStyle}
              value={q.bloomLevel || ''}
              title={isConfirmed ? 'Confirmed' : 'Suggested'}
              onChange={e => handleTagEdit(q, 'bloomLevel', e.target.value)}
            >
              {BLOOM_SELECT_OPTIONS.map(opt => (
                <option key={opt || 'none'} value={opt}>{opt || 'Unassigned'}</option>
              ))}
            </select>
            <div className="no-print" style={{ fontSize: '9px', marginTop: '2px', color: isConfirmed ? '#2F6B35' : '#6A4600', fontWeight: 600 }}>
              {isConfirmed ? '✓' : 'Suggested'}
            </div>
          </td>
          <td style={{ width: '10%', textAlign: 'center', fontWeight: 600 }}>
            {q.marks != null ? q.marks : '—'}
          </td>
        </tr>
      </React.Fragment>
    );
  };

  /* ─ Print ALL pages of the replica, waiting for every crop image to load ─ */
  const handlePrint = async () => {
    if (!printRef.current) return;
    setPrinting(true);
    try {
      const printWin = window.open('', '_blank', 'width=900,height=1000');
      if (!printWin) {
        window.print();
        return;
      }
      printWin.document.open();
      printWin.document.write(`<!DOCTYPE html>
<html>
<head>
  <meta charset="utf-8" />
  <title>${exam.examMonth} ${exam.examYear} - ${qpCodeText}</title>
  <style>
    @page { size: A4; margin: 12mm; }
    * { box-sizing: border-box; }
    body { margin: 0; padding: 0; font-family: 'Times New Roman', serif; color: #000; background: #fff; }
    table.obe-paper-grid { width: 100%; border-collapse: collapse; table-layout: fixed; }
    table.obe-paper-grid th, table.obe-paper-grid td { border: 1px solid #222; padding: 5px 6px; vertical-align: middle; }
    table.obe-paper-grid th { background: #f1f3f6 !important; -webkit-print-color-adjust: exact; print-color-adjust: exact; text-align: center; }
    table.obe-paper-grid tr { break-inside: avoid; page-break-inside: avoid; }
    .replica-crop-img { display: block; width: 100%; height: auto; break-inside: avoid; page-break-inside: avoid; }
    .no-print { display: none !important; }
    .print-only-val { display: inline !important; font-size: 12px; }
    thead { display: table-header-group; }
  </style>
</head>
<body>${printRef.current.innerHTML}</body>
</html>`);
      printWin.document.close();

      // Wait for every image in the print window to finish loading
      const imgs = Array.from(printWin.document.images);
      await Promise.all(
        imgs.map(img =>
          img.complete
            ? Promise.resolve()
            : new Promise(resolve => {
                img.addEventListener('load', resolve, { once: true });
                img.addEventListener('error', resolve, { once: true });
              })
        )
      );
      printWin.focus();
      printWin.print();
    } finally {
      setPrinting(false);
    }
  };

  return (
    <div style={{
      position: 'fixed', inset: 0, zIndex: 9999,
      background: 'rgba(11, 19, 36, 0.65)',
      backdropFilter: 'blur(6px)',
      display: 'flex', alignItems: 'center', justifyContent: 'center',
      padding: '24px',
    }} onClick={onClose}>
      <div style={{
        background: '#FFFFFF',
        borderRadius: '20px',
        width: '100%',
        maxWidth: '940px',
        maxHeight: '90vh',
        display: 'flex',
        flexDirection: 'column',
        boxShadow: '0 25px 50px -12px rgba(0, 0, 0, 0.25)',
        overflow: 'hidden',
        border: '1px solid #DCE2EC',
      }} onClick={e => e.stopPropagation()}>
        {/* Modal Top Bar */}
        <div style={{
          padding: '16px 24px',
          borderBottom: '1px solid #DCE2EC',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          background: '#F4F6FA',
        }}>
          <div>
            <span style={{ fontSize: '11px', fontWeight: 700, color: '#1D4ED8', textTransform: 'uppercase', letterSpacing: '0.06em' }}>
              Historical Paper Structural Replica
            </span>
            <h2 style={{ fontSize: '16px', fontWeight: 700, color: '#0B1324', margin: '2px 0 0 0', fontFamily: "'Space Grotesk', sans-serif" }}>
              {exam.examMonth} {exam.examYear} — QP: {qpCodeText} ({course?.courseId})
            </h2>
          </div>

          <div style={{ display: 'flex', gap: '8px', alignItems: 'center', flexWrap: 'wrap' }}>
            <button
              type="button"
              onClick={handleRetag}
              disabled={retagging}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '12px', padding: '7px 12px', fontWeight: 600 }}
              title="Re-tag all SUGGESTED questions without overwriting CONFIRMED values"
            >
              {retagging ? 'Re-tagging…' : 'Re-tag'}
            </button>
            <button
              type="button"
              onClick={handleConfirmAll}
              disabled={confirming || suggestedCount === 0}
              className="btn btn-primary btn-sm"
              style={{ fontSize: '12px', padding: '7px 12px', fontWeight: 600, opacity: (confirming || suggestedCount === 0) ? 0.6 : 1 }}
            >
              {confirming ? 'Confirming…' : `Confirm all${suggestedCount > 0 ? ` (${suggestedCount})` : ''}`}
            </button>
            <button
              type="button"
              onClick={onReview}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '12px', padding: '7px 12px', fontWeight: 600 }}
            >
              Review Crops
            </button>
            <button
              type="button"
              onClick={handlePrint}
              disabled={printing}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '12px', padding: '7px 14px', fontWeight: 600, display: 'flex', alignItems: 'center', gap: '6px' }}
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <polyline points="6 9 6 2 18 2 18 9"/>
                <path d="M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2"/>
                <rect x="6" y="14" width="12" height="8"/>
              </svg>
              {printing ? 'Preparing…' : 'Print'}
            </button>
            <button
              type="button"
              onClick={onClose}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '14px', padding: '6px 12px', fontWeight: 700 }}
            >
              ✕
            </button>
          </div>
        </div>

        {/* No Syllabus Units Warning */}
        {!hasSyllabusUnits && (
          <div style={{
            padding: '8px 24px',
            background: '#FFF0C2',
            borderBottom: '1px solid #92600A',
            color: '#6A4600',
            fontSize: '12px',
            fontWeight: 600,
          }}>
            ⚠ This course has no syllabus units configured — CO cannot be auto-assigned until units are added in Curriculum.
          </div>
        )}

        {/* Paper Container */}
        <div style={{ flex: 1, overflowY: 'auto', padding: '24px', background: '#E8EDF7' }}>
          <div
            ref={printRef}
            className="replica-container"
            style={{
              background: '#FFFFFF',
              padding: '36px 44px',
              borderRadius: '4px',
              boxShadow: '0 4px 20px rgba(0,0,0,0.08)',
              minHeight: '600px',
              border: '1px solid #DCE2EC',
            }}
          >
            {/* Header */}
            <div style={{ textAlign: 'center', marginBottom: '14px', borderBottom: '1.5px solid #000', paddingBottom: '10px' }}>
              <h2 style={{ margin: 0, fontSize: '17px', fontWeight: 'bold', textTransform: 'uppercase' }}>{collegeName}</h2>
              <p style={{ margin: '3px 0 0 0', fontSize: '12px', fontStyle: 'italic' }}>{affText}</p>
              <div style={{ marginTop: '6px', fontSize: '13px', fontWeight: 'bold' }}>
                B.E. / B.Tech. DEGREE EXAMINATIONS, {(exam.examMonth || '').toUpperCase()} {exam.examYear || ''}
              </div>
            </div>

            {/* Meta Table */}
            <table style={{ width: '100%', border: 'none', marginBottom: '12px', fontSize: '13px', fontWeight: 'bold' }}>
              <tbody>
                <tr>
                  <td style={{ border: 'none', padding: '3px 0', width: '55%' }}>SUBJECT: {subjectTitle}</td>
                  <td style={{ border: 'none', padding: '3px 0', width: '45%', textAlign: 'right' }}>QP CODE: {qpCodeText}</td>
                </tr>
                <tr>
                  <td style={{ border: 'none', padding: '3px 0' }}>MAX. MARKS: 100</td>
                  <td style={{ border: 'none', padding: '3px 0', textAlign: 'right' }}>DURATION: 3 HOURS</td>
                </tr>
              </tbody>
            </table>

            {/* Questions Table */}
            <table className="obe-paper-grid" border="1" cellPadding="6" cellSpacing="0">
              <colgroup>
                <col style={{ width: '8%' }} />
                <col style={{ width: '62%' }} />
                <col style={{ width: '10%' }} />
                <col style={{ width: '10%' }} />
                <col style={{ width: '10%' }} />
              </colgroup>
              <thead>
                <tr>
                  <th>Q.No</th>
                  <th style={{ textAlign: 'left' }}>Questions</th>
                  <th>CO</th>
                  <th>Bloom</th>
                  <th>Marks</th>
                </tr>
              </thead>
              <tbody>
                {renderSectionHeading('A', partA)}
                {partA.map((q, i) => renderQuestionRow(q, `A-${q.id || i}`))}
                {renderSectionHeading('B', partB)}
                {partB.map((q, i) => renderQuestionRow(q, `B-${q.id || i}`))}
                {renderSectionHeading('C', partC)}
                {partC.map((q, i) => renderQuestionRow(q, `C-${q.id || i}`))}
              </tbody>
            </table>
          </div>
        </div>

        {/* Modal Footer */}
        <div style={{
          padding: '12px 24px',
          borderTop: '1px solid #DCE2EC',
          background: '#F4F6FA',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          fontSize: '12px',
          color: '#526079',
        }}>
          <div>
            Preserved as original scan crops via <strong>Tess4J + PDFBox</strong> and tagged via <strong>Local Ollama</strong>.
          </div>
          <button type="button" onClick={onClose} className="btn btn-primary btn-sm" style={{ padding: '6px 16px', fontSize: '12px' }}>
            Close Preview
          </button>
        </div>
      </div>
    </div>
  );
};

export default HistoricalPapersArchive;
