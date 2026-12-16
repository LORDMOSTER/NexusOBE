import React, { useState, useContext } from 'react';
import Dashboard from '../pages/Dashboard';
import UserManagement from '../pages/UserManagement';
import CourseBuilder from '../pages/CourseBuilder';
import CollegeSettings from '../pages/CollegeSettings';
import HeaderConfig from '../pages/admin/HeaderConfig';
import { SettingsContext } from '../context/SettingsContext';

/* ── Line icons ── */
const Icon = ({ type, size = 16 }) => {
  const s = { width: size, height: size, display: 'block', flexShrink: 0 };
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
    case 'header':
      return <svg {...s} viewBox="0 0 24 24"><rect x="3" y="3" width="18" height="4" rx="1" {...p}/><line x1="3" y1="11" x2="21" y2="11" {...p}/><line x1="3" y1="15" x2="12" y2="15" {...p}/></svg>;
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
  { id: 'overview',      label: 'Overview',        icon: 'overview'   },
  { id: 'users',         label: 'Manage Users',     icon: 'users'      },
  { id: 'curriculum',   label: 'Curriculum',       icon: 'curriculum' },
  { id: 'header-config', label: 'Exam Header',     icon: 'header'     },
  { id: 'settings',     label: 'College Settings', icon: 'settings'   },
];

const AdminLayout = ({ onLogout, currentUser }) => {
  const [activeTab, setActiveTab] = useState('overview');
  const { headerText } = useContext(SettingsContext);

  const initial = currentUser?.fullName?.charAt(0)?.toUpperCase() || 'A';

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', background: 'var(--surface)', overflow: 'hidden' }}>

      {/* ── SIDEBAR ── */}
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
              background: 'var(--primary-600)',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              flexShrink: 0, boxShadow: '0 2px 8px rgba(37,99,235,0.40)',
            }}>
              <span style={{ fontSize: '18px', fontWeight: 700, color: '#ffffff', fontFamily: "'Space Grotesk', sans-serif" }}>N</span>
            </div>
            <div>
              <div style={{ fontSize: '15px', fontWeight: 700, color: '#ffffff', fontFamily: "var(--font-headline)", lineHeight: 1.2 }}>
                Nexus OBE
              </div>
              <div style={{ fontSize: '11px', color: 'var(--primary-400)', fontFamily: "var(--font-body)", marginTop: '2px', fontWeight: 600 }}>
                Admin Portal
              </div>
            </div>
          </div>
        </div>

        {/* Nav */}
        <nav style={{ flex: 1, paddingTop: '16px', display: 'flex', flexDirection: 'column', overflowY: 'auto' }}>
          <div style={{
            fontSize: '10px', fontWeight: 600, color: 'var(--neutral-500)',
            padding: '0 20px 10px',
            fontFamily: "var(--font-mono)",
            letterSpacing: '0.08em', textTransform: 'uppercase',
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

        {/* User block */}
        <div style={{ borderTop: '1px solid var(--neutral-800)' }}>
          {/* User info */}
          <div style={{ padding: '14px 20px', display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={{
              width: 34, height: 34, borderRadius: 'var(--radius-full)',
              background: 'var(--primary-700)',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              fontSize: '14px', fontWeight: 700, flexShrink: 0, color: '#fff',
              fontFamily: "var(--font-headline)",
              boxShadow: '0 2px 6px rgba(37,99,235,0.35)',
            }}>
              {initial}
            </div>
            <div style={{ overflow: 'hidden', flex: 1 }}>
              <div style={{
                fontSize: '13px', fontWeight: 600, color: '#ffffff',
                overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap',
                fontFamily: "var(--font-body)",
              }}>
                {currentUser?.fullName || 'Admin User'}
              </div>
              <div style={{
                fontSize: '10px', color: 'var(--primary-400)',
                fontFamily: "var(--font-mono)",
                letterSpacing: '0.05em', marginTop: '1px', fontWeight: 600,
              }}>
                {currentUser?.role?.replace('ROLE_', '') || 'ADMIN'}
              </div>
            </div>
          </div>

          {/* Switch portal */}
          <button
            className="ledger-rail-item"
            style={{ fontSize: '12px', color: 'var(--neutral-400)' }}
            onClick={() => window.history.pushState({}, '', '/faculty') || window.dispatchEvent(new Event('popstate'))}
          >
            <Icon type="switch" />
            Faculty portal
          </button>

          {/* Sign Out */}
          <button
            className="ledger-rail-item"
            onClick={onLogout}
            style={{ color: 'var(--error)', fontSize: '12px' }}
            onMouseEnter={e => e.currentTarget.style.background = 'rgba(220,38,38,0.08)'}
            onMouseLeave={e => e.currentTarget.style.background = 'transparent'}
          >
            <Icon type="logout" />
            Sign Out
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
          <span style={{
            fontSize: '13px', fontWeight: 500, color: 'var(--text-muted)',
            fontFamily: "var(--font-body)",
          }}>
            {headerText}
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
            onMouseEnter={e => { e.currentTarget.style.borderColor = 'var(--primary-600)'; e.currentTarget.style.color = 'var(--primary-600)'; }}
            onMouseLeave={e => { e.currentTarget.style.borderColor = 'var(--border-default)'; e.currentTarget.style.color = 'var(--text-muted)'; }}
            >
              <Icon type="bell" size={15}/>
            </button>
          </div>
        </header>

        {/* Page content */}
        <main className="app-main-pad" style={{ flex: 1, overflow: 'hidden', display: 'flex', flexDirection: 'column', background: 'var(--surface)' }}>
          <div style={{ flex: 1, overflowY: 'auto', padding: '28px' }}>
            {activeTab === 'overview'      && <Dashboard />}
            {activeTab === 'users'         && <UserManagement currentUser={currentUser} />}
            {activeTab === 'curriculum'    && <CourseBuilder currentUser={currentUser} />}
            {activeTab === 'header-config' && <HeaderConfig />}
            {activeTab === 'settings'      && <CollegeSettings currentUser={currentUser} />}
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
