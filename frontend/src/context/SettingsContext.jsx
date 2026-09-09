import React, { createContext, useState, useEffect } from 'react';

export const SettingsContext = createContext();

export const SettingsProvider = ({ children }) => {
  const [headerText, setHeaderText] = useState('Nandha College of Technology');

  return (
    <SettingsContext.Provider value={{ headerText, setHeaderText }}>
      {children}
    </SettingsContext.Provider>
  );
};
