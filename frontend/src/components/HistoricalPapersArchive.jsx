import React, { useState, useEffect, useRef } from 'react';
import { useToast, useConfirm } from './Notifications';
import CropReviewModal from './CropReviewModal';
import {
  subscribeUploadStore,
  setUploadStoreUser,
  setUploadAreaCourseId,
  getUploadState,
  getCourseQueueJobs,
  getDraftState,
  setDraftState,
  queueHistoricalUploads,
  abortActiveUploadTransfer,
  openStructureCheckModal,
  skipJobConfirmation,
  cancelArchiveJob,
  cancelCourseJobs,
  retryArchiveJob,
  dismissArchiveJob,
  notifyExamDeletedFromStore,
} from '../utils/historicalUploadStore';

const MAX_FILE_BYTES = 25 * 1024 * 1024; // 25 MB per PDF/image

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
@keyframes nxSpin {
  0% { transform: rotate(0deg); }
  100% { transform: rotate(360deg); }
}
.nx-spin {
  animation: nxSpin 1s linear infinite;
}
@media (prefers-reduced-motion: reduce) {
  .nx-spin {
    animation: none;
  }
}
`;

const formatAvailableAfter = (val) => {
  if (!val) return 'after exam session';
  const dt = new Date(val);
  if (Number.isNaN(dt.getTime())) return String(val);
  return dt.toLocaleString('en-GB', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
    hour12: true,
    timeZone: 'Asia/Kolkata',
  }).replace(',', '');
};

const safeJsonParse = (raw) => {
  if (!raw) return null;
  try { return JSON.parse(raw); } catch { return null; }
};

const HistoricalPapersArchive = ({ course, currentUser, onReadinessChanged }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const [papers, setPapers] = useState([]);
  const [readiness, setReadiness] = useState(null);
  const [loading, setLoading] = useState(true);
  const [isDragging, setIsDragging] = useState(false);

  // Synced per-course upload & draft state (survives switching subjects/tabs)
  const [, setStoreTick] = useState(0);
  useEffect(() => {
    setUploadStoreUser(currentUser);
    return subscribeUploadStore(() => setStoreTick(t => t + 1));
  }, [currentUser]);

  const courseId = course?.courseId;

  useEffect(() => {
    setUploadAreaCourseId(courseId || null);
    return () => setUploadAreaCourseId(null);
  }, [courseId]);
  const uploadState = getUploadState(courseId);
  const courseQueueJobs = getCourseQueueJobs(courseId);
  const liveQueueJobs = courseQueueJobs.filter(j => ['QUEUED', 'ANALYZING', 'AWAITING_CONFIRMATION', 'PROCESSING'].includes(j.status));
  const draftState = getDraftState(courseId);
  const selectedFiles = Array.isArray(draftState.selectedFiles) ? draftState.selectedFiles : [];
  const examYear = draftState.examYear;
  const examMonth = draftState.examMonth;
  const qpCode = draftState.qpCode;
  const isProcessing = uploadState.isProcessing;
  const activeJobCount = uploadState.activeJobs?.length || 0;
  const awaitingJobCount = uploadState.awaitingJobs?.length || 0;

  const [fileValidationError, setFileValidationError] = useState('');
  const setSelectedFiles = (files) => setDraftState(courseId, { selectedFiles: files });
  const setExamYear = (val) => setDraftState(courseId, { examYear: val });
  const setExamMonth = (val) => setDraftState(courseId, { examMonth: val });
  const setQpCode = (val) => setDraftState(courseId, { qpCode: val });

  // Modal state
  const [activeExam, setActiveExam] = useState(null);
  const [reviewExam, setReviewExam] = useState(null);
  const [batchConfirming, setBatchConfirming] = useState(false);
  const [imgBust, setImgBust] = useState(() => Date.now());
  const fileInputRef = useRef(null);

  const summarizeQuestionsConfirmEligibility = (qList) => {
    const suggested = (qList || []).filter((q) => (q.tagStatus || 'SUGGESTED').toUpperCase() !== 'CONFIRMED');
    const eligible = [];
    const completeAll = [];
    const skipped = [];
    const incomplete = [];
    suggested.forEach((q) => {
      if (q.marks == null || q.marks <= 0) {
        skipped.push(`Q${q.questionNumber}: missing marks`);
        incomplete.push(q);
      } else if (!q.co) {
        skipped.push(`Q${q.questionNumber}: missing CO`);
        incomplete.push(q);
      } else if (!q.bloomLevel) {
        skipped.push(`Q${q.questionNumber}: missing Bloom level`);
        incomplete.push(q);
      } else {
        completeAll.push(q);
        const lowConf = q.confidence != null
          ? q.confidence < 0.7
          : (Array.isArray(q.reviewReasons) && q.reviewReasons.includes('LOW_CONFIDENCE'));
        if (lowConf) {
          skipped.push(`Q${q.questionNumber}: confidence < 0.70`);
        } else {
          eligible.push(q);
        }
      }
    });
    return { suggested, eligible, completeAll, skipped, incomplete };
  };

  const coursePendingSummary = summarizeQuestionsConfirmEligibility(
    papers.filter((p) => !p.locked).flatMap((p) => p.questions || [])
  );

  const handleConfirmAllCourse = async () => {
    const examsWithSuggested = papers.filter((p) =>
      !p.locked && (p.questions || []).some((q) => (q.tagStatus || 'SUGGESTED').toUpperCase() !== 'CONFIRMED')
    );
    if (examsWithSuggested.length === 0) return;

    const { eligible, completeAll, skipped, incomplete } = coursePendingSummary;
    if (eligible.length === 0 && completeAll.length === 0) {
      setActiveExam(examsWithSuggested[0]);
      toast('Assign missing CO, Bloom level, or Marks before confirming.', 'info');
      return;
    }

    const useManualAll = eligible.length === 0 && completeAll.length > 0;
    const targetConfirmCount = useManualAll ? completeAll.length : eligible.length;
    const skippedAfterManual = useManualAll ? incomplete : skipped;

    const previewMsg = useManualAll
      ? `No items reached >=0.70 AI confidence automatically, so please verify them. Confirm ${completeAll.length} question(s) that already have CO, Bloom, and Marks${incomplete.length > 0 ? ` (${incomplete.length} still missing CO/Bloom/Marks will remain unconfirmed)` : ''}?`
      : (skipped.length > 0
        ? `This will confirm ${eligible.length} high-confidence question(s) across ${examsWithSuggested.length} paper(s), and skip ${skipped.length} (${skipped.slice(0, 4).join('; ')}${skipped.length > 4 ? '; …' : ''}).`
        : `Confirm all ${eligible.length} waiting question(s) across ${examsWithSuggested.length} paper(s)?`);

    const ok = await confirm({
      title: useManualAll
        ? `Confirm ${targetConfirmCount} Reviewed Question(s)`
        : `Confirm All Suggested (${coursePendingSummary.suggested.length})`,
      message: previewMsg,
    });
    if (!ok) return;

    setBatchConfirming(true);
    let totalConfirmed = 0;
    let totalSkipped = 0;
    try {
      const roleHeader = currentUser?.role ? { 'X-User-Role': currentUser.role } : {};
      for (const p of examsWithSuggested) {
        const res = await fetch(`${API_BASE}/${p.id}/confirm-all`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', ...roleHeader },
          body: JSON.stringify({ onlyHighConfidence: !useManualAll }),
        });
        if (res.ok) {
          const d = await res.json();
          totalConfirmed += Number(d.confirmed || 0);
          totalSkipped += Array.isArray(d.skipped) ? d.skipped.length : skippedAfterManual.length;
        }
      }
      toast(
        `Confirmed ${totalConfirmed} question(s)${totalSkipped > 0 ? ` (${totalSkipped} still need CO/Bloom/Marks)` : ''}.`,
        totalConfirmed > 0 ? 'success' : 'info'
      );
      await fetchPapers();
    } catch {
      toast('Error running batch confirmation.', 'error');
    } finally {
      setBatchConfirming(false);
    }
  };

  const handlePromoteAllFromPaper = async (paper) => {
    if (!paper?.id) return;
    try {
      const headers = { 'Content-Type': 'application/json' };
      if (currentUser?.id) headers['X-User-Id'] = String(currentUser.id);
      if (currentUser?.facultyId) headers['X-Faculty-Id'] = currentUser.facultyId;
      if (currentUser?.role) headers['X-User-Role'] = currentUser.role;
      const res = await fetch('http://localhost:8080/api/question-bank/promote', {
        method: 'POST',
        headers,
        body: JSON.stringify({ historicalExamId: paper.id }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not promote paper questions.');
      toast(
        `Added ${data.added || 0} question(s) to Question Bank${data.skippedDuplicates ? ` (${data.skippedDuplicates} duplicates skipped)` : ''}${data.skippedNotEligible ? ` (${data.skippedNotEligible} unconfirmed/hidden skipped)` : ''}.`,
        (data.added || 0) > 0 ? 'success' : 'info'
      );
    } catch (err) {
      toast(err.message || 'Could not promote archive questions.', 'error');
    }
  };

  /* ─ Fetch papers & readiness for current course ─ */
  const fetchPapers = async () => {
    if (!course?.courseId) return;
    setLoading(true);
    try {
      const headers = {};
      if (currentUser?.id) headers['X-User-Id'] = String(currentUser.id);
      if (currentUser?.facultyId) headers['X-Faculty-Id'] = currentUser.facultyId;
      if (currentUser?.role) headers['X-User-Role'] = currentUser.role;
      if (currentUser?.department?.departmentCode) {
        headers['X-Department-Code'] = currentUser.department.departmentCode;
      }

      const [res, rRes] = await Promise.all([
        fetch(`${API_BASE}/course/${encodeURIComponent(course.courseId)}`, { headers }),
        fetch(`http://localhost:8080/api/courses/${encodeURIComponent(course.courseId)}/archive/readiness`, { headers }).catch(() => null),
      ]);
      if (rRes && rRes.ok) {
        const rd = await rRes.json();
        setReadiness(rd);
      }
      if (res.ok) {
        const data = await res.json();
        setPapers(data);
        setImgBust(Date.now());
        onReadinessChanged?.();
        // Keep open modals synced with latest persisted state
        if (activeExam) {
          const updated = data.find(p => p.id === activeExam.id && !p.locked);
          if (updated) setActiveExam(updated);
        }
        if (reviewExam) {
          const updated = data.find(p => p.id === reviewExam.id && !p.locked);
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
    if (e.dataTransfer.files && e.dataTransfer.files.length > 0) {
      validateAndAddFiles(Array.from(e.dataTransfer.files));
    }
  };

  const validateAndAddFiles = (incomingList) => {
    setFileValidationError('');
    const rejected = [];
    const accepted = [...selectedFiles];
    for (const file of incomingList) {
      const validType = file.name.toLowerCase().endsWith('.pdf') || (file.type && file.type.startsWith('image/'));
      if (!validType) {
        rejected.push(`${file.name} (not a PDF or image)`);
        continue;
      }
      if (file.size === 0 || file.size > MAX_FILE_BYTES) {
        rejected.push(`${file.name} (exceeds 25 MB limit or empty)`);
        continue;
      }
      const exists = accepted.some(f => f.name === file.name && f.size === file.size);
      if (!exists) accepted.push(file);
    }
    if (rejected.length > 0) {
      const msg = `Skipped invalid file(s): ${rejected.join(', ')}`;
      setFileValidationError(msg);
      toast(msg, 'warning');
    }
    setSelectedFiles(accepted);
    if (accepted.length > selectedFiles.length) {
      toast(`Added ${accepted.length - selectedFiles.length} file(s) to upload list.`, 'info');
    }
  };

  const removeSelectedFile = (idx, e) => {
    e.stopPropagation();
    setSelectedFiles(selectedFiles.filter((_, i) => i !== idx));
  };

  /* ─ Queue One or Multiple PDFs to Background Archive Executor ─ */
  const handleUpload = async (e) => {
    e.preventDefault();
    if (selectedFiles.length === 0) {
      toast('Please select or drop one or more question paper PDFs.', 'warning');
      return;
    }
    if (fileInputRef.current) fileInputRef.current.value = '';
    setFileValidationError('');
    await queueHistoricalUploads({
      courseId: course.courseId,
      selectedFiles,
      examYear,
      examMonth,
      qpCode,
      currentUser,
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
        notifyExamDeletedFromStore(paperId);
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

      {/* ── SECTION HEADER + ARCHIVE READINESS METER ── */}
      <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>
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
              Past university papers and Nexus-completed papers (auto-archived after their exam session).
            </p>
          </div>
          <span style={{ fontSize: '12px', fontWeight: 600, color: '#1D4ED8', background: '#E3ECFD', border: '1px solid #C2D3FA', padding: '4px 12px', borderRadius: '999px', whiteSpace: 'nowrap', flexShrink: 0 }}>
            {papers.length} {papers.length === 1 ? 'Paper' : 'Papers'} Archived
          </span>
        </div>

        {readiness && (
          <div style={{
            ...neoCard,
            padding: '12px 16px',
            display: 'flex',
            flexDirection: 'column',
            gap: '8px',
          }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                <span style={{
                  fontSize: '11px',
                  fontWeight: 700,
                  padding: '2px 8px',
                  borderRadius: '9999px',
                  background: readiness.level === 'READY' ? '#EDF5EE'
                    : readiness.level === 'GOOD' ? '#E3ECFD'
                    : readiness.level === 'LOW' ? '#FFF0C2' : '#F4F6FA',
                  color: readiness.level === 'READY' ? '#2F6B35'
                    : readiness.level === 'GOOD' ? '#1D4ED8'
                    : readiness.level === 'LOW' ? '#6A4600' : '#526079',
                  border: `1px solid ${readiness.level === 'READY' ? '#B8D9BC'
                    : readiness.level === 'GOOD' ? '#C2D3FA'
                    : readiness.level === 'LOW' ? '#E5CE85' : '#DCE2EC'}`,
                }}>
                  Readiness: {readiness.level}
                </span>
                <span style={{ fontSize: '13px', fontWeight: 600, color: '#0B1324' }}>
                  {readiness.papersVisible} {readiness.papersVisible === 1 ? 'paper' : 'papers'} - {readiness.confirmed} of {readiness.questionsTotal} confirmed ({Math.round(readiness.percentConfirmed || 0)}%)
                </span>
                {readiness.papersLocked > 0 && (
                  <span style={{ fontSize: '12px', color: '#526079' }}>
                    · {readiness.papersLocked} upcoming locked
                  </span>
                )}
              </div>

              {readiness.pending > 0 && (
                <button
                  type="button"
                  disabled={batchConfirming}
                  onClick={handleConfirmAllCourse}
                  style={{
                    background: 'none',
                    border: 'none',
                    color: '#1D4ED8',
                    fontSize: '12.5px',
                    fontWeight: 700,
                    cursor: 'pointer',
                    textDecoration: 'underline',
                    padding: 0,
                  }}
                >
                  Confirm pending ({readiness.pending})
                </button>
              )}
            </div>

            <div style={{ width: '100%', height: '7px', borderRadius: '9999px', background: '#E8EDF7', overflow: 'hidden' }}>
              <div style={{
                width: `${Math.max(0, Math.min(100, readiness.percentConfirmed || 0))}%`,
                height: '100%',
                borderRadius: '9999px',
                background: readiness.level === 'READY' ? '#2F6B35'
                  : readiness.level === 'GOOD' ? '#1D4ED8'
                  : readiness.level === 'LOW' ? '#92600A' : '#8B9BB5',
                transition: 'width 240ms ease',
              }} />
            </div>
          </div>
        )}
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
              multiple
              style={{ display: 'none' }}
              onChange={(e) => {
                if (e.target.files && e.target.files.length > 0) {
                  validateAndAddFiles(Array.from(e.target.files));
                }
              }}
            />
            
            <div style={{ marginBottom: '8px', color: '#1D4ED8' }}>
              {isProcessing ? (
                <svg className="nx-spin" width="34" height="34" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <path d="M21 12a9 9 0 1 1-6.219-8.56" />
                </svg>
              ) : selectedFiles.length > 0 ? (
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
            
            {selectedFiles.length > 0 ? (
              <div style={{ width: '100%', maxWidth: '540px', display: 'flex', flexDirection: 'column', gap: '8px', alignItems: 'center' }}>
                <div style={{ fontWeight: '600', fontSize: '14px', color: '#0B1324' }}>
                  {selectedFiles.length} {selectedFiles.length === 1 ? 'file' : 'files'} ready to queue (click to add more)
                </div>
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px', justifyContent: 'center' }}>
                  {selectedFiles.map((f, idx) => (
                    <span
                      key={`${f.name}_${idx}`}
                      style={{
                        display: 'inline-flex',
                        alignItems: 'center',
                        gap: '6px',
                        padding: '4px 10px',
                        borderRadius: '999px',
                        background: '#FFFFFF',
                        border: '1px solid #C2D3FA',
                        fontSize: '12px',
                        color: '#0B1324',
                        fontWeight: 500,
                      }}
                    >
                      <span>{f.name}</span>
                      <span style={{ color: '#526079', fontSize: '11px' }}>
                        ({(f.size / (1024 * 1024)).toFixed(2)} MB)
                      </span>
                      <button
                        type="button"
                        onClick={(e) => removeSelectedFile(idx, e)}
                        style={{ background: 'none', border: 'none', color: '#B42318', fontWeight: 700, cursor: 'pointer', padding: '0 2px' }}
                        title="Remove file"
                      >
                        ✕
                      </button>
                    </span>
                  ))}
                </div>
              </div>
            ) : (
              <div>
                <div style={{ fontWeight: '600', fontSize: '14px', color: '#0B1324' }}>
                  Drag & Drop Past Year Question Paper PDFs (Multiple Supported)
                </div>
                <div style={{ fontSize: '12px', color: '#526079', marginTop: '4px' }}>
                  Queue multiple PDFs or scans up to 25 MB each. Structure confirmation opens automatically before cropping.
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
              disabled={selectedFiles.length === 0}
              className="btn btn-primary"
              style={{
                padding: '10px 22px',
                height: '42px',
                fontSize: '13px',
                fontWeight: 600,
                opacity: selectedFiles.length === 0 ? 0.6 : 1,
                cursor: selectedFiles.length === 0 ? 'not-allowed' : 'pointer',
              }}
            >
              {selectedFiles.length > 1 ? `Queue ${selectedFiles.length} Papers` : 'Ingest & Parse'}
            </button>
          </div>

          {fileValidationError && (
            <div style={{
              background: '#FDECEB',
              border: '1px solid #F5C2BE',
              borderRadius: '10px',
              padding: '9px 14px',
              fontSize: '12px',
              color: '#B42318',
              fontWeight: 600,
            }}>
              {fileValidationError}
            </div>
          )}

          {/* Sequential Processing Queue Panel (shows ALL queued/running/awaiting/stopped papers + Stop controls) */}
          {(uploadState.transferring || courseQueueJobs.length > 0) && (
            <div style={{
              background: '#F4F6FA',
              border: '1px solid #C2D3FA',
              borderRadius: '14px',
              padding: '14px 16px',
              display: 'flex',
              flexDirection: 'column',
              gap: '10px',
            }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                  <span style={{ fontSize: '13px', fontWeight: 700, color: '#0B1324' }}>
                    Upload &amp; Processing Queue
                  </span>
                  {uploadState.transferring ? (
                    <span style={{
                      fontSize: '11px',
                      fontWeight: 700,
                      padding: '2px 9px',
                      borderRadius: '9999px',
                      background: '#E3ECFD',
                      border: '1px solid #C2D3FA',
                      color: '#1D4ED8',
                    }}>
                      Uploading {uploadState.transferring.fileCount} {uploadState.transferring.fileCount === 1 ? 'file' : 'files'} ({uploadState.transferring.percent}%)
                    </span>
                  ) : (
                    <span style={{
                      fontSize: '11px',
                      fontWeight: 700,
                      padding: '2px 9px',
                      borderRadius: '9999px',
                      background: liveQueueJobs.length > 0 ? '#E3ECFD' : '#FFFFFF',
                      border: '1px solid #C2D3FA',
                      color: liveQueueJobs.length > 0 ? '#1D4ED8' : '#526079',
                    }}>
                      {liveQueueJobs.length > 0
                        ? `${liveQueueJobs.length} ${liveQueueJobs.length === 1 ? 'paper' : 'papers'} in queue · 1-by-1`
                        : `${courseQueueJobs.length} ${courseQueueJobs.length === 1 ? 'paper' : 'papers'}`}
                    </span>
                  )}
                  {activeJobCount + awaitingJobCount > 1 && (
                    <span style={{ fontSize: '11.5px', color: '#526079', fontWeight: 500 }}>
                      ({activeJobCount} processing/queued{awaitingJobCount > 0 ? `, ${awaitingJobCount} awaiting confirmation` : ''})
                    </span>
                  )}
                </div>

                {(uploadState.transferring || liveQueueJobs.length > 1) && (
                  <button
                    type="button"
                    onClick={() => (
                      uploadState.transferring
                        ? abortActiveUploadTransfer()
                        : cancelCourseJobs(courseId, currentUser, toast)
                    )}
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: '5px',
                      padding: '5px 11px',
                      borderRadius: '9999px',
                      border: '1px solid #F5C2BE',
                      background: '#FDECEB',
                      color: '#B42318',
                      fontSize: '11.5px',
                      fontWeight: 700,
                      cursor: 'pointer',
                    }}
                  >
                    <span style={{ width: 8, height: 8, borderRadius: 2, background: '#B42318', display: 'inline-block' }} />
                    {uploadState.transferring ? 'Stop Upload' : 'Stop All'}
                  </button>
                )}
              </div>

              {uploadState.transferring && (
                <div style={{
                  background: '#FFFFFF',
                  border: '1px solid #DCE2EC',
                  borderRadius: '10px',
                  padding: '10px 12px',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '6px',
                }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '10px' }}>
                    <span style={{ fontSize: '12.5px', fontWeight: 600, color: '#0B1324' }}>
                      Uploading {uploadState.transferring.fileCount} file(s) to queue…
                    </span>
                    <span style={{ fontFamily: "'JetBrains Mono', monospace", fontSize: '12px', fontWeight: 700, color: '#1D4ED8' }}>
                      {uploadState.transferring.percent}%
                    </span>
                  </div>
                  <div style={{ width: '100%', height: '6px', borderRadius: '9999px', background: '#E8EDF7', overflow: 'hidden' }}>
                    <div style={{
                      width: `${uploadState.transferring.percent}%`,
                      height: '100%',
                      borderRadius: '9999px',
                      background: 'linear-gradient(90deg, #1D4ED8 0%, #2563EB 100%)',
                      transition: 'width 240ms ease',
                    }} />
                  </div>
                </div>
              )}

              {courseQueueJobs.map((job, idx) => {
                const isRunning = job.status === 'PROCESSING' || job.status === 'ANALYZING';
                const isQueued = job.status === 'QUEUED';
                const isAwaiting = job.status === 'AWAITING_CONFIRMATION';
                const isFailed = job.status === 'FAILED';
                const isCancelled = job.status === 'CANCELLED';
                const isReady = job.status === 'DONE' || job.status === 'NEEDS_REVIEW';
                const pct = Math.max(0, Math.min(100, Number(job.progressPercent) || 0));

                const statusMeta = isRunning
                  ? { label: job.status === 'ANALYZING' ? 'Analyzing' : 'Processing', bg: '#E3ECFD', color: '#1D4ED8', border: '#C2D3FA' }
                  : isQueued
                    ? { label: 'Waiting in Queue', bg: '#EEF2F9', color: '#142766', border: '#C7D2E3' }
                    : isAwaiting
                      ? { label: 'Confirm Structure', bg: '#FFF0C2', color: '#6A4600', border: '#E5CE85' }
                      : isFailed
                        ? { label: 'Failed', bg: '#FDECEB', color: '#B42318', border: '#F5C2BE' }
                        : isCancelled
                          ? { label: 'Stopped', bg: '#F1F5F9', color: '#526079', border: '#CBD5E1' }
                          : { label: 'Ready', bg: '#EDF5EE', color: '#2F6B35', border: '#B8D9BC' };

                return (
                  <div
                    key={job.id}
                    style={{
                      background: '#FFFFFF',
                      border: `1px solid ${isRunning ? '#94B0F3' : '#DCE2EC'}`,
                      borderRadius: '11px',
                      padding: '10px 13px',
                      display: 'flex',
                      flexDirection: 'column',
                      gap: '7px',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '10px', flexWrap: 'wrap' }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '8px', minWidth: 0, flex: 1 }}>
                        <span style={{
                          fontFamily: "'JetBrains Mono', monospace",
                          fontSize: '11px',
                          fontWeight: 700,
                          padding: '2px 7px',
                          borderRadius: '9999px',
                          background: '#F4F6FA',
                          border: '1px solid #DCE2EC',
                          color: '#526079',
                          flexShrink: 0,
                        }}>
                          #{idx + 1}
                        </span>
                        {isRunning && (
                          <span
                            className="nx-spin"
                            style={{
                              width: 14,
                              height: 14,
                              border: '2px solid #1D4ED8',
                              borderTopColor: 'transparent',
                              borderRadius: '50%',
                              flexShrink: 0,
                              display: 'inline-block',
                            }}
                          />
                        )}
                        <span
                          title={job.fileName}
                          style={{
                            fontSize: '13px',
                            fontWeight: 600,
                            color: '#0B1324',
                            overflow: 'hidden',
                            textOverflow: 'ellipsis',
                            whiteSpace: 'nowrap',
                          }}
                        >
                          {job.fileName}
                        </span>
                      </div>

                      <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexShrink: 0 }}>
                        <span style={{
                          fontSize: '11px',
                          fontWeight: 700,
                          padding: '2px 8px',
                          borderRadius: '9999px',
                          background: statusMeta.bg,
                          color: statusMeta.color,
                          border: `1px solid ${statusMeta.border}`,
                        }}>
                          {statusMeta.label}
                        </span>
                        <span style={{
                          fontFamily: "'JetBrains Mono', monospace",
                          fontSize: '12px',
                          fontWeight: 700,
                          color: isFailed ? '#B42318' : isReady ? '#2F6B35' : '#1D4ED8',
                          minWidth: '34px',
                          textAlign: 'right',
                        }}>
                          {pct}%
                        </span>
                        {(isRunning || isQueued || isAwaiting) && (
                          <button
                            type="button"
                            onClick={() => cancelArchiveJob(job.id, currentUser, toast)}
                            title="Stop processing this paper"
                            style={{
                              display: 'inline-flex',
                              alignItems: 'center',
                              gap: '5px',
                              padding: '4px 10px',
                              borderRadius: '9999px',
                              border: '1px solid #F5C2BE',
                              background: '#FDECEB',
                              color: '#B42318',
                              fontSize: '11.5px',
                              fontWeight: 700,
                              cursor: 'pointer',
                            }}
                          >
                            <span style={{ width: 7, height: 7, borderRadius: 1.5, background: '#B42318', display: 'inline-block' }} />
                            Stop
                          </button>
                        )}
                      </div>
                    </div>

                    <div style={{ width: '100%', height: '6px', borderRadius: '9999px', background: '#E8EDF7', overflow: 'hidden' }}>
                      <div style={{
                        width: `${pct}%`,
                        height: '100%',
                        borderRadius: '9999px',
                        background: isFailed
                          ? '#B42318'
                          : isCancelled
                            ? '#94A3B8'
                            : isReady
                              ? '#2F6B35'
                              : isAwaiting
                                ? '#D97706'
                                : 'linear-gradient(90deg, #1D4ED8 0%, #2563EB 100%)',
                        transition: 'width 300ms ease',
                      }} />
                    </div>

                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', flexWrap: 'wrap', fontSize: '11.5px', color: '#526079' }}>
                      <span>
                        {isFailed
                          ? (job.errorMessage || 'Processing failed.')
                          : (job.currentStep || statusMeta.label)}
                      </span>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                        {job.pagesTotal > 0 && (
                          <span style={{ fontFamily: "'JetBrains Mono', monospace", fontSize: '11px' }}>
                            {job.pagesDone || 0}/{job.pagesTotal} pages
                          </span>
                        )}
                        {isAwaiting && (
                          <>
                            <button
                              type="button"
                              onClick={() => skipJobConfirmation(job.id, currentUser, toast)}
                              className="btn btn-secondary btn-sm"
                              style={{ fontSize: '11px', padding: '3px 9px' }}
                            >
                              Use auto
                            </button>
                            <button
                              type="button"
                              onClick={() => openStructureCheckModal(job.id)}
                              className="btn btn-primary btn-sm"
                              style={{ fontSize: '11px', padding: '3px 10px' }}
                            >
                              Check structure
                            </button>
                          </>
                        )}
                        {(isFailed || isCancelled) && (
                          <>
                            <button
                              type="button"
                              onClick={() => retryArchiveJob(job.id, currentUser, toast)}
                              className="btn btn-primary btn-sm"
                              style={{ fontSize: '11px', padding: '3px 10px' }}
                            >
                              Retry
                            </button>
                            <button
                              type="button"
                              onClick={() => dismissArchiveJob(job.id, currentUser)}
                              className="btn btn-secondary btn-sm"
                              style={{ fontSize: '11px', padding: '3px 9px' }}
                            >
                              Dismiss
                            </button>
                          </>
                        )}
                        {isReady && (
                          <button
                            type="button"
                            onClick={() => dismissArchiveJob(job.id, currentUser)}
                            style={{ background: 'none', border: 'none', color: '#526079', fontSize: '11px', fontWeight: 600, cursor: 'pointer', padding: '2px 4px' }}
                          >
                            Clear
                          </button>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </form>
      </div>

      {/* ── COURSE ARCHIVE WAITING FOR CONFIRMATION BANNER ── */}
      {!loading && coursePendingSummary.suggested.length > 0 && (
        <div style={{
          background: '#FFF8E1',
          border: '1px solid #F6D88C',
          borderRadius: '14px',
          padding: '12px 18px',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          gap: '12px',
          flexWrap: 'wrap',
        }}>
          <div style={{ fontSize: '13.5px', fontWeight: 600, color: '#6A4600' }}>
            {coursePendingSummary.suggested.length} {coursePendingSummary.suggested.length === 1 ? 'question is' : 'questions are'} waiting for confirmation
            {coursePendingSummary.eligible.length === 0 && (
              <span style={{ fontWeight: 400, marginLeft: '6px', fontSize: '12.5px' }}>
                ({coursePendingSummary.completeAll.length > 0
                  ? `${coursePendingSummary.completeAll.length} have low AI confidence`
                  : ''}{coursePendingSummary.completeAll.length > 0 && coursePendingSummary.incomplete.length > 0 ? ', ' : ''}{coursePendingSummary.incomplete.length > 0
                  ? `${coursePendingSummary.incomplete.length} missing CO/Bloom/Marks`
                  : ''})
              </span>
            )}
          </div>
          <button
            type="button"
            disabled={batchConfirming}
            onClick={handleConfirmAllCourse}
            className="btn btn-primary btn-sm"
            style={{ fontSize: '12.5px', padding: '7px 14px' }}
          >
            {batchConfirming
              ? 'Confirming…'
              : (coursePendingSummary.eligible.length > 0
                ? `Confirm all (${coursePendingSummary.eligible.length})`
                : (coursePendingSummary.completeAll.length > 0
                  ? `Review & Confirm (${coursePendingSummary.completeAll.length})`
                  : 'Open Replica to Tag'))}
          </button>
        </div>
      )}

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
            if (p.locked) {
              return (
                <div
                  key={`locked_${p.id || p.paperCode}`}
                  style={{
                    ...neoCard,
                    padding: '16px 18px',
                    background: '#F8FAFC',
                    border: '1px dashed #C7D2E3',
                    display: 'flex',
                    flexDirection: 'column',
                    justifyContent: 'space-between',
                    gap: '10px',
                  }}
                >
                  <div>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px' }}>
                      <span style={{
                        display: 'inline-flex',
                        alignItems: 'center',
                        gap: '6px',
                        fontSize: '11px',
                        fontWeight: 700,
                        color: '#526079',
                      }}>
                        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                          <rect x="3" y="11" width="18" height="11" rx="2" ry="2" />
                          <path d="M7 11V7a5 5 0 0 1 10 0v4" />
                        </svg>
                        Locked Until Exam Ends
                      </span>
                      <span style={{ fontSize: '11px', fontFamily: "'JetBrains Mono', monospace", color: '#142766', background: '#E8EDF7', border: '1px solid #DCE2EC', padding: '2px 7px', borderRadius: '4px', fontWeight: 600 }}>
                        {p.paperCode || 'UPCOMING'}
                      </span>
                    </div>

                    <div style={{ fontSize: '14px', fontWeight: 700, color: '#0B1324', marginTop: '10px' }}>
                      Available after {formatAvailableAfter(p.visibleFrom)}
                    </div>
                  </div>

                  <div style={{ fontSize: '11.5px', color: '#526079', borderTop: '1px solid #E2E8F2', paddingTop: '8px' }}>
                    Scheduled Nexus exam paper · questions stay hidden before release
                  </div>
                </div>
              );
            }

            const qCount = p.questions?.length || 0;
            const mainCount = p.questions?.filter(q => (q.part || '').toUpperCase() === 'MAIN').length || 0;
            const partACount = p.questions?.filter(q => (q.part || '').toUpperCase() === 'A').length || 0;
            const partBCount = p.questions?.filter(q => (q.part || '').toUpperCase() === 'B').length || 0;
            const partCCount = p.questions?.filter(q => (q.part || '').toUpperCase() === 'C').length || 0;
            const missingMarksCount = p.questions?.filter(q => q.marks == null).length || 0;
            const isGenerated = (p.source || '').toUpperCase() === 'GENERATED';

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
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '8px' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '6px', flexWrap: 'wrap' }}>
                      <span style={{
                        fontSize: '11px', fontWeight: 700, letterSpacing: '0.05em',
                        background: 'linear-gradient(135deg, #1D4ED8, #142766)',
                        WebkitBackgroundClip: 'text', WebkitTextFillColor: 'transparent',
                      }}>
                        {p.examMonth} {p.examYear}
                      </span>
                      {isGenerated && (
                        <span style={{
                          fontSize: '10.5px',
                          fontWeight: 700,
                          background: '#E3ECFD',
                          color: '#1D4ED8',
                          border: '1px solid #C2D3FA',
                          borderRadius: '9999px',
                          padding: '1px 8px',
                        }}>
                          Generated by Nexus
                        </span>
                      )}
                    </div>
                    <span style={{ fontSize: '11px', fontFamily: "'JetBrains Mono', monospace", color: '#526079', background: '#E8EDF7', border: '1px solid #DCE2EC', padding: '2px 6px', borderRadius: '4px' }}>
                      {p.paperCode || p.qpCode || 'NO-CODE'}
                    </span>
                  </div>

                  <div style={{ fontSize: '14px', fontWeight: '700', color: '#0B1324', marginTop: '6px' }}>
                    {p.title || `${p.examMonth} ${p.examYear}`}
                  </div>

                  <div style={{ display: 'flex', gap: '6px', marginTop: '10px', flexWrap: 'wrap' }}>
                    <span style={{ fontSize: '11px', background: '#E3ECFD', border: '1px solid #C2D3FA', color: '#142766', padding: '2px 8px', borderRadius: '6px', fontWeight: 600 }}>
                      Total: {qCount} Qs
                    </span>
                    {mainCount > 0 && (
                      <span style={{ fontSize: '11px', background: '#E3ECFD', border: '1px solid #C2D3FA', color: '#142766', padding: '2px 8px', borderRadius: '6px' }}>
                        Main: {mainCount}
                      </span>
                    )}
                    {partACount > 0 && (
                      <span style={{ fontSize: '11px', background: '#E3ECFD', border: '1px solid #C2D3FA', color: '#142766', padding: '2px 8px', borderRadius: '6px' }}>
                        Part A: {partACount}
                      </span>
                    )}
                    {partBCount > 0 && (
                      <span style={{ fontSize: '11px', background: '#EDF5EE', border: '1px solid #B8D9BC', color: '#2F6B35', padding: '2px 8px', borderRadius: '6px' }}>
                        Part B: {partBCount}
                      </span>
                    )}
                    {partCCount > 0 && (
                      <span style={{ fontSize: '11px', background: '#FFF0C2', border: '1px solid #E5CE85', color: '#6A4600', padding: '2px 8px', borderRadius: '6px' }}>
                        Part C: {partCCount}
                      </span>
                    )}
                    {missingMarksCount > 0 && (
                      <span style={{ fontSize: '11px', background: '#FFF0C2', border: '1px solid #92600A', color: '#6A4600', padding: '2px 8px', borderRadius: '6px', fontWeight: 600 }}>
                        Marks missing: {missingMarksCount}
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

                    {!isGenerated && (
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
                    )}

                    <button
                      type="button"
                      onClick={() => handlePromoteAllFromPaper(p)}
                      className="btn btn-secondary btn-sm"
                      style={{
                        fontSize: '12px', fontWeight: 600, color: '#2F6B35',
                        padding: '6px 12px',
                      }}
                      title="Promote all confirmed, visible questions from this paper to the Question Bank"
                    >
                      + Add all from this paper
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
  const confirm = useConfirm();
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
  const partMain = questions.filter(q => (q.part || '').toUpperCase() === 'MAIN');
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
    const canConfirm = q.marks != null;
    if (!canConfirm) {
      toast('Enter marks in Review Crops before confirming this question.', 'warning');
    }
    setLocalQuestions(prev => prev.map(item =>
      item.id === q.id
        ? {
            ...item,
            [field]: value || null,
            tagStatus: canConfirm ? 'CONFIRMED' : 'SUGGESTED',
            needsReview: canConfirm ? false : item.needsReview,
            reviewReason: canConfirm ? null : item.reviewReason,
          }
        : item
    ));
    try {
      const res = await fetch(`${API_BASE}/questions/${q.id}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          co: nextCo,
          bloomLevel: nextBloom,
          tagStatus: canConfirm ? 'CONFIRMED' : 'SUGGESTED',
          ...(canConfirm ? { needsReview: false, reviewReason: '' } : {}),
        }),
      });
      if (!res.ok) {
        const errJson = await res.json().catch(() => ({}));
        throw new Error(errJson.error || 'Failed to save tag');
      }
      toast(canConfirm
        ? `Updated Q${q.questionNumber} (${field === 'co' ? 'CO' : 'Bloom'}) & confirmed.`
        : `Updated Q${q.questionNumber} (${field === 'co' ? 'CO' : 'Bloom'}). Still needs marks to confirm.`, canConfirm ? 'success' : 'info');
      if (onRefresh) await onRefresh();
    } catch (err) {
      toast(err.message || 'Could not save tag update.', 'error');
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
    const suggested = questions.filter((q) => (q.tagStatus || 'SUGGESTED').toUpperCase() !== 'CONFIRMED');
    const eligible = [];
    const completeAll = [];
    const skipped = [];
    const incomplete = [];
    suggested.forEach((q) => {
      if (q.marks == null || q.marks <= 0) {
        skipped.push(`Q${q.questionNumber}: missing marks`);
        incomplete.push(q);
      } else if (!q.co) {
        skipped.push(`Q${q.questionNumber}: missing CO`);
        incomplete.push(q);
      } else if (!q.bloomLevel) {
        skipped.push(`Q${q.questionNumber}: missing Bloom level`);
        incomplete.push(q);
      } else {
        completeAll.push(q);
        const lowConf = q.confidence != null
          ? q.confidence < 0.7
          : (Array.isArray(q.reviewReasons) && q.reviewReasons.includes('LOW_CONFIDENCE'));
        if (lowConf) skipped.push(`Q${q.questionNumber}: confidence < 0.70`);
        else eligible.push(q);
      }
    });

    if (eligible.length === 0 && completeAll.length === 0) {
      toast('Assign CO, Bloom level, and Marks to the unassigned questions first.', 'warning');
      return;
    }

    const useManualAll = eligible.length === 0 && completeAll.length > 0;
    const msg = useManualAll
      ? `Confirm ${completeAll.length} reviewed question(s) that already have CO, Bloom, and Marks${incomplete.length > 0 ? ` (${incomplete.length} missing CO/Bloom/Marks will remain unconfirmed)` : ''}?`
      : (skipped.length > 0
        ? `Will confirm ${eligible.length} high-confidence question(s) and skip ${skipped.length}: ${skipped.slice(0, 5).join('; ')}${skipped.length > 5 ? '; …' : ''}.`
        : `Confirm all ${eligible.length} suggested question(s) for this paper?`);

    const ok = await confirm({
      title: useManualAll
        ? `Confirm ${completeAll.length} reviewed question(s)`
        : `Confirm all suggested (${suggested.length})`,
      message: msg,
    });
    if (!ok) return;

    setConfirming(true);
    try {
      const res = await fetch(`${API_BASE}/${exam.id}/confirm-all`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ onlyHighConfidence: !useManualAll }),
      });
      if (!res.ok) throw new Error('Confirm all failed');
      const data = await res.json();
      const updatedExam = data.exam || data;
      setLocalQuestions(updatedExam.questions || []);
      const confCount = data.confirmed ?? (useManualAll ? completeAll.length : eligible.length);
      const skipCount = Array.isArray(data.skipped) ? data.skipped.length : skipped.length;
      toast(`Confirmed ${confCount} question(s)${skipCount > 0 ? `, skipped ${skipCount}` : ''}.`, confCount > 0 ? 'success' : 'info');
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
    const logicalCount = list.filter(q => (q.subChoice || '').toLowerCase() !== 'b').length || list.length;
    let label = part === 'MAIN' ? 'ALL QUESTIONS' : `PART ${part}`;
    if (sampleMarks != null && logicalCount > 0) {
      label += ` — (${logicalCount} × ${sampleMarks} = ${logicalCount * sampleMarks} Marks)`;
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
            ) : (() => {
              const subparts = safeJsonParse(q.subpartsJson);
              const table = safeJsonParse(q.tableJson);
              if (Array.isArray(subparts) && subparts.length > 0) {
                const romans = ['i', 'ii', 'iii'];
                return (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                    {subparts.map((sp, idx) => (
                      <div key={idx} style={{ display: 'flex', justifyContent: 'space-between', gap: '8px' }}>
                        <span><strong>({romans[idx] || idx + 1})</strong> {sp.text}</span>
                        {sp.marks > 0 && <span style={{ fontWeight: 700, whiteSpace: 'nowrap' }}>({sp.marks})</span>}
                      </div>
                    ))}
                    {table && Array.isArray(table.rows) && table.rows.length > 0 && (
                      <table border="1" cellPadding="3" cellSpacing="0" style={{ width: '100%', borderCollapse: 'collapse', fontSize: '11.5px', marginTop: '4px' }}>
                        <tbody>
                          {Array.isArray(table.headers) && table.headers.length > 0 && (
                            <tr>{table.headers.map((h, hi) => <th key={hi}>{h}</th>)}</tr>
                          )}
                          {table.rows.map((r, ri) => (
                            <tr key={ri}>{r.map((c, ci) => <td key={ci}>{c}</td>)}</tr>
                          ))}
                        </tbody>
                      </table>
                    )}
                  </div>
                );
              }
              return (
                <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                  <span>{q.text || ''}</span>
                  {table && Array.isArray(table.rows) && table.rows.length > 0 && (
                    <table border="1" cellPadding="3" cellSpacing="0" style={{ width: '100%', borderCollapse: 'collapse', fontSize: '11.5px', marginTop: '4px' }}>
                      <tbody>
                        {Array.isArray(table.headers) && table.headers.length > 0 && (
                          <tr>{table.headers.map((h, hi) => <th key={hi}>{h}</th>)}</tr>
                        )}
                        {table.rows.map((r, ri) => (
                          <tr key={ri}>{r.map((c, ci) => <td key={ci}>{c}</td>)}</tr>
                        ))}
                      </tbody>
                    </table>
                  )}
                </div>
              );
            })()}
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
            {q.marks != null ? q.marks : (
              <span style={{ fontSize: '10px', background: '#FFF0C2', color: '#6A4600', padding: '2px 5px', borderRadius: '4px', fontWeight: 700 }}>
                Missing
              </span>
            )}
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
              {confirming ? 'Confirming…' : `Confirm all suggested (${suggestedCount})`}
            </button>
            {(exam.source || '').toUpperCase() !== 'GENERATED' && (
              <button
                type="button"
                onClick={onReview}
                className="btn btn-secondary btn-sm"
                style={{ fontSize: '12px', padding: '7px 12px', fontWeight: 600 }}
              >
                Review Crops
              </button>
            )}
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
                {renderSectionHeading('MAIN', partMain)}
                {partMain.map((q, i) => renderQuestionRow(q, `MAIN-${q.id || i}`))}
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
