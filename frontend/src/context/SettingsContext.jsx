import React, { createContext, useState, useEffect } from 'react';

export const SettingsContext = createContext();

export const SettingsProvider = ({ children }) => {
  const [headerText, setHeaderText] = useState('Nandha College of Technology');
  const [reviewFocusMode, setReviewFocusMode] = useState(false);
  const [featureFlags, setFeatureFlags] = useState({
    questionBank: true,
    courseAllocation: true,
    figures: true,
  });

  useEffect(() => {
    let cancelled = false;
    fetch('http://localhost:8080/api/config/features')
      .then((res) => (res.ok ? res.json() : null))
      .then((data) => {
        if (!cancelled && data && typeof data === 'object') {
          setFeatureFlags({
            questionBank: Boolean(data.questionBank),
            courseAllocation: Boolean(data.courseAllocation),
            figures: data.figures !== undefined ? Boolean(data.figures) : true,
          });
        }
      })
      .catch(() => {
        // Fail closed (all unfinished flags remain false)
      });
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <SettingsContext.Provider
      value={{
        headerText,
        setHeaderText,
        reviewFocusMode,
        setReviewFocusMode,
        featureFlags,
      }}
    >
      {children}
    </SettingsContext.Provider>
  );
};
