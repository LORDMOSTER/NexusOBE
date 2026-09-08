import React, { useState, useContext } from 'react';
import { SettingsContext } from '../context/SettingsContext';
import FacultyDashboard from '../pages/faculty/FacultyDashboard';
import ExamGenerator from '../pages/faculty/ExamGenerator';

/* ── Minimal line icons ── */
const Icon = ({ type }) => {
  const s = { width: 16, height: 16, display: 'block', flexShrink: 0 };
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
    case 'sun':
      return <svg {...s} viewBox="0 0 24 24"><circle cx="12" cy="12" r="5" {...p}/><line x1="12" y1="1" x2="12" y2="3" {...p}/><line x1="12" y1="21" x2="12" y2="23" {...p}/><line x1="4.22" y1="4.22" x2="5.64" y2="5.64" {...p}/><line x1="18.36" y1="18.36" x2="19.78" y2="19.78" {...p}/><line x1="1" y1="12" x2="3" y2="12" {...p}/><line x1="21" y1="12" x2="23" y2="12" {...p}/><line x1="4.22" y1="19.78" x2="5.64" y2="18.36" {...p}/><line x1="18.36" y1="5.64" x2="19.78" y2="4.22" {...p}/></svg>;
    case 'moon':
      return <svg {...s} viewBox="0 0 24 24"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" {...p}/></svg>;
    default: return null;
  }
};

const NAV = [
  { id: 'dashboard', label: 'Dashboard',    icon: 'dashboard' },
  { id: 'questions', label: 'Question Bank',icon: 'questions' },
  { id: 'generate',  label: 'Generate Exam',icon: 'generate'  },
  { id: 'courses',   label: 'My Courses',   icon: 'courses'   },
];

