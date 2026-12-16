import React, { useState, useEffect } from 'react';

/* ── Capability icons ── */
const CapIcon = ({ type }) => {
  const p = { fill: 'none', stroke: 'currentColor', strokeWidth: 1.75, strokeLinecap: 'round', strokeLinejoin: 'round' };
  switch (type) {
    case 'roles':
      return <svg width="20" height="20" viewBox="0 0 24 24" {...p}><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M23 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/></svg>;
    case 'password':
      return <svg width="20" height="20" viewBox="0 0 24 24" {...p}><rect x="3" y="11" width="18" height="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg>;
    case 'onboarding':
      return <svg width="20" height="20" viewBox="0 0 24 24" {...p}><path d="M3 9l9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/><polyline points="9 22 9 12 15 12 15 22"/></svg>;
    case 'curriculum':
      return <svg width="20" height="20" viewBox="0 0 24 24" {...p}><path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"/><line x1="9" y1="8" x2="15" y2="8"/><line x1="9" y1="12" x2="15" y2="12"/></svg>;
    default: return null;
  }
};

const CAPABILITIES = [
  { icon: 'curriculum', title: 'Curriculum Builder',  desc: 'Build 5-unit syllabus modules with OCR image extraction.', accent: '#2563EB', accentDim: '#EFF6FF', accentBorder: '#BFDBFE' },
  { icon: 'roles',      title: 'Role Management',     desc: 'Assign HOD or Faculty roles dynamically across departments.', accent: '#4F46E5', accentDim: '#EEF2FF', accentBorder: '#C7D2FE' },
  { icon: 'password',   title: 'Password Control',    desc: 'Securely reset faculty credentials to department defaults.', accent: '#0891B2', accentDim: '#ECFEFF', accentBorder: '#A5F3FC' },
  { icon: 'onboarding', title: 'College Onboarding',  desc: 'Add departments and onboard staff to new institutions.', accent: '#059669', accentDim: '#ECFDF5', accentBorder: '#A7F3D0' },
];

