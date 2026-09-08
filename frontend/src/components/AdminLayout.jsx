import React, { useState, useContext } from 'react';
import Dashboard from '../pages/Dashboard';
import UserManagement from '../pages/UserManagement';
import CourseBuilder from '../pages/CourseBuilder';
import CollegeSettings from '../pages/CollegeSettings';
import { SettingsContext } from '../context/SettingsContext';

/* ── Minimal line icons (single-colour, no emoji) ── */
const Icon = ({ type }) => {
  const s = { width: 16, height: 16, display: 'block', flexShrink: 0 };
  const p = { fill: 'none', stroke: 'currentColor', strokeWidth: 1.75, strokeLinecap: 'round', strokeLinejoin: 'round' };
  switch (type) {
    case 'overview':
      return <svg {...s} viewBox="0 0 24 24"><rect x="3" y="3" width="7" height="7" {...p}/><rect x="14" y="3" width="7" height="7" {...p}/><rect x="3" y="14" width="7" height="7" {...p}/><rect x="14" y="14" width="7" height="7" {...p}/></svg>;
    case 'users':
      return <svg {...s} viewBox="0 0 24 24"><circle cx="9" cy="7" r="4" {...p}/><path d="M3 21v-2a4 4 0 0 1 4-4h4a4 4 0 0 1 4 4v2" {...p}/><path d="M16 3.13a4 4 0 0 1 0 7.75" {...p}/><path d="M21 21v-2a4 4 0 0 0-3-3.85" {...p}/></svg>;
    case 'curriculum':
      return <svg {...s} viewBox="0 0 24 24"><path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20" {...p}/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z" {...p}/><line x1="9" y1="8" x2="15" y2="8" {...p}/><line x1="9" y1="12" x2="15" y2="12" {...p}/></svg>;
    case 'settings':
      return <svg {...s} viewBox="0 0 24 24"><circle cx="12" cy="12" r="3" {...p}/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" {...p}/></svg>;
    case 'sun':
      return <svg {...s} viewBox="0 0 24 24"><circle cx="12" cy="12" r="5" {...p}/><line x1="12" y1="1" x2="12" y2="3" {...p}/><line x1="12" y1="21" x2="12" y2="23" {...p}/><line x1="4.22" y1="4.22" x2="5.64" y2="5.64" {...p}/><line x1="18.36" y1="18.36" x2="19.78" y2="19.78" {...p}/><line x1="1" y1="12" x2="3" y2="12" {...p}/><line x1="21" y1="12" x2="23" y2="12" {...p}/><line x1="4.22" y1="19.78" x2="5.64" y2="18.36" {...p}/><line x1="18.36" y1="5.64" x2="19.78" y2="4.22" {...p}/></svg>;
    case 'moon':
      return <svg {...s} viewBox="0 0 24 24"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" {...p}/></svg>;
    default: return null;
  }
};

const NAV = [
  { id: 'overview',   label: 'Overview',        icon: 'overview'  },
  { id: 'users',      label: 'Manage Users',     icon: 'users'     },
  { id: 'curriculum', label: 'Curriculum',       icon: 'curriculum'},
  { id: 'settings',   label: 'College Settings', icon: 'settings'  },
];

const AdminLayout = ({ onLogout, currentUser }) => {
  const [activeTab, setActiveTab] = useState('overview');
  const { headerText, theme, setTheme } = useContext(SettingsContext);
  const toggleTheme = () => setTheme(prev => prev === 'light' ? 'dark' : 'light');

  const initial = currentUser?.fullName?.charAt(0)?.toUpperCase() || 'A';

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
          transition: 'background 0.25s ease',
        }}
      >
        {/* Logo lockup */}
        <div style={{ padding: '20px 20px 16px', borderBottom: '1px solid var(--border)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={{
              width: 30, height: 30, borderRadius: '6px',
              background: 'var(--brass)',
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
                Admin portal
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
          {NAV.map(item => {
            const isActive = activeTab === item.id;
            return (
              <button
                key={item.id}
                onClick={() => setActiveTab(item.id)}
                className={`ledger-rail-item${isActive ? ' active' : ''}`}
              >
                <Icon type={item.icon} />
                {item.label}
              </button>
            );
          })}
        </nav>

        {/* User identity block */}
        <div style={{ padding: '12px 0', borderTop: '1px solid var(--border)' }}>
          <div style={{ padding: '10px 20px', display: 'flex', alignItems: 'center', gap: '10px' }}>
            {/* Avatar */}
            <div style={{
              width: 32, height: 32, borderRadius: '50%',
              background: 'var(--text-main)', color: 'var(--bg-color)',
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
                {currentUser?.fullName || 'Admin User'}
              </div>
              <div style={{
                fontSize: '10px', color: 'var(--brass)',
                fontFamily: "'IBM Plex Mono', monospace",
                letterSpacing: '0.04em', marginTop: '1px',
              }}>
                {currentUser?.role?.replace('ROLE_', '') || 'ADMIN'}
              </div>
            </div>
          </div>
          <button
            className="ledger-rail-item"
            style={{ fontSize: '12px', color: 'var(--text-muted)' }}
            onClick={() => window.history.pushState({}, '', '/faculty') || window.dispatchEvent(new Event('popstate'))}
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
              <polyline points="15 3 21 3 21 9"/><polyline points="9 21 3 21 3 15"/><line x1="21" y1="3" x2="14" y2="10"/><line x1="3" y1="21" x2="10" y2="14"/>
            </svg>
            Faculty portal
          </button>
          <button
            className="ledger-rail-item"
            onClick={onLogout}
            style={{ color: 'var(--ledger-red)', fontSize: '12px', gap: '8px' }}
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
              <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/>
            </svg>
            Sign Out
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
            {headerText}
          </span>

          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>


            {/* Theme toggle */}
            <button
              id="btn-theme-toggle-admin"
              className="theme-toggle-btn"
              onClick={toggleTheme}
              title={`Switch to ${theme === 'light' ? 'dark' : 'light'} theme`}
            >
              <Icon type={theme === 'light' ? 'moon' : 'sun'} />
            </button>
          </div>
        </header>

        {/* Page content */}
        <main className="app-main-pad" style={{ flex: 1, overflow: 'hidden', display: 'flex', flexDirection: 'column' }}>
          <div style={{ flex: 1, overflowY: 'auto', padding: '28px 28px 28px' }}>
            {activeTab === 'overview'   && <Dashboard />}
            {activeTab === 'users'      && <UserManagement currentUser={currentUser} />}
            {activeTab === 'curriculum' && <CourseBuilder currentUser={currentUser} />}
            {activeTab === 'settings'   && <CollegeSettings currentUser={currentUser} />}
          </div>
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

export default AdminLayout;
