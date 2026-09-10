import React from 'react';

const PortalSelector = ({ onNavigate }) => {
  return (
    <div style={{
      minHeight: '100vh', display: 'flex', flexDirection: 'column',
      alignItems: 'center', justifyContent: 'center',
      padding: '24px', backgroundColor: '#E8EDF3',
      color: '#2D3748', position: 'relative', overflow: 'hidden',
    }}>

      {/* Ambient circles */}
      <div style={{
        position: 'absolute', width: '600px', height: '600px', borderRadius: '50%',
        background: 'radial-gradient(circle, rgba(91,141,239,0.07) 0%, transparent 70%)',
        top: '-200px', left: '-150px', pointerEvents: 'none',
        animation: 'aurora-pulse 5s ease-in-out infinite',
      }}/>
      <div style={{
        position: 'absolute', width: '500px', height: '500px', borderRadius: '50%',
        background: 'radial-gradient(circle, rgba(124,108,248,0.05) 0%, transparent 70%)',
        bottom: '-150px', right: '-100px', pointerEvents: 'none',
        animation: 'aurora-pulse 6s ease-in-out infinite 2s',
      }}/>

      {/* Header */}
      <div style={{ textAlign: 'center', marginBottom: '56px', position: 'relative', zIndex: 1 }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: '14px', marginBottom: '20px' }}>
          <div style={{
            width: 52, height: 52, borderRadius: '14px',
            background: '#EEF2F7',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            boxShadow: '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)',
          }}>
            <span style={{
              fontSize: '24px', fontWeight: 700, fontFamily: "'Space Grotesk', sans-serif",
              background: 'linear-gradient(135deg, #5B8DEF, #7C6CF8)',
              WebkitBackgroundClip: 'text', WebkitTextFillColor: 'transparent',
            }}>N</span>
          </div>
          <h1 style={{
            fontSize: '32px', fontWeight: 700, margin: 0,
            fontFamily: "'Space Grotesk', sans-serif",
            color: '#2D3748', letterSpacing: '-0.5px',
          }}>Nexus OBE</h1>
        </div>
        <p style={{ fontSize: '16px', color: '#718096', margin: 0, fontFamily: "'Inter', sans-serif" }}>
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
            e.currentTarget.style.transform = 'translateY(-8px)';
            e.currentTarget.style.boxShadow = '10px 10px 28px rgba(163,177,198,0.70), -10px -10px 28px rgba(255,255,255,0.95), 0 0 24px rgba(91,141,239,0.14)';
            e.currentTarget.querySelector('.portal-icon').style.boxShadow = '4px 4px 14px rgba(91,141,239,0.40), -2px -2px 8px rgba(255,255,255,0.70)';
          }}
          onMouseLeave={e => {
            e.currentTarget.style.transform = 'translateY(0)';
            e.currentTarget.style.boxShadow = '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)';
            e.currentTarget.querySelector('.portal-icon').style.boxShadow = '4px 4px 10px rgba(91,141,239,0.25), -2px -2px 6px rgba(255,255,255,0.65)';
          }}
        >
          {/* Icon */}
          <div className="portal-icon" style={{
            width: 72, height: 72, borderRadius: '18px',
            background: 'linear-gradient(135deg, #5B8DEF, #3B74D4)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            marginBottom: '28px', transition: 'box-shadow 0.3s ease',
            boxShadow: '4px 4px 10px rgba(91,141,239,0.25), -2px -2px 6px rgba(255,255,255,0.65)',
          }}>
            <svg width="32" height="32" fill="none" stroke="white" viewBox="0 0 24 24" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
              <path d="M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z"/>
            </svg>
          </div>

          <h2 style={{ fontSize: '22px', fontWeight: 700, marginBottom: '12px', fontFamily: "'Space Grotesk', sans-serif", color: '#2D3748' }}>
            Admin Control
          </h2>
          <p style={{ color: '#718096', marginBottom: '28px', lineHeight: 1.6, fontFamily: "'Inter', sans-serif", fontSize: '14px' }}>
            Manage curriculum, users, and college settings. Full institutional oversight.
          </p>

          {/* CTA badge — neumorphic pill */}
          <div style={{
            display: 'inline-flex', alignItems: 'center', gap: '6px',
            padding: '6px 16px', borderRadius: '20px',
            background: '#EEF2F7',
            boxShadow: '2px 2px 6px rgba(163,177,198,0.50), -2px -2px 6px rgba(255,255,255,0.80)',
            color: '#5B8DEF', fontSize: '12px', fontWeight: 600,
            fontFamily: "'Inter', sans-serif", letterSpacing: '0.04em',
            textTransform: 'uppercase',
          }}>
            <svg width="10" height="10" fill="currentColor" viewBox="0 0 24 24"><circle cx="12" cy="12" r="5"/></svg>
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
            e.currentTarget.style.transform = 'translateY(-8px)';
            e.currentTarget.style.boxShadow = '10px 10px 28px rgba(163,177,198,0.70), -10px -10px 28px rgba(255,255,255,0.95), 0 0 24px rgba(124,108,248,0.14)';
            e.currentTarget.querySelector('.portal-icon').style.boxShadow = '4px 4px 14px rgba(124,108,248,0.40), -2px -2px 8px rgba(255,255,255,0.70)';
          }}
          onMouseLeave={e => {
            e.currentTarget.style.transform = 'translateY(0)';
            e.currentTarget.style.boxShadow = '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)';
            e.currentTarget.querySelector('.portal-icon').style.boxShadow = '4px 4px 10px rgba(124,108,248,0.25), -2px -2px 6px rgba(255,255,255,0.65)';
          }}
        >
          {/* Icon */}
          <div className="portal-icon" style={{
            width: 72, height: 72, borderRadius: '18px',
            background: 'linear-gradient(135deg, #7C6CF8, #6C4FE0)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            marginBottom: '28px', transition: 'box-shadow 0.3s ease',
            boxShadow: '4px 4px 10px rgba(124,108,248,0.25), -2px -2px 6px rgba(255,255,255,0.65)',
          }}>
            <svg width="32" height="32" fill="none" stroke="white" viewBox="0 0 24 24" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
              <path d="M12 6.253v13m0-13C10.832 5.477 9.246 5 7.5 5S4.168 5.477 3 6.253v13C4.168 18.477 5.754 18 7.5 18s3.332.477 4.5 1.253m0-13C13.168 5.477 14.754 5 16.5 5c1.747 0 3.332.477 4.5 1.253v13C19.832 18.477 18.247 18 16.5 18c-1.746 0-3.332.477-4.5 1.253"/>
            </svg>
          </div>

          <h2 style={{ fontSize: '22px', fontWeight: 700, marginBottom: '12px', fontFamily: "'Space Grotesk', sans-serif", color: '#2D3748' }}>
            Faculty Portal
          </h2>
          <p style={{ color: '#718096', marginBottom: '28px', lineHeight: 1.6, fontFamily: "'Inter', sans-serif", fontSize: '14px' }}>
            Access your courses, generate AI-powered exams, and track student outcomes.
          </p>

          {/* CTA badge — neumorphic pill */}
          <div style={{
            display: 'inline-flex', alignItems: 'center', gap: '6px',
            padding: '6px 16px', borderRadius: '20px',
            background: '#EEF2F7',
            boxShadow: '2px 2px 6px rgba(163,177,198,0.50), -2px -2px 6px rgba(255,255,255,0.80)',
            color: '#7C6CF8', fontSize: '12px', fontWeight: 600,
            fontFamily: "'Inter', sans-serif", letterSpacing: '0.04em',
            textTransform: 'uppercase',
          }}>
            <svg width="10" height="10" fill="currentColor" viewBox="0 0 24 24"><circle cx="12" cy="12" r="5"/></svg>
            Faculty Access
          </div>
        </div>
      </div>
    </div>
  );
};

export default PortalSelector;
