import React, { useContext } from 'react';
import { SettingsContext } from '../context/SettingsContext';
import LightRays from '../components/LightRays';

const PortalSelector = ({ onNavigate }) => {
  const { theme, setTheme } = useContext(SettingsContext);

  return (
    <div style={{ minHeight: '100vh', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', padding: '24px', backgroundColor: 'var(--bg-color)', color: 'var(--text-main)', position: 'relative', overflow: 'hidden' }}>
      {theme === 'dark' && (
        <LightRays
          raysOrigin="top-center"
          raysColor="#A855F7"
          raysSpeed={1}
          lightSpread={0.5}
          rayLength={1.4}
          followMouse={true}
          mouseInfluence={0}
          noiseAmount={0}
          distortion={0}
          className="custom-rays"
          pulsating={false}
          fadeDistance={1}
          saturation={1}
        />
      )}
      
      {/* Header Section */}
      <div style={{ textAlign: 'center', marginBottom: '48px', position: 'relative', zIndex: 1 }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: '12px', marginBottom: '16px' }}>
          <div style={{ width: '40px', height: '40px', borderRadius: '8px', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'white', fontWeight: 'bold', fontSize: '20px', backgroundColor: 'var(--primary-accent)' }}>
            N
          </div>
          <h1 style={{ fontSize: '30px', fontWeight: 'bold', margin: 0 }}>Nexus OBE</h1>
        </div>
        <p style={{ fontSize: '18px', color: 'var(--text-muted)', margin: 0 }}>
          Select your portal to continue
        </p>
      </div>

      {/* Cards Section */}
      <div style={{ display: 'flex', flexDirection: window.innerWidth < 768 ? 'column' : 'row', gap: '32px', maxWidth: '896px', width: '100%', position: 'relative', zIndex: 1 }}>
        
        {/* Admin Card */}
        <div 
          onClick={() => onNavigate('admin')}
          className="bento-card"
          style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', textAlign: 'center', cursor: 'pointer', transition: 'all 0.3s ease', border: '1px solid rgba(255, 255, 255, 0.1)', borderRadius: '16px', padding: '48px 32px', backgroundColor: theme === 'dark' ? 'rgba(17, 24, 39, 0.4)' : 'rgba(255, 255, 255, 0.6)', backdropFilter: 'blur(16px)', WebkitBackdropFilter: 'blur(16px)', boxShadow: '0 4px 30px rgba(0, 0, 0, 0.1)' }}
          onMouseEnter={(e) => { e.currentTarget.style.borderColor = 'var(--primary-accent)'; e.currentTarget.style.backgroundColor = theme === 'dark' ? 'rgba(17, 24, 39, 0.6)' : 'rgba(255, 255, 255, 0.8)'; e.currentTarget.style.boxShadow = theme === 'dark' ? '0 8px 32px rgba(99, 102, 241, 0.2)' : '0 8px 32px rgba(31, 38, 135, 0.15)'; e.currentTarget.querySelector('.icon-container').style.transform = 'scale(1.1)'; }}
          onMouseLeave={(e) => { e.currentTarget.style.borderColor = 'rgba(255, 255, 255, 0.1)'; e.currentTarget.style.backgroundColor = theme === 'dark' ? 'rgba(17, 24, 39, 0.4)' : 'rgba(255, 255, 255, 0.6)'; e.currentTarget.style.boxShadow = '0 4px 30px rgba(0, 0, 0, 0.1)'; e.currentTarget.querySelector('.icon-container').style.transform = 'scale(1)'; }}
        >
          <div className="icon-container" style={{ width: '64px', height: '64px', borderRadius: '50%', marginBottom: '24px', display: 'flex', alignItems: 'center', justifyContent: 'center', transition: 'transform 0.3s ease', backgroundColor: 'rgba(99, 102, 241, 0.1)', color: 'var(--primary-accent)' }}>
            <svg style={{ width: '32px', height: '32px' }} fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z" />
            </svg>
          </div>
          <h2 style={{ fontSize: '24px', fontWeight: 'bold', marginBottom: '12px' }}>Admin Control</h2>
          <p style={{ color: 'var(--text-muted)', marginBottom: '24px' }}>
            Manage curriculum, users, and college settings.
          </p>
          <span style={{ fontSize: '12px', fontWeight: 'bold', letterSpacing: '0.1em', textTransform: 'uppercase', color: 'var(--primary-accent)' }}>
            Administrator Access
          </span>
        </div>

        {/* Faculty Card */}
        <div 
          onClick={() => onNavigate('faculty')}
          className="bento-card"
          style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', textAlign: 'center', cursor: 'pointer', transition: 'all 0.3s ease', border: '1px solid rgba(255, 255, 255, 0.1)', borderRadius: '16px', padding: '48px 32px', backgroundColor: theme === 'dark' ? 'rgba(17, 24, 39, 0.4)' : 'rgba(255, 255, 255, 0.6)', backdropFilter: 'blur(16px)', WebkitBackdropFilter: 'blur(16px)', boxShadow: '0 4px 30px rgba(0, 0, 0, 0.1)' }}
          onMouseEnter={(e) => { e.currentTarget.style.borderColor = 'var(--primary-accent)'; e.currentTarget.style.backgroundColor = theme === 'dark' ? 'rgba(17, 24, 39, 0.6)' : 'rgba(255, 255, 255, 0.8)'; e.currentTarget.style.boxShadow = theme === 'dark' ? '0 8px 32px rgba(99, 102, 241, 0.2)' : '0 8px 32px rgba(31, 38, 135, 0.15)'; e.currentTarget.querySelector('.icon-container').style.transform = 'scale(1.1)'; }}
          onMouseLeave={(e) => { e.currentTarget.style.borderColor = 'rgba(255, 255, 255, 0.1)'; e.currentTarget.style.backgroundColor = theme === 'dark' ? 'rgba(17, 24, 39, 0.4)' : 'rgba(255, 255, 255, 0.6)'; e.currentTarget.style.boxShadow = '0 4px 30px rgba(0, 0, 0, 0.1)'; e.currentTarget.querySelector('.icon-container').style.transform = 'scale(1)'; }}
        >
          <div className="icon-container" style={{ width: '64px', height: '64px', borderRadius: '50%', marginBottom: '24px', display: 'flex', alignItems: 'center', justifyContent: 'center', transition: 'transform 0.3s ease', backgroundColor: 'rgba(99, 102, 241, 0.1)', color: 'var(--primary-accent)' }}>
            <svg style={{ width: '32px', height: '32px' }} fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 6.253v13m0-13C10.832 5.477 9.246 5 7.5 5S4.168 5.477 3 6.253v13C4.168 18.477 5.754 18 7.5 18s3.332.477 4.5 1.253m0-13C13.168 5.477 14.754 5 16.5 5c1.747 0 3.332.477 4.5 1.253v13C19.832 18.477 18.247 18 16.5 18c-1.746 0-3.332.477-4.5 1.253" />
            </svg>
          </div>
          <h2 style={{ fontSize: '24px', fontWeight: 'bold', marginBottom: '12px' }}>Faculty Portal</h2>
          <p style={{ color: 'var(--text-muted)', marginBottom: '24px' }}>
            Access your courses, exams, and student performance.
          </p>
          <span style={{ fontSize: '12px', fontWeight: 'bold', letterSpacing: '0.1em', textTransform: 'uppercase', color: 'var(--primary-accent)' }}>
            Faculty Access
          </span>
        </div>

      </div>
    </div>
  );
};

export default PortalSelector;
