import React, { createContext, useState, useEffect } from 'react';

export const SettingsContext = createContext();

export const SettingsProvider = ({ children }) => {
  const [headerText, setHeaderText] = useState('Nandha College of Technology');
  const [theme, setTheme] = useState(() => {
    try { return localStorage.getItem('nexus-theme') || 'light'; }
    catch { return 'light'; }
  });

  useEffect(() => {
    document.body.className = theme;
    try { localStorage.setItem('nexus-theme', theme); } catch {}
  }, [theme]);

  return (
    <SettingsContext.Provider value={{ headerText, setHeaderText, theme, setTheme }}>
      {children}
    </SettingsContext.Provider>
  );
};
