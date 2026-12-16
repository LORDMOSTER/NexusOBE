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
        <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', maxWidth: '1000px', margin: '0 auto', width: '100%' }}>
          <div>
            <h1 style={{ fontFamily: "var(--font-headline)", fontSize: '26px', fontWeight: 700, color: 'var(--text-primary)', marginBottom: '4px' }}>
              Question Bank Repository
            </h1>
            <p style={{ color: 'var(--text-muted)', fontSize: '13px' }}>
              Institutional question library categorized by Blooms Taxonomy level and Course Outcomes.
            </p>
          </div>
          <div className="card" style={{ padding: '60px 40px', textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '16px' }}>
            <div style={{ width: 64, height: 64, borderRadius: 'var(--radius-xl)', background: 'var(--primary-50)', color: 'var(--primary-600)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
                <path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"></path>
                <path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"></path>
              </svg>
            </div>
            <div>
              <div style={{ fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
                Question Bank Module
              </div>
              <p style={{ color: 'var(--text-muted)', fontSize: '13px', marginTop: '4px', maxWidth: '360px' }}>
                Store, categorize, and pull authenticated questions into exams with cognitive taxonomy tags.
              </p>
            </div>
            <button className="btn btn-primary" onClick={() => setActiveTab('generate')}>
              Draft Exam Instead →
            </button>
          </div>
        </div>
      );
      case 'courses': return (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', maxWidth: '1000px', margin: '0 auto', width: '100%' }}>
          <div>
            <h1 style={{ fontFamily: "var(--font-headline)", fontSize: '26px', fontWeight: 700, color: 'var(--text-primary)', marginBottom: '4px' }}>
              Assigned Semester Courses
            </h1>
            <p style={{ color: 'var(--text-muted)', fontSize: '13px' }}>
              Courses and lab allocations assigned to you for the current academic session.
            </p>
          </div>
          <div className="card" style={{ padding: '60px 40px', textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '16px' }}>
            <div style={{ width: 64, height: 64, borderRadius: 'var(--radius-xl)', background: 'var(--secondary-50)', color: 'var(--secondary-600)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
                <path d="M22 10v6M2 10l10-5 10 5-10 5z"></path>
                <path d="M6 12v5c3 3 9 3 12 0v-5"></path>
              </svg>
            </div>
            <div>
              <div style={{ fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
                Course Allocation Directory
              </div>
              <p style={{ color: 'var(--text-muted)', fontSize: '13px', marginTop: '4px', maxWidth: '360px' }}>
                View assigned subject syllabi, unit topics, and student outcome performance matrices.
              </p>
            </div>
            <button className="btn btn-secondary" onClick={() => setActiveTab('dashboard')}>
              Back to Dashboard
            </button>
          </div>
        </div>
      );
      default: return <FacultyDashboard onNavigate={setActiveTab} currentUser={currentUser} />;
    }
  };

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', background: 'var(--surface)', overflow: 'hidden' }}>

      {/* ── SIDEBAR (violet accent) ── */}
      <aside className="ledger-sidebar" style={{
        width: '240px', flexShrink: 0,
        display: 'flex', flexDirection: 'column',
        background: 'var(--neutral-900)',
        borderRight: '1px solid var(--neutral-800)',
      }}>
        {/* Logo lockup */}
        <div style={{ padding: '20px 20px 16px', borderBottom: '1px solid var(--neutral-800)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
            <div style={{
              width: 36, height: 36, borderRadius: 'var(--radius-lg)',
              background: 'var(--secondary-500)',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              flexShrink: 0, boxShadow: '0 2px 8px rgba(99,102,241,0.40)',
            }}>
              <span style={{ fontSize: '18px', fontWeight: 700, color: '#ffffff', fontFamily: "'Space Grotesk', sans-serif" }}>N</span>
            </div>
            <div>
              <div style={{ fontSize: '15px', fontWeight: 700, color: '#ffffff', fontFamily: "var(--font-headline)", lineHeight: 1.2 }}>
                Nexus OBE
              </div>
              <div style={{ fontSize: '11px', color: 'var(--secondary-400)', fontFamily: "var(--font-body)", marginTop: '2px', fontWeight: 600 }}>
                Faculty Portal
              </div>
            </div>
          </div>
        </div>

        {/* Nav — violet active state override */}
        <style>{`
          .faculty-nav .ledger-rail-item.active {
            color: var(--secondary-400) !important;
            background: rgba(99,102,241,0.15) !important;
          }
          .faculty-nav .ledger-rail-item.active::before {
            background: var(--secondary-500) !important;
          }
          .faculty-nav .ledger-rail-item:hover {
            background: rgba(99,102,241,0.08) !important;
          }
        `}</style>
        <nav className="faculty-nav" style={{ flex: 1, paddingTop: '16px', display: 'flex', flexDirection: 'column', overflowY: 'auto' }}>
          <div style={{
            fontSize: '10px', fontWeight: 600, color: 'var(--neutral-500)',
            padding: '0 20px 10px',
            fontFamily: "var(--font-mono)",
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
                  padding: '2px 6px', borderRadius: 'var(--radius-xs)',
                  background: 'rgba(99,102,241,0.18)',
                  color: 'var(--secondary-400)', letterSpacing: '0.04em',
                  fontFamily: "var(--font-mono)",
                }}>AI</span>
              )}
            </button>
          ))}
        </nav>

        <div style={{ borderTop: '1px solid var(--neutral-800)' }}>
          <div style={{ padding: '14px 20px', display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={{
              width: 34, height: 34, borderRadius: 'var(--radius-full)',
              background: 'var(--secondary-600)',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              fontSize: '14px', fontWeight: 700, flexShrink: 0, color: '#fff',
              fontFamily: "var(--font-headline)",
              boxShadow: '0 2px 6px rgba(99,102,241,0.35)',
            }}>
              {initial}
            </div>
            <div style={{ overflow: 'hidden', flex: 1 }}>
              <div style={{
                fontSize: '13px', fontWeight: 600, color: '#ffffff',
                overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap',
                fontFamily: "var(--font-body)",
              }}>
                {currentUser?.fullName || 'Faculty'}
              </div>
              <div style={{
                fontSize: '10px', color: 'var(--secondary-400)',
                fontFamily: "var(--font-mono)",
                letterSpacing: '0.05em', marginTop: '1px', fontWeight: 600,
              }}>
                {currentUser?.role?.replace('ROLE_', '') || 'FACULTY'}
              </div>
            </div>
          </div>

          {currentUser?.role === 'ROLE_ADMIN' && (
            <button
              className="ledger-rail-item"
              style={{ fontSize: '12px', color: 'var(--neutral-400)' }}
              onClick={() => window.history.pushState({}, '', '/admin') || window.dispatchEvent(new Event('popstate'))}
            >
              <Icon type="switch" />
              Admin portal
            </button>
          )}

          <button
            className="ledger-rail-item"
            onClick={onLogout}
            style={{ color: 'var(--error)', fontSize: '12px' }}
            onMouseEnter={e => e.currentTarget.style.background = 'rgba(220,38,38,0.08)'}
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
          height: '56px', flexShrink: 0,
          background: 'var(--surface-card)',
          borderBottom: '1px solid var(--border-subtle)',
          display: 'flex', alignItems: 'center', justifyContent: 'space-between',
          padding: '0 28px',
          boxShadow: 'var(--shadow-1)',
        }}>
          <span style={{ fontSize: '13px', fontWeight: 500, color: 'var(--text-muted)', fontFamily: "var(--font-body)" }}>
            {headerText || 'Nandha College of Technology'}
          </span>
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
            <button style={{
              background: 'var(--neutral-50)',
              border: '1px solid var(--border-default)',
              borderRadius: 'var(--radius-sm)', width: '34px', height: '34px',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              cursor: 'pointer', color: 'var(--text-muted)',
              transition: 'border-color var(--transition-base), color var(--transition-base)',
            }}
            onMouseEnter={e => { e.currentTarget.style.borderColor = 'var(--secondary-500)'; e.currentTarget.style.color = 'var(--secondary-500)'; }}
            onMouseLeave={e => { e.currentTarget.style.borderColor = 'var(--border-default)'; e.currentTarget.style.color = 'var(--text-muted)'; }}
            >
              <Icon type="bell" size={15}/>
            </button>
          </div>
        </header>

        {/* Page content */}
        <main className="app-main-pad" style={{ flex: 1, overflowY: 'auto', background: 'var(--surface)' }}>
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
