import React, { useState, useEffect } from 'react';

/* ── Capability line icons ── */
const CapIcon = ({ type }) => {
  const p = { fill: 'none', stroke: 'currentColor', strokeWidth: 1.75, strokeLinecap: 'round', strokeLinejoin: 'round' };
  switch (type) {
    case 'roles':
      return <svg width="18" height="18" viewBox="0 0 24 24" {...p}><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M23 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/></svg>;
    case 'password':
      return <svg width="18" height="18" viewBox="0 0 24 24" {...p}><rect x="3" y="11" width="18" height="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg>;
    case 'onboarding':
      return <svg width="18" height="18" viewBox="0 0 24 24" {...p}><path d="M3 9l9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/><polyline points="9 22 9 12 15 12 15 22"/></svg>;
    case 'curriculum':
      return <svg width="18" height="18" viewBox="0 0 24 24" {...p}><path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"/><line x1="9" y1="8" x2="15" y2="8"/><line x1="9" y1="12" x2="15" y2="12"/></svg>;
    default: return null;
  }
};

const CAPABILITIES = [
  { icon: 'curriculum', title: 'Curriculum Builder',  desc: 'Build 5-unit syllabus modules with OCR image extraction.', primary: true },
  { icon: 'roles',      title: 'Role Management',     desc: 'Assign HOD or Faculty roles dynamically across departments.' },
  { icon: 'password',   title: 'Password Control',    desc: 'Securely reset faculty credentials to department defaults.' },
  { icon: 'onboarding', title: 'College Onboarding',  desc: 'Add departments and onboard staff to new institutions.' },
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
    <div style={{ display: 'flex', flexDirection: 'column', gap: '32px', width: '100%' }}>

      {/* Page heading */}
      <div className="stagger-primary">
        <h1 style={{
          fontSize: '24px', fontWeight: 600,

          fontFamily: "'IBM Plex Serif', serif",
          marginBottom: '4px',
        }}>
          Overview
        </h1>
        <p style={{ fontSize: '13px', color: 'var(--text-muted)', fontFamily: "'IBM Plex Sans', sans-serif" }}>
          Institution snapshot for today.
        </p>
      </div>

      {/* ── METRICS BLOCK (BENTO) ── */}
      <div className="stagger-secondary bento-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>
        
        {/* PRIMARY metric — Total Faculty */}
        <div className="portal-card" style={{ gridColumn: '1 / -1' }}>
          <div style={{
            fontSize: '11px', fontWeight: 500,
            color: 'var(--text-muted)',
            fontFamily: "'IBM Plex Sans', sans-serif",
            marginBottom: '8px',
            letterSpacing: '0.04em',
          }}>
            Total faculty
          </div>
          <div style={{
            fontSize: loading ? '48px' : '72px',
            lineHeight: 1,
            fontFamily: "'IBM Plex Mono', monospace",
            fontWeight: 400,
            letterSpacing: '-2px',
            transition: 'font-size 0.2s ease',
          }}>
            {loading ? '—' : stats.totalFaculty}
          </div>
          <div style={{
            marginTop: '6px', fontSize: '12px', color: 'var(--text-muted)',
            fontFamily: "'IBM Plex Sans', sans-serif",
          }}>
            Registered across all departments
          </div>
        </div>

        {/* SECONDARY metrics */}
        {[
          { label: 'Departments', value: stats.departments },
          { label: 'Courses', value: stats.courses },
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
                {loading ? '—' : m.value}
              </div>
            </div>
        ))}

        {/* System status */}
        <div className="portal-card">
          <div style={{
            fontSize: '10px', fontWeight: 500, color: 'var(--text-muted)',
            fontFamily: "'IBM Plex Sans', sans-serif",
            letterSpacing: '0.04em', marginBottom: '6px',
          }}>
            System status
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '7px', paddingTop: '6px' }}>
            <div style={{
              width: 7, height: 7, borderRadius: '50%',
              background: 'var(--archive-teal)',
              boxShadow: '0 0 0 2px rgba(62,110,100,0.2)',
              flexShrink: 0,
            }} />
            <span style={{
              fontSize: '13px', fontWeight: 500,
              color: 'var(--archive-teal)',
              fontFamily: "'IBM Plex Sans', sans-serif",
            }}>
              Online
            </span>
          </div>
        </div>
      </div>

      {/* ── PLATFORM CAPABILITIES ── */}
      <div className="stagger-tertiary">
        <div style={{
          fontSize: '13px', fontWeight: 500,
          color: 'var(--text-main)',
          fontFamily: "'IBM Plex Serif', serif",
          marginBottom: '16px',
        }}>
          Platform capabilities
        </div>

        {/* Bento Grid Container for Capabilities */}
        <div className="bento-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>
          {/* Primary capability tile */}
          {(() => {
            const primary = CAPABILITIES[0];
            return (
              <div className="portal-card" style={{
                gridColumn: '1 / -1',
                display: 'flex', gap: '16px', alignItems: 'flex-start',
              }}>
              <div style={{
                width: 36, height: 36, borderRadius: '8px',
                background: 'var(--brass-light)',
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                color: 'var(--brass)', flexShrink: 0,
              }}>
                <CapIcon type={primary.icon} />
              </div>
              <div>
                <div style={{
                  fontSize: '14px', fontWeight: 600,
                  color: 'var(--text-main)',
                  fontFamily: "'IBM Plex Serif', serif",
                  marginBottom: '4px',
                }}>
                  {primary.title}
                </div>
                <div style={{ fontSize: '13px', color: 'var(--text-muted)', lineHeight: '1.55', fontFamily: "'IBM Plex Sans', sans-serif" }}>
                  {primary.desc}
                </div>
              </div>
            </div>
          );
        })()}

          {/* Secondary capability tiles */}
          {CAPABILITIES.slice(1).map((c, i) => (
            <div key={i} className="portal-card" style={{ display: 'flex', gap: '10px', alignItems: 'flex-start', padding: '20px' }}>
              <div style={{ color: 'var(--text-muted)', flexShrink: 0, paddingTop: '1px' }}>
                <CapIcon type={c.icon} />
              </div>
              <div>
                <div style={{
                  fontSize: '12px', fontWeight: 600,
                  color: 'var(--text-main)',
                  fontFamily: "'IBM Plex Sans', sans-serif",
                  marginBottom: '3px',
                }}>
                  {c.title}
                </div>
                <div style={{ fontSize: '11px', color: 'var(--text-muted)', lineHeight: '1.5' }}>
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
