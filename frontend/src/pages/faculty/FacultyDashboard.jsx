import React, { useState, useEffect } from 'react';

const neoCard = {
  background: '#EEF2F7',
  border: 'none',
  borderRadius: '16px',
  padding: '24px',
  boxShadow: '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)',
  transition: 'all 0.20s cubic-bezier(0.4,0,0.2,1)',
};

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
    <div style={{ padding: '28px', width: '100%', display: 'flex', flexDirection: 'column', gap: '28px' }}>

      {/* Page heading */}
      <div className="stagger-primary">
        <h1 style={{ fontFamily: "'Space Grotesk', sans-serif", fontSize: '26px', fontWeight: 700, color: '#2D3748', marginBottom: '6px' }}>
          Faculty dashboard
        </h1>
        <p style={{ fontSize: '14px', color: '#718096', fontFamily: "'Inter', sans-serif" }}>
          Manage your courses, draft exams, and review student outcomes.
        </p>
      </div>

      {/* ── METRICS BENTO ── */}
      <div className="stagger-secondary bento-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>

        {/* Primary — Exams drafted */}
        <div style={{
          ...neoCard,
          borderLeft: '4px solid #7C6CF8',
          boxShadow: '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90), -4px 0 16px rgba(124,108,248,0.12)',
        }}>
          <div style={{ fontSize: '11px', fontWeight: 600, color: '#718096', fontFamily: "'Inter', sans-serif", marginBottom: '10px', letterSpacing: '0.08em', textTransform: 'uppercase' }}>
            Exams drafted
          </div>
          <div style={{ fontSize: '72px', lineHeight: 1, fontFamily: "'JetBrains Mono', monospace", fontWeight: 400, color: '#7C6CF8', letterSpacing: '-2px' }}>
            {statsLoading ? '—' : stats.examsDrafted}
          </div>
          <div style={{ marginTop: '8px', fontSize: '12px', color: '#718096', fontFamily: "'Inter', sans-serif" }}>
            Pending or published this semester
          </div>
        </div>

        {/* Secondary metrics */}
        {[
          { label: 'Courses assigned',      value: stats.coursesAssigned,      sub: 'Active this semester', accent: '#5B8DEF', accentDim: 'rgba(91,141,239,0.12)' },
          { label: 'Questions contributed', value: stats.questionsContributed, sub: 'To the question bank',  accent: '#2FC2D4', accentDim: 'rgba(47,194,212,0.12)' },
        ].map(m => (
          <div key={m.label} style={{
            ...neoCard,
            borderLeft: `4px solid ${m.accent}`,
            boxShadow: `6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90), -4px 0 16px ${m.accentDim}`,
          }}>
            <div style={{ fontSize: '11px', fontWeight: 600, color: '#718096', fontFamily: "'Inter', sans-serif", letterSpacing: '0.08em', marginBottom: '8px', textTransform: 'uppercase' }}>
              {m.label}
            </div>
            <div style={{ fontSize: '40px', lineHeight: 1, fontFamily: "'JetBrains Mono', monospace", fontWeight: 400, color: m.accent, letterSpacing: '-1px' }}>
              {statsLoading ? '—' : m.value}
            </div>
            <div style={{ marginTop: '6px', fontSize: '11px', color: '#718096', fontFamily: "'Inter', sans-serif" }}>
              {m.sub}
            </div>
          </div>
        ))}
      </div>

      {/* ── BOTTOM ROW ── */}
      <div className="stagger-tertiary bento-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>

        {/* Quick Actions */}
        <div style={{ ...neoCard, display: 'flex', flexDirection: 'column', gap: '12px' }}>
          <div style={{ fontSize: '13px', fontWeight: 600, color: '#2D3748', fontFamily: "'Space Grotesk', sans-serif", marginBottom: '4px' }}>
            Quick actions
          </div>

          {/* Generate exam — primary CTA */}
          <button
            id="btn-draft-exam"
            onClick={() => onNavigate('generate')}
            style={{
              background: 'linear-gradient(135deg, #5B8DEF, #7C6CF8)',
              color: '#fff', border: 'none', borderRadius: '10px',
              padding: '12px 20px', fontSize: '13px', fontWeight: 600,
              cursor: 'pointer', fontFamily: "'Inter', sans-serif",
              display: 'flex', alignItems: 'center', gap: '8px',
              width: '100%', justifyContent: 'center',
              transition: 'all 0.20s ease',
              boxShadow: '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)',
            }}
            onMouseEnter={e => e.currentTarget.style.boxShadow = '8px 8px 20px rgba(91,141,239,0.45), -4px -4px 12px rgba(255,255,255,0.70)'}
            onMouseLeave={e => e.currentTarget.style.boxShadow = '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)'}
            onMouseDown={e => e.currentTarget.style.boxShadow = 'inset 4px 4px 10px rgba(91,141,239,0.35)'}
            onMouseUp={e => e.currentTarget.style.boxShadow = '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)'}
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>
            </svg>
            Generate Exam with AI
          </button>

          {/* Question bank — neumorphic secondary */}
          <button
            id="btn-create-question"
            onClick={() => onNavigate('questions')}
            style={{
              background: '#EEF2F7', color: '#2D3748',
              border: 'none',
              borderRadius: '10px', padding: '12px 20px',
              fontSize: '13px', fontWeight: 500,
              cursor: 'pointer', fontFamily: "'Inter', sans-serif",
              display: 'flex', alignItems: 'center', gap: '8px',
              width: '100%', justifyContent: 'center',
              transition: 'all 0.20s ease',
              boxShadow: '3px 3px 8px rgba(163,177,198,0.55), -3px -3px 8px rgba(255,255,255,0.85)',
            }}
            onMouseEnter={e => { e.currentTarget.style.color = '#7C6CF8'; e.currentTarget.style.boxShadow = '4px 4px 10px rgba(163,177,198,0.60), -4px -4px 10px rgba(255,255,255,0.90)'; }}
            onMouseLeave={e => { e.currentTarget.style.color = '#2D3748'; e.currentTarget.style.boxShadow = '3px 3px 8px rgba(163,177,198,0.55), -3px -3px 8px rgba(255,255,255,0.85)'; }}
            onMouseDown={e => e.currentTarget.style.boxShadow = 'inset 3px 3px 8px rgba(163,177,198,0.55), inset -3px -3px 8px rgba(255,255,255,0.85)'}
            onMouseUp={e => e.currentTarget.style.boxShadow = '3px 3px 8px rgba(163,177,198,0.55), -3px -3px 8px rgba(255,255,255,0.85)'}
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/>
            </svg>
            Add to Question Bank
          </button>
        </div>

        {/* Recent Exams */}
        <div style={{ ...neoCard, gridColumn: 'span 2', padding: '24px 0', overflow: 'hidden' }}>
          <div style={{ fontSize: '13px', fontWeight: 600, color: '#2D3748', fontFamily: "'Space Grotesk', sans-serif", marginBottom: '16px', paddingLeft: '24px' }}>
            Recent exams
          </div>

          {recentExams.length === 0 ? (
            <div style={{ padding: '40px 32px', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '14px', textAlign: 'center' }}>
              <div style={{
                width: 56, height: 56, borderRadius: '14px',
                background: 'rgba(124,108,248,0.10)',
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                boxShadow: '3px 3px 8px rgba(163,177,198,0.45), -3px -3px 8px rgba(255,255,255,0.80)',
              }}>
                <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#7C6CF8" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                  <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/>
                </svg>
              </div>
              <div>
                <p style={{ fontSize: '14px', fontWeight: 600, color: '#2D3748', fontFamily: "'Inter', sans-serif", marginBottom: '5px' }}>
                  No exams drafted yet
                </p>
                <p style={{ fontSize: '13px', color: '#718096', fontFamily: "'Inter', sans-serif" }}>
                  Generate your first exam paper using AI.
                </p>
              </div>
              <button
                onClick={() => onNavigate('generate')}
                style={{
                  marginTop: '4px',
                  background: 'linear-gradient(135deg, #5B8DEF, #7C6CF8)',
                  color: '#fff', border: 'none', borderRadius: '10px',
                  padding: '10px 20px', fontSize: '13px', fontWeight: 600,
                  cursor: 'pointer', fontFamily: "'Inter', sans-serif",
                  boxShadow: '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)',
                  transition: 'box-shadow 0.20s ease',
                }}
                onMouseEnter={e => e.currentTarget.style.boxShadow = '8px 8px 20px rgba(91,141,239,0.45), -4px -4px 12px rgba(255,255,255,0.70)'}
                onMouseLeave={e => e.currentTarget.style.boxShadow = '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)'}
              >
                Draft your first exam →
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
                      fontSize: '10px', fontWeight: 600,
                      color: '#A0AEC0', fontFamily: "'Inter', sans-serif",
                      letterSpacing: '0.08em', textTransform: 'uppercase',
                      borderBottom: '1px solid rgba(163,177,198,0.25)',
                      background: 'rgba(163,177,198,0.10)',
                    }}>
                      {col}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {recentExams.map((exam, i) => (
                  <tr key={i}
                    onMouseEnter={e => e.currentTarget.style.background = 'rgba(91,141,239,0.05)'}
                    onMouseLeave={e => e.currentTarget.style.background = 'transparent'}
                    style={{ transition: 'background 0.12s ease' }}
                  >
                    <td style={{ padding: '13px 16px', borderBottom: '1px solid rgba(163,177,198,0.20)', fontSize: '13px', color: '#2D3748', fontFamily: "'Inter', sans-serif" }}>{exam.courseName}</td>
                    <td style={{ padding: '13px 16px', borderBottom: '1px solid rgba(163,177,198,0.20)', fontSize: '13px', color: '#2D3748', fontFamily: "'Inter', sans-serif" }}>{exam.title}</td>
                    <td style={{ padding: '13px 16px', borderBottom: '1px solid rgba(163,177,198,0.20)', fontSize: '12px', color: '#718096', fontFamily: "'JetBrains Mono', monospace", textAlign: 'right' }}>{fmtDate(exam.date)}</td>
                    <td style={{ padding: '13px 16px', borderBottom: '1px solid rgba(163,177,198,0.20)', textAlign: 'right' }}>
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
  );
};

export default FacultyDashboard;