const FacultyLayout = ({ onLogout, currentUser }) => {
  const [activeTab, setActiveTab] = useState('dashboard');
  const { theme, setTheme, headerText } = useContext(SettingsContext);
  const toggleTheme = () => setTheme(t => t === 'light' ? 'dark' : 'light');

  const initial = currentUser?.fullName?.charAt(0)?.toUpperCase() || 'F';

  const renderContent = () => {
    switch (activeTab) {
      case 'dashboard': return <FacultyDashboard onNavigate={setActiveTab} currentUser={currentUser} />;
      case 'generate':  return <ExamGenerator />;
      case 'questions': return <div style={{ padding: '24px' }}><h2>Question Bank <span style={{ fontSize: '14px', fontWeight: 400, color: 'var(--text-muted)', fontFamily: "'IBM Plex Sans', sans-serif" }}>— coming soon</span></h2></div>;
      case 'courses':   return <div style={{ padding: '24px' }}><h2>My Courses <span style={{ fontSize: '14px', fontWeight: 400, color: 'var(--text-muted)', fontFamily: "'IBM Plex Sans', sans-serif" }}>— coming soon</span></h2></div>;
      default:          return <FacultyDashboard onNavigate={setActiveTab} currentUser={currentUser} />;
    }
  };

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', background: 'var(--paper)', overflow: 'hidden' }}>

      {/* ── LEDGER RAIL SIDEBAR ── */}
      <aside
        className="ledger-sidebar"
        style={{
          width: '216px', flexShrink: 0,
          background: 'var(--paper)',
          borderRight: '1px solid var(--border)',
          display: 'flex', flexDirection: 'column',
        }}
      >
        {/* Logo lockup */}
        <div style={{ padding: '20px 20px 16px', borderBottom: '1px solid var(--border)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={{
              width: 30, height: 30, borderRadius: '6px',
              background: 'var(--archive-teal)',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              flexShrink: 0,
            }}>
              <span style={{ fontSize: '15px', fontWeight: 700, color: '#fff', fontFamily: "'IBM Plex Serif', serif" }}>N</span>
            </div>
            <div>
              <div style={{ fontSize: '14px', fontWeight: 600, color: 'var(--text-main)', fontFamily: "'IBM Plex Serif', serif", lineHeight: 1.2 }}>
                Nexus OBE
              </div>
              <div style={{ fontSize: '11px', color: 'var(--text-muted)', fontFamily: "'IBM Plex Sans', sans-serif", marginTop: '2px' }}>
                Faculty portal
              </div>
            </div>
          </div>
        </div>

        {/* Nav */}
        <nav style={{ flex: 1, paddingTop: '12px', display: 'flex', flexDirection: 'column', overflowY: 'auto' }}>
          <div style={{
            fontSize: '10px', fontWeight: 500, color: 'var(--text-muted)',
            padding: '0 20px 8px',
            fontFamily: "'IBM Plex Sans', sans-serif",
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
            </button>
          ))}
        </nav>

        {/* User identity block */}
        <div style={{ padding: '12px 0', borderTop: '1px solid var(--border)' }}>
          <div style={{ padding: '10px 20px', display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={{
              width: 32, height: 32, borderRadius: '50%',
              background: 'var(--archive-teal)', color: '#fff',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              fontSize: '13px', fontWeight: 600, flexShrink: 0,
              fontFamily: "'IBM Plex Serif', serif",
            }}>
              {initial}
            </div>
            <div style={{ overflow: 'hidden', flex: 1 }}>
              <div style={{
                fontSize: '12px', fontWeight: 500,
                color: 'var(--text-primary)',
                overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap',
                fontFamily: "'IBM Plex Sans', sans-serif",
              }}>
                {currentUser?.fullName || 'Faculty'}
              </div>
              <div style={{
                fontSize: '10px', color: 'var(--archive-teal)',
                fontFamily: "'IBM Plex Mono', monospace",
                letterSpacing: '0.04em', marginTop: '1px',
              }}>
                {currentUser?.role?.replace('ROLE_', '') || 'FACULTY'}
              </div>
            </div>
          </div>
          {currentUser?.role === 'ROLE_ADMIN' && (
            <button
              className="ledger-rail-item"
              style={{ fontSize: '12px', color: 'var(--text-muted)' }}
              onClick={() => window.history.pushState({}, '', '/admin') || window.dispatchEvent(new Event('popstate'))}
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
                <polyline points="15 3 21 3 21 9"/><polyline points="9 21 3 21 3 15"/><line x1="21" y1="3" x2="14" y2="10"/><line x1="3" y1="21" x2="10" y2="14"/>
              </svg>
              Admin portal
            </button>
          )}
          <button
            className="ledger-rail-item"
            onClick={onLogout}
            style={{ color: 'var(--ledger-red)', fontSize: '12px' }}
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
              <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/>
            </svg>
            Log Out
          </button>
        </div>
      </aside>

      {/* ── MAIN CONTENT ── */}
      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden', minWidth: 0 }}>

        {/* Header */}
        <header style={{
          height: '52px', flexShrink: 0,
          background: 'var(--paper)',
          borderBottom: '1px solid var(--border)',
          display: 'flex', alignItems: 'center', justifyContent: 'space-between',
          padding: '0 24px',
        }}>
          <span style={{
            fontSize: '14px', fontWeight: 500,
            color: 'var(--text-primary)',
            fontFamily: "'IBM Plex Sans', sans-serif",
          }}>
            {headerText || 'Nandha College of Technology'}
          </span>

          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            {/* Theme toggle */}
            <button
              id="btn-theme-toggle-faculty"
              className="theme-toggle-btn"
              onClick={toggleTheme}
              title={`Switch to ${theme === 'light' ? 'dark' : 'light'} theme`}
            >
              <Icon type={theme === 'light' ? 'moon' : 'sun'} />
            </button>
          </div>
        </header>

        {/* Page content */}
        <main className="app-main-pad" style={{ flex: 1, overflowY: 'auto' }}>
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
