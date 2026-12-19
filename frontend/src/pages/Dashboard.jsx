import React, { useState, useEffect, useCallback } from 'react';
import { SkeletonBlock } from '../components/Skeleton';
import StatePanel from '../components/StatePanel';
import BlurText from '../components/BlurText';
import CountUp from '../components/CountUp';
import SpotlightCard from '../components/SpotlightCard';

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
    case 'header':
      return <svg width="18" height="18" viewBox="0 0 24 24" {...p}><rect x="3" y="3" width="18" height="4" rx="1"/><line x1="3" y1="11" x2="21" y2="11"/><line x1="3" y1="15" x2="12" y2="15"/></svg>;
    default: return null;
  }
};

const CAPABILITIES = [
  { icon: 'curriculum', target: 'curriculum',    title: 'Curriculum Builder',   desc: 'Manage 5-unit syllabus modules and historical question paper archives.' },
  { icon: 'roles',      target: 'users',         title: 'Role Management',      desc: 'Assign HOD or Faculty roles dynamically across departments.' },
  { icon: 'password',   target: 'users',         title: 'Password Control',     desc: 'Securely reset faculty credentials to department defaults.' },
  { icon: 'header',     target: 'header-config', title: 'Exam Header Branding', desc: 'Configure institution title, emblem, and roll/QP code box counts.' },
  { icon: 'onboarding', target: 'settings',      title: 'College Settings',     desc: 'Maintain institution details and onboard academic departments.' },
];

