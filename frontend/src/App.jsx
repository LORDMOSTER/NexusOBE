import React, { useState } from 'react';
import Login from './pages/Login';
import SignUp from './pages/SignUp';
import AdminLayout from './components/AdminLayout';
import FacultyLayout from './components/FacultyLayout';
import PortalSelector from './pages/PortalSelector';
import ProtectedRoute from './components/ProtectedRoute';
import { SettingsProvider } from './context/SettingsContext';
import { ToastProvider, ConfirmProvider } from './components/Notifications';

function AppContent() {
  const [isAuthenticated, setIsAuthenticated] = useState(false);
  const [currentUser, setCurrentUser] = useState(null);
  const [currentView, setCurrentView] = useState(() => {
    const path = window.location.pathname;
    if (path === '/admin') return 'admin';
    if (path === '/selector') return 'selector';
    if (path === '/faculty') return 'faculty';
    if (path === '/signup') return 'signup';
    return 'login';
  });

  React.useEffect(() => {
    const handlePopState = () => {
      const path = window.location.pathname;
      if (path === '/admin') setCurrentView('admin');
      else if (path === '/selector') setCurrentView('selector');
      else if (path === '/faculty') setCurrentView('faculty');
      else if (path === '/signup') setCurrentView('signup');
      else setCurrentView('login');
    };
    window.addEventListener('popstate', handlePopState);
    return () => window.removeEventListener('popstate', handlePopState);
  }, []);

  React.useEffect(() => {
    if (currentView === 'admin') document.title = 'Nexus OBE — Admin Portal';
    else if (currentView === 'faculty') document.title = 'Nexus OBE — Faculty Portal';
    else if (currentView === 'selector') document.title = 'Nexus OBE — Portal Selector';
    else if (currentView === 'signup') document.title = 'Nexus OBE — Register';
    else document.title = 'Nexus OBE — Login';
  }, [currentView]);

  const handleLoginSuccess = (user, destination) => {
    setIsAuthenticated(true);
    setCurrentUser(user);
    handleNavigate(destination || 'admin');
  };

  const handleNavigate = (view) => {
    setCurrentView(view);
    const path = view === 'login' ? '/' : `/${view}`;
    window.history.pushState({}, '', path);
    window.dispatchEvent(new Event('popstate'));
  };

  const handleLogout = () => {
    setIsAuthenticated(false);
    setCurrentUser(null);
    handleNavigate('login');
  };

  const renderView = () => {
    if (currentView === 'signup') return <SignUp onNavigateToLogin={() => handleNavigate('login')} />;
    if (currentView === 'login' || !isAuthenticated) return <Login onLogin={handleLoginSuccess} onNavigateToSignUp={() => handleNavigate('signup')} />;

    if (currentView === 'selector') {
      return (
        <ProtectedRoute allowedRoles={['ROLE_ADMIN']} currentUser={currentUser} onRedirect={handleNavigate}>
          <PortalSelector onNavigate={handleNavigate} />
        </ProtectedRoute>
      );
    }

    if (currentView === 'admin') {
      return (
        <ProtectedRoute allowedRoles={['ROLE_ADMIN']} currentUser={currentUser} onRedirect={handleNavigate}>
          <AdminLayout onLogout={handleLogout} currentUser={currentUser} />
        </ProtectedRoute>
      );
    }

    if (currentView === 'faculty') {
      return (
        <ProtectedRoute allowedRoles={['ROLE_ADMIN', 'ROLE_HOD', 'ROLE_FACULTY']} currentUser={currentUser} onRedirect={handleNavigate}>
          <FacultyLayout onLogout={handleLogout} currentUser={currentUser} />
        </ProtectedRoute>
      );
    }
  };

  return (
    <>
      <style>{`
        @import url('https://fonts.googleapis.com/css2?family=IBM+Plex+Serif:wght@600&family=IBM+Plex+Sans:wght@400;500&family=IBM+Plex+Mono:wght@400&display=swap');

        /* ══════════════════════════════════════════
           ACADEMIC LEDGER  —  Design System v1
           Nexus OBE   •   Light + Dark themes
           ══════════════════════════════════════════ */

        /* ── LIGHT THEME ── */
        :root {
          --ink:                #1B2340;
          --paper:              #F1EFE7;
          --surface:            #FBFAF6;
          --brass:              #B9862F;
          --brass-light:        rgba(185,134,47,0.12);
          --archive-teal:       #3E6E64;
          --archive-teal-light: rgba(62,110,100,0.12);
          --ledger-red:         #A23B33;
          --ledger-red-light:   rgba(162,59,51,0.12);
          --ink-muted:          #5C6282;
          --ink-faint:          #8A8FA8;
          --ledger-rule:        rgba(27,35,64,0.06);
          --border:             rgba(27,35,64,0.12);
          --border-strong:      rgba(27,35,64,0.22);
          --shadow-sm: 0 1px 3px rgba(27,35,64,0.08), 0 1px 2px rgba(27,35,64,0.04);
          --shadow-md: 0 4px 8px rgba(27,35,64,0.08), 0 2px 4px rgba(27,35,64,0.04);
          --shadow-lg: 0 12px 24px rgba(27,35,64,0.10), 0 4px 8px rgba(27,35,64,0.06);
          --radius-sm: 6px; --radius-md: 10px; --radius-lg: 14px;
          --transition: all 0.18s ease;

          /* Legacy aliases */
          --bg:            var(--paper);
          --sidebar-bg:    var(--surface);
          --surface-hover: rgba(27,35,64,0.04);
          --text-primary:  var(--ink);
          --text-secondary: var(--ink-muted);
          --accent:        var(--brass);
          --accent-hover:  #9E7228;
          --accent-light:  var(--brass-light);
          --success:       var(--archive-teal);
          --success-light: var(--archive-teal-light);
          --danger:        var(--ledger-red);
          --danger-light:  var(--ledger-red-light);
          --warning:       #C07830;
          --warning-light: rgba(192,120,48,0.12);

          /* Phase 1 aliases */
          --bg-color:      var(--paper);
          --surface-color: var(--surface);
          --primary-accent: var(--brass);
          --text-main:     var(--ink);
          --text-muted:    var(--ink-muted);
          --border-subtle: 1px solid rgba(27,35,64,0.10);
          --radius-card:   var(--radius-lg);
          --radius-btn:    var(--radius-sm);
        }

        /* ── DARK THEME ── */
        body.dark {
          --ink:                #020302;
          --paper:              #020302;
          --surface:            #0A0C0A;
          --paper-text:         #EDE9DD;
          --brass:              #0CF80C;
          --brass-light:        rgba(12,248,12,0.14);
          --archive-teal:       #5C9C8E;
          --archive-teal-light: rgba(92,156,142,0.14);
          --ledger-red:         #C25C51;
          --ledger-red-light:   rgba(194,92,81,0.14);
          --ink-muted:          #8A8FA8;
          --ink-faint:          #5A5F78;
          --ledger-rule:        rgba(5,90,5,0.3);
          --border:             #055A05;
          --border-strong:      rgba(5,90,5,0.6);
          --shadow-sm: 0 1px 3px rgba(0,0,0,0.35);
          --shadow-md: 0 4px 8px rgba(0,0,0,0.35);
          --shadow-lg: 0 12px 24px rgba(0,0,0,0.5);

          --bg:            var(--ink);
          --sidebar-bg:    var(--surface);
          --surface-hover: rgba(5,90,5,0.25);
          --text-primary:  var(--paper-text);
          --text-secondary: var(--ink-muted);
          --accent:        var(--brass);
          --accent-hover:  #055A05;
          --accent-light:  var(--brass-light);
          --success:       var(--archive-teal);
          --success-light: var(--archive-teal-light);
          --danger:        var(--ledger-red);
          --danger-light:  var(--ledger-red-light);
          --warning:       #D4903A;
          --warning-light: rgba(212,144,58,0.14);

          --bg-color:      var(--ink);
          --surface-color: var(--surface);
          --primary-accent: var(--brass);
          --text-main:     var(--paper-text);
          --text-muted:    var(--ink-muted);
          --border-subtle: 1px solid rgba(237,233,221,0.10);
        }

        /* ── BASE ── */
        * { box-sizing: border-box; margin: 0; padding: 0; font-family: Arial, Helvetica, sans-serif !important; }
        html, body {
          width: 100%; height: 100%;
          font-family: Arial, Helvetica, sans-serif !important;
          background-color: var(--bg);
          color: var(--text-primary);
          transition: background-color 0.25s ease, color 0.25s ease;
          overflow: hidden;
          font-size: 14px; line-height: 1.5;
          -webkit-font-smoothing: antialiased;
        }
        #root { width: 100%; height: 100%; }

        /* Scrollbars */
        ::-webkit-scrollbar { width: 6px; height: 6px; }
        ::-webkit-scrollbar-track { background: transparent; }
        ::-webkit-scrollbar-thumb { background: var(--border); border-radius: 10px; }
        ::-webkit-scrollbar-thumb:hover { background: var(--ink-muted); }

        /* Typography */
        h1, h2, h3 { font-family: 'IBM Plex Serif', Georgia, serif; font-weight: 600; }

        /* Cards */
        .card { background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius-lg); box-shadow: var(--shadow-sm); transition: var(--transition); }
        .card:hover { box-shadow: var(--shadow-md); }

        /* Buttons */
        .btn { display: inline-flex; align-items: center; gap: 6px; padding: 7px 14px; border-radius: var(--radius-sm); border: 1px solid transparent; font-size: 13px; font-weight: 500; cursor: pointer; transition: var(--transition); white-space: nowrap; font-family: 'IBM Plex Sans', inherit; }
        .btn-primary { background: var(--brass); color: #fff; border-color: var(--brass); }
        .btn-primary:hover { background: var(--accent-hover); border-color: var(--accent-hover); }
        .btn-secondary { background: var(--surface); color: var(--text-primary); border-color: var(--border); }
        .btn-secondary:hover { background: var(--surface-hover); }
        .btn-ghost { background: transparent; color: var(--text-secondary); border-color: transparent; }
        .btn-ghost:hover { background: var(--surface-hover); color: var(--text-primary); }
        .btn-danger { background: var(--danger-light); color: var(--danger); border-color: transparent; }
        .btn-danger:hover { background: var(--danger); color: #fff; }
        .btn-success { background: var(--archive-teal); color: #fff; }
        .btn-success:hover { opacity: 0.88; }
        .btn-sm { padding: 5px 10px; font-size: 12px; }
        .btn-lg { padding: 10px 20px; font-size: 14px; }
        .btn:disabled { opacity: 0.5; cursor: not-allowed; }

        /* Inputs */
        .form-input { width: 100%; padding: 8px 12px; border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--surface); color: var(--text-primary); font-size: 14px; font-family: 'IBM Plex Sans', inherit; transition: var(--transition); outline: none; }
        .form-input:focus { border-color: var(--brass); box-shadow: 0 0 0 3px var(--brass-light); }
        .form-input::placeholder { color: var(--ink-faint); }
        textarea.form-input { resize: vertical; min-height: 120px; line-height: 1.6; }

        /* Labels */
        .form-label { display: block; font-size: 12px; font-weight: 500; color: var(--text-secondary); margin-bottom: 5px; }

        /* Badges */
        .badge { display: inline-flex; align-items: center; padding: 3px 8px; border-radius: 4px; font-size: 11px; font-weight: 500; }
        .badge-blue  { background: var(--brass-light); color: var(--brass); }
        .badge-green { background: var(--archive-teal-light); color: var(--archive-teal); }
        .badge-red   { background: var(--ledger-red-light); color: var(--ledger-red); }
        .badge-gray  { background: var(--surface-hover); color: var(--text-secondary); }

        /* Nav items */
        .nav-item { display: flex; align-items: center; gap: 10px; padding: 9px 12px; border-radius: var(--radius-sm); border: none; width: 100%; text-align: left; font-size: 13px; font-weight: 500; color: var(--text-secondary); background: transparent; cursor: pointer; transition: var(--transition); font-family: 'IBM Plex Sans', inherit; }
        .nav-item:hover { background: var(--surface-hover); color: var(--text-primary); }
        .nav-item.active { background: var(--brass-light); color: var(--brass); font-weight: 600; }

        /* Table */
        .data-table { width: 100%; border-collapse: collapse; }
        .data-table th { font-size: 11px; font-weight: 500; color: var(--text-secondary); padding: 10px 16px; border-bottom: 1px solid var(--border); text-align: left; }
        .data-table td { padding: 12px 16px; border-bottom: 1px solid var(--border); color: var(--text-primary); font-size: 13px; }
        .data-table tr:last-child td { border-bottom: none; }
        .data-table tbody tr:hover { background: var(--surface-hover); }
        .divider { border: none; border-top: 1px solid var(--border); }

        /* Modals */
        .modal-overlay { position: fixed; inset: 0; background: rgba(27,35,64,0.55); display: flex; align-items: center; justify-content: center; z-index: 1000; padding: 24px; }
        .modal-box { background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius-lg); box-shadow: var(--shadow-lg); width: 100%; max-width: 480px; max-height: 80vh; overflow-y: auto; }
        .modal-header { padding: 20px 24px 16px; border-bottom: 1px solid var(--border); display: flex; align-items: center; justify-content: space-between; }
        .modal-body { padding: 24px; display: flex; flex-direction: column; gap: 16px; }
        .modal-footer { padding: 16px 24px; border-top: 1px solid var(--border); display: flex; justify-content: flex-end; gap: 10px; }

        /* Login page */
        .login-submit-btn { background: var(--ink); color: var(--paper); border: none; border-radius: 8px; padding: 13px 24px; font-family: 'IBM Plex Sans', sans-serif; font-weight: 500; font-size: 15px; cursor: pointer; width: 100%; transition: background 0.2s ease, color 0.2s ease; letter-spacing: 0.01em; }
        body.dark .login-submit-btn { background: var(--surface); color: var(--paper-text); border: 1px solid rgba(217,169,75,0.3); }
        .login-submit-btn:hover:not(:disabled) { background: var(--primary-accent); color: #fff; }
        body.dark .login-submit-btn:hover:not(:disabled) { background: var(--primary-accent); color: #fff; border-color: var(--primary-accent); }
        .login-submit-btn:disabled { opacity: 0.6; cursor: not-allowed; }

        .ledger-input { width: 100%; padding: 11px 14px; border: 1px solid var(--border); border-radius: 8px; background: var(--surface); color: var(--text-primary); font-size: 14px; font-family: 'IBM Plex Sans', inherit; transition: border-color 0.18s ease, box-shadow 0.18s ease; outline: none; }
        .ledger-input:focus { border-color: var(--brass); box-shadow: 0 0 0 3px var(--brass-light); }
        .ledger-input::placeholder { color: var(--ink-faint); }
        .ledger-input.mono { font-family: 'IBM Plex Mono', monospace; font-size: 13px; letter-spacing: 0.02em; }

        /* Theme toggle */
        .theme-toggle-btn { background: none; border: 1px solid var(--border); border-radius: 8px; width: 36px; height: 36px; display: flex; align-items: center; justify-content: center; cursor: pointer; color: var(--text-secondary); transition: background 0.18s ease, color 0.18s ease, border-color 0.18s ease; flex-shrink: 0; }
        .theme-toggle-btn:hover { background: var(--surface-hover); color: var(--text-primary); border-color: var(--brass); }

        /* Portal selector */
        .portal-admin-card { background: var(--ink); border: 1px solid rgba(185,134,47,0.2); border-radius: 16px; cursor: pointer; transition: transform 0.25s cubic-bezier(0.34,1.56,0.64,1), box-shadow 0.25s ease; }
        body.dark .portal-admin-card { background: #1F2A4F; border-color: rgba(217,169,75,0.25); }
        .portal-admin-card:hover { transform: scale(1.03); box-shadow: 0 0 0 2px var(--brass), 0 16px 40px rgba(27,35,64,0.25); }
        body.dark .portal-admin-card:hover { box-shadow: 0 0 0 2px var(--brass), 0 16px 40px rgba(0,0,0,0.5); }

        .portal-faculty-card { background: var(--surface); background-image: repeating-linear-gradient(to bottom, transparent, transparent 27px, var(--ledger-rule) 27px, var(--ledger-rule) 28px); border: 1px solid var(--border); border-radius: 16px; cursor: pointer; transition: transform 0.25s cubic-bezier(0.34,1.56,0.64,1), box-shadow 0.25s ease; overflow: hidden; position: relative; }
        .portal-faculty-card:hover { transform: scale(1.03); box-shadow: 0 16px 40px rgba(27,35,64,0.12); }
        body.dark .portal-faculty-card:hover { box-shadow: 0 16px 40px rgba(0,0,0,0.4); }
        .portal-faculty-card .bookmark-ribbon { position: absolute; top: 0; right: 28px; width: 20px; height: 44px; background: var(--brass); clip-path: polygon(0 0, 100% 0, 100% 82%, 50% 100%, 0 82%); transition: height 0.25s ease; }
        .portal-faculty-card:hover .bookmark-ribbon { height: 54px; }

        /* Legacy aliases */
        .neo-surface { background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius-lg); box-shadow: var(--shadow-sm); }
        .neo-button { background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius-sm); padding: 7px 14px; cursor: pointer; font-family: 'IBM Plex Sans', inherit; font-size: 13px; font-weight: 500; color: var(--text-primary); transition: var(--transition); }
        .neo-button:hover { background: var(--surface-hover); }
        .neo-button.active { background: var(--brass-light); color: var(--brass); border-color: var(--brass); }
        .neo-input { width: 100%; padding: 8px 12px; border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--surface); color: var(--text-primary); font-size: 14px; font-family: 'IBM Plex Sans', inherit; outline: none; transition: var(--transition); }
        .neo-input:focus { border-color: var(--brass); box-shadow: 0 0 0 3px var(--brass-light); }
        .neo-input::placeholder { color: var(--ink-faint); }

        /* ── PRIMARY ACTION BUTTON (theme-aware solid fill) ── */
        .action-primary-btn {
          background: var(--ink);
          color: var(--paper);
          border: 1px solid transparent;
          border-radius: 8px;
          padding: 10px 20px;
          font-size: 13px; font-weight: 500;
          cursor: pointer;
          font-family: 'IBM Plex Sans', sans-serif;
          transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
          display: inline-flex; align-items: center; gap: 6px;
          white-space: nowrap;
        }
        body.dark .action-primary-btn {
          background: var(--surface);
          color: var(--paper-text);
          border-color: rgba(217,169,75,0.3);
        }
        .action-primary-btn:hover { background: var(--brass); color: #fff; border-color: transparent; }
        .action-secondary-btn {
          background: transparent;
          color: var(--text-primary);
          border: 1px solid var(--border-strong);
          border-radius: 8px;
          padding: 10px 20px;
          font-size: 13px; font-weight: 500;
          cursor: pointer;
          font-family: 'IBM Plex Sans', sans-serif;
          transition: border-color 0.15s ease, color 0.15s ease;
          display: inline-flex; align-items: center; gap: 6px;
          white-space: nowrap;
        }
        .action-secondary-btn:hover { border-color: var(--brass); color: var(--brass); }


        /* ── LEDGER RAIL — sidebar nav ── */
        .ledger-rail-item {
          position: relative;
          display: flex; align-items: center; gap: 10px;
          width: 100%; padding: 9px 16px 9px 20px;
          border: none; background: transparent; cursor: pointer;
          text-align: left; font-size: 13px; font-weight: 500;
          color: var(--ink-muted);
          font-family: 'IBM Plex Sans', inherit;
          transition: background 0.15s ease, color 0.15s ease;
          border-radius: 0;
        }
        .ledger-rail-item:hover {
          background: var(--surface-hover);
          color: var(--text-primary);
        }
        .ledger-rail-item:focus-visible {
          outline: none;
          box-shadow: inset 0 0 0 2px var(--brass);
        }
        .ledger-rail-item.active {
          color: var(--ink);
          font-weight: 600;
          background: transparent;
        }
        body.dark .ledger-rail-item.active { color: var(--paper-text); }
        .ledger-rail-item.active::before {
          content: '';
          position: absolute; left: 0; top: 50%;
          transform: translateY(-50%);
          width: 3px; height: 20px;
          background: var(--brass);
          border-radius: 0 2px 2px 0;
        }

        /* ── ROLE BADGE (brass-bordered tag) ── */
        .role-badge {
          display: inline-flex; align-items: center;
          padding: 2px 8px; border-radius: 4px;
          border: 1px solid rgba(185,134,47,0.5);
          font-size: 10px; font-weight: 400;
          font-family: 'IBM Plex Mono', monospace;
          color: var(--brass);
          letter-spacing: 0.04em;
          background: var(--brass-light);
        }

        /* ── PORTAL-SWITCH BUTTON (quiet outlined) ── */
        .portal-switch-btn {
          background: transparent;
          border: 1px solid var(--border-strong);
          border-radius: var(--radius-sm);
          padding: 5px 12px;
          font-size: 12px; font-weight: 500;
          color: var(--text-secondary);
          cursor: pointer;
          font-family: 'IBM Plex Sans', inherit;
          transition: border-color 0.15s ease, color 0.15s ease;
        }
        .portal-switch-btn:hover { border-color: var(--brass); color: var(--brass); }
        .portal-switch-btn:focus-visible { outline: none; box-shadow: 0 0 0 2px var(--brass-light); }

        /* ── GLOBAL FOCUS RING ── */
        *:focus-visible {
          outline: 2px solid var(--brass);
          outline-offset: 2px;
        }
        button:focus-visible, a:focus-visible { outline: 2px solid var(--brass); outline-offset: 2px; }

        /* ── STAGGER REVEAL ANIMATIONS ── */
        @keyframes ledger-fade-in {
          from { opacity: 0; transform: translateY(8px); }
          to   { opacity: 1; transform: translateY(0); }
        }
        .stagger-primary {
          animation: ledger-fade-in 0.28s ease both;
          animation-delay: 0ms;
        }
        .stagger-secondary {
          animation: ledger-fade-in 0.28s ease both;
          animation-delay: 120ms;
        }
        .stagger-tertiary {
          animation: ledger-fade-in 0.28s ease both;
          animation-delay: 220ms;
        }
        @media (prefers-reduced-motion: reduce) {
          .stagger-primary, .stagger-secondary, .stagger-tertiary {
            animation: none;
          }
        }

        /* ── MOBILE BOTTOM TAB BAR ── */
        .mobile-tab-bar {
          display: none;
        }
        @media (max-width: 640px) {
          .ledger-sidebar { display: none !important; }
          .mobile-tab-bar {
            display: flex;
            position: fixed; bottom: 0; left: 0; right: 0;
            background: var(--surface);
            border-top: 1px solid var(--border);
            z-index: 100;
            padding-bottom: env(safe-area-inset-bottom, 0);
          }
          .mobile-tab-btn {
            flex: 1; display: flex; flex-direction: column;
            align-items: center; justify-content: center;
            gap: 3px; padding: 10px 4px;
            background: none; border: none; cursor: pointer;
            font-family: 'IBM Plex Sans', inherit;
            font-size: 10px; font-weight: 500;
            color: var(--ink-muted);
            transition: color 0.15s ease;
            min-width: 0;
          }
          .mobile-tab-btn.active { color: var(--brass); }
          .mobile-tab-btn:focus-visible { outline: none; box-shadow: inset 0 0 0 2px var(--brass); }
          .app-main-pad { padding-bottom: 64px !important; }
        }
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
