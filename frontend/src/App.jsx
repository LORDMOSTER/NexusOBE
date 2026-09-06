import React, { useState } from 'react';
import Login from './pages/Login';
import SignUp from './pages/SignUp';
import AdminLayout from './components/AdminLayout';
import { SettingsProvider } from './context/SettingsContext';
import { ToastProvider, ConfirmProvider } from './components/Notifications';

function AppContent() {
  const [isAuthenticated, setIsAuthenticated] = useState(false);
  const [currentUser, setCurrentUser] = useState(null);
  const [currentView, setCurrentView] = useState('login'); 

  const handleLoginSuccess = (user) => {
    setIsAuthenticated(true);
    setCurrentUser(user);
    setCurrentView('admin');
  };

  const handleLogout = () => {
    setIsAuthenticated(false);
    setCurrentUser(null);
    setCurrentView('login');
  };

  const renderView = () => {
    if (currentView === 'signup') return <SignUp onNavigateToLogin={() => setCurrentView('login')} />;
    if (currentView === 'login' || !isAuthenticated) return <Login onLogin={handleLoginSuccess} onNavigateToSignUp={() => setCurrentView('signup')} />;
    if (currentView === 'admin' && isAuthenticated) return <AdminLayout onLogout={handleLogout} currentUser={currentUser} />;
  };

  return (
    <>
      <style>{`
        @import url('https://fonts.googleapis.com/css2?family=Inter:wght@300;400;500;600;700;800&display=swap');

        * { box-sizing: border-box; margin: 0; padding: 0; }

        /* ─── LIGHT THEME ─── */
        :root {
          --bg:           #F0F2F5;
          --sidebar-bg:   #FFFFFF;
          --surface:      #FFFFFF;
          --surface-hover:#F7F8FA;
          --border:       #E2E6EA;
          --text-primary: #1A202C;
          --text-secondary:#6B7280;
          --text-muted:   #9CA3AF;
          --accent:       #2563EB;
          --accent-hover: #1D4ED8;
          --accent-light: #EFF6FF;
          --success:      #059669;
          --success-light:#ECFDF5;
          --danger:       #DC2626;
          --danger-light: #FEF2F2;
          --warning:      #D97706;
          --warning-light:#FFFBEB;
          --shadow-sm:    0 1px 3px rgba(0,0,0,0.08), 0 1px 2px rgba(0,0,0,0.04);
          --shadow-md:    0 4px 6px rgba(0,0,0,0.06), 0 2px 4px rgba(0,0,0,0.04);
          --shadow-lg:    0 10px 15px rgba(0,0,0,0.08), 0 4px 6px rgba(0,0,0,0.04);
          --radius-sm:    6px;
          --radius-md:    10px;
          --radius-lg:    14px;
          --transition:   all 0.18s ease;
        }

        /* ─── DARK THEME ─── */
        body.dark {
          --bg:           #0F1117;
          --sidebar-bg:   #161B22;
          --surface:      #1C2128;
          --surface-hover:#21262D;
          --border:       #30363D;
          --text-primary: #E6EDF3;
          --text-secondary:#8B949E;
          --text-muted:   #6E7681;
          --accent:       #388BFD;
          --accent-hover: #58A6FF;
          --accent-light: rgba(56,139,253,0.10);
          --success:      #3FB950;
          --success-light:rgba(63,185,80,0.10);
          --danger:       #F85149;
          --danger-light: rgba(248,81,73,0.10);
          --warning:      #D29922;
          --warning-light:rgba(210,153,34,0.10);
          --shadow-sm:    0 1px 3px rgba(0,0,0,0.4);
          --shadow-md:    0 4px 6px rgba(0,0,0,0.4);
          --shadow-lg:    0 10px 15px rgba(0,0,0,0.5);
        }

        html, body {
          margin: 0; padding: 0;
          width: 100%; height: 100%;
          font-family: 'Inter', system-ui, -apple-system, sans-serif;
          background-color: var(--bg);
          color: var(--text-primary);
          transition: background-color 0.25s ease, color 0.25s ease;
          overflow: hidden;
          font-size: 14px;
          line-height: 1.5;
          -webkit-font-smoothing: antialiased;
        }

        #root { width: 100%; height: 100%; }

        /* ─── SCROLLBARS ─── */
        ::-webkit-scrollbar { width: 6px; height: 6px; }
        ::-webkit-scrollbar-track { background: transparent; }
        ::-webkit-scrollbar-thumb { background: var(--border); border-radius: 10px; }
        ::-webkit-scrollbar-thumb:hover { background: var(--text-muted); }

        /* ─── CARDS / SURFACES ─── */
        .card {
          background: var(--surface);
          border: 1px solid var(--border);
          border-radius: var(--radius-lg);
          box-shadow: var(--shadow-sm);
          transition: var(--transition);
        }
        .card:hover { box-shadow: var(--shadow-md); }

        /* ─── BUTTONS ─── */
        .btn {
          display: inline-flex; align-items: center; gap: 6px;
          padding: 7px 14px;
          border-radius: var(--radius-sm);
          border: 1px solid transparent;
          font-size: 13px; font-weight: 500;
          cursor: pointer;
          transition: var(--transition);
          white-space: nowrap;
          font-family: inherit;
        }
        .btn-primary {
          background: var(--accent); color: #fff; border-color: var(--accent);
        }
        .btn-primary:hover { background: var(--accent-hover); border-color: var(--accent-hover); }
        .btn-secondary {
          background: var(--surface); color: var(--text-primary); border-color: var(--border);
        }
        .btn-secondary:hover { background: var(--surface-hover); }
        .btn-ghost {
          background: transparent; color: var(--text-secondary); border-color: transparent;
        }
        .btn-ghost:hover { background: var(--surface-hover); color: var(--text-primary); }
        .btn-danger {
          background: var(--danger-light); color: var(--danger); border-color: transparent;
        }
        .btn-danger:hover { background: var(--danger); color: #fff; }
        .btn-success {
          background: var(--accent); color: #fff; border-color: var(--accent);
        }
        .btn-success:hover { background: var(--accent-hover); }
        .btn-sm { padding: 5px 10px; font-size: 12px; }
        .btn-lg { padding: 10px 20px; font-size: 14px; }
        .btn:disabled { opacity: 0.5; cursor: not-allowed; }

        /* ─── INPUTS ─── */
        .form-input {
          width: 100%;
          padding: 8px 12px;
          border: 1px solid var(--border);
          border-radius: var(--radius-sm);
          background: var(--surface);
          color: var(--text-primary);
          font-size: 14px;
          font-family: inherit;
          transition: var(--transition);
          outline: none;
        }
        .form-input:focus {
          border-color: var(--accent);
          box-shadow: 0 0 0 3px var(--accent-light);
        }
        .form-input::placeholder { color: var(--text-muted); }
        textarea.form-input { resize: vertical; min-height: 120px; line-height: 1.6; }

        /* ─── LABELS ─── */
        .form-label {
          display: block;
          font-size: 12px; font-weight: 600;
          color: var(--text-secondary);
          margin-bottom: 5px;
          text-transform: uppercase;
          letter-spacing: 0.05em;
        }

        /* ─── BADGES ─── */
        .badge {
          display: inline-flex; align-items: center;
          padding: 3px 8px;
          border-radius: 4px;
          font-size: 11px; font-weight: 600;
          text-transform: uppercase; letter-spacing: 0.05em;
        }
        .badge-blue  { background: var(--accent-light); color: var(--accent); }
        .badge-green { background: var(--success-light); color: var(--success); }
        .badge-red   { background: var(--danger-light); color: var(--danger); }
        .badge-gray  { background: var(--surface-hover); color: var(--text-secondary); }

        /* ─── NAV ITEM ─── */
        .nav-item {
          display: flex; align-items: center; gap: 10px;
          padding: 9px 12px;
          border-radius: var(--radius-sm);
          border: none;
          width: 100%; text-align: left;
          font-size: 13px; font-weight: 500;
          color: var(--text-secondary);
          background: transparent;
          cursor: pointer;
          transition: var(--transition);
          font-family: inherit;
        }
        .nav-item:hover { background: var(--surface-hover); color: var(--text-primary); }
        .nav-item.active {
          background: var(--accent-light);
          color: var(--accent);
          font-weight: 600;
        }

        /* ─── TABLE ─── */
        .data-table { width: 100%; border-collapse: collapse; }
        .data-table th {
          font-size: 11px; font-weight: 600;
          color: var(--text-secondary);
          text-transform: uppercase; letter-spacing: 0.06em;
          padding: 10px 16px;
          border-bottom: 1px solid var(--border);
          text-align: left;
        }
        .data-table td {
          padding: 12px 16px;
          border-bottom: 1px solid var(--border);
          color: var(--text-primary);
          font-size: 13px;
        }
        .data-table tr:last-child td { border-bottom: none; }
        .data-table tbody tr:hover { background: var(--surface-hover); }

        /* ─── DIVIDER ─── */
        .divider { border: none; border-top: 1px solid var(--border); }

        /* ─── MODAL OVERLAY ─── */
        .modal-overlay {
          position: fixed; inset: 0;
          background: rgba(0,0,0,0.5);
          display: flex; align-items: center; justify-content: center;
          z-index: 1000;
          padding: 24px;
        }
        .modal-box {
          background: var(--surface);
          border: 1px solid var(--border);
          border-radius: var(--radius-lg);
          box-shadow: var(--shadow-lg);
          width: 100%; max-width: 480px;
          max-height: 80vh; overflow-y: auto;
        }
        .modal-header {
          padding: 20px 24px 16px;
          border-bottom: 1px solid var(--border);
          display: flex; align-items: center; justify-content: space-between;
        }
        .modal-body { padding: 24px; display: flex; flex-direction: column; gap: 16px; }
        .modal-footer {
          padding: 16px 24px;
          border-top: 1px solid var(--border);
          display: flex; justify-content: flex-end; gap: 10px;
        }

        /* Legacy aliases for backward compat */
        .neo-surface { background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius-lg); box-shadow: var(--shadow-sm); }
        .neo-button { background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius-sm); padding: 7px 14px; cursor: pointer; font-family: inherit; font-size: 13px; font-weight: 500; color: var(--text-primary); transition: var(--transition); }
        .neo-button:hover { background: var(--surface-hover); }
        .neo-button.active { background: var(--accent-light); color: var(--accent); border-color: var(--accent); }
        .neo-input { width: 100%; padding: 8px 12px; border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--surface); color: var(--text-primary); font-size: 14px; font-family: inherit; outline: none; transition: var(--transition); }
        .neo-input:focus { border-color: var(--accent); box-shadow: 0 0 0 3px var(--accent-light); }
        .neo-input::placeholder { color: var(--text-muted); }
      `}</style>
      
      {renderView()}
    </>
  );
}

function App() {
  return (
    <SettingsProvider>
      <ToastProvider>
        <ConfirmProvider>
          <AppContent />
        </ConfirmProvider>
      </ToastProvider>
    </SettingsProvider>
  );
}

export default App;
