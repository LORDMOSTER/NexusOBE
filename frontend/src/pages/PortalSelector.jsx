import React from 'react';
import NexusLogo from '../components/NexusLogo';
import BlurText from '../components/BlurText';

const PortalSelector = ({ onNavigate }) => {
  return (
    <div className="nx-auth-page" style={{ flexDirection: 'column', gap: '40px' }}>
      {/* Header */}
      <div style={{ textAlign: 'center', maxWidth: '520px' }}>
        <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: '10px', marginBottom: '12px' }}>
          <NexusLogo size={46} />
          <h1 style={{
            fontFamily: 'var(--font-serif)',
            fontSize: '36px',
            fontWeight: 600,
            margin: 0,
            color: 'var(--text)',
            letterSpacing: '-0.025em',
          }}>
            <BlurText text="Nexus OBE" />
          </h1>
        </div>
        <div className="page-title-rule" style={{ margin: '0 auto 12px' }} />
        <p style={{ fontSize: '15px', color: 'var(--text-muted)', margin: 0 }}>
          Select your portal to continue
        </p>
      </div>

      {/* Two clean white split portal cards */}
      <div style={{
        display: 'grid',
        gridTemplateColumns: 'repeat(auto-fit, minmax(300px, 1fr))',
        gap: '24px',
        maxWidth: '820px',
        width: '100%',
      }}>
        {/* Admin Card */}
        <button
          type="button"
          onClick={() => onNavigate('admin')}
          className="portal-admin-card"
          style={{
            padding: '44px 36px',
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            textAlign: 'center',
            width: '100%',
          }}
        >
          <div style={{
            width: 68,
            height: 68,
            borderRadius: '20px',
            background: 'var(--tint)',
            border: '1px solid var(--border)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            marginBottom: '24px',
            color: 'var(--primary)',
          }}>
            <svg width="30" height="30" fill="none" stroke="currentColor" viewBox="0 0 24 24" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
              <path d="M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z"/>
            </svg>
          </div>
          <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, marginBottom: '10px', color: 'var(--text)' }}>
            Admin Control
          </h2>
          <p style={{ color: 'var(--text-muted)', marginBottom: '24px', lineHeight: 1.6, fontSize: '15px' }}>
            Manage curriculum, users, exam header branding, and college settings.
          </p>
          <span className="badge badge-admin">Administrator Access</span>
        </button>

        {/* Faculty Card */}
        <button
          type="button"
          onClick={() => onNavigate('faculty')}
          className="portal-faculty-card"
          style={{
            padding: '44px 36px',
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            textAlign: 'center',
            width: '100%',
          }}
        >
          <div style={{
            width: 68,
            height: 68,
            borderRadius: '20px',
            background: 'var(--tint)',
            border: '1px solid var(--border)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            marginBottom: '24px',
            color: 'var(--primary)',
          }}>
            <svg width="30" height="30" fill="none" stroke="currentColor" viewBox="0 0 24 24" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
              <path d="M12 6.253v13m0-13C10.832 5.477 9.246 5 7.5 5S4.168 5.477 3 6.253v13C4.168 18.477 5.754 18 7.5 18s3.332.477 4.5 1.253m0-13C13.168 5.477 14.754 5 16.5 5c1.747 0 3.332.477 4.5 1.253v13C19.832 18.477 18.247 18 16.5 18c-1.746 0-3.332.477-4.5 1.253"/>
            </svg>
          </div>
          <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, marginBottom: '10px', color: 'var(--text)' }}>
            Faculty Portal
          </h2>
          <p style={{ color: 'var(--text-muted)', marginBottom: '24px', lineHeight: 1.6, fontSize: '15px' }}>
            Access your courses, generate AI-powered exams, and track student outcomes.
          </p>
          <span className="badge badge-faculty">Faculty Access</span>
        </button>
      </div>
    </div>
  );
};

export default PortalSelector;
