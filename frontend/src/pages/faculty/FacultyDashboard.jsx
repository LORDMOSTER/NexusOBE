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

      fetch(`http://localhost:8080/api/exams/teacher/${currentUser.id}`)
        .then(res => res.ok ? res.json() : [])
        .then(data => setRecentExams(Array.isArray(data) ? data : []))
        .catch(err => console.error('Failed to fetch recent exams:', err));
    } else {
      setStatsLoading(false);
    }
  }, [currentUser]);

  const fmtDate = d => d ? new Date(d).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' }) : '—';

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '1280px', margin: '0 auto', width: '100%' }}>

      {/* ── Page Header ── */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: '16px' }}>
        <div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '4px' }}>
            <h1 style={{ margin: 0, fontSize: '26px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)', letterSpacing: '-0.02em' }}>
              Faculty Workspace
            </h1>
            <span className="badge badge-faculty">
              {currentUser?.department?.departmentName || 'Academic Staff'}
            </span>
          </div>
          <p style={{ margin: 0, fontSize: '13px', color: 'var(--text-muted)' }}>
            Welcome back, <strong>{currentUser?.fullName || 'Faculty Member'}</strong>. Manage your course curriculum, draft OBE question papers, and track question banks.
          </p>
        </div>

        <button 
          className="btn btn-primary"
          onClick={() => onNavigate('generate')}
          style={{ gap: '8px' }}
        >
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
            <polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>
          </svg>
          Generate Exam with AI
        </button>
      </div>

      {/* ── KPI Metric Summary Cards ── */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(240px, 1fr))', gap: '16px' }}>
        
        {/* Exams Drafted */}
        <div className="nx-stat-card">
          <div className="nx-stat-icon-wrap" style={{ background: 'var(--primary-50)', color: 'var(--primary-600)' }}>
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"></path>
              <polyline points="14 2 14 8 20 8"></polyline>
              <line x1="16" y1="13" x2="8" y2="13"></line>
              <line x1="16" y1="17" x2="8" y2="17"></line>
            </svg>
          </div>
          <div>
            <div className="nx-stat-val">{statsLoading ? '—' : stats.examsDrafted}</div>
            <div className="nx-stat-lbl">Exams Drafted</div>
          </div>
        </div>

        {/* Courses Assigned */}
        <div className="nx-stat-card">
          <div className="nx-stat-icon-wrap" style={{ background: 'var(--secondary-50)', color: 'var(--secondary-600)' }}>
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"></path>
              <path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"></path>
            </svg>
          </div>
          <div>
            <div className="nx-stat-val">{statsLoading ? '—' : stats.coursesAssigned}</div>
            <div className="nx-stat-lbl">Assigned Courses</div>
          </div>
        </div>

        {/* Questions Contributed */}
        <div className="nx-stat-card">
          <div className="nx-stat-icon-wrap" style={{ background: '#ecfdf5', color: '#059669' }}>
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <circle cx="12" cy="12" r="10"></circle>
              <line x1="12" y1="8" x2="12" y2="12"></line>
              <line x1="12" y1="16" x2="12.01" y2="16"></line>
            </svg>
          </div>
          <div>
            <div className="nx-stat-val">{statsLoading ? '—' : stats.questionsContributed}</div>
            <div className="nx-stat-lbl">Question Bank Items</div>
          </div>
        </div>
      </div>

      {/* ── Main Content Grid ── */}
      <div style={{ display: 'grid', gridTemplateColumns: '320px 1fr', gap: '20px', alignItems: 'start' }}>
        
        {/* Quick Actions Panel */}
        <div className="card" style={{ padding: '24px', display: 'flex', flexDirection: 'column', gap: '16px' }}>
          <div style={{ borderBottom: '1px solid var(--border-subtle)', paddingBottom: '12px' }}>
            <h2 style={{ margin: 0, fontSize: '16px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
              Quick Actions
            </h2>
            <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px' }}>
              Common faculty generation workflows
            </div>
          </div>

          <button
            id="btn-draft-exam"
            className="btn btn-primary"
            onClick={() => onNavigate('generate')}
            style={{ width: '100%', justifyContent: 'center', padding: '12px 20px', gap: '10px' }}
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>
            </svg>
            Generate Exam with AI
          </button>

          <button
            id="btn-create-question"
            className="btn btn-secondary"
            onClick={() => onNavigate('questions')}
            style={{ width: '100%', justifyContent: 'center', padding: '12px 20px', gap: '10px' }}
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <line x1="12" y1="5" x2="12" y2="19"></line>
              <line x1="5" y1="12" x2="19" y2="12"></line>
            </svg>
            Add to Question Bank
          </button>

          <button
            className="btn btn-secondary"
            onClick={() => onNavigate('courses')}
            style={{ width: '100%', justifyContent: 'center', padding: '12px 20px', gap: '10px' }}
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"></path>
              <path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"></path>
            </svg>
            View My Courses
          </button>
        </div>

        {/* Recent Exams & Generated Papers */}
        <div className="card" style={{ padding: '24px', display: 'flex', flexDirection: 'column', gap: '16px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', borderBottom: '1px solid var(--border-subtle)', paddingBottom: '12px' }}>
            <div>
              <h2 style={{ margin: 0, fontSize: '16px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
                Recent Exam Papers
              </h2>
              <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px' }}>
                Question papers generated or saved in your department
              </div>
            </div>
            <button 
              className="btn btn-secondary btn-sm"
              onClick={() => onNavigate('generate')}
            >
              + New Draft
            </button>
          </div>

          {recentExams.length === 0 ? (
            <div style={{ padding: '48px 32px', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '14px', textAlign: 'center' }}>
              <div style={{
                width: 60, height: 60, borderRadius: 'var(--radius-xl)',
                background: 'var(--primary-50)', color: 'var(--primary-600)',
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                boxShadow: 'var(--shadow-1)'
              }}>
                <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
                  <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"></path>
                  <polyline points="14 2 14 8 20 8"></polyline>
                </svg>
              </div>
              <div>
                <p style={{ fontSize: '15px', fontWeight: '700', color: 'var(--text-primary)', marginBottom: '4px' }}>
                  No exams drafted yet
                </p>
                <p style={{ fontSize: '13px', color: 'var(--text-muted)', maxWidth: '340px' }}>
                  Use the OBE Exam Generator Wizard to create autonomous question papers with Bloom's taxonomy mapping.
                </p>
              </div>
              <button
                className="btn btn-primary"
                onClick={() => onNavigate('generate')}
                style={{ marginTop: '4px' }}
              >
                Draft your first exam →
              </button>
            </div>
          ) : (
            <div className="nx-table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Course Code</th>
                    <th>Exam Title</th>
                    <th style={{ textAlign: 'right' }}>Date Drafted</th>
                    <th style={{ textAlign: 'right' }}>Status</th>
                  </tr>
                </thead>
                <tbody>
                  {recentExams.map((exam, i) => (
                    <tr key={i}>
                      <td>
                        <span className="badge badge-code">{exam.courseId || exam.courseName || 'OBE'}</span>
                      </td>
                      <td style={{ fontWeight: '600', color: 'var(--text-primary)' }}>
                        {exam.title}
                      </td>
                      <td style={{ textAlign: 'right', fontFamily: 'var(--font-mono)', fontSize: '12px', color: 'var(--text-muted)' }}>
                        {fmtDate(exam.date)}
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        <span className="badge badge-blue">{exam.status || 'DRAFT'}</span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

      </div>

    </div>
  );
};

export default FacultyDashboard;
