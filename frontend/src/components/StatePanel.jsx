import React from 'react';

/**
 * Reusable empty and error state panel with optional retry/primary action.
 */
const StatePanel = ({
  tone = 'empty', // 'empty' | 'error'
  title,
  description,
  icon,
  actionLabel,
  onAction,
  actionVariant = 'secondary',
}) => {
  const isError = tone === 'error';
  return (
    <div
      role={isError ? 'alert' : 'status'}
      style={{
        padding: '44px 28px',
        textAlign: 'center',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        gap: '14px',
        borderRadius: '20px',
        border: `1px solid ${isError ? 'var(--error-border)' : 'var(--border)'}`,
        background: isError ? 'var(--error-surface)' : 'var(--canvas)',
      }}
    >
      <div style={{
        width: 52,
        height: 52,
        borderRadius: '16px',
        background: isError ? '#FFFFFF' : 'var(--surface)',
        border: `1px solid ${isError ? 'var(--error-border)' : 'var(--border)'}`,
        color: isError ? 'var(--danger)' : 'var(--primary)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
      }}>
        {icon || (
          isError ? (
            <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
              <circle cx="12" cy="12" r="10" />
              <line x1="12" y1="8" x2="12" y2="12" />
              <line x1="12" y1="16" x2="12.01" y2="16" />
            </svg>
          ) : (
            <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
              <rect x="3" y="4" width="18" height="16" rx="3" />
              <line x1="7" y1="9" x2="17" y2="9" />
              <line x1="7" y1="13" x2="13" y2="13" />
            </svg>
          )
        )}
      </div>
      <div>
        <div style={{ fontFamily: 'var(--font-serif)', fontSize: '20px', fontWeight: 600, color: isError ? 'var(--danger-edge)' : 'var(--text)' }}>
          {title}
        </div>
        {description && (
          <p style={{ fontSize: '14px', color: isError ? 'var(--danger-edge)' : 'var(--text-muted)', marginTop: '6px', maxWidth: '420px', lineHeight: 1.55 }}>
            {description}
          </p>
        )}
      </div>
      {actionLabel && onAction && (
        <button
          type="button"
          className={`btn btn-${actionVariant}`}
          onClick={onAction}
        >
          {actionLabel}
        </button>
      )}
    </div>
  );
};

export default StatePanel;
