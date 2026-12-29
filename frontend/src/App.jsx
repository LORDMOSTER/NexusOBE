import React, { useState } from 'react';
import Login from './pages/Login';
import SignUp from './pages/SignUp';
import AuthBrandPanel from './components/AuthBrandPanel';
import './pages/Login.css';
import AdminLayout from './components/AdminLayout';
import FacultyLayout from './components/FacultyLayout';
import PortalSelector from './pages/PortalSelector';
import ProtectedRoute from './components/ProtectedRoute';
import { SettingsProvider } from './context/SettingsContext';
import { ToastProvider, ConfirmProvider } from './components/Notifications';
import { resetUploadStoreSession } from './utils/historicalUploadStore';

function AppContent() {
  const [isAuthenticated, setIsAuthenticated] = useState(false);
  const [currentUser, setCurrentUser] = useState(null);
  const [currentView, setCurrentView] = useState(() => {
    const path = window.location.pathname;
    if (path === '/admin') return 'admin';
    if (path === '/selector') return 'selector';
    if (path === '/faculty' || path.startsWith('/faculty/')) return 'faculty';
    if (path === '/signup') return 'signup';
    return 'login';
  });

  React.useEffect(() => {
    const handlePopState = () => {
      const path = window.location.pathname;
      if (path === '/admin') setCurrentView('admin');
      else if (path === '/selector') setCurrentView('selector');
      else if (path === '/faculty' || path.startsWith('/faculty/')) setCurrentView('faculty');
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
    resetUploadStoreSession();
    setIsAuthenticated(false);
    setCurrentUser(null);
    handleNavigate('login');
  };

  const renderView = () => {
    if (currentView === 'signup' || currentView === 'login' || !isAuthenticated) {
      return (
        <main className="lg-page">
          <AuthBrandPanel />
          {currentView === 'signup' ? (
            <SignUp onNavigateToLogin={() => handleNavigate('login')} />
          ) : (
            <Login onLogin={handleLoginSuccess} onNavigateToSignUp={() => handleNavigate('signup')} />
          )}
        </main>
      );
    }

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

  return renderView();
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
