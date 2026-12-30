import React, { useState, useContext } from 'react';
import Dashboard from '../pages/Dashboard';
import UserManagement from '../pages/UserManagement';
import CourseBuilder from '../pages/CourseBuilder';
import CollegeSettings from '../pages/CollegeSettings';
import HeaderConfig from '../pages/admin/HeaderConfig';
import ActivityTimelinePage from '../pages/ActivityTimelinePage';
import VaultAccessLogPage from '../pages/VaultAccessLogPage';
import TopNavShell from './TopNavShell';
import UploadQueueTray from './UploadQueueTray';
import { SettingsContext } from '../context/SettingsContext';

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
    case 'activity':
      return <svg {...s} viewBox="0 0 24 24"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12" {...p}/></svg>;
    case 'vault':
      return <svg {...s} viewBox="0 0 24 24"><rect x="3" y="11" width="18" height="11" rx="2" ry="2" {...p}/><path d="M7 11V7a5 5 0 0 1 10 0v4" {...p}/></svg>;
    case 'switch':
      return <svg {...s} viewBox="0 0 24 24"><polyline points="15 3 21 3 21 9" {...p}/><polyline points="9 21 3 21 3 15" {...p}/><line x1="21" y1="3" x2="14" y2="10" {...p}/><line x1="3" y1="21" x2="10" y2="14" {...p}/></svg>;
    default: return null;
  }
};

const NAV = [
  { id: 'overview',      label: 'Overview',         icon: <Icon type="overview" />,   description: 'Institutional summary and quick capabilities' },
  { id: 'users',         label: 'Manage Users',     icon: <Icon type="users" />,      description: 'Directory of faculty, HODs, and administrators' },
  { id: 'curriculum',    label: 'Curriculum',       icon: <Icon type="curriculum" />, description: 'Course units, syllabus, and historical papers' },
  { id: 'header-config', label: 'Exam Header',      icon: <Icon type="header" />,     description: 'Institution branding, emblem, and box counts' },
  { id: 'settings',      label: 'College Settings', icon: <Icon type="settings" />,   description: 'College profile and academic departments' },
  { id: 'vaultLogs',     label: 'Access Log',       icon: <Icon type="vault" />,      description: 'Sealed paper vault audit trail and emergency unseal log' },
  { id: 'activity',      label: 'Activity',         icon: <Icon type="activity" />,   description: 'Institution-wide audit history and CSV export' },
];

const AdminLayout = ({ onLogout, currentUser }) => {
  const [activeTab, setActiveTab] = useState('overview');
  const { headerText } = useContext(SettingsContext);

  const goToFaculty = () => {
    window.history.pushState({}, '', '/faculty');
    window.dispatchEvent(new Event('popstate'));
  };

  return (
    <TopNavShell
      portalLabel="Admin Portal"
      navItems={NAV}
      activeTab={activeTab}
      onSelectTab={setActiveTab}
      currentUser={currentUser}
      onLogout={onLogout}
      switchPortalLabel="Faculty Portal"
      onSwitchPortal={goToFaculty}
      extraCommandItems={[
        {
          id: 'switch-faculty',
          label: 'Switch to Faculty Portal',
          group: 'Portal',
          description: 'Open exam wizard, dashboard, and question bank',
          icon: <Icon type="switch" />,
          action: goToFaculty,
        },
      ]}
    >
      {headerText && (
        <div style={{
          display: 'inline-flex',
          alignItems: 'center',
          gap: '8px',
          padding: '5px 12px',
          borderRadius: '9999px',
          background: 'var(--surface)',
          border: '1px solid var(--border)',
          fontSize: '11px',
          fontFamily: 'var(--font-mono)',
          fontWeight: 600,
          letterSpacing: '0.06em',
          textTransform: 'uppercase',
          color: 'var(--text-muted)',
          marginBottom: '12px',
          boxShadow: 'var(--shadow-1)',
        }}>
          <span style={{ width: 6, height: 6, borderRadius: '50%', background: 'var(--primary)' }} />
          {headerText}
        </div>
      )}
      {activeTab === 'overview'      && <Dashboard onNavigate={setActiveTab} currentUser={currentUser} />}
      {activeTab === 'users'         && <UserManagement currentUser={currentUser} />}
      {activeTab === 'curriculum'    && <CourseBuilder currentUser={currentUser} />}
      {activeTab === 'header-config' && <HeaderConfig />}
      {activeTab === 'settings'      && <CollegeSettings currentUser={currentUser} />}
      {activeTab === 'vaultLogs'     && <VaultAccessLogPage currentUser={currentUser} />}
      {activeTab === 'activity'      && <ActivityTimelinePage currentUser={currentUser} />}
      <UploadQueueTray currentUser={currentUser} />
    </TopNavShell>
  );
};

export default AdminLayout;
