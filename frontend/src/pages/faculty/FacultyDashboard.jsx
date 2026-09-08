import React, { useState, useEffect } from 'react';

const FacultyDashboard = ({ onNavigate, currentUser }) => {
  const [stats, setStats] = useState({ coursesAssigned: 0, questionsContributed: 0, examsDrafted: 0 });
  const [recentExams, setRecentExams] = useState([]);
  const [statsLoading, setStatsLoading] = useState(true);

  useEffect(() => {
    if (currentUser?.id) {
      setStatsLoading(true);
      fetch(`http://localhost:8080/api/faculty/${currentUser.id}/stats`)
        .then(res => res.json())
        .then(data => setStats(data))
        .catch(err => console.error('Failed to fetch faculty stats:', err))
        .finally(() => setStatsLoading(false));
    } else {
      setStatsLoading(false);
    }
  }, [currentUser]);

  const fmtDate = d => d ? new Date(d).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' }) : '—';

  return (
    <div style={{ padding: '28px', width: '100%', display: 'flex', flexDirection: 'column', gap: '32px' }}>

      {/* Page heading */}
      <div className="stagger-primary">
        <h1 style={{
          fontSize: '24px', fontWeight: 600,
          color: 'var(--text-primary)',
          fontFamily: "'IBM Plex Serif', serif",
          marginBottom: '4px',
        }}>
          Faculty dashboard
        </h1>
        <p style={{ fontSize: '13px', color: 'var(--ink-muted)', fontFamily: "'IBM Plex Sans', sans-serif" }}>
          Manage your courses, draft exams, and review student outcomes.
        </p>
      </div>

      {/* ── METRICS BLOCK (BENTO GRID) ── */}
      <div className="stagger-secondary bento-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>
        
        {/* PRIMARY — Exams Drafted */}
        <div className="portal-card">
          <div style={{
            fontSize: '11px', fontWeight: 500, color: 'var(--text-muted)',
            fontFamily: "'IBM Plex Sans', sans-serif",
            marginBottom: '8px', letterSpacing: '0.04em',
          }}>
            Exams drafted
          </div>
          <div style={{
            fontSize: '72px', lineHeight: 1,
            fontFamily: "'IBM Plex Mono', monospace",
            fontWeight: 400, color: 'var(--text-main)',
            letterSpacing: '-2px',
          }}>
            {statsLoading ? '—' : stats.examsDrafted}
          </div>
          <div style={{
            marginTop: '6px', fontSize: '12px', color: 'var(--text-muted)',
            fontFamily: "'IBM Plex Sans', sans-serif",
          }}>
            Pending or published this semester
          </div>
        </div>

        {/* SECONDARY — Courses + Questions */}
        {[
          { label: 'Courses assigned',        value: stats.coursesAssigned,       sub: 'Active this semester' },
          { label: 'Questions contributed',   value: stats.questionsContributed,  sub: 'To the question bank' },
        ].map((m, i) => (
          <div key={m.label} className="portal-card">
            <div style={{
              fontSize: '10px', fontWeight: 500, color: 'var(--text-muted)',
              fontFamily: "'IBM Plex Sans', sans-serif",
              letterSpacing: '0.04em', marginBottom: '6px',
            }}>
              {m.label}
            </div>
            <div style={{
              fontSize: '36px', lineHeight: 1,
              fontFamily: "'IBM Plex Mono', monospace",
              fontWeight: 400, color: 'var(--text-main)',
              letterSpacing: '-1px',
            }}>
              {statsLoading ? '—' : m.value}
            </div>
            <div style={{
              marginTop: '4px', fontSize: '11px',
              color: 'var(--text-muted)',
              fontFamily: "'IBM Plex Sans', sans-serif",
            }}>
              {m.sub}
            </div>
          </div>
        ))}
      </div>

      <div className="stagger-tertiary bento-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>
        
        {/* ── QUICK ACTIONS ── */}
        <div className="portal-card" style={{ display: 'flex', flexDirection: 'column', gap: '12px', gridColumn: 'span 1' }}>
          <div style={{
            fontSize: '13px', fontWeight: 500,
            color: 'var(--text-primary)',
            fontFamily: "'IBM Plex Serif', serif",
            marginBottom: '8px'
          }}>
            Quick actions
          </div>
          <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
            {/* Primary action */}
            <button
              id="btn-create-question"
              onClick={() => onNavigate('questions')}
              style={{
                background: 'var(--text-main)',
                color: 'var(--bg-color)',
                border: 'none',
                borderRadius: '8px',
                padding: '12px 20px',
                fontSize: '13px',
                fontWeight: 500,
                cursor: 'pointer',
                fontFamily: "'IBM Plex Sans', sans-serif",
                display: 'flex', alignItems: 'center', gap: '8px',
                transition: 'opacity 0.15s ease',
                width: '100%',
                justifyContent: 'center'
              }}
              onMouseEnter={e => e.currentTarget.style.opacity = '0.8'}
              onMouseLeave={e => e.currentTarget.style.opacity = '1'}
            >
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/>
              </svg>
              Create new question
            </button>

            {/* Secondary action */}
            <button
              id="btn-draft-exam"
              onClick={() => onNavigate('generate')}
              style={{
                background: 'transparent',
                color: 'var(--text-main)',
                border: '1px solid var(--border-subtle)',
                borderRadius: '8px',
                padding: '12px 20px',
                fontSize: '13px',
                fontWeight: 500,
                cursor: 'pointer',
                fontFamily: "'IBM Plex Sans', sans-serif",
                display: 'flex', alignItems: 'center', gap: '8px',
                transition: 'border-color 0.15s ease, color 0.15s ease',
                width: '100%',
                justifyContent: 'center'
              }}
              onMouseEnter={e => { e.currentTarget.style.borderColor = 'var(--primary-accent)'; e.currentTarget.style.color = 'var(--primary-accent)'; }}
              onMouseLeave={e => { e.currentTarget.style.borderColor = 'var(--border-subtle)'; e.currentTarget.style.color = 'var(--text-main)'; }}
            >
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>
              </svg>
              Draft exam paper
            </button>
          </div>
        </div>

        {/* ── RECENT EXAMS ── */}
        <div className="portal-card" style={{ gridColumn: 'span 2', padding: '24px 0', overflow: 'hidden' }}>
          <div style={{
            fontSize: '13px', fontWeight: 500,
            color: 'var(--text-primary)',
            fontFamily: "'IBM Plex Serif', serif",
            marginBottom: '16px',
            paddingLeft: '24px'
          }}>
            Recent exams
          </div>
          <div style={{ overflowX: 'auto' }}>
          {recentExams.length === 0 ? (
            /* Empty state — direction-giving */
            <div style={{
              padding: '48px 32px',
              display: 'flex', flexDirection: 'column',
              alignItems: 'center', gap: '12px', textAlign: 'center',
            }}>
              <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="var(--text-muted)" strokeWidth="1.25" strokeLinecap="round" strokeLinejoin="round">
                <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="9" y1="13" x2="15" y2="13"/><line x1="9" y1="17" x2="13" y2="17"/>
              </svg>
              <div>
                <p style={{
                  fontSize: '14px', fontWeight: 500, color: 'var(--text-main)',
                  fontFamily: "'IBM Plex Sans', sans-serif",
                  marginBottom: '4px',
                }}>
                  No exams drafted yet
                </p>
                <p style={{ fontSize: '12px', color: 'var(--text-muted)', fontFamily: "'IBM Plex Sans', sans-serif" }}>
                  Generate your first exam paper from the question bank.
                </p>
              </div>
              <button
                onClick={() => onNavigate('generate')}
                style={{
                  marginTop: '4px',
                  background: 'var(--text-main)',
                  color: 'var(--bg-color)',
                  border: 'none', borderRadius: '8px',
                  padding: '9px 18px',
                  fontSize: '13px', fontWeight: 500,
                  cursor: 'pointer',
                  fontFamily: "'IBM Plex Sans', sans-serif",
                  transition: 'opacity 0.15s ease',
                }}
                onMouseEnter={e => e.currentTarget.style.opacity = '0.8'}
                onMouseLeave={e => e.currentTarget.style.opacity = '1'}
              >
                Draft your first exam
              </button>
            </div>
          ) : (
            <table style={{ width: '100%', borderCollapse: 'collapse' }}>
              <thead>
                <tr>
                  {['Course', 'Exam name', 'Date drafted', 'Status'].map((col, i) => (
                    <th key={col} style={{
                      padding: '10px 16px',
                      textAlign: i >= 2 ? 'right' : 'left',
                      fontSize: '10px', fontWeight: 500,
                      color: 'var(--ink-faint)',
                      fontFamily: "'IBM Plex Sans', sans-serif",
                      letterSpacing: '0.04em',
                      borderBottom: '1px solid var(--border)',
                    }}>
                      {col}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {recentExams.map((exam, i) => (
                  <tr key={i} style={{ transition: 'background 0.12s ease' }}
                    onMouseEnter={e => e.currentTarget.style.background = 'var(--surface-hover)'}
                    onMouseLeave={e => e.currentTarget.style.background = 'transparent'}
                  >
                    <td style={{ padding: '13px 16px', borderBottom: '1px solid var(--border)', fontSize: '13px', color: 'var(--ink)', fontFamily: "'IBM Plex Sans', sans-serif" }}>
                      {exam.courseName}
                    </td>
                    <td style={{ padding: '13px 16px', borderBottom: '1px solid var(--border)', fontSize: '13px', color: 'var(--ink)', fontFamily: "'IBM Plex Sans', sans-serif" }}>
                      {exam.title}
                    </td>
                    {/* Date — right-aligned, Mono */}
                    <td style={{ padding: '13px 16px', borderBottom: '1px solid var(--border)', fontSize: '12px', color: 'var(--ink-muted)', fontFamily: "'IBM Plex Mono', monospace", textAlign: 'right' }}>
                      {fmtDate(exam.date)}
                    </td>
                    <td style={{ padding: '13px 16px', borderBottom: '1px solid var(--border)', textAlign: 'right' }}>
                      <span className={`badge badge-${exam.statusColor || 'gray'}`}>{exam.status}</span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          </div>
        </div>
      </div>

    </div>
  );
};

export default FacultyDashboard;
