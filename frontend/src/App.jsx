import React, { useState } from 'react';
import Login from './pages/Login';
import SignUp from './pages/SignUp';
import AdminLayout from './components/AdminLayout';
import { SettingsProvider } from './context/SettingsContext';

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
        * { box-sizing: border-box; }
        
        :root {
          --bg-color: #e0e5ec;
          --surface-color: #e0e5ec;
          --text-primary: #2d3748;
          --text-secondary: #718096;
          --shadow-light: rgba(255,255,255, 0.7);
          --shadow-dark: rgba(163,177,198, 0.6);
          --accent-primary: #3182ce;
          --accent-success: #38a169;
          --accent-danger: #e53e3e;
          --accent-warning: #d69e2e;
          --border-color: rgba(163,177,198,0.3);
        }

        body.dark {
          --bg-color: #121212; 
          --surface-color: #1a1a1a;
          --text-primary: #d6bcfa; /* Violet purple text */
          --text-secondary: #9f7aea; 
          --shadow-light: rgba(255, 255, 255, 0.05); /* Shiny reflection */
          --shadow-dark: rgba(0, 0, 0, 0.8); /* Deep black shadow */
          --accent-primary: #9f7aea; 
          --accent-success: #68d391;
          --accent-danger: #fc8181;
          --accent-warning: #f6ad55;
          --border-color: rgba(255, 255, 255, 0.1);
        }

        body, html {
          margin: 0; padding: 0;
          width: 100%; height: 100%;
          overflow: hidden;
          font-family: 'Inter', system-ui, -apple-system, sans-serif;
          background-color: var(--bg-color);
          color: var(--text-primary);
          transition: background-color 0.3s ease, color 0.3s ease;
        }
        
        .neo-surface {
          background-color: var(--surface-color);
          box-shadow: 9px 9px 16px var(--shadow-dark), -9px -9px 16px var(--shadow-light);
          border-radius: 20px;
          transition: all 0.3s ease;
        }
        
        .neo-button {
          background-color: var(--surface-color);
          box-shadow: 6px 6px 10px var(--shadow-dark), -6px -6px 10px var(--shadow-light);
          border-radius: 12px;
          border: none;
          color: var(--text-primary);
          font-weight: 600;
          cursor: pointer;
          transition: all 0.2s ease-in-out;
          padding: 12px 20px;
        }
        .neo-button:hover {
          box-shadow: 3px 3px 6px var(--shadow-dark), -3px -3px 6px var(--shadow-light);
        }
        .neo-button:active, .neo-button.active {
          box-shadow: inset 4px 4px 8px var(--shadow-dark), inset -4px -4px 8px var(--shadow-light);
          color: var(--accent-primary);
        }

        .neo-input {
          background-color: var(--surface-color);
          box-shadow: inset 6px 6px 10px 0 var(--shadow-dark), inset -6px -6px 10px 0 var(--shadow-light);
          border: none;
          border-radius: 12px;
          padding: 14px 16px;
          color: var(--text-primary);
          font-size: 14px;
          outline: none;
          width: 100%;
          transition: box-shadow 0.2s ease, background-color 0.3s ease, color 0.3s ease;
        }
        .neo-input:focus {
          box-shadow: inset 8px 8px 12px 0 var(--shadow-dark), inset -8px -8px 12px 0 var(--shadow-light);
        }
        
        ::-webkit-scrollbar { width: 8px; height: 8px; }
        ::-webkit-scrollbar-track { background: transparent; }
        ::-webkit-scrollbar-thumb { background: var(--border-color); border-radius: 4px; }
        ::-webkit-scrollbar-thumb:hover { background: var(--text-secondary); }
      `}</style>
      
      {renderView()}
    </>
  );
}

function App() {
  return (
    <SettingsProvider>
      <AppContent />
    </SettingsProvider>
  );
}

export default App;
