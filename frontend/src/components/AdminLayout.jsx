import React, { useState, useContext } from 'react';
import Dashboard from '../pages/Dashboard';
import UserManagement from '../pages/UserManagement';
import Curriculum from '../pages/Curriculum';
import CollegeSettings from '../pages/CollegeSettings';
import { SettingsContext } from '../context/SettingsContext';

const AdminLayout = ({ onLogout, currentUser }) => {
  const [activeTab, setActiveTab] = useState('overview');
  const { headerText, theme, setTheme } = useContext(SettingsContext);

  const toggleTheme = () => {
    setTheme(prev => prev === 'light' ? 'dark' : 'light');
  };

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', padding: '24px', gap: '32px' }}>
      
      {/* Sidebar */}
      <aside className="neo-surface" style={{ width: '280px', display: 'flex', flexDirection: 'column', padding: '32px 24px', flexShrink: 0 }}>
        <h1 style={{ color: 'var(--text-primary)', fontSize: '24px', fontWeight: '800', margin: '0 0 48px 0', textAlign: 'center' }}>
          Nexus Admin
        </h1>
        <nav style={{ display: 'flex', flexDirection: 'column', gap: '20px', flexGrow: 1 }}>
          <button 
            className={`neo-button ${activeTab === 'overview' ? 'active' : ''}`}
            onClick={() => setActiveTab('overview')}
            style={{ textAlign: 'left' }}
          >Overview</button>
          <button 
            className={`neo-button ${activeTab === 'users' ? 'active' : ''}`}
            onClick={() => setActiveTab('users')}
            style={{ textAlign: 'left' }}
          >Manage Users</button>
          <button 
            className={`neo-button ${activeTab === 'curriculum' ? 'active' : ''}`}
            onClick={() => setActiveTab('curriculum')}
            style={{ textAlign: 'left' }}
          >Curriculum</button>
          <button 
            className={`neo-button ${activeTab === 'settings' ? 'active' : ''}`}
            onClick={() => setActiveTab('settings')}
            style={{ textAlign: 'left' }}
          >College Settings</button>
          
          <div style={{ flexGrow: 1 }} />
          
          <button className="neo-button" onClick={onLogout} style={{ color: 'var(--accent-danger)', textAlign: 'center' }}>
            Logout
          </button>
        </nav>
      </aside>

      {/* Main Content Area */}
      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: '32px', overflow: 'hidden' }}>
        
        {/* Header */}
        <header className="neo-surface" style={{ height: '80px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 32px', flexShrink: 0 }}>
          <h2 style={{ margin: 0, fontSize: '20px', color: 'var(--text-primary)', fontWeight: '700' }}>
            {headerText}
          </h2>
          <div style={{ display: 'flex', alignItems: 'center', gap: '24px', fontSize: '15px', fontWeight: '600', color: 'var(--text-primary)' }}>
            
            {/* Theme Toggle in Header */}
            <button 
              onClick={toggleTheme}
              style={{
                width: '56px', height: '28px', borderRadius: '14px',
                background: 'var(--surface-color)',
                boxShadow: 'inset 4px 4px 8px var(--shadow-dark), inset -4px -4px 8px var(--shadow-light)',
                border: 'none', cursor: 'pointer', position: 'relative',
                display: 'flex', alignItems: 'center', padding: '4px'
              }}
              title={`Switch to ${theme === 'light' ? 'Dark' : 'Light'} Mode`}
            >
              <div style={{
                width: '20px', height: '20px', borderRadius: '50%',
                background: theme === 'dark' ? 'var(--accent-primary)' : '#f6ad55',
                boxShadow: '2px 2px 4px rgba(0,0,0,0.3)',
                position: 'absolute',
                left: theme === 'dark' ? '32px' : '4px',
                transition: 'left 0.3s cubic-bezier(0.4, 0.0, 0.2, 1)'
              }} />
            </button>

            <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
              {currentUser?.fullName}
              <span style={{ 
                padding: '6px 12px', borderRadius: '12px', 
                boxShadow: 'inset 4px 4px 8px var(--shadow-dark), inset -4px -4px 8px var(--shadow-light)', 
                color: 'var(--accent-primary)', fontSize: '12px', textTransform: 'uppercase', letterSpacing: '0.05em' 
              }}>
                {currentUser?.role?.replace('ROLE_', '')}
              </span>
            </div>
          </div>
        </header>
        
        {/* Page Content */}
        <main style={{ flex: 1, overflowY: 'auto', paddingRight: '12px', paddingBottom: '24px' }}>
          {activeTab === 'overview' && <Dashboard />}
          {activeTab === 'users' && <UserManagement currentUser={currentUser} />}
          {activeTab === 'curriculum' && <Curriculum />}
          {activeTab === 'settings' && <CollegeSettings currentUser={currentUser} />}
        </main>
      </div>
    </div>
  );
};
export default AdminLayout;