const Dashboard = () => {
  const [stats, setStats] = useState({ totalFaculty: 0, departments: 0, courses: 0 });
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const fetchStats = async () => {
      try {
        const [facultyRes, coursesRes] = await Promise.all([
          fetch('http://localhost:8080/api/faculty/all'),
          fetch('http://localhost:8080/api/courses/all'),
        ]);
        const facultyData = await facultyRes.json();
        const coursesData = await coursesRes.json();
        const totalFaculty = facultyData.length;
        const uniqueDepts = new Set(facultyData.map(u => u.department?.departmentCode).filter(Boolean)).size;
        setStats({ totalFaculty, departments: uniqueDepts, courses: coursesData.length });
      } catch (err) {
        console.error('Dashboard fetch error:', err);
      } finally {
        setLoading(false);
      }
    };
    fetchStats();
  }, []);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '28px', width: '100%' }}>

      {/* Page heading */}
      <div className="stagger-primary">
        <h1 style={{ fontFamily: "var(--font-headline, 'Space Grotesk', sans-serif)", fontSize: '26px', fontWeight: 700, color: 'var(--text-primary, #0F172A)', marginBottom: '6px' }}>
          Overview
        </h1>
        <p style={{ fontSize: '14px', color: 'var(--text-secondary, #475569)', fontFamily: "var(--font-body, 'Inter', sans-serif)" }}>
          Institution snapshot — real-time metrics and operations.
        </p>
      </div>

      {/* ── METRICS BENTO ── */}
      <div className="stagger-secondary bento-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)', gap: '20px' }}>

        {/* PRIMARY — Total Faculty */}
        <div 
          className="card"
          style={{
            gridColumn: '1 / -1',
            background: 'var(--surface-card, #FFFFFF)',
            border: '1px solid var(--border-subtle, #E2E8F0)',
            borderLeft: '5px solid #2563EB',
            borderRadius: 'var(--radius-xl, 16px)',
            boxShadow: 'var(--shadow-1, 0 1px 3px rgba(0,0,0,0.06))',
            padding: '24px 28px',
            position: 'relative',
            overflow: 'hidden',
          }}
        >
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
            <div>
              <div style={{ fontSize: '12px', fontWeight: 700, color: '#2563EB', fontFamily: "var(--font-body, 'Inter', sans-serif)", marginBottom: '8px', letterSpacing: '0.08em', textTransform: 'uppercase' }}>
                Total Faculty
              </div>
              <div style={{
                fontSize: loading ? '48px' : '68px', lineHeight: 1,
                fontFamily: "var(--font-mono, 'JetBrains Mono', monospace)", fontWeight: 700,
                color: '#0F172A', letterSpacing: '-2px',
                transition: 'font-size 0.2s ease',
              }}>
                {loading ? '—' : stats.totalFaculty}
              </div>
              <div style={{ marginTop: '10px', fontSize: '13px', color: '#64748B', fontFamily: "var(--font-body, 'Inter', sans-serif)" }}>
                Registered across all active departments
              </div>
            </div>
            <div style={{
              width: '56px', height: '56px', borderRadius: '14px',
              background: '#EFF6FF', border: '1px solid #BFDBFE',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              color: '#2563EB',
            }}>
              <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/>
                <circle cx="9" cy="7" r="4"/>
                <path d="M23 21v-2a4 4 0 0 0-3-3.87"/>
                <path d="M16 3.13a4 4 0 0 1 0 7.75"/>
              </svg>
            </div>
          </div>
        </div>

        {/* Departments */}
        <div 
          className="card"
          style={{
            background: 'var(--surface-card, #FFFFFF)',
            border: '1px solid var(--border-subtle, #E2E8F0)',
            borderLeft: '5px solid #4F46E5',
            borderRadius: 'var(--radius-xl, 16px)',
            boxShadow: 'var(--shadow-1, 0 1px 3px rgba(0,0,0,0.06))',
            padding: '22px 24px',
          }}
        >
          <div style={{ fontSize: '12px', fontWeight: 700, color: '#4F46E5', fontFamily: "var(--font-body, 'Inter', sans-serif)", letterSpacing: '0.08em', marginBottom: '8px', textTransform: 'uppercase' }}>
            Departments
          </div>
          <div style={{ fontSize: '42px', lineHeight: 1, fontFamily: "var(--font-mono, 'JetBrains Mono', monospace)", fontWeight: 700, color: '#0F172A', letterSpacing: '-1px' }}>
            {loading ? '—' : stats.departments}
          </div>
          <div style={{ marginTop: '8px', fontSize: '12px', color: '#64748B' }}>
            Active academic divisions
          </div>
        </div>

        {/* Courses */}
        <div 
          className="card"
          style={{
            background: 'var(--surface-card, #FFFFFF)',
            border: '1px solid var(--border-subtle, #E2E8F0)',
            borderLeft: '5px solid #0891B2',
            borderRadius: 'var(--radius-xl, 16px)',
            boxShadow: 'var(--shadow-1, 0 1px 3px rgba(0,0,0,0.06))',
            padding: '22px 24px',
          }}
        >
          <div style={{ fontSize: '12px', fontWeight: 700, color: '#0891B2', fontFamily: "var(--font-body, 'Inter', sans-serif)", letterSpacing: '0.08em', marginBottom: '8px', textTransform: 'uppercase' }}>
            Courses
          </div>
          <div style={{ fontSize: '42px', lineHeight: 1, fontFamily: "var(--font-mono, 'JetBrains Mono', monospace)", fontWeight: 700, color: '#0F172A', letterSpacing: '-1px' }}>
            {loading ? '—' : stats.courses}
          </div>
          <div style={{ marginTop: '8px', fontSize: '12px', color: '#64748B' }}>
            Configured curriculums
          </div>
        </div>

        {/* System status */}
        <div 
          className="card"
          style={{
            background: 'var(--surface-card, #FFFFFF)',
            border: '1px solid var(--border-subtle, #E2E8F0)',
            borderLeft: '5px solid #059669',
            borderRadius: 'var(--radius-xl, 16px)',
            boxShadow: 'var(--shadow-1, 0 1px 3px rgba(0,0,0,0.06))',
            padding: '22px 24px',
          }}
        >
          <div style={{ fontSize: '12px', fontWeight: 700, color: '#059669', fontFamily: "var(--font-body, 'Inter', sans-serif)", letterSpacing: '0.08em', marginBottom: '12px', textTransform: 'uppercase' }}>
            System Status
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={{
              width: 10, height: 10, borderRadius: '50%',
              background: '#059669',
              boxShadow: '0 0 10px rgba(5,150,105,0.7)',
              flexShrink: 0,
              animation: 'aurora-pulse 2s ease-in-out infinite',
            }}/>
            <span style={{ fontSize: '15px', fontWeight: 700, color: '#059669', fontFamily: "var(--font-body, 'Inter', sans-serif)" }}>
              All systems online
            </span>
          </div>
          <div style={{ marginTop: '8px', fontSize: '12px', color: '#64748B' }}>
            PostgreSQL & OCR engine operational
          </div>
        </div>
      </div>

      {/* ── PLATFORM CAPABILITIES ── */}
      <div className="stagger-tertiary">
        <div style={{ fontSize: '13px', fontWeight: 700, color: '#475569', fontFamily: "var(--font-body, 'Inter', sans-serif)", marginBottom: '16px', letterSpacing: '0.06em', textTransform: 'uppercase' }}>
          Platform Capabilities
        </div>

        <div className="bento-grid" style={{ gridTemplateColumns: 'repeat(2, 1fr)', gap: '18px' }}>
          {CAPABILITIES.map((c, i) => (
            <div
              key={i}
              className="card"
              style={{
                background: 'var(--surface-card, #FFFFFF)',
                border: '1px solid var(--border-subtle, #E2E8F0)',
                borderRadius: 'var(--radius-xl, 16px)',
                boxShadow: 'var(--shadow-1, 0 1px 3px rgba(0,0,0,0.06))',
                padding: '22px 24px',
                display: 'flex',
                gap: '18px',
                alignItems: 'flex-start',
                cursor: 'default',
                transition: 'all 0.2s cubic-bezier(0.4, 0, 0.2, 1)',
              }}
              onMouseEnter={e => {
                e.currentTarget.style.transform = 'translateY(-3px)';
                e.currentTarget.style.boxShadow = '0 10px 25px -5px rgba(0,0,0,0.08), 0 8px 10px -6px rgba(0,0,0,0.04)';
                e.currentTarget.style.borderColor = c.accentBorder;
              }}
              onMouseLeave={e => {
                e.currentTarget.style.transform = 'none';
                e.currentTarget.style.boxShadow = 'var(--shadow-1, 0 1px 3px rgba(0,0,0,0.06))';
                e.currentTarget.style.borderColor = 'var(--border-subtle, #E2E8F0)';
              }}
            >
              <div style={{
                width: 46, height: 46, borderRadius: '12px',
                background: c.accentDim,
                border: `1px solid ${c.accentBorder}`,
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                color: c.accent, flexShrink: 0,
              }}>
                <CapIcon type={c.icon} />
              </div>
              <div>
                <div style={{ fontSize: '15px', fontWeight: 700, color: '#0F172A', fontFamily: "var(--font-headline, 'Space Grotesk', sans-serif)", marginBottom: '4px' }}>
                  {c.title}
                </div>
                <div style={{ fontSize: '13px', color: '#475569', lineHeight: '1.6', fontFamily: "var(--font-body, 'Inter', sans-serif)" }}>
                  {c.desc}
                </div>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

export default Dashboard;
