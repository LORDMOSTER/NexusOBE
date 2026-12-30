import React, { useState, useEffect, useCallback, useMemo, useContext, useRef } from 'react';
import { SkeletonBlock, SkeletonList } from '../../components/Skeleton';
import StatePanel from '../../components/StatePanel';
import BlurText from '../../components/BlurText';
import CountUp from '../../components/CountUp';
import SpotlightCard from '../../components/SpotlightCard';
import { SettingsContext } from '../../context/SettingsContext';
import { useToast, useConfirm } from '../../components/Notifications';
import { downloadExamPdf } from '../../utils/examPdf';
import {
  VaultLockedModal,
  VaultReasonModal,
  downloadExamDocxWithVault,
} from '../../components/exam/VaultModals';

const API_DASHBOARD = 'http://localhost:8080/api/dashboard/faculty';
const API_EXAMS = 'http://localhost:8080/api/exams';

function formatCountdown(examDateStr) {
  if (!examDateStr) return null;
  const m = String(examDateStr).match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (!m) return null;
  const target = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]));
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const diffDays = Math.round((target.getTime() - today.getTime()) / (1000 * 60 * 60 * 24));
  if (diffDays < 0) return { label: 'passed', tone: 'neutral' };
  if (diffDays === 0) return { label: 'today', tone: 'danger' };
  if (diffDays === 1) return { label: 'in 1 day', tone: 'amber' };
  if (diffDays <= 3) return { label: `in ${diffDays} days`, tone: 'amber' };
  return { label: `in ${diffDays} days`, tone: 'blue' };
}

function fmtShortDate(d) {
  if (!d) return '—';
  const m = String(d).match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (m) return `${m[3]}-${m[2]}-${m[1]}`;
  return new Date(d).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
}

const ProgressDot = ({ label, done }) => (
  <span
    style={{
      display: 'inline-flex',
      alignItems: 'center',
      gap: '4px',
      fontSize: '12px',
      fontWeight: 600,
      color: done ? '#2F6B35' : '#526079',
    }}
  >
    <span
      aria-hidden="true"
      style={{
        width: '16px',
        height: '16px',
        borderRadius: '9999px',
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        fontSize: '10px',
        background: done ? '#EDF5EE' : '#F4F6FA',
        border: `1px solid ${done ? '#B8D9BC' : '#DCE2EC'}`,
        color: done ? '#2F6B35' : '#526079',
      }}
    >
      {done ? '✓' : '○'}
    </span>
    <span>{label}</span>
  </span>
);

