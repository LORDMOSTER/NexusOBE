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
    success: { bg: 'var(--success-light)', border: 'var(--success)', color: 'var(--success)' },
    error:   { bg: 'var(--danger-light)',  border: 'var(--danger)',  color: 'var(--danger)'  },
    info:    { bg: 'var(--accent-light)',  border: 'var(--accent)',  color: 'var(--accent)'  },
    warning: { bg: 'var(--warning-light)', border: 'var(--warning)', color: 'var(--warning)' },
  };

  return (
    <ToastContext.Provider value={toast}>
      {children}
      {/* Toast container */}
      <div style={{ position: 'fixed', top: 16, right: 16, zIndex: 9999, display: 'flex', flexDirection: 'column', gap: 8, pointerEvents: 'none' }}>
        {toasts.map(t => {
          const c = colors[t.type] || colors.info;
          return (
            <div key={t.id} style={{
              background: c.bg, border: `1px solid ${c.border}`, borderRadius: 8,
              padding: '10px 14px', display: 'flex', alignItems: 'flex-start', gap: 10,
              boxShadow: 'var(--shadow-md)', maxWidth: 360, pointerEvents: 'auto',
              animation: 'slideIn 0.2s ease',
            }}>
              <span style={{ color: c.color, fontWeight: 700, fontSize: 14, flexShrink: 0 }}>{icons[t.type]}</span>
              <span style={{ fontSize: 13, color: 'var(--text-primary)', lineHeight: 1.5 }}>{t.message}</span>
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
        <div className="modal-overlay" onClick={() => handleClose(false)}>
          <div className="modal-box" style={{ maxWidth: 420 }} onClick={e => e.stopPropagation()}>
            <div className="modal-header">
              <h3 style={{ margin: 0, fontSize: 15, fontWeight: 700, color: 'var(--text-primary)' }}>{dialog.title}</h3>
            </div>
            <div style={{ padding: '16px 24px', fontSize: 13, color: 'var(--text-secondary)', lineHeight: 1.6 }}>
              {dialog.message}
            </div>
            <div className="modal-footer">
              <button className="btn btn-secondary" onClick={() => handleClose(false)}>Cancel</button>
              <button className="btn btn-danger" onClick={() => handleClose(true)}>Confirm</button>
            </div>
          </div>
        </div>
      )}
    </ConfirmContext.Provider>
  );
};
