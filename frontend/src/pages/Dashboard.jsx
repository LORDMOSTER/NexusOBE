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
  { icon: 'curriculum', title: 'Curriculum Builder',  desc: 'Build 5-unit syllabus modules with OCR image extraction.', accent: '#5B8DEF', accentDim: 'rgba(91,141,239,0.10)' },
  { icon: 'roles',      title: 'Role Management',     desc: 'Assign HOD or Faculty roles dynamically across departments.', accent: '#7C6CF8', accentDim: 'rgba(124,108,248,0.10)' },
  { icon: 'password',   title: 'Password Control',    desc: 'Securely reset faculty credentials to department defaults.', accent: '#2FC2D4', accentDim: 'rgba(47,194,212,0.10)' },
  { icon: 'onboarding', title: 'College Onboarding',  desc: 'Add departments and onboard staff to new institutions.', accent: '#27AE60', accentDim: 'rgba(39,174,96,0.10)' },
];

/* Neumorphic raised card */
const neoCard = {
  background: '#EEF2F7',
  border: 'none',
  borderRadius: '16px',
  padding: '24px',
  boxShadow: '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)',
  transition: 'all 0.20s cubic-bezier(0.4,0,0.2,1)',
};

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
        <h1 style={{ fontFamily: "'Space Grotesk', sans-serif", fontSize: '26px', fontWeight: 700, color: '#2D3748', marginBottom: '6px' }}>
          Overview
        </h1>
        <p style={{ fontSize: '14px', color: '#718096', fontFamily: "'Inter', sans-serif" }}>
          Institution snapshot — real-time metrics.
        </p>
      </div>

      {/* ── METRICS BENTO ── */}
      <div className="stagger-secondary bento-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>

        {/* PRIMARY — Total Faculty */}
        <div style={{
          ...neoCard,
          gridColumn: '1 / -1',
          borderLeft: '4px solid #5B8DEF',
          boxShadow: '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90), -4px 0 16px rgba(91,141,239,0.12)',
        }}>
          <div style={{ fontSize: '11px', fontWeight: 600, color: '#718096', fontFamily: "'Inter', sans-serif", marginBottom: '10px', letterSpacing: '0.08em', textTransform: 'uppercase' }}>
            Total faculty
          </div>
          <div style={{
            fontSize: loading ? '48px' : '72px', lineHeight: 1,
            fontFamily: "'JetBrains Mono', monospace", fontWeight: 400,
            color: '#5B8DEF', letterSpacing: '-2px',
            transition: 'font-size 0.2s ease',
          }}>
            {loading ? '—' : stats.totalFaculty}
          </div>
          <div style={{ marginTop: '8px', fontSize: '12px', color: '#718096', fontFamily: "'Inter', sans-serif" }}>
            Registered across all departments
          </div>
        </div>

        {/* SECONDARY metrics */}
        {[
          { label: 'Departments', value: stats.departments, accent: '#7C6CF8', accentDim: 'rgba(124,108,248,0.12)' },
          { label: 'Courses',     value: stats.courses,     accent: '#2FC2D4', accentDim: 'rgba(47,194,212,0.12)' },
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
              {loading ? '—' : m.value}
            </div>
          </div>
        ))}

        {/* System status */}
        <div style={neoCard}>
          <div style={{ fontSize: '11px', fontWeight: 600, color: '#718096', fontFamily: "'Inter', sans-serif", letterSpacing: '0.08em', marginBottom: '10px', textTransform: 'uppercase' }}>
            System status
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <div style={{
              width: 8, height: 8, borderRadius: '50%',
              background: '#27AE60',
              boxShadow: '0 0 8px rgba(39,174,96,0.70)',
              flexShrink: 0,
              animation: 'aurora-pulse 2s ease-in-out infinite',
            }}/>
            <span style={{ fontSize: '14px', fontWeight: 600, color: '#27AE60', fontFamily: "'Inter', sans-serif" }}>
              All systems online
            </span>
          </div>
        </div>
      </div>

      {/* ── PLATFORM CAPABILITIES ── */}
      <div className="stagger-tertiary">
        <div style={{ fontSize: '13px', fontWeight: 600, color: '#718096', fontFamily: "'Inter', sans-serif", marginBottom: '16px', letterSpacing: '0.06em', textTransform: 'uppercase' }}>
          Platform capabilities
        </div>

        <div className="bento-grid" style={{ gridTemplateColumns: 'repeat(2, 1fr)' }}>
          {CAPABILITIES.map((c, i) => (
            <div
              key={i}
              style={{
                ...neoCard,
                display: 'flex', gap: '16px', alignItems: 'flex-start',
                cursor: 'default',
              }}
              onMouseEnter={e => { e.currentTarget.style.boxShadow = `8px 8px 20px rgba(163,177,198,0.70), -8px -8px 20px rgba(255,255,255,0.95), 0 0 20px ${c.accentDim}`; }}
              onMouseLeave={e => { e.currentTarget.style.boxShadow = '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)'; }}
            >
              <div style={{
                width: 42, height: 42, borderRadius: '12px',
                background: c.accentDim,
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                color: c.accent, flexShrink: 0,
                boxShadow: '2px 2px 6px rgba(163,177,198,0.50), -2px -2px 6px rgba(255,255,255,0.80)',
              }}>
                <CapIcon type={c.icon} />
              </div>
              <div>
                <div style={{ fontSize: '14px', fontWeight: 600, color: '#2D3748', fontFamily: "'Space Grotesk', sans-serif", marginBottom: '5px' }}>
                  {c.title}
                </div>
                <div style={{ fontSize: '13px', color: '#718096', lineHeight: '1.6', fontFamily: "'Inter', sans-serif" }}>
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