const Dashboard = ({ onNavigate, currentUser }) => {
  const [stats, setStats] = useState({ totalFaculty: 0, departments: 0, courses: 0 });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const fetchStats = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [facultyRes, coursesRes] = await Promise.all([
        fetch('http://localhost:8080/api/faculty/all'),
        fetch('http://localhost:8080/api/courses/all'),
      ]);
      if (!facultyRes.ok || !coursesRes.ok) throw new Error('Unable to load institution metrics.');
      const facultyData = await facultyRes.json();
      const coursesData = await coursesRes.json();
      const totalFaculty = Array.isArray(facultyData) ? facultyData.length : 0;
      const uniqueDepts = new Set((Array.isArray(facultyData) ? facultyData : []).map(u => u.department?.departmentCode).filter(Boolean)).size;
      setStats({
        totalFaculty,
        departments: uniqueDepts,
        courses: Array.isArray(coursesData) ? coursesData.length : 0,
      });
    } catch (err) {
      setError(err.message || 'Network error while fetching overview data.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { fetchStats(); }, [fetchStats]);

  const firstName = currentUser?.fullName?.split(' ')[0] || 'Administrator';

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '32px', width: '100%' }}>
      {error ? (
        <StatePanel
          tone="error"
          title="Could not load overview"
          description={error}
          actionLabel="Retry"
          onAction={fetchStats}
        />
      ) : (
        /* ── HERO SPLIT: 2/3 Blush Greeting Panel + 1/3 Stacked Metrics ── */
        <div style={{
          display: 'grid',
          gridTemplateColumns: 'minmax(0, 2fr) minmax(0, 1fr)',
          gap: '24px',
          alignItems: 'stretch',
        }} className="nx-admin-hero-grid">
          {/* 2/3 Tinted greeting panel with faculty count as ONE large figure */}
          <section style={{
            position: 'relative',
            overflow: 'hidden',
            background: 'linear-gradient(135deg, #FFFFFF 0%, var(--tint) 100%)',
            border: '1px solid var(--border)',
            borderRadius: '24px',
            padding: '40px 44px',
            display: 'flex',
            flexDirection: 'column',
            justifyContent: 'space-between',
            gap: '32px',
            boxShadow: 'var(--shadow-1)',
          }}>
            {/* Subtle decorative geometric arc */}
            <svg
              aria-hidden="true"
              viewBox="0 0 240 240"
              fill="none"
              style={{
                position: 'absolute',
                right: '-28px',
                top: '-28px',
                width: '240px',
                height: '240px',
                pointerEvents: 'none',
                opacity: 0.14,
              }}
            >
              <circle cx="150" cy="90" r="110" stroke="var(--primary)" strokeWidth="1.2" strokeDasharray="4 6" />
              <circle cx="150" cy="90" r="76" stroke="var(--primary)" strokeWidth="1.2" />
              <circle cx="150" cy="90" r="42" stroke="var(--accent)" strokeWidth="1.5" />
            </svg>
            <div>
              <span style={{
                fontFamily: 'var(--font-mono)',
                fontSize: '11px',
                fontWeight: 600,
                letterSpacing: '0.1em',
                textTransform: 'uppercase',
                color: 'var(--text-muted)',
              }}>
                Admin Overview
              </span>
              <h1 style={{
                fontFamily: 'var(--font-serif)',
                fontSize: 'clamp(30px, 3.2vw, 38px)',
                fontWeight: 600,
                color: 'var(--text)',
                lineHeight: 1.15,
                letterSpacing: '-0.025em',
                marginTop: '8px',
              }}>
                <BlurText text={`Good day, ${firstName}`} />
              </h1>
              <div className="page-title-rule" />
              <p style={{ fontSize: '15px', color: 'var(--text-muted)', marginTop: '12px', maxWidth: '460px' }}>
                Institutional snapshot across faculty, departments, and OBE curriculum configuration.
              </p>
            </div>

            <div style={{ display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', gap: '24px', flexWrap: 'wrap' }}>
              <div>
                <div style={{ fontSize: '12px', fontWeight: 600, letterSpacing: '0.06em', textTransform: 'uppercase', color: 'var(--text-muted)', marginBottom: '6px' }}>
                  Total Faculty Members
                </div>
                {loading ? (
                  <SkeletonBlock width="140px" height="68px" radius="16px" />
                ) : (
                  <div style={{
                    fontFamily: 'var(--font-serif)',
                    fontSize: 'clamp(56px, 6vw, 76px)',
                    fontWeight: 600,
                    color: 'var(--primary)',
                    lineHeight: 0.95,
                    letterSpacing: '-0.03em',
                  }}>
                    <CountUp to={stats.totalFaculty} />
                  </div>
                )}
              </div>
              {onNavigate && (
                <button type="button" className="btn btn-primary" onClick={() => onNavigate('users')}>
                  Manage Users →
                </button>
              )}
            </div>
          </section>

          {/* 1/3 Right Stack: Courses, Departments, System Status */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', justifyContent: 'space-between' }}>
            <SpotlightCard style={{ padding: '22px 24px', flex: 1, display: 'flex', flexDirection: 'column', justifyContent: 'center' }}>
              <span style={{ fontSize: '11px', fontWeight: 600, color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.07em' }}>
                Courses Configured
              </span>
              {loading ? (
                <SkeletonBlock width="72px" height="36px" style={{ marginTop: '8px' }} />
              ) : (
                <span style={{ fontFamily: 'var(--font-serif)', fontSize: '34px', fontWeight: 600, color: 'var(--primary)', lineHeight: 1.15, marginTop: '4px' }}>
                  <CountUp to={stats.courses} />
                </span>
              )}
            </SpotlightCard>

            <SpotlightCard style={{ padding: '22px 24px', flex: 1, display: 'flex', flexDirection: 'column', justifyContent: 'center' }}>
              <span style={{ fontSize: '11px', fontWeight: 600, color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.07em' }}>
                Active Departments
              </span>
              {loading ? (
                <SkeletonBlock width="72px" height="36px" style={{ marginTop: '8px' }} />
              ) : (
                <span style={{ fontFamily: 'var(--font-serif)', fontSize: '34px', fontWeight: 600, color: 'var(--primary)', lineHeight: 1.15, marginTop: '4px' }}>
                  <CountUp to={stats.departments} />
                </span>
              )}
            </SpotlightCard>

            <SpotlightCard style={{ padding: '22px 24px', flex: 1, display: 'flex', flexDirection: 'column', justifyContent: 'center' }}>
              <span style={{ fontSize: '11px', fontWeight: 600, color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.07em' }}>
                System Status
              </span>
              <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginTop: '8px' }}>
                <span style={{ width: 9, height: 9, borderRadius: '50%', background: 'var(--success)', flexShrink: 0 }} />
                <span style={{ fontSize: '15px', fontWeight: 600, color: 'var(--success)' }}>
                  All systems online
                </span>
              </div>
              <span style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '4px' }}>
                PostgreSQL &amp; OCR ready
              </span>
            </SpotlightCard>
          </div>
        </div>
      )}

      {/* ── CAPABILITIES AS CLICKABLE LIST ROWS ── */}
      <section>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '14px' }}>
          <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '22px', fontWeight: 600, color: 'var(--text)', margin: 0 }}>
            Administrative Capabilities
          </h2>
          <span style={{ fontSize: '12px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
            {CAPABILITIES.length} modules
          </span>
        </div>

        <div className="card" style={{ overflow: 'hidden' }}>
          {CAPABILITIES.map((c, idx) => (
            <button
              key={idx}
              type="button"
              className="nx-list-row"
              onClick={() => onNavigate && onNavigate(c.target)}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: '16px', minWidth: 0 }}>
                <div style={{
                  width: 40,
                  height: 40,
                  borderRadius: '12px',
                  background: 'var(--tint)',
                  border: '1px solid var(--border)',
                  color: 'var(--primary)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  flexShrink: 0,
                }}>
                  <CapIcon type={c.icon} />
                </div>
                <div style={{ minWidth: 0 }}>
                  <div style={{ fontSize: '15px', fontWeight: 600, color: 'var(--text)' }}>
                    {c.title}
                  </div>
                  <div style={{ fontSize: '13px', color: 'var(--text-muted)', marginTop: '2px' }}>
                    {c.desc}
                  </div>
                </div>
              </div>
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="var(--accent)" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" style={{ flexShrink: 0 }}>
                <polyline points="9 18 15 12 9 6" />
              </svg>
            </button>
          ))}
        </div>
      </section>

      <style>{`
        @media (max-width: 900px) {
          .nx-admin-hero-grid { grid-template-columns: 1fr !important; }
        }
      `}</style>
    </div>
  );
};

export default Dashboard;
