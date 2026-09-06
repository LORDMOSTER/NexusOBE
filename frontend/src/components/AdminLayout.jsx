import React, { useState, useContext } from 'react';
import Dashboard from '../pages/Dashboard';
import UserManagement from '../pages/UserManagement';
import CourseBuilder from '../pages/CourseBuilder';
import CollegeSettings from '../pages/CollegeSettings';
import { SettingsContext } from '../context/SettingsContext';

const NAV = [
  { id: 'overview',  label: 'Overview',         icon: '▦' },
  { id: 'users',     label: 'Manage Users',      icon: '⊙' },
  { id: 'curriculum',label: 'Curriculum',        icon: '☰' },
  { id: 'settings',  label: 'College Settings',  icon: '⚙' },
];

const AdminLayout = ({ onLogout, currentUser }) => {
  const [activeTab, setActiveTab] = useState('overview');
  const { headerText, theme, setTheme } = useContext(SettingsContext);

  const toggleTheme = () => setTheme(prev => prev === 'light' ? 'dark' : 'light');

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', background: 'var(--bg)', overflow: 'hidden' }}>

      {/* ── SIDEBAR ── */}
      <aside style={{
        width: '220px', flexShrink: 0,
        background: 'var(--sidebar-bg)',
        borderRight: '1px solid var(--border)',
        display: 'flex', flexDirection: 'column',
        padding: '0',
        transition: 'background 0.25s ease',
      }}>
        {/* Logo area */}
        <div style={{ padding: '20px 20px 16px', borderBottom: '1px solid var(--border)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={{
              width: 32, height: 32,
              background: 'var(--accent)', borderRadius: '8px',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              fontSize: '16px', color: '#fff', fontWeight: '800', flexShrink: 0,
            }}>N</div>
            <div>
              <div style={{ fontSize: '13px', fontWeight: '700', color: 'var(--text-primary)' }}>Nexus OBE</div>
              <div style={{ fontSize: '11px', color: 'var(--text-muted)' }}>Admin Portal</div>
            </div>
          </div>
        </div>

        {/* Nav */}
        <nav style={{ flex: 1, padding: '12px 10px', display: 'flex', flexDirection: 'column', gap: '2px', overflowY: 'auto' }}>
          <div style={{ fontSize: '11px', fontWeight: '600', color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', padding: '4px 12px 8px' }}>
            Main Menu
          </div>
          {NAV.map(item => (
            <button
              key={item.id}
              className={`nav-item ${activeTab === item.id ? 'active' : ''}`}
              onClick={() => setActiveTab(item.id)}
            >
              <span style={{ fontSize: '15px' }}>{item.icon}</span>
              {item.label}
            </button>
          ))}
        </nav>

        {/* User profile + logout at bottom */}
        <div style={{ padding: '12px 10px', borderTop: '1px solid var(--border)', display: 'flex', flexDirection: 'column', gap: '8px' }}>
          <div style={{ padding: '8px 12px', borderRadius: 'var(--radius-sm)', background: 'var(--surface-hover)', display: 'flex', alignItems: 'center', gap: '10px' }}>
            <div style={{
              width: 28, height: 28, borderRadius: '50%',
              background: 'var(--accent-light)', color: 'var(--accent)',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              fontSize: '12px', fontWeight: '700', flexShrink: 0,
            }}>
              {currentUser?.fullName?.charAt(0) || 'A'}
            </div>
            <div style={{ overflow: 'hidden' }}>
              <div style={{ fontSize: '12px', fontWeight: '600', color: 'var(--text-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                {currentUser?.fullName || 'Admin'}
              </div>
              <div style={{ fontSize: '10px', color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                {currentUser?.role?.replace('ROLE_', '') || 'ADMIN'}
              </div>
            </div>
          </div>
          <button className="btn btn-ghost" style={{ width: '100%', justifyContent: 'center', color: 'var(--danger)', fontSize: '12px' }} onClick={onLogout}>
            Sign Out
          </button>
        </div>
      </aside>

      {/* ── MAIN CONTENT ── */}
      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden', minWidth: 0 }}>

        {/* Topbar */}
        <header style={{
          height: '56px', flexShrink: 0,
          background: 'var(--sidebar-bg)',
          borderBottom: '1px solid var(--border)',
          display: 'flex', alignItems: 'center', justifyContent: 'space-between',
          padding: '0 24px',
          transition: 'background 0.25s ease',
        }}>
          <div>
            <span style={{ fontSize: '15px', fontWeight: '600', color: 'var(--text-primary)' }}>{headerText}</span>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
            {/* Theme toggle */}
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
              <span style={{ fontSize: '11px', color: 'var(--text-muted)' }}>{theme === 'dark' ? 'Dark' : 'Light'}</span>
              <button
                onClick={toggleTheme}
                title={`Switch to ${theme === 'light' ? 'Dark' : 'Light'} mode`}
                style={{
                  width: '40px', height: '22px', borderRadius: '11px',
                  background: theme === 'dark' ? 'var(--accent)' : 'var(--border)',
                  border: 'none', cursor: 'pointer', position: 'relative',
                  transition: 'background 0.25s ease', padding: 0,
                }}
              >
                <div style={{
                  width: '16px', height: '16px', borderRadius: '50%',
                  background: '#fff',
                  position: 'absolute', top: '3px',
                  left: theme === 'dark' ? '21px' : '3px',
                  transition: 'left 0.25s ease',
                  boxShadow: '0 1px 3px rgba(0,0,0,0.3)',
                }} />
              </button>
            </div>

            {/* Divider */}
            <div style={{ width: 1, height: 20, background: 'var(--border)' }} />

            {/* User badge */}
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
              <div style={{
                width: 28, height: 28, borderRadius: '50%',
                background: 'var(--accent-light)', color: 'var(--accent)',
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                fontSize: '12px', fontWeight: '700',
              }}>
                {currentUser?.fullName?.charAt(0) || 'A'}
              </div>
              <span style={{ fontSize: '13px', fontWeight: '500', color: 'var(--text-primary)' }}>
                {currentUser?.fullName}
              </span>
              <span className="badge badge-blue">
                {currentUser?.role?.replace('ROLE_', '') || 'Admin'}
              </span>
            </div>
          </div>
        </header>

        {/* Page content */}
        <main style={{ flex: 1, overflow: 'hidden', display: 'flex', flexDirection: 'column' }}>
          <div style={{ flex: 1, overflowY: 'auto', padding: '24px' }}>
            {activeTab === 'overview'   && <Dashboard />}
            {activeTab === 'users'      && <UserManagement currentUser={currentUser} />}
            {activeTab === 'curriculum' && <CourseBuilder currentUser={currentUser} />}
            {activeTab === 'settings'   && <CollegeSettings currentUser={currentUser} />}
          </div>
        </main>
      </div>
    </div>
  );
};

export default AdminLayout;
