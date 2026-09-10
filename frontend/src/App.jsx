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
        @import url('https://fonts.googleapis.com/css2?family=Space+Grotesk:wght@400;500;600;700&family=Inter:wght@400;500;600&family=JetBrains+Mono:wght@400;500&display=swap');

        /* ══════════════════════════════════════════════════════
           NEXUS OBE — Neomorphism White Design System v1
           Clean white neumorphic theme — soft shadows, no borders
           ══════════════════════════════════════════════════════ */

        :root {
          /* ── Base Surfaces ── */
          --bg:         #E8EDF3;
          --surface-0:  #E8EDF3;
          --surface-1:  #EEF2F7;
          --surface-2:  #F4F7FB;

          /* ── Neumorphic Shadows ── light from top-left */
          --neo-shadow:        6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90);
          --neo-shadow-sm:     3px 3px 8px  rgba(163,177,198,0.55), -3px -3px 8px  rgba(255,255,255,0.85);
          --neo-shadow-lg:     10px 10px 24px rgba(163,177,198,0.70), -10px -10px 24px rgba(255,255,255,0.95);
          --neo-shadow-inset:  inset 4px 4px 10px rgba(163,177,198,0.55), inset -4px -4px 10px rgba(255,255,255,0.85);
          --neo-shadow-inset-sm: inset 2px 2px 6px rgba(163,177,198,0.50), inset -2px -2px 6px rgba(255,255,255,0.80);

          /* ── Accent Colors ── */
          --aurora-blue:       #5B8DEF;
          --aurora-blue-dim:   rgba(91,141,239,0.12);
          --aurora-violet:     #7C6CF8;
          --aurora-violet-dim: rgba(124,108,248,0.12);
          --aurora-cyan:       #2FC2D4;
          --aurora-cyan-dim:   rgba(47,194,212,0.12);
          --aurora-green:      #27AE60;
          --aurora-green-dim:  rgba(39,174,96,0.12);
          --aurora-red:        #E05252;
          --aurora-red-dim:    rgba(224,82,82,0.12);
          --aurora-amber:      #E09620;
          --aurora-amber-dim:  rgba(224,150,32,0.12);

          /* ── Gradients ── */
          --grad-blue-violet: linear-gradient(135deg, #5B8DEF, #7C6CF8);
          --grad-blue-cyan:   linear-gradient(135deg, #5B8DEF, #2FC2D4);

          /* ── Borders (very subtle, mostly replaced by neo-shadow) ── */
          --border:      rgba(180,195,215,0.35);
          --border-mid:  rgba(160,178,205,0.50);
          --border-glow: rgba(91,141,239,0.35);

          /* ── Text ── */
          --text-primary:   #2D3748;
          --text-secondary: #718096;
          --text-faint:     #A0AEC0;

          /* ── Glow / hover overlays ── */
          --glow-blue:   rgba(91,141,239,0.18);
          --glow-violet: rgba(124,108,248,0.16);
          --glow-cyan:   rgba(47,194,212,0.16);
          --surface-hover: rgba(91,141,239,0.06);

          /* ── Radius ── */
          --radius-sm: 8px; --radius-md: 12px; --radius-lg: 16px; --radius-xl: 22px;

          /* ── Transitions ── */
          --transition:      all 0.20s cubic-bezier(0.4,0,0.2,1);
          --transition-slow: all 0.34s cubic-bezier(0.4,0,0.2,1);

          /* ── Legacy aliases ── keeps all old component CSS vars working ── */
          --paper:              var(--surface-0);
          --surface:            var(--surface-1);
          --ink:                var(--text-primary);
          --ink-muted:          var(--text-secondary);
          --ink-faint:          var(--text-faint);
          --brass:              var(--aurora-blue);
          --brass-light:        var(--aurora-blue-dim);
          --archive-teal:       var(--aurora-green);
          --archive-teal-light: var(--aurora-green-dim);
          --ledger-red:         var(--aurora-red);
          --ledger-red-light:   var(--aurora-red-dim);
          --ledger-rule:        rgba(163,177,198,0.20);
          --border-strong:      var(--border-mid);
          --text-main:          var(--text-primary);
          --text-muted:         var(--text-secondary);
          --bg-color:           var(--bg);
          --surface-color:      var(--surface-1);
          --primary-accent:     var(--aurora-blue);
          --border-subtle:      var(--border);
          --radius-card:        var(--radius-lg);
          --radius-btn:         var(--radius-sm);
          --accent:             var(--aurora-blue);
          --accent-hover:       #3B74D4;
          --accent-light:       var(--aurora-blue-dim);
          --success:            var(--aurora-green);
          --success-light:      var(--aurora-green-dim);
          --danger:             var(--aurora-red);
          --danger-light:       var(--aurora-red-dim);
          --warning:            var(--aurora-amber);
          --warning-light:      var(--aurora-amber-dim);

          /* ── Shadow aliases ── */
          --shadow-sm:              var(--neo-shadow-sm);
          --shadow-md:              var(--neo-shadow);
          --shadow-lg:              var(--neo-shadow-lg);
          --shadow-glow-blue:   6px 6px 16px rgba(163,177,198,0.60), -6px -6px 16px rgba(255,255,255,0.90), 0 0 20px rgba(91,141,239,0.18);
          --shadow-glow-violet: 6px 6px 16px rgba(163,177,198,0.60), -6px -6px 16px rgba(255,255,255,0.90), 0 0 20px rgba(124,108,248,0.18);
        }

        /* ── BASE RESET ── */
        * { box-sizing: border-box; margin: 0; padding: 0; }
        html, body {
          width: 100%; height: 100%;
          font-family: 'Inter', system-ui, sans-serif;
          background-color: var(--bg);
          color: var(--text-primary);
          transition: background-color 0.25s ease, color 0.25s ease;
          overflow: hidden;
          font-size: 14px; line-height: 1.5;
          -webkit-font-smoothing: antialiased;
          -moz-osx-font-smoothing: grayscale;
        }
        #root { width: 100%; height: 100%; }
        ::selection { background: rgba(91,141,239,0.25); color: #1A2340; }

        /* ── Scrollbars — neumorphic ── */
        ::-webkit-scrollbar { width: 5px; height: 5px; }
        ::-webkit-scrollbar-track { background: var(--bg); }
        ::-webkit-scrollbar-thumb { background: rgba(163,177,198,0.70); border-radius: 10px; }
        ::-webkit-scrollbar-thumb:hover { background: rgba(91,141,239,0.50); }

        /* Typography */
        h1, h2, h3, h4 { font-family: 'Space Grotesk', system-ui, sans-serif; font-weight: 600; color: var(--text-primary); }

        /* ══════════════════════════════════════════════════
           CARDS  —  raised neumorphic panels
        ══════════════════════════════════════════════════ */
        .card {
          background: var(--surface-1);
          border: none;
          border-radius: var(--radius-lg);
          box-shadow: var(--neo-shadow);
          transition: var(--transition);
        }
        .card:hover { box-shadow: var(--neo-shadow-lg); }

        .bento-grid { display: grid; gap: 20px; }

        .bento-card {
          background: var(--surface-1) !important;
          border: none !important;
          border-radius: var(--radius-lg) !important;
          padding: 24px !important;
          box-shadow: var(--neo-shadow) !important;
          transition: var(--transition);
          color: var(--text-primary) !important;
        }
        .bento-card:hover { box-shadow: var(--neo-shadow-lg) !important; }

        .portal-card {
          background: var(--surface-1) !important;
          border: none !important;
          border-radius: var(--radius-lg) !important;
          padding: 24px !important;
          box-shadow: var(--neo-shadow) !important;
          transition: var(--transition);
          color: var(--text-primary) !important;
        }
        .portal-card:hover { box-shadow: var(--neo-shadow-lg) !important; }

        /* ══════════════════════════════════════════════════
           BUTTONS
        ══════════════════════════════════════════════════ */
        .btn {
          display: inline-flex; align-items: center; gap: 6px;
          padding: 8px 18px;
          border-radius: var(--radius-sm);
          border: none;
          font-size: 13px; font-weight: 500;
          cursor: pointer;
          transition: var(--transition);
          white-space: nowrap;
          font-family: 'Inter', inherit;
          box-shadow: var(--neo-shadow-sm);
        }
        .btn:disabled { opacity: 0.45; cursor: not-allowed; box-shadow: none; }
        .btn:active:not(:disabled) { box-shadow: var(--neo-shadow-inset-sm) !important; transform: translateY(0) !important; }

        .btn-primary {
          background: var(--grad-blue-violet);
          color: #fff;
          box-shadow: 4px 4px 10px rgba(91,141,239,0.30), -2px -2px 8px rgba(255,255,255,0.70);
        }
        .btn-primary:hover:not(:disabled) {
          box-shadow: 6px 6px 16px rgba(91,141,239,0.40), -3px -3px 10px rgba(255,255,255,0.80);
          transform: translateY(-1px);
        }

        .btn-secondary {
          background: var(--surface-1);
          color: var(--text-primary);
          box-shadow: var(--neo-shadow-sm);
        }
        .btn-secondary:hover:not(:disabled) { color: var(--aurora-blue); }

        .btn-ghost {
          background: var(--surface-1);
          color: var(--text-secondary);
          box-shadow: var(--neo-shadow-sm);
        }
        .btn-ghost:hover:not(:disabled) { color: var(--text-primary); }

        .btn-danger {
          background: var(--surface-1);
          color: var(--aurora-red);
          box-shadow: var(--neo-shadow-sm);
        }
        .btn-danger:hover:not(:disabled) {
          background: var(--aurora-red);
          color: #fff;
          box-shadow: 4px 4px 10px rgba(224,82,82,0.30), -2px -2px 8px rgba(255,255,255,0.70);
        }

        .btn-success {
          background: var(--aurora-green);
          color: #fff;
          box-shadow: 4px 4px 10px rgba(39,174,96,0.28), -2px -2px 8px rgba(255,255,255,0.70);
        }
        .btn-success:hover:not(:disabled) { opacity: 0.88; }

        .btn-sm { padding: 5px 12px; font-size: 12px; }
        .btn-lg { padding: 12px 24px; font-size: 14px; }

        /* Action button aliases */
        .action-primary-btn {
          background: var(--grad-blue-violet); color: #fff;
          border: none; border-radius: var(--radius-sm);
          padding: 10px 20px; font-size: 13px; font-weight: 500;
          cursor: pointer; font-family: 'Inter', sans-serif;
          transition: var(--transition);
          display: inline-flex; align-items: center; gap: 6px; white-space: nowrap;
          box-shadow: 4px 4px 10px rgba(91,141,239,0.28), -2px -2px 8px rgba(255,255,255,0.70);
        }
        .action-primary-btn:hover {
          box-shadow: 6px 6px 16px rgba(91,141,239,0.38), -3px -3px 10px rgba(255,255,255,0.80);
          transform: translateY(-1px);
        }
        .action-secondary-btn {
          background: var(--surface-1); color: var(--text-primary);
          border: none; border-radius: var(--radius-sm);
          padding: 10px 20px; font-size: 13px; font-weight: 500;
          cursor: pointer; font-family: 'Inter', sans-serif;
          transition: var(--transition);
          display: inline-flex; align-items: center; gap: 6px; white-space: nowrap;
          box-shadow: var(--neo-shadow-sm);
        }
        .action-secondary-btn:hover { color: var(--aurora-blue); }

        /* ══════════════════════════════════════════════════
           INPUTS  —  inset neumorphic wells
        ══════════════════════════════════════════════════ */
        .form-input {
          width: 100%; padding: 10px 14px;
          border: none;
          border-radius: var(--radius-sm);
          background: var(--surface-1);
          color: var(--text-primary);
          font-size: 14px; font-family: 'Inter', inherit;
          transition: var(--transition); outline: none;
          box-shadow: var(--neo-shadow-inset-sm);
        }
        .form-input:focus { box-shadow: var(--neo-shadow-inset), 0 0 0 2px rgba(91,141,239,0.28); }
        .form-input::placeholder { color: var(--text-faint); }
        textarea.form-input { resize: vertical; min-height: 120px; line-height: 1.6; }

        .form-label { display: block; font-size: 12px; font-weight: 500; color: var(--text-secondary); margin-bottom: 5px; }

        .ledger-input {
          width: 100%; padding: 11px 14px;
          border: none;
          border-radius: var(--radius-sm);
          background: var(--surface-1);
          color: var(--text-primary);
          font-size: 14px; font-family: 'Inter', inherit;
          transition: var(--transition); outline: none;
          box-shadow: var(--neo-shadow-inset-sm);
        }
        .ledger-input:focus { box-shadow: var(--neo-shadow-inset), 0 0 0 2px rgba(91,141,239,0.28); }
        .ledger-input::placeholder { color: var(--text-faint); }
        .ledger-input.mono { font-family: 'JetBrains Mono', monospace; font-size: 13px; letter-spacing: 0.02em; }

        .neo-surface {
          background: var(--surface-1);
          border: none;
          border-radius: var(--radius-lg);
          box-shadow: var(--neo-shadow);
        }
        .neo-button {
          background: var(--surface-1);
          border: none;
          border-radius: var(--radius-sm);
          padding: 7px 16px;
          cursor: pointer; font-family: 'Inter', inherit;
          font-size: 13px; font-weight: 500;
          color: var(--text-primary);
          transition: var(--transition);
          box-shadow: var(--neo-shadow-sm);
        }
        .neo-button:hover { color: var(--aurora-blue); box-shadow: var(--neo-shadow); }
        .neo-button.active {
          color: var(--aurora-blue);
          box-shadow: var(--neo-shadow-inset-sm);
          background: var(--aurora-blue-dim);
        }

        .neo-input {
          width: 100%; padding: 9px 12px;
          border: none;
          border-radius: var(--radius-sm);
          background: var(--surface-1);
          color: var(--text-primary);
          font-size: 14px; font-family: 'Inter', inherit;
          outline: none; transition: var(--transition);
          box-shadow: var(--neo-shadow-inset-sm);
        }
        .neo-input:focus { box-shadow: var(--neo-shadow-inset), 0 0 0 2px rgba(91,141,239,0.28); }
        .neo-input::placeholder { color: var(--text-faint); }

        /* ══════════════════════════════════════════════════
           BADGES
        ══════════════════════════════════════════════════ */
        .badge { display: inline-flex; align-items: center; padding: 3px 9px; border-radius: 20px; font-size: 11px; font-weight: 500; box-shadow: 1px 1px 3px rgba(163,177,198,0.50), -1px -1px 3px rgba(255,255,255,0.80); }
        .badge-blue  { background: var(--aurora-blue-dim); color: var(--aurora-blue); }
        .badge-green { background: var(--aurora-green-dim); color: var(--aurora-green); }
        .badge-red   { background: var(--aurora-red-dim);  color: var(--aurora-red); }
        .badge-gray  { background: var(--surface-1); color: var(--text-secondary); }
        .role-badge {
          display: inline-flex; align-items: center; padding: 2px 9px;
          border-radius: 20px; font-size: 10px; font-weight: 500;
          font-family: 'JetBrains Mono', monospace;
          color: var(--aurora-blue); letter-spacing: 0.04em;
          background: var(--aurora-blue-dim);
          box-shadow: 1px 1px 3px rgba(163,177,198,0.50), -1px -1px 3px rgba(255,255,255,0.80);
        }

        /* ══════════════════════════════════════════════════
           NAV ITEMS
        ══════════════════════════════════════════════════ */
        .nav-item {
          display: flex; align-items: center; gap: 10px;
          padding: 9px 14px;
          border-radius: var(--radius-sm);
          border: none; width: 100%; text-align: left;
          font-size: 13px; font-weight: 500;
          color: var(--text-secondary);
          background: transparent;
          cursor: pointer; transition: var(--transition);
          font-family: 'Inter', inherit;
        }
        .nav-item:hover { background: var(--surface-hover); color: var(--text-primary); box-shadow: var(--neo-shadow-sm); }
        .nav-item.active { background: var(--surface-1); color: var(--aurora-blue); font-weight: 600; box-shadow: var(--neo-shadow-sm); }

        /* ══════════════════════════════════════════════════
           DATA TABLE
        ══════════════════════════════════════════════════ */
        .data-table { width: 100%; border-collapse: collapse; }
        .data-table th {
          font-size: 11px; font-weight: 600;
          color: var(--text-secondary);
          padding: 10px 16px;
          border-bottom: 1px solid rgba(163,177,198,0.30);
          text-align: left; font-family: 'Inter', inherit;
          letter-spacing: 0.05em; text-transform: uppercase;
          background: var(--surface-2);
        }
        .data-table td {
          padding: 13px 16px;
          border-bottom: 1px solid rgba(163,177,198,0.20);
          color: var(--text-primary);
          font-size: 13px; font-family: 'Inter', inherit;
        }
        .data-table tr:last-child td { border-bottom: none; }
        .data-table tbody tr:hover { background: rgba(91,141,239,0.05); }
        .divider { border: none; border-top: 1px solid rgba(163,177,198,0.30); }

        /* ══════════════════════════════════════════════════
           MODALS
        ══════════════════════════════════════════════════ */
        .modal-overlay {
          position: fixed; inset: 0;
          background: rgba(163,177,198,0.45);
          backdrop-filter: blur(12px);
          display: flex; align-items: center; justify-content: center;
          z-index: 1000; padding: 24px;
        }
        .modal-box {
          background: var(--surface-1);
          border: none;
          border-radius: var(--radius-xl);
          box-shadow: var(--neo-shadow-lg);
          width: 100%; max-width: 480px; max-height: 80vh; overflow-y: auto;
        }
        .modal-header {
          padding: 20px 24px 16px;
          border-bottom: 1px solid rgba(163,177,198,0.25);
          display: flex; align-items: center; justify-content: space-between;
        }
        .modal-body { padding: 24px; display: flex; flex-direction: column; gap: 16px; }
        .modal-footer {
          padding: 16px 24px;
          border-top: 1px solid rgba(163,177,198,0.25);
          display: flex; justify-content: flex-end; gap: 10px;
        }

        /* ══════════════════════════════════════════════════
           LOGIN BUTTON
        ══════════════════════════════════════════════════ */
        .login-submit-btn {
          background: var(--grad-blue-violet);
          color: #fff; border: none; border-radius: 12px;
          padding: 14px 24px;
          font-family: 'Inter', sans-serif; font-weight: 600; font-size: 15px;
          cursor: pointer; width: 100%; transition: var(--transition);
          box-shadow: 6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60);
          letter-spacing: 0.01em;
        }
        .login-submit-btn:hover:not(:disabled) {
          box-shadow: 8px 8px 20px rgba(91,141,239,0.45), -4px -4px 12px rgba(255,255,255,0.70);
          transform: translateY(-1px);
        }
        .login-submit-btn:active { box-shadow: var(--neo-shadow-inset); transform: translateY(0); }
        .login-submit-btn:disabled { opacity: 0.6; cursor: not-allowed; }

        /* ══════════════════════════════════════════════════
           PORTAL SELECTOR CARDS
        ══════════════════════════════════════════════════ */
        .portal-admin-card {
          background: var(--surface-1);
          border: none;
          border-radius: var(--radius-xl);
          cursor: pointer; transition: var(--transition-slow);
          box-shadow: var(--neo-shadow);
        }
        .portal-admin-card:hover {
          transform: translateY(-8px);
          box-shadow: var(--shadow-glow-blue);
        }
        .portal-faculty-card {
          background: var(--surface-1);
          border: none;
          border-radius: var(--radius-xl);
          cursor: pointer; transition: var(--transition-slow);
          box-shadow: var(--neo-shadow);
        }
        .portal-faculty-card:hover {
          transform: translateY(-8px);
          box-shadow: var(--shadow-glow-violet);
        }
        .portal-faculty-card .bookmark-ribbon { display: none; }

        /* ══════════════════════════════════════════════════
           SIDEBAR
        ══════════════════════════════════════════════════ */
        .ledger-sidebar {
          background: var(--surface-0) !important;
          border-right: none !important;
          box-shadow: 4px 0 12px rgba(163,177,198,0.35) !important;
        }
        .ledger-rail-item {
          position: relative;
          display: flex; align-items: center; gap: 10px;
          width: 100%; padding: 10px 16px 10px 20px;
          border: none; background: transparent;
          cursor: pointer; text-align: left;
          font-size: 13px; font-weight: 500;
          color: var(--text-secondary);
          font-family: 'Inter', inherit;
          transition: var(--transition);
          border-radius: 0; margin: 1px 0;
        }
        .ledger-rail-item:hover { background: rgba(91,141,239,0.06); color: var(--text-primary); }
        .ledger-rail-item:focus-visible { outline: none; box-shadow: inset 0 0 0 2px var(--aurora-blue); }
        .ledger-rail-item.active {
          color: var(--aurora-blue); font-weight: 600;
          background: var(--aurora-blue-dim);
        }
        .ledger-rail-item.active::before {
          content: ''; position: absolute; left: 0; top: 50%;
          transform: translateY(-50%);
          width: 3px; height: 20px;
          background: var(--aurora-blue);
          border-radius: 0 3px 3px 0;
          box-shadow: 2px 0 8px rgba(91,141,239,0.40);
        }

        .portal-switch-btn {
          background: var(--surface-1);
          border: none;
          border-radius: var(--radius-sm);
          padding: 5px 12px; font-size: 12px; font-weight: 500;
          color: var(--text-secondary);
          cursor: pointer; font-family: 'Inter', inherit;
          transition: var(--transition);
          box-shadow: var(--neo-shadow-sm);
        }
        .portal-switch-btn:hover { color: var(--aurora-blue); }

        /* ── GLOBAL FOCUS RING ── */
        *:focus-visible { outline: 2px solid var(--aurora-blue); outline-offset: 2px; }

        /* ══════════════════════════════════════════════════
           ANIMATIONS
        ══════════════════════════════════════════════════ */
        @keyframes neo-fade-in { from { opacity: 0; transform: translateY(12px); } to { opacity: 1; transform: translateY(0); } }
        @keyframes aurora-pulse { 0%, 100% { opacity: 1; } 50% { opacity: 0.55; } }
        @keyframes aurora-spin  { to { transform: rotate(360deg); } }
        @keyframes aurora-fade-in { from { opacity: 0; transform: translateY(10px); } to { opacity: 1; transform: translateY(0); } }
        @keyframes neo-float {
          0%, 100% { transform: translateY(0px); box-shadow: var(--neo-shadow); }
          50%       { transform: translateY(-4px); box-shadow: var(--neo-shadow-lg); }
        }
        .stagger-primary   { animation: neo-fade-in 0.32s cubic-bezier(0.4,0,0.2,1) both; animation-delay: 0ms; }
        .stagger-secondary { animation: neo-fade-in 0.32s cubic-bezier(0.4,0,0.2,1) both; animation-delay: 100ms; }
        .stagger-tertiary  { animation: neo-fade-in 0.32s cubic-bezier(0.4,0,0.2,1) both; animation-delay: 200ms; }
        @media (prefers-reduced-motion: reduce) { .stagger-primary, .stagger-secondary, .stagger-tertiary { animation: none; } }

        /* ── MOBILE BOTTOM TAB BAR ── */
        .mobile-tab-bar { display: none; }
        @media (max-width: 640px) {
          .ledger-sidebar { display: none !important; }
          .mobile-tab-bar {
            display: flex; position: fixed; bottom: 0; left: 0; right: 0;
            background: var(--surface-0);
            box-shadow: 0 -4px 16px rgba(163,177,198,0.45);
            z-index: 100; padding-bottom: env(safe-area-inset-bottom, 0);
          }
          .mobile-tab-btn {
            flex: 1; display: flex; flex-direction: column;
            align-items: center; justify-content: center;
            gap: 3px; padding: 10px 4px;
            background: none; border: none; cursor: pointer;
            font-family: 'Inter', inherit; font-size: 10px; font-weight: 500;
            color: var(--text-secondary); transition: color 0.15s ease; min-width: 0;
          }
          .mobile-tab-btn.active { color: var(--aurora-blue); }
          .mobile-tab-btn:focus-visible { outline: none; box-shadow: inset 0 0 0 2px var(--aurora-blue); }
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
