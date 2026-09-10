import React, { useState, useContext } from 'react';
import { SettingsContext } from '../context/SettingsContext';
import FacultyDashboard from '../pages/faculty/FacultyDashboard';
import ExamWizard from '../pages/faculty/ExamWizard';

/* ── Line icons ── */
const Icon = ({ type, size = 16 }) => {
  const s = { width: size, height: size, display: 'block', flexShrink: 0 };
  const p = { fill: 'none', stroke: 'currentColor', strokeWidth: 1.75, strokeLinecap: 'round', strokeLinejoin: 'round' };
  switch (type) {
    case 'dashboard':
      return <svg {...s} viewBox="0 0 24 24"><rect x="3" y="3" width="7" height="7" {...p}/><rect x="14" y="3" width="7" height="7" {...p}/><rect x="3" y="14" width="7" height="7" {...p}/><rect x="14" y="14" width="7" height="7" {...p}/></svg>;
    case 'questions':
      return <svg {...s} viewBox="0 0 24 24"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" {...p}/><polyline points="14 2 14 8 20 8" {...p}/><line x1="9" y1="13" x2="15" y2="13" {...p}/><line x1="9" y1="17" x2="13" y2="17" {...p}/></svg>;
    case 'generate':
      return <svg {...s} viewBox="0 0 24 24"><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2" {...p}/></svg>;
    case 'courses':
      return <svg {...s} viewBox="0 0 24 24"><path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20" {...p}/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z" {...p}/></svg>;
    case 'logout':
      return <svg {...s} viewBox="0 0 24 24"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" {...p}/><polyline points="16 17 21 12 16 7" {...p}/><line x1="21" y1="12" x2="9" y2="12" {...p}/></svg>;
    case 'switch':
      return <svg {...s} viewBox="0 0 24 24"><polyline points="15 3 21 3 21 9" {...p}/><polyline points="9 21 3 21 3 15" {...p}/><line x1="21" y1="3" x2="14" y2="10" {...p}/><line x1="3" y1="21" x2="10" y2="14" {...p}/></svg>;
    case 'bell':
      return <svg {...s} viewBox="0 0 24 24"><path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" {...p}/><path d="M13.73 21a2 2 0 0 1-3.46 0" {...p}/></svg>;
    default: return null;
  }
};

const NAV = [
  { id: 'dashboard', label: 'Dashboard',    icon: 'dashboard' },
  { id: 'questions', label: 'Question Bank', icon: 'questions' },
  { id: 'generate',  label: 'Generate Exam', icon: 'generate'  },
  { id: 'courses',   label: 'My Courses',   icon: 'courses'   },
];

