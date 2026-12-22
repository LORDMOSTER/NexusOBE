import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { SkeletonBlock, SkeletonList } from '../../components/Skeleton';
import StatePanel from '../../components/StatePanel';
import BlurText from '../../components/BlurText';
import CountUp from '../../components/CountUp';
import SpotlightCard from '../../components/SpotlightCard';
import { downloadExamPdf } from '../../utils/examPdf';

const FacultyDashboard = ({ onNavigate, onResumeExam, currentUser }) => {
  const [stats, setStats] = useState({ coursesAssigned: 0, questionsContributed: 0, examsDrafted: 0 });
  const [recentExams, setRecentExams] = useState([]);
  const [searchQuery, setSearchQuery] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadDashboard = useCallback(async (q = '') => {
    if (!currentUser?.id) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError('');
    try {
      const statsRes = await fetch(`http://localhost:8080/api/faculty/${currentUser.id}/stats`);
      if (!statsRes.ok) throw new Error('Unable to load your dashboard metrics.');
      const statsData = await statsRes.json();
      setStats(statsData);

      try {
        const qs = q && q.trim() ? `?q=${encodeURIComponent(q.trim())}` : '';
        const examsRes = await fetch(`http://localhost:8080/api/exams/teacher/${currentUser.id}${qs}`);
        if (examsRes.ok) {
          const examsData = await examsRes.json();
          setRecentExams(Array.isArray(examsData) ? examsData : []);
        }
      } catch {
        setRecentExams([]);
      }
    } catch (err) {
      setError(err.message || 'Network error while loading faculty workspace.');
    } finally {
      setLoading(false);
    }
  }, [currentUser]);

  useEffect(() => { loadDashboard(); }, [loadDashboard]);

  const filteredExams = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return recentExams;
    return recentExams.filter((ex) => {
      const pc = (ex.paperCode || '').toLowerCase();
      const title = (ex.title || '').toLowerCase();
      const cid = (ex.courseId || '').toLowerCase();
      return pc.includes(q) || title.includes(q) || cid.includes(q);
    });
  }, [recentExams, searchQuery]);

  const fmtDate = d => d ? new Date(d).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' }) : '—';
  const fmtExamDate = (d, s) => {
    if (!d) return '';
    const m = String(d).match(/^(\d{4})-(\d{2})-(\d{2})$/);
    const formatted = m ? `${m[3]}-${m[2]}-${m[1]}` : d;
    return s ? `${formatted} (${s})` : formatted;
  };
  const firstName = currentUser?.fullName?.split(' ')[0] || 'Faculty';

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '28px', width: '100%' }}>
      {/* ── BLUSH GREETING PANEL WITH MAIN GENERATE ACTION ── */}
      <section style={{
        background: 'var(--tint)',
        border: '1px solid var(--border)',
        borderRadius: '24px',
        padding: '36px 40px',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: '24px',
        flexWrap: 'wrap',
        boxShadow: 'var(--shadow-1)',
      }}>
        <div>
          <span className="badge badge-faculty" style={{ marginBottom: '12px' }}>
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
          <p style={{ fontSize: '15px', color: 'var(--text-muted)', marginTop: '10px', maxWidth: '520px' }}>
            Draft OBE-aligned examination papers, browse assigned courses, and track your question contributions.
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
          <button
            id="btn-create-question"
            className="btn btn-secondary"
            onClick={() => onNavigate('questions')}
          >
            Question Bank
          </button>
          <button
            className="btn btn-secondary"
            onClick={() => onNavigate('courses')}
          >
            My Courses
          </button>
        </div>
      </section>

      {error ? (
        <StatePanel
          tone="error"
          title="Could not load faculty workspace"
          description={error}
          actionLabel="Retry"
          onAction={loadDashboard}
        />
      ) : (
        <>
          {/* ── STATS AS ONE SLIM STRIP ── */}
          <SpotlightCard
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
              overflow: 'hidden',
            }}
          >
            {[
              { label: 'Exams Drafted', value: stats.examsDrafted },
              { label: 'Assigned Courses', value: stats.coursesAssigned },
              { label: 'Question Bank Items', value: stats.questionsContributed },
            ].map((item, idx) => (
              <div
                key={item.label}
                style={{
                  padding: '20px 28px',
                  borderRight: idx < 2 ? '1px solid var(--border)' : 'none',
                  display: 'flex',
                  alignItems: 'baseline',
                  justifyContent: 'space-between',
                  gap: '12px',
                  flexWrap: 'wrap',
                }}
              >
                <span style={{ fontSize: '12px', fontWeight: 600, letterSpacing: '0.06em', textTransform: 'uppercase', color: 'var(--text-muted)' }}>
                  {item.label}
                </span>
                {loading ? (
                  <SkeletonBlock width="48px" height="28px" radius="8px" />
                ) : (
                  <span style={{ fontFamily: 'var(--font-serif)', fontSize: '30px', fontWeight: 600, color: 'var(--primary)', lineHeight: 1 }}>
                    <CountUp to={item.value} />
                  </span>
                )}
              </div>
            ))}
          </SpotlightCard>

          {/* ── RECENT PAPERS AS A VERTICAL TIMELINE ── */}
          <section className="card" style={{ padding: '28px 32px' }}>
            <div style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: '12px',
              marginBottom: '24px',
              paddingBottom: '14px',
              borderBottom: '1px solid var(--border)',
              flexWrap: 'wrap',
            }}>
              <div>
                <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '22px', fontWeight: 600, color: 'var(--text)', margin: 0 }}>
                  Recent Papers Timeline
                </h2>
                <p style={{ fontSize: '13px', color: 'var(--text-muted)', marginTop: '2px' }}>
                  Chronological log of question papers drafted or saved in your department
                </p>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
                <input
                  type="search"
                  aria-label="Search papers by paper code or title"
                  placeholder="Search by paper code (e.g. CS3551-CAT1)…"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  className="form-input"
                  style={{ width: '270px', padding: '7px 12px', fontSize: '12.5px' }}
                />
                <button className="btn btn-secondary btn-sm" onClick={() => onNavigate('generate')}>
                  + New Draft
                </button>
              </div>
            </div>

            {loading ? (
              <SkeletonList rows={3} rowHeight="64px" />
            ) : filteredExams.length === 0 ? (
              <StatePanel
                title={searchQuery.trim() ? 'No matching question papers' : 'No exams drafted yet'}
                description={searchQuery.trim()
                  ? `No saved papers match "${searchQuery.trim()}".`
                  : 'Use the 3-step Exam Wizard to configure metadata, generate questions, and edit the final printable paper.'}
                actionLabel={searchQuery.trim() ? 'Clear Search' : 'Draft your first exam →'}
                actionVariant="primary"
                onAction={() => searchQuery.trim() ? setSearchQuery('') : onNavigate('generate')}
              />
            ) : (
              <div style={{ position: 'relative', paddingLeft: '28px', display: 'flex', flexDirection: 'column', gap: '20px' }}>
                {/* Vertical connector line */}
                <div style={{
                  position: 'absolute',
                  left: '7px',
                  top: '10px',
                  bottom: '10px',
                  width: '1.5px',
                  background: 'var(--border-strong)',
                }} />

                {filteredExams.map((exam, i) => (
                  <div key={exam.id || i} style={{ position: 'relative', display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: '16px', flexWrap: 'wrap' }}>
                    {/* Timeline dot */}
                    <span style={{
                      position: 'absolute',
                      left: '-26px',
                      top: '6px',
                      width: '11px',
                      height: '11px',
                      borderRadius: '50%',
                      background: i === 0 ? 'var(--primary)' : '#FFFFFF',
                      border: `2px solid ${i === 0 ? 'var(--primary)' : 'var(--accent)'}`,
                    }} />

                    <div style={{ minWidth: 0 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
                        <span style={{ fontFamily: 'var(--font-serif)', fontSize: '17px', fontWeight: 600, color: 'var(--text)' }}>
                          {exam.title}
                        </span>
                        {exam.paperCode && (
                          <span className="badge badge-code" style={{ fontFamily: 'var(--font-mono)', fontWeight: 700 }}>
                            {exam.paperCode}
                          </span>
                        )}
                        <span className="badge badge-code">{exam.courseId || exam.courseName || 'OBE'}</span>
                      </div>
                      <div style={{ fontSize: '12px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)', marginTop: '4px' }}>
                        {exam.examDate ? `Exam: ${fmtExamDate(exam.examDate, exam.session)} · ` : ''}Updated {fmtDate(exam.date)}
                      </div>
                    </div>

                    <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                      {onResumeExam && (
                        <button
                          type="button"
                          className="btn btn-primary btn-sm"
                          onClick={() => onResumeExam(exam.id)}
                        >
                          {exam.status === 'COMPLETED' ? 'Open in Editor' : 'Resume & Edit'}
                        </button>
                      )}
                      {exam.htmlContent && (
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => downloadExamPdf(exam.htmlContent, exam.paperCode || exam.title, { qpCode: exam.paperCode || '' })}
                        >
                          Download PDF
                        </button>
                      )}
                      <span className={exam.status === 'COMPLETED' ? 'badge badge-green' : 'badge badge-blue'}>
                        {exam.status || 'DRAFT'}
                      </span>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>
        </>
      )}
    </div>
  );
};

export default FacultyDashboard;
