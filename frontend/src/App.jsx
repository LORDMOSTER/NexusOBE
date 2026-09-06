import React, { useState } from 'react';
import Login from './pages/Login';
import SignUp from './pages/SignUp';
import AdminLayout from './components/AdminLayout';

function App() {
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
        body, html {
          margin: 0; padding: 0;
          width: 100%; height: 100%;
          overflow: hidden;
          font-family: 'Inter', system-ui, -apple-system, sans-serif;
          background-color: #e0e5ec;
          color: #4a5568;
        }
        
        .neo-surface {
          background-color: #e0e5ec;
          box-shadow: 9px 9px 16px rgba(163,177,198,0.6), -9px -9px 16px rgba(255,255,255, 0.5);
          border-radius: 20px;
        }
        
        .neo-button {
          background-color: #e0e5ec;
          box-shadow: 6px 6px 10px rgba(163,177,198, 0.6), -6px -6px 10px rgba(255,255,255, 0.5);
          border-radius: 12px;
          border: none;
          color: #4a5568;
          font-weight: 600;
          cursor: pointer;
          transition: all 0.2s ease-in-out;
          padding: 12px 20px;
        }
        .neo-button:hover {
          box-shadow: 3px 3px 6px rgba(163,177,198, 0.6), -3px -3px 6px rgba(255,255,255, 0.5);
        }
        .neo-button:active, .neo-button.active {
          box-shadow: inset 4px 4px 8px rgba(163,177,198, 0.6), inset -4px -4px 8px rgba(255,255,255, 0.5);
          color: #3182ce;
        }

        .neo-input {
          background-color: #e0e5ec;
          border: none;
          border-radius: 12px;
          box-shadow: inset 6px 6px 10px 0 rgba(163,177,198, 0.6), inset -6px -6px 10px 0 rgba(255,255,255, 0.5);
          padding: 14px 16px;
          color: #4a5568;
          font-size: 14px;
          outline: none;
          width: 100%;
          transition: box-shadow 0.2s ease;
        }
        .neo-input:focus {
          box-shadow: inset 8px 8px 12px 0 rgba(163,177,198, 0.7), inset -8px -8px 12px 0 rgba(255,255,255, 0.7);
        }
        
        ::-webkit-scrollbar { width: 8px; height: 8px; }
        ::-webkit-scrollbar-track { background: transparent; }
        ::-webkit-scrollbar-thumb { background: #cbd5e0; border-radius: 4px; }
        ::-webkit-scrollbar-thumb:hover { background: #a0aec0; }
      `}</style>
      
      {renderView()}
    </>
  );
}
export default App;