const FacultyLayout = ({ onLogout, currentUser }) => {
  const [activeTab, setActiveTab] = useState('dashboard');
  const { headerText } = useContext(SettingsContext);

  const initial = currentUser?.fullName?.charAt(0)?.toUpperCase() || 'F';

  const renderContent = () => {
    switch (activeTab) {
      case 'dashboard': return <FacultyDashboard onNavigate={setActiveTab} currentUser={currentUser} />;
      case 'generate':  return <ExamWizard />;
      case 'questions': return (
        <div style={{ padding: '28px', display: 'flex', flexDirection: 'column', gap: '24px' }}>
          <div>
            <h1 style={{ fontFamily: "'Space Grotesk', sans-serif", fontSize: '24px', fontWeight: 700, color: '#2D3748', marginBottom: '6px' }}>Question Bank</h1>
            <p style={{ color: '#718096', fontFamily: "'Inter', sans-serif", fontSize: '14px' }}>Your question repository — coming soon.</p>
          </div>
          <div style={{ background: '#EEF2F7', border: 'none', borderRadius: '16px', padding: '48px', textAlign: 'center', boxShadow: '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)' }}>
            <div style={{ fontSize: '40px', marginBottom: '12px' }}>📚</div>
            <p style={{ color: '#718096', fontFamily: "'Inter', sans-serif" }}>Question Bank module coming soon.</p>
          </div>
        </div>
      );
      case 'courses': return (
        <div style={{ padding: '28px', display: 'flex', flexDirection: 'column', gap: '24px' }}>
          <div>
            <h1 style={{ fontFamily: "'Space Grotesk', sans-serif", fontSize: '24px', fontWeight: 700, color: '#2D3748', marginBottom: '6px' }}>My Courses</h1>
            <p style={{ color: '#718096', fontFamily: "'Inter', sans-serif", fontSize: '14px' }}>Courses assigned to you this semester.</p>
          </div>
          <div style={{ background: '#EEF2F7', border: 'none', borderRadius: '16px', padding: '48px', textAlign: 'center', boxShadow: '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)' }}>
            <div style={{ fontSize: '40px', marginBottom: '12px' }}>🎓</div>
            <p style={{ color: '#718096', fontFamily: "'Inter', sans-serif" }}>My Courses module coming soon.</p>
          </div>
        </div>
      );
      default: return <FacultyDashboard onNavigate={setActiveTab} currentUser={currentUser} />;
    }
  };

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', background: '#E8EDF3', overflow: 'hidden' }}>

      {/* ── SIDEBAR (violet accent) ── */}
      <aside className="ledger-sidebar" style={{
        width: '240px', flexShrink: 0,
        display: 'flex', flexDirection: 'column',
        boxShadow: '4px 0 16px rgba(163,177,198,0.40)',
      }}>
        {/* Logo lockup */}
        <div style={{ padding: '20px 20px 16px', borderBottom: '1px solid rgba(163,177,198,0.22)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
            <div style={{
              width: 34, height: 34, borderRadius: '8px',
              background: 'linear-gradient(135deg, #7C6CF8, #5B8DEF)',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              flexShrink: 0, boxShadow: '3px 3px 8px rgba(124,108,248,0.30), -2px -2px 6px rgba(255,255,255,0.60)',
            }}>
              <span style={{ fontSize: '16px', fontWeight: 700, color: '#fff', fontFamily: "'Space Grotesk', sans-serif" }}>N</span>
            </div>
            <div>
              <div style={{ fontSize: '14px', fontWeight: 700, color: '#2D3748', fontFamily: "'Space Grotesk', sans-serif", lineHeight: 1.2 }}>
                Nexus OBE
              </div>
              <div style={{ fontSize: '11px', color: '#7C6CF8', fontFamily: "'Inter', sans-serif", marginTop: '2px', fontWeight: 500 }}>
                Faculty portal
              </div>
            </div>
          </div>
        </div>

        {/* Nav — violet active state override */}
        <style>{`
          .faculty-nav .ledger-rail-item.active {
            color: #8B5CF6 !important;
            background: rgba(139,92,246,0.12) !important;
          }
          .faculty-nav .ledger-rail-item.active::before {
            background: #8B5CF6 !important;
            box-shadow: 0 0 8px #8B5CF6 !important;
          }
          .faculty-nav .ledger-rail-item:hover {
            background: rgba(139,92,246,0.06) !important;
          }
        `}</style>
        <nav className="faculty-nav" style={{ flex: 1, paddingTop: '16px', display: 'flex', flexDirection: 'column', overflowY: 'auto' }}>
          <div style={{
            fontSize: '10px', fontWeight: 600, color: '#4A5568',
            padding: '0 20px 10px',
            fontFamily: "'Inter', sans-serif",
            letterSpacing: '0.08em', textTransform: 'uppercase',
          }}>
            Main menu
          </div>
          {NAV.map(item => (
            <button
              key={item.id}
              onClick={() => setActiveTab(item.id)}
              className={`ledger-rail-item${activeTab === item.id ? ' active' : ''}`}
            >
              <Icon type={item.icon} />
              {item.label}
              {item.id === 'generate' && (
                <span style={{
                  marginLeft: 'auto', fontSize: '9px', fontWeight: 600,
                  padding: '2px 6px', borderRadius: '4px',
                  background: 'rgba(139,92,246,0.20)',
                  color: '#8B5CF6', letterSpacing: '0.04em',
                  fontFamily: "'Inter', sans-serif",
                }}>AI</span>
              )}
            </button>
          ))}
        </nav>

        <div style={{ borderTop: '1px solid rgba(163,177,198,0.22)' }}>
          <div style={{ padding: '14px 20px', display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={{
              width: 34, height: 34, borderRadius: '50%',
              background: 'linear-gradient(135deg, #7C6CF8, #5B8DEF)',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              fontSize: '14px', fontWeight: 700, flexShrink: 0, color: '#fff',
              fontFamily: "'Space Grotesk', sans-serif",
              boxShadow: '3px 3px 8px rgba(124,108,248,0.30), -2px -2px 6px rgba(255,255,255,0.60)',
            }}>
              {initial}
            </div>
            <div style={{ overflow: 'hidden', flex: 1 }}>
              <div style={{
                fontSize: '13px', fontWeight: 600, color: '#2D3748',
                overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap',
                fontFamily: "'Inter', sans-serif",
              }}>
                {currentUser?.fullName || 'Faculty'}
              </div>
              <div style={{
                fontSize: '10px', color: '#8B5CF6',
                fontFamily: "'JetBrains Mono', monospace",
                letterSpacing: '0.05em', marginTop: '1px',
              }}>
                {currentUser?.role?.replace('ROLE_', '') || 'FACULTY'}
              </div>
            </div>
          </div>

          {currentUser?.role === 'ROLE_ADMIN' && (
            <button
              className="ledger-rail-item"
              style={{ fontSize: '12px', color: '#718096' }}
              onClick={() => window.history.pushState({}, '', '/admin') || window.dispatchEvent(new Event('popstate'))}
            >
              <Icon type="switch" />
              Admin portal
            </button>
          )}

          <button
            className="ledger-rail-item"
            onClick={onLogout}
            style={{ color: '#EF4444', fontSize: '12px' }}
            onMouseEnter={e => e.currentTarget.style.background = 'rgba(239,68,68,0.06)'}
            onMouseLeave={e => e.currentTarget.style.background = 'transparent'}
          >
            <Icon type="logout" />
            Log Out
          </button>
        </div>
      </aside>

      {/* ── MAIN CONTENT ── */}
      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden', minWidth: 0 }}>

        {/* Top header */}
        <header style={{
          height: '54px', flexShrink: 0,
          background: '#EEF2F7',
          borderBottom: 'none',
          display: 'flex', alignItems: 'center', justifyContent: 'space-between',
          padding: '0 28px',
          boxShadow: '0 4px 12px rgba(163,177,198,0.35)',
        }}>
          <span style={{ fontSize: '13px', fontWeight: 500, color: '#718096', fontFamily: "'Inter', sans-serif" }}>
            {headerText || 'Nandha College of Technology'}
          </span>
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
            <button style={{
              background: '#EEF2F7', border: 'none',
              borderRadius: '8px', width: '34px', height: '34px',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              cursor: 'pointer', color: '#718096', transition: 'all 0.18s ease',
              boxShadow: '3px 3px 8px rgba(163,177,198,0.55), -3px -3px 8px rgba(255,255,255,0.85)',
            }}
            onMouseEnter={e => { e.currentTarget.style.borderColor = '#8B5CF6'; e.currentTarget.style.color = '#8B5CF6'; }}
            onMouseLeave={e => { e.currentTarget.style.borderColor = 'rgba(99,179,237,0.12)'; e.currentTarget.style.color = '#718096'; }}
            >
              <Icon type="bell" size={15}/>
            </button>
          </div>
        </header>

        {/* Page content */}
        <main className="app-main-pad" style={{ flex: 1, overflowY: 'auto', background: '#E8EDF3' }}>
          {renderContent()}
        </main>
      </div>

      {/* ── MOBILE BOTTOM TAB BAR ── */}
      <nav className="mobile-tab-bar">
        {NAV.map(item => (
          <button
            key={item.id}
            className={`mobile-tab-btn${activeTab === item.id ? ' active' : ''}`}
            onClick={() => setActiveTab(item.id)}
          >
            <Icon type={item.icon} />
            <span style={{ whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis', maxWidth: '100%' }}>
              {item.label}
            </span>
          </button>
        ))}
      </nav>
    </div>
  );
};

export default FacultyLayout;
