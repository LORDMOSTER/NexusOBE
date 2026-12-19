import React from 'react';

/**
 * Sticky bottom save bar shown when a form has unsaved changes.
 * Uses the exact existing 3D tactile button styles.
 */
const StickySaveBar = ({
  visible,
  message = 'You have unsaved changes',
  saving = false,
  saveLabel = 'Save Changes',
  discardLabel = 'Discard',
  onSave,
  onDiscard,
}) => {
  if (!visible) return null;
  return (
    <div className="nx-sticky-save-bar" role="status" aria-live="polite">
      <div className="nx-sticky-save-inner">
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', minWidth: 0 }}>
          <span style={{
            width: 8,
            height: 8,
            borderRadius: '50%',
            background: 'var(--accent)',
            flexShrink: 0,
          }} />
          <span style={{ fontSize: '14px', fontWeight: 600, color: 'var(--text)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
            {message}
          </span>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexShrink: 0 }}>
          {onDiscard && (
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={onDiscard}
              disabled={saving}
            >
              {discardLabel}
            </button>
          )}
          <button
            type="button"
            className="btn btn-primary btn-sm"
            onClick={onSave}
            disabled={saving}
          >
            {saving ? 'Saving...' : saveLabel}
          </button>
        </div>
      </div>
    </div>
  );
};

export default StickySaveBar;
