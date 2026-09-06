import React, { useState } from 'react';
import Dashboard from '../pages/Dashboard';
import UserManagement from '../pages/UserManagement';

const AdminLayout = ({ onLogout, currentUser }) => {
  const [activeTab, setActiveTab] = useState('overview');

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', padding: '24px', gap: '32px' }}>
      
      {/* Sidebar */}
      <aside className="neo-surface" style={{ width: '280px', display: 'flex', flexDirection: 'column', padding: '32px 24px', flexShrink: 0 }}>
        <h1 style={{ color: '#2d3748', fontSize: '24px', fontWeight: '800', margin: '0 0 48px 0', textAlign: 'center' }}>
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
            className={`neo-button ${activeTab === 'settings' ? 'active' : ''}`}
            onClick={() => setActiveTab('settings')}
            style={{ textAlign: 'left' }}
          >College Settings</button>
          
          <div style={{ flexGrow: 1 }} />
          
          <button className="neo-button" onClick={onLogout} style={{ color: '#e53e3e', textAlign: 'center' }}>
            Logout
          </button>
        </nav>
      </aside>

      {/* Main Content Area */}
      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: '32px', overflow: 'hidden' }}>
        
        {/* Header */}
        <header className="neo-surface" style={{ height: '80px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 32px', flexShrink: 0 }}>
          <h2 style={{ margin: 0, fontSize: '20px', color: '#2d3748', fontWeight: '700' }}>
            {currentUser?.college?.collegeName || 'Admin Portal'}
          </h2>
          <div style={{ display: 'flex', alignItems: 'center', gap: '16px', fontSize: '15px', fontWeight: '600' }}>
            {currentUser?.fullName}
            <span style={{ 
              padding: '6px 12px', borderRadius: '12px', 
              boxShadow: 'inset 4px 4px 8px rgba(163,177,198, 0.6), inset -4px -4px 8px rgba(255,255,255, 0.5)', 
              color: '#3182ce', fontSize: '12px', textTransform: 'uppercase', letterSpacing: '0.05em' 
            }}>
              {currentUser?.role?.replace('ROLE_', '')}
            </span>
          </div>
        </header>
        
        {/* Page Content */}
        <main style={{ flex: 1, overflowY: 'auto', paddingRight: '12px', paddingBottom: '24px' }}>
          {activeTab === 'overview' && <Dashboard />}
          {activeTab === 'users' && <UserManagement />}
          {activeTab === 'settings' && <div className="neo-surface" style={{ padding: '32px', textAlign: 'center', color: '#718096' }}>College Settings coming soon...</div>}
        </main>
      </div>
    </div>
  );
};
export default AdminLayout;
