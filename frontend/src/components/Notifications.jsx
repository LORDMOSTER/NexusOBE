import React, { useState, createContext, useContext, useCallback } from 'react';

/* ─────────────────────────────────────────────────────────────────
   TOAST  (top-right notifications for success / error / info)
───────────────────────────────────────────────────────────────── */
const ToastContext = createContext(null);

export const useToast = () => useContext(ToastContext);

let _uid = 0;

export const ToastProvider = ({ children }) => {
  const [toasts, setToasts] = useState([]);

  const toast = useCallback((message, type = 'info') => {
    const id = ++_uid;
    setToasts(prev => [...prev, { id, message, type }]);
    setTimeout(() => setToasts(prev => prev.filter(t => t.id !== id)), 3500);
  }, []);

  const icons = { success: '✓', error: '✕', info: 'ℹ', warning: '⚠' };
  const colors = {
    success: { bg: '#EDF5EE', border: '#B8D9BC', color: '#2F6B35' },
    error:   { bg: '#FDECEB', border: '#F5C2BE', color: '#B42318' },
    info:    { bg: '#E3ECFD', border: '#C2D3FA', color: '#1D4ED8' },
    warning: { bg: '#FFF0C2', border: '#E5CE85', color: '#92600A' },
  };

  return (
    <ToastContext.Provider value={toast}>
      {children}
      {/* Toast container */}
      <div style={{ position: 'fixed', top: 16, right: 16, zIndex: 10001, display: 'flex', flexDirection: 'column', gap: 8, pointerEvents: 'none' }}>
        {toasts.map(t => {
          const c = colors[t.type] || colors.info;
          return (
            <div key={t.id} style={{
              background: c.bg, border: `1px solid ${c.border}`, borderRadius: 10,
              padding: '10px 14px', display: 'flex', alignItems: 'flex-start', gap: 10,
              boxShadow: '0 10px 25px -5px rgba(11, 19, 36, 0.12), 0 4px 10px -6px rgba(11, 19, 36, 0.08)',
              maxWidth: 360, pointerEvents: 'auto',
              animation: 'slideIn 0.2s ease',
            }}>
              <span style={{ color: c.color, fontWeight: 700, fontSize: 14, flexShrink: 0 }}>{icons[t.type]}</span>
              <span style={{ fontSize: 13, color: '#0B1324', lineHeight: 1.5, fontWeight: 500 }}>{t.message}</span>
            </div>
          );
        })}
      </div>
      <style>{`
        @keyframes slideIn { from { opacity:0; transform:translateX(20px); } to { opacity:1; transform:translateX(0); } }
      `}</style>
    </ToastContext.Provider>
  );
};

/* ─────────────────────────────────────────────────────────────────
   CONFIRM DIALOG  (replaces window.confirm)
   Usage:
     const confirm = useConfirm();
     const ok = await confirm({ title: '...', message: '...' });
     if (!ok) return;
───────────────────────────────────────────────────────────────── */
const ConfirmContext = createContext(null);

export const useConfirm = () => useContext(ConfirmContext);

export const ConfirmProvider = ({ children }) => {
  const [dialog, setDialog] = useState(null); // { title, message, resolve }

  const confirm = useCallback(({ title = 'Confirm', message = 'Are you sure?' } = {}) => {
    return new Promise(resolve => {
      setDialog({ title, message, resolve });
    });
  }, []);

  const handleClose = (result) => {
    if (dialog) dialog.resolve(result);
    setDialog(null);
  };

  return (
    <ConfirmContext.Provider value={confirm}>
      {children}
      {dialog && (
        <div
          className="nx-modal-overlay"
          style={{ zIndex: 10000 }}
          onClick={() => handleClose(false)}
        >
          <div
            className="nx-modal-card"
            style={{ maxWidth: 440, padding: 0, overflow: 'hidden' }}
            onClick={e => e.stopPropagation()}
          >
            <div style={{
              padding: '18px 24px',
              borderBottom: '1px solid var(--border-subtle, #DCE2EC)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
            }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 700, color: 'var(--text-primary, #0B1324)', fontFamily: "var(--font-headline, 'Space Grotesk', sans-serif)" }}>
                {dialog.title}
              </h3>
              <button
                type="button"
                onClick={() => handleClose(false)}
                aria-label="Close"
                style={{
                  background: 'transparent',
                  border: 'none',
                  color: '#526079',
                  fontSize: 16,
                  cursor: 'pointer',
                  padding: '2px 6px',
                  borderRadius: 6,
                  lineHeight: 1,
                }}
              >
                ✕
              </button>
            </div>
            <div style={{ padding: '20px 24px', fontSize: 13.5, color: 'var(--text-secondary, #526079)', lineHeight: 1.6 }}>
              {dialog.message}
            </div>
            <div style={{
              padding: '14px 24px',
              borderTop: '1px solid var(--border-subtle, #DCE2EC)',
              background: '#F4F6FA',
              display: 'flex',
              justifyContent: 'flex-end',
              gap: 10,
            }}>
              <button type="button" className="btn btn-secondary" onClick={() => handleClose(false)}>Cancel</button>
              <button type="button" className="btn btn-danger" onClick={() => handleClose(true)}>Confirm</button>
            </div>
          </div>
        </div>
      )}
    </ConfirmContext.Provider>
  );
};
