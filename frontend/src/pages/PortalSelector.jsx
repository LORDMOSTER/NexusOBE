import React from 'react';

const PortalSelector = ({ onNavigate }) => {
  return (
    <div style={{
      minHeight: '100vh', display: 'flex', flexDirection: 'column',
      alignItems: 'center', justifyContent: 'center',
      padding: '24px', backgroundColor: 'var(--surface)',
      color: 'var(--text-primary)', position: 'relative', overflow: 'hidden',
    }}>

      {/* Ambient circles */}
      <div style={{
        position: 'absolute', width: '600px', height: '600px', borderRadius: '50%',
        background: 'radial-gradient(circle, rgba(37,99,235,0.08) 0%, transparent 70%)',
        top: '-200px', left: '-150px', pointerEvents: 'none',
        animation: 'aurora-pulse 5s ease-in-out infinite',
      }}/>
      <div style={{
        position: 'absolute', width: '500px', height: '500px', borderRadius: '50%',
        background: 'radial-gradient(circle, rgba(99,102,241,0.06) 0%, transparent 70%)',
        bottom: '-150px', right: '-100px', pointerEvents: 'none',
        animation: 'aurora-pulse 6s ease-in-out infinite 2s',
      }}/>

      {/* Header */}
      <div style={{ textAlign: 'center', marginBottom: '56px', position: 'relative', zIndex: 1 }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: '14px', marginBottom: '20px' }}>
          <div style={{
            width: 52, height: 52, borderRadius: 'var(--radius-lg)',
            background: 'var(--primary-600)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            boxShadow: '0 4px 14px rgba(37,99,235,0.35)',
          }}>
            <span style={{
              fontSize: '24px', fontWeight: 700, fontFamily: "var(--font-headline)",
              color: '#ffffff',
            }}>N</span>
          </div>
          <h1 style={{
            fontSize: '32px', fontWeight: 700, margin: 0,
            fontFamily: "var(--font-headline)",
            color: 'var(--text-primary)', letterSpacing: '-0.5px',
          }}>Nexus OBE</h1>
        </div>
        <p style={{ fontSize: '16px', color: 'var(--text-muted)', margin: 0, fontFamily: "var(--font-body)" }}>
          Select your portal to continue
        </p>
      </div>

      {/* Cards */}
      <div style={{
        display: 'flex',
        flexDirection: window.innerWidth < 768 ? 'column' : 'row',
        gap: '28px', maxWidth: '860px', width: '100%',
        position: 'relative', zIndex: 1,
      }}>

        {/* ── Admin Card ── */}
        <div
          onClick={() => onNavigate('admin')}
          className="portal-admin-card"
          style={{
            flex: 1, padding: '48px 36px',
            display: 'flex', flexDirection: 'column',
            alignItems: 'center', textAlign: 'center',
          }}
          onMouseEnter={e => {
            e.currentTarget.style.transform = 'translateY(-6px)';
            e.currentTarget.style.boxShadow = 'var(--shadow-3)';
            e.currentTarget.style.borderColor = 'var(--border-strong)';
          }}
          onMouseLeave={e => {
            e.currentTarget.style.transform = 'translateY(0)';
            e.currentTarget.style.boxShadow = 'var(--shadow-1)';
            e.currentTarget.style.borderColor = 'var(--border-default)';
          }}
        >
          {/* Icon */}
          <div className="portal-icon" style={{
            width: 72, height: 72, borderRadius: 'var(--radius-xl)',
            background: 'var(--primary-600)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            marginBottom: '28px',
            boxShadow: '0 4px 14px rgba(37,99,235,0.35)',
          }}>
            <svg width="32" height="32" fill="none" stroke="white" viewBox="0 0 24 24" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
              <path d="M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z"/>
            </svg>
          </div>

          <h2 style={{ fontSize: '22px', fontWeight: 700, marginBottom: '12px', fontFamily: "var(--font-headline)", color: 'var(--text-primary)' }}>
            Admin Control
          </h2>
          <p style={{ color: 'var(--text-muted)', marginBottom: '28px', lineHeight: 1.6, fontFamily: "var(--font-body)", fontSize: '14px' }}>
            Manage curriculum, users, and college settings. Full institutional oversight.
          </p>

          {/* CTA badge — neumorphic pill */}
          <div style={{
            display: 'inline-flex', alignItems: 'center', gap: '6px',
            padding: '4px 12px', borderRadius: 'var(--radius-full)',
            background: 'var(--primary-50)',
            border: '1px solid var(--primary-200)',
            color: 'var(--primary-700)', fontSize: '11px', fontWeight: 600,
            fontFamily: "var(--font-mono)", letterSpacing: '0.04em',
            textTransform: 'uppercase',
          }}>
            <svg width="8" height="8" fill="currentColor" viewBox="0 0 24 24"><circle cx="12" cy="12" r="5"/></svg>
            Administrator Access
          </div>
        </div>

        {/* ── Faculty Card ── */}
        <div
          onClick={() => onNavigate('faculty')}
          className="portal-faculty-card"
          style={{
            flex: 1, padding: '48px 36px',
            display: 'flex', flexDirection: 'column',
            alignItems: 'center', textAlign: 'center',
          }}
          onMouseEnter={e => {
            e.currentTarget.style.transform = 'translateY(-6px)';
            e.currentTarget.style.boxShadow = 'var(--shadow-3)';
            e.currentTarget.style.borderColor = 'var(--border-strong)';
          }}
          onMouseLeave={e => {
            e.currentTarget.style.transform = 'translateY(0)';
            e.currentTarget.style.boxShadow = 'var(--shadow-1)';
            e.currentTarget.style.borderColor = 'var(--border-default)';
          }}
        >
          {/* Icon */}
          <div className="portal-icon" style={{
            width: 72, height: 72, borderRadius: 'var(--radius-xl)',
            background: 'var(--secondary-500)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            marginBottom: '28px',
            boxShadow: '0 4px 14px rgba(99,102,241,0.35)',
          }}>
            <svg width="32" height="32" fill="none" stroke="white" viewBox="0 0 24 24" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
              <path d="M12 6.253v13m0-13C10.832 5.477 9.246 5 7.5 5S4.168 5.477 3 6.253v13C4.168 18.477 5.754 18 7.5 18s3.332.477 4.5 1.253m0-13C13.168 5.477 14.754 5 16.5 5c1.747 0 3.332.477 4.5 1.253v13C19.832 18.477 18.247 18 16.5 18c-1.746 0-3.332.477-4.5 1.253"/>
            </svg>
          </div>

          <h2 style={{ fontSize: '22px', fontWeight: 700, marginBottom: '12px', fontFamily: "var(--font-headline)", color: 'var(--text-primary)' }}>
            Faculty Portal
          </h2>
          <p style={{ color: 'var(--text-muted)', marginBottom: '28px', lineHeight: 1.6, fontFamily: "var(--font-body)", fontSize: '14px' }}>
            Access your courses, generate AI-powered exams, and track student outcomes.
          </p>

          {/* CTA badge — neumorphic pill */}
          <div style={{
            display: 'inline-flex', alignItems: 'center', gap: '6px',
            padding: '4px 12px', borderRadius: 'var(--radius-full)',
            background: 'var(--secondary-50)',
            border: '1px solid var(--secondary-200)',
            color: 'var(--secondary-700)', fontSize: '11px', fontWeight: 600,
            fontFamily: "var(--font-mono)", letterSpacing: '0.04em',
            textTransform: 'uppercase',
          }}>
            <svg width="8" height="8" fill="currentColor" viewBox="0 0 24 24"><circle cx="12" cy="12" r="5"/></svg>
            Faculty Access
          </div>
        </div>
      </div>
    </div>
  );
};

export default PortalSelector;