const FacultyDashboard = ({ onNavigate, onResumeExam, currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();
  const { featureFlags } = useContext(SettingsContext) || {};

  const [kpis, setKpis] = useState({ drafts: 0, completed: 0, dueSoon: 0, needsReview: 0 });
  const [attention, setAttention] = useState([]);
  const [papers, setPapers] = useState([]);
  const [courses, setCourses] = useState([]);
  const [openMenuId, setOpenMenuId] = useState(null);
  const [downloadingId, setDownloadingId] = useState(null);
  const [vaultChallenge, setVaultChallenge] = useState(null);

  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [examTypeFilter, setExamTypeFilter] = useState('ALL');
  const [courseFilter, setCourseFilter] = useState('ALL');

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const menuContainerRef = useRef(null);

  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  useEffect(() => {
    if (!openMenuId) return;
    const onDocClick = (e) => {
      if (menuContainerRef.current && !menuContainerRef.current.contains(e.target)) {
        setOpenMenuId(null);
      }
    };
    document.addEventListener('mousedown', onDocClick);
    return () => document.removeEventListener('mousedown', onDocClick);
  }, [openMenuId]);

  useEffect(() => {
    fetch('http://localhost:8080/api/courses/all')
      .then((r) => (r.ok ? r.json() : []))
      .then((list) => setCourses(Array.isArray(list) ? list : []))
      .catch(() => setCourses([]));
  }, []);

  const loadDashboard = useCallback(async () => {
    if (!currentUser?.id) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError('');
    try {
      const params = new URLSearchParams({
        teacherId: String(currentUser.id),
        status: statusFilter,
        course: courseFilter,
        examType: examTypeFilter,
        q: searchQuery.trim(),
        page: '0',
        size: '50',
      });
      const res = await fetch(`${API_DASHBOARD}?${params.toString()}`, { headers: authHeaders });
      if (!res.ok) throw new Error('Unable to load your faculty dashboard.');
      const data = await res.json();
      setKpis(data.kpis || { drafts: 0, completed: 0, dueSoon: 0, needsReview: 0 });
      setAttention(Array.isArray(data.attention) ? data.attention : []);
      setPapers(Array.isArray(data.papers?.items) ? data.papers.items : []);
    } catch (err) {
      setError(err.message || 'Network error while loading faculty workspace.');
    } finally {
      setLoading(false);
    }
  }, [currentUser?.id, statusFilter, courseFilter, examTypeFilter, searchQuery, authHeaders]);

  useEffect(() => {
    const tId = setTimeout(() => { loadDashboard(); }, 150);
    return () => clearTimeout(tId);
  }, [loadDashboard]);

  const handleDownloadPaper = async (paper, { vaultReason, vaultReasonText } = {}) => {
    setOpenMenuId(null);
    setDownloadingId(paper.id);
    try {
      const params = new URLSearchParams();
      if (vaultReason) params.set('reason', vaultReason);
      if (vaultReasonText) params.set('reasonText', vaultReasonText);
      if (vaultReason) params.set('action', 'EXPORT_PDF');
      const qs = params.toString() ? `?${params.toString()}` : '';

      const res = await fetch(`${API_EXAMS}/${paper.id}${qs}`, { headers: authHeaders });
      if (res.status === 423) {
        const d = await res.json().catch(() => ({}));
        setVaultChallenge({ ...d, examId: paper.id, paper, targetAction: 'EXPORT_PDF' });
        return;
      }
      if (!res.ok) throw new Error('Could not load paper HTML.');
      const full = await res.json();
      if (!full?.htmlContent) {
        toast?.('This draft has no generated content yet. Click Continue to generate.', 'info');
        return;
      }
      const ok = downloadExamPdf(full.htmlContent, full.paperCode || full.title, {
        qpCode: full.paperCode || '',
        approvalFooter: full.approvalStatus === 'APPROVED' ? (full.approvalFooter || '') : '',
        confidentialHeader: full.sealedConfidentialHeader || '',
      });
      if (!ok) {
        toast?.('Pop-up blocked. Allow pop-ups to download the PDF.', 'warning');
      }
    } catch (err) {
      toast?.(err.message || 'Download failed.', 'error');
    } finally {
      setDownloadingId(null);
    }
  };

  const handleDownloadWord = async (paper, { vaultReason, vaultReasonText } = {}) => {
    setOpenMenuId(null);
    setDownloadingId(paper.id);
    try {
      await downloadExamDocxWithVault({
        examId: paper.id,
        authHeaders,
        toast,
        vaultReason,
        vaultReasonText,
        fallbackFilename: `${paper.code || 'exam'}.docx`,
        onVaultGate: (challenge) => setVaultChallenge({ ...challenge, paper }),
      });
    } catch (err) {
      toast?.(err.message || 'Word export failed.', 'error');
    } finally {
      setDownloadingId(null);
    }
  };

  const handleVaultUnlock = async (reason, reasonText, challenge) => {
    if (challenge.targetAction === 'EXPORT_DOCX') {
      setVaultChallenge(null);
      await handleDownloadWord(challenge.paper, { vaultReason: reason, vaultReasonText: reasonText });
      return;
    }
    if (challenge.targetAction === 'EXPORT_PDF') {
      setVaultChallenge(null);
      await handleDownloadPaper(challenge.paper, { vaultReason: reason, vaultReasonText: reasonText });
      return;
    }
    setVaultChallenge(null);
    onResumeExam?.(challenge.examId);
  };

  const handleEmergencyUnseal = async (examId, reason) => {
    const res = await fetch(`${API_EXAMS}/${examId}/emergency-unseal`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', ...authHeaders },
      body: JSON.stringify({ reason }),
    });
    const d = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(d.error || 'Emergency unseal failed.');
    setVaultChallenge(null);
    toast?.('Paper emergency-unsealed and HOD notified.', 'success');
    await loadDashboard();
  };

  const handleDuplicatePaper = async (paper) => {
    setOpenMenuId(null);
    try {
      const res = await fetch(`${API_EXAMS}/${paper.id}/duplicate`, {
        method: 'POST',
        headers: authHeaders,
      });
      if (!res.ok) {
        const d = await res.json().catch(() => ({}));
        throw new Error(d.error || 'Could not duplicate paper configuration.');
      }
      const created = await res.json();
      toast?.(`Duplicated configuration into new draft (${created.paperCode}).`, 'success');
      await loadDashboard();
    } catch (err) {
      toast?.(err.message || 'Duplicate failed.', 'error');
    }
  };

  const handleDeletePaper = async (paper) => {
    setOpenMenuId(null);
    const ok = await confirm?.({
      title: 'Delete Exam Paper?',
      message: `Delete ${paper.code || paper.title}? This removes the paper and its chat history permanently.`,
    });
    if (!ok) return;
    try {
      const res = await fetch(`${API_EXAMS}/${paper.id}`, {
        method: 'DELETE',
        headers: authHeaders,
      });
      if (!res.ok) throw new Error('Failed to delete paper.');
      toast?.('Paper deleted.', 'info');
      await loadDashboard();
    } catch (err) {
      toast?.(err.message || 'Could not delete paper.', 'error');
    }
  };

  const draftsGroup = useMemo(
    () => papers.filter((p) => p.status !== 'COMPLETED'),
    [papers]
  );
  const completedGroup = useMemo(
    () => papers.filter((p) => p.status === 'COMPLETED'),
    [papers]
  );

  const firstName = currentUser?.fullName?.split(' ')[0] || 'Faculty';
  const isFiltered = statusFilter !== 'ALL' || examTypeFilter !== 'ALL' || courseFilter !== 'ALL' || searchQuery.trim() !== '';

  const renderPaperGroup = (heading, items) => {
    if (items.length === 0) return null;
    return (
      <section style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
          <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '20px', fontWeight: 600, color: '#0B1324', margin: 0 }}>
            {heading}
          </h2>
          <span className="badge badge-blue" style={{ fontSize: '12px', fontWeight: 700 }}>{items.length}</span>
          <span style={{ flex: 1, height: '1px', background: 'var(--border)' }} />
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(360px, 1fr))', gap: '16px' }}>
          {items.map((p) => {
            const countdown = formatCountdown(p.examDate);
            const isCompleted = p.status === 'COMPLETED';
            const prog = p.progress || {};
            const menuOpen = openMenuId === p.id;
            const countdownColors = countdown?.tone === 'danger'
              ? { bg: '#FDECEB', color: '#B42318', border: '#F5C2BE' }
              : countdown?.tone === 'amber'
                ? { bg: '#FFF0C2', color: '#6A4600', border: '#E5CE85' }
                : countdown?.tone === 'blue'
                  ? { bg: '#E3ECFD', color: '#1D4ED8', border: '#C2D3FA' }
                  : { bg: '#F4F6FA', color: '#526079', border: '#DCE2EC' };

            return (
              <article
                key={p.id}
                className="card"
                style={{
                  padding: '20px',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '16px',
                  background: '#FFFFFF',
                  border: '1px solid #DCE2EC',
                  borderRadius: '16px',
                  position: 'relative',
                }}
              >
                {/* Top Meta Row */}
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '8px' }}>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: '8px', alignItems: 'center' }}>
                    {p.code && (
                      <span className="badge badge-code" style={{ fontFamily: 'var(--font-mono)', fontSize: '12px', fontWeight: 700 }}>
                        {p.code}
                      </span>
                    )}
                    <span className="badge badge-blue" style={{ fontSize: '12px', fontWeight: 600 }}>
                      {p.examType || 'CAT1'}
                    </span>
                    {p.needsReview && (
                      <span className="badge badge-amber" style={{ fontSize: '12px', fontWeight: 600 }}>
                        Needs review
                      </span>
                    )}
                    {p.vaultState === 'SEALED' && (
                      <span
                        className="badge badge-red"
                        title={p.releaseAtDisplay ? `Locked until ${p.releaseAtDisplay} IST` : 'Sealed in Vault'}
                        style={{ fontSize: '12px', fontWeight: 700 }}
                      >
                        🔒 Sealed
                      </span>
                    )}
                  </div>
                  <span style={{ fontSize: '12px', color: '#526079', whiteSpace: 'nowrap' }}>
                    Updated {fmtShortDate(p.updatedAt)}
                  </span>
                </div>

                {/* Course & Title */}
                <div>
                  <div style={{ fontSize: '16px', fontWeight: 700, color: '#0B1324', lineHeight: 1.35 }}>
                    {p.courseCode ? `${p.courseCode} — ` : ''}{p.courseName || p.title || 'Question Paper'}
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginTop: '8px', flexWrap: 'wrap', fontSize: '14px', color: '#526079' }}>
                    <span>Exam: {fmtShortDate(p.examDate)}{p.session ? ` (${p.session})` : ''}</span>
                    {countdown && (
                      <span style={{
                        fontSize: '12px',
                        fontWeight: 700,
                        padding: '2px 8px',
                        borderRadius: '999px',
                        background: countdownColors.bg,
                        color: countdownColors.color,
                        border: `1px solid ${countdownColors.border}`,
                      }}>
                        {countdown.label}
                      </span>
                    )}
                  </div>
                </div>

                {/* Progress Line */}
                <div style={{ display: 'flex', gap: '12px', flexWrap: 'wrap', padding: '10px 12px', background: '#F4F6FA', borderRadius: '10px', border: '1px solid #E8EDF7' }}>
                  <ProgressDot label="Config" done={Boolean(prog.config)} />
                  <ProgressDot label="Part A" done={Boolean(prog.partA)} />
                  <ProgressDot label="Part B" done={Boolean(prog.partB)} />
                  {prog.partC && <ProgressDot label="Part C" done={Boolean(prog.partC)} />}
                  <ProgressDot label="Review" done={Boolean(prog.review)} />
                </div>

                {/* Primary Action + Overflow Menu */}
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', paddingTop: '4px' }}>
                  {isCompleted ? (
                    <button
                      type="button"
                      disabled={downloadingId === p.id}
                      onClick={() => (p.hasHtml ? handleDownloadPaper(p) : onResumeExam?.(p.id))}
                      className="btn btn-primary btn-sm"
                      style={{ fontSize: '14px', padding: '8px 16px' }}
                    >
                      {downloadingId === p.id ? 'Preparing…' : (p.hasHtml ? 'Download' : 'View')}
                    </button>
                  ) : (
                    <button
                      type="button"
                      onClick={() => onResumeExam?.(p.id)}
                      className="btn btn-primary btn-sm"
                      style={{ fontSize: '14px', padding: '8px 16px' }}
                    >
                      Continue
                    </button>
                  )}

                  <div style={{ position: 'relative' }} ref={menuOpen ? menuContainerRef : null}>
                    <button
                      type="button"
                      onClick={() => setOpenMenuId(menuOpen ? null : p.id)}
                      className="btn btn-secondary btn-sm"
                      aria-label={`More actions for ${p.code || p.title}`}
                      style={{ padding: '6px 12px', fontSize: '16px', fontWeight: 700, lineHeight: 1 }}
                    >
                      ⋯
                    </button>
                    {menuOpen && (
                      <div
                        style={{
                          position: 'absolute',
                          right: 0,
                          bottom: '110%',
                          zIndex: 40,
                          minWidth: '160px',
                          background: '#FFFFFF',
                          border: '1px solid #DCE2EC',
                          borderRadius: '12px',
                          boxShadow: '0 12px 28px rgba(11, 19, 36, 0.16)',
                          padding: '6px',
                          display: 'flex',
                          flexDirection: 'column',
                          gap: '2px',
                        }}
                      >
                        <button
                          type="button"
                          onClick={() => { setOpenMenuId(null); onResumeExam?.(p.id); }}
                          className="btn btn-secondary btn-sm"
                          style={{ justifyContent: 'flex-start', border: 'none', boxShadow: 'none', fontSize: '13px' }}
                        >
                          Open / View
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDuplicatePaper(p)}
                          className="btn btn-secondary btn-sm"
                          style={{ justifyContent: 'flex-start', border: 'none', boxShadow: 'none', fontSize: '13px' }}
                        >
                          Duplicate
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDownloadPaper(p)}
                          className="btn btn-secondary btn-sm"
                          style={{ justifyContent: 'flex-start', border: 'none', boxShadow: 'none', fontSize: '13px' }}
                        >
                          Download PDF
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDownloadWord(p)}
                          className="btn btn-secondary btn-sm"
                          style={{ justifyContent: 'flex-start', border: 'none', boxShadow: 'none', fontSize: '13px' }}
                        >
                          Download Word (.docx)
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDeletePaper(p)}
                          className="btn btn-secondary btn-sm"
                          style={{ justifyContent: 'flex-start', border: 'none', boxShadow: 'none', fontSize: '13px', color: '#B42318' }}
                        >
                          Delete
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      </section>
    );
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', width: '100%' }}>
      {/* ── HERO HEADER ── */}
      <section style={{
        background: 'var(--tint)',
        border: '1px solid var(--border)',
        borderRadius: '24px',
        padding: '32px 36px',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: '24px',
        flexWrap: 'wrap',
        boxShadow: 'var(--shadow-1)',
      }}>
        <div>
          <span className="badge badge-faculty" style={{ marginBottom: '12px', fontSize: '12px' }}>
            {currentUser?.department?.departmentName || 'Academic Staff'}
          </span>
          <h1 style={{
            fontFamily: 'var(--font-serif)',
            fontSize: 'clamp(28px, 3vw, 36px)',
            fontWeight: 600,
            color: 'var(--text)',
            lineHeight: 1.15,
            letterSpacing: '-0.025em',
            margin: 0,
          }}>
            <BlurText text={`Welcome back, ${firstName}`} />
          </h1>
          <div className="page-title-rule" />
          <p style={{ fontSize: '15px', color: 'var(--text-muted)', marginTop: '8px', maxWidth: '560px' }}>
            Track upcoming exam dates, continue active drafts, and export audited question papers.
          </p>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>
          <button
            id="btn-draft-exam"
            className="btn btn-primary btn-lg"
            onClick={() => onNavigate('generate')}
          >
            Generate Exam with AI
          </button>
          {featureFlags?.questionBank && (
            <button
              id="btn-create-question"
              className="btn btn-secondary"
              onClick={() => onNavigate('questions')}
            >
              Question Bank
            </button>
          )}
          {featureFlags?.courseAllocation && (
            <button
              className="btn btn-secondary"
              onClick={() => onNavigate('courses')}
            >
              My Courses
            </button>
          )}
        </div>
      </section>

      {error ? (
        <StatePanel
          tone="error"
          title="Could not load faculty dashboard"
          description={error}
          actionLabel="Retry"
          onAction={loadDashboard}
        />
      ) : (
        <>
          {/* ── KPI CARDS ── */}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(210px, 1fr))', gap: '16px' }}>
            {[
              { label: 'Drafts', value: kpis.drafts, color: '#1D4ED8' },
              { label: 'Completed', value: kpis.completed, color: '#2F6B35' },
              { label: 'Due Soon (≤3d)', value: kpis.dueSoon, color: '#92600A' },
              { label: 'Needs Review', value: kpis.needsReview, color: '#B42318' },
            ].map((item) => (
              <SpotlightCard key={item.label} style={{ padding: '20px 24px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
                <span style={{ fontSize: '12px', fontWeight: 700, letterSpacing: '0.05em', textTransform: 'uppercase', color: '#526079' }}>
                  {item.label}
                </span>
                {loading ? (
                  <SkeletonBlock width="56px" height="32px" radius="8px" />
                ) : (
                  <span style={{ fontFamily: 'var(--font-serif)', fontSize: '32px', fontWeight: 600, color: item.color, lineHeight: 1 }}>
                    <CountUp to={item.value || 0} />
                  </span>
                )}
              </SpotlightCard>
            ))}
          </div>

          {/* ── NEEDS ATTENTION STRIP ── */}
          {!loading && attention.length > 0 && (
            <section style={{
              background: '#FFF8E1',
              border: '1px solid #F6D88C',
              borderRadius: '16px',
              padding: '16px 20px',
              display: 'flex',
              flexDirection: 'column',
              gap: '8px',
            }}>
              <div style={{ fontSize: '14px', fontWeight: 700, color: '#6A4600' }}>
                Needs Attention ({attention.length})
              </div>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: '8px' }}>
                {attention.map((a, idx) => (
                  <button
                    key={idx}
                    type="button"
                    onClick={() => {
                      if (a.type === 'PAPER_REQUEST' || a.type === 'REQUEST_CHANGES' || a.type === 'REQUEST_REVIEW') {
                        onNavigate?.('requests');
                      } else {
                        onResumeExam?.(a.examId);
                      }
                    }}
                    className="btn btn-secondary btn-sm"
                    style={{
                      background: '#FFFFFF',
                      borderColor: '#E5CE85',
                      color: '#6A4600',
                      fontSize: '13px',
                      padding: '6px 12px',
                    }}
                  >
                    {a.type === 'DUE_SOON'
                      ? 'Due Soon'
                      : a.type === 'PAPER_REQUEST'
                        ? 'Paper Request'
                        : a.type === 'REQUEST_CHANGES'
                          ? 'Changes Requested'
                          : a.type === 'REQUEST_REVIEW'
                            ? 'Awaiting Approval'
                            : 'Stale Draft'} · {a.title} →
                  </button>
                ))}
              </div>
            </section>
          )}

          {/* ── FILTER BAR WITH SEARCH ── */}
          <section className="card" style={{ padding: '16px 20px', display: 'flex', gap: '12px', flexWrap: 'wrap', alignItems: 'center' }}>
            <input
              type="search"
              aria-label="Search papers by paper code or course"
              placeholder="Search paper code or course (e.g. CS3351)…"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              className="form-input"
              style={{ flex: '1 1 240px', fontSize: '14px', padding: '9px 12px' }}
            />
            <select
              aria-label="Filter by status"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              className="form-input"
              style={{ width: '160px', fontSize: '14px', padding: '9px 12px' }}
            >
              <option value="ALL">All Statuses</option>
              <option value="DRAFT">Drafts</option>
              <option value="COMPLETED">Completed</option>
            </select>
            <select
              aria-label="Filter by exam type"
              value={examTypeFilter}
              onChange={(e) => setExamTypeFilter(e.target.value)}
              className="form-input"
              style={{ width: '160px', fontSize: '14px', padding: '9px 12px' }}
            >
              <option value="ALL">All Exam Types</option>
              <option value="CAT1">CAT-1</option>
              <option value="CAT2">CAT-2</option>
              <option value="ESE">End Semester</option>
            </select>
            <select
              aria-label="Filter by course"
              value={courseFilter}
              onChange={(e) => setCourseFilter(e.target.value)}
              className="form-input"
              style={{ width: '210px', fontSize: '14px', padding: '9px 12px' }}
            >
              <option value="ALL">All Courses</option>
              {courses.map((c) => (
                <option key={c.courseId} value={c.courseId}>
                  {c.courseId} — {c.courseName}
                </option>
              ))}
            </select>
            {isFiltered && (
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => {
                  setSearchQuery('');
                  setStatusFilter('ALL');
                  setExamTypeFilter('ALL');
                  setCourseFilter('ALL');
                }}
              >
                Reset
              </button>
            )}
          </section>

          {/* ── GROUPED PAPER CARDS ── */}
          {loading ? (
            <div className="card" style={{ padding: '24px' }}>
              <SkeletonList rows={4} rowHeight="72px" />
            </div>
          ) : papers.length === 0 ? (
            <StatePanel
              title={isFiltered ? 'No matching question papers' : 'No question papers yet'}
              description={isFiltered
                ? 'Try clearing or adjusting your search and filters.'
                : 'Start the 4-step guided wizard to configure metadata, generate validated questions, and export your first printable PDF.'}
              actionLabel={isFiltered ? 'Clear Filters' : 'Create your first paper'}
              actionVariant="primary"
              onAction={() => {
                if (isFiltered) {
                  setSearchQuery('');
                  setStatusFilter('ALL');
                  setExamTypeFilter('ALL');
                  setCourseFilter('ALL');
                } else {
                  onNavigate('generate');
                }
              }}
            />
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '28px' }}>
              {renderPaperGroup('Drafts', draftsGroup)}
              {renderPaperGroup('Completed', completedGroup)}
            </div>
          )}
        </>
      )}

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
    </div>
  );
};

export default FacultyDashboard;
