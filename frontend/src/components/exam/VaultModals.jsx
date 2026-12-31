import React, { useState } from 'react';

const overlayStyle = {
  position: 'fixed',
  inset: 0,
  zIndex: 130,
  background: 'rgba(11, 19, 36, 0.52)',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  padding: '20px',
};

const cardStyle = {
  width: '100%',
  maxWidth: '480px',
  background: '#FFFFFF',
  borderRadius: '16px',
  border: '1px solid #DCE2EC',
  boxShadow: '0 24px 60px rgba(11, 19, 36, 0.25)',
  padding: '24px',
  display: 'flex',
  flexDirection: 'column',
  gap: '16px',
  color: '#0B1324',
};

/**
 * Triggers Word (.docx) download from /api/exams/{id}/export/docx, forwarding 423 Sealed
 * challenges cleanly to onVaultGate and surfacing LaTeX math fallback warnings.
 */
export async function downloadExamDocxWithVault({
  examId,
  authHeaders,
  toast,
  onVaultGate,
  vaultReason,
  vaultReasonText,
  fallbackFilename = 'question-paper.docx',
}) {
  if (!examId) {
    toast?.('Save exam first before downloading Word (.docx).', 'info');
    return false;
  }
  const params = new URLSearchParams();
  if (vaultReason) params.set('reason', vaultReason);
  if (vaultReasonText) params.set('reasonText', vaultReasonText);
  const qs = params.toString() ? `?${params.toString()}` : '';

  const res = await fetch(`http://localhost:8080/api/exams/${examId}/export/docx${qs}`, {
    headers: authHeaders || {},
  });

  if (res.status === 423) {
    const sealedData = await res.json().catch(() => ({}));
    onVaultGate?.({
      ...sealedData,
      examId,
      targetAction: 'EXPORT_DOCX',
    });
    return false;
  }
  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err.error || 'Could not export Word (.docx) document.');
  }

  const mathWarn = res.headers.get('X-Docx-Math-Warnings');
  const figWarn = res.headers.get('X-Docx-Figure-Warnings');
  if (figWarn && mathWarn) {
    toast?.(`Word exported with warnings — ${figWarn} | Complex LaTeX kept as text: ${mathWarn}`, 'warning');
  } else if (figWarn) {
    toast?.(`Word exported — ${figWarn}`, 'warning');
  } else if (mathWarn) {
    toast?.(`Word exported — complex LaTeX kept as text: ${mathWarn}`, 'warning');
  } else {
    toast?.('Word (.docx) downloaded.', 'success');
  }

  const disp = res.headers.get('Content-Disposition') || '';
  const fnMatch = disp.match(/filename="?([^";]+)"?/i);
  const filename = fnMatch ? fnMatch[1] : fallbackFilename;

  const blob = await res.blob();
  const url = window.URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.URL.revokeObjectURL(url);
  return true;
}

export const VaultSealConfirmModal = ({
  open,
  paperCode,
  releaseAtDisplay,
  sealing,
  onCancel,
  onConfirm,
}) => {
  if (!open) return null;
  return (
    <div style={overlayStyle} onClick={onCancel}>
      <div style={cardStyle} onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label="Seal paper in secure vault">
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
          <span style={{ fontSize: '20px' }} aria-hidden="true">🔒</span>
          <h3 style={{ margin: 0, fontSize: '18px', fontWeight: 700 }}>Seal Paper in Secure Vault?</h3>
        </div>
        <p style={{ margin: 0, fontSize: '14px', lineHeight: 1.5, color: '#334155' }}>
          <strong>{paperCode || 'This paper'}</strong> will be encrypted with AES-256-GCM at rest and locked until{' '}
          <strong style={{ color: '#1D4ED8' }}>{releaseAtDisplay || 'exam session start (IST)'}</strong>.
        </p>
        <div style={{ background: '#F4F6FA', border: '1px solid #DCE2EC', borderRadius: '10px', padding: '10px 12px', fontSize: '12.5px', color: '#526079' }}>
          Only you (author), your department HOD, and Admins can access the paper before release time, and every access requires a logged reason.
        </div>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
          <button type="button" className="btn btn-secondary btn-sm" onClick={onCancel} disabled={sealing}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary btn-sm" onClick={onConfirm} disabled={sealing}>
            {sealing ? 'Encrypting & Sealing…' : 'Confirm Seal Paper'}
          </button>
        </div>
      </div>
    </div>
  );
};

export const VaultLockedModal = ({ sealedInfo, onClose }) => {
  if (!sealedInfo) return null;
  return (
    <div style={overlayStyle} onClick={onClose}>
      <div style={cardStyle} onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label="Paper sealed in vault">
        <div style={{ textAlign: 'center', display: 'flex', flexDirection: 'column', gap: '10px', alignItems: 'center' }}>
          <div style={{ width: '52px', height: '52px', borderRadius: '9999px', background: '#FEF2F2', border: '1px solid #F5C2BE', display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: '24px' }} aria-hidden="true">
            🔒
          </div>
          <h3 style={{ margin: 0, fontSize: '18px', fontWeight: 700 }}>
            Locked until {sealedInfo.releaseAtDisplay || 'exam start'}
          </h3>
          <p style={{ margin: 0, fontSize: '13.5px', color: '#526079', lineHeight: 1.5 }}>
            This exam paper is sealed in the secure vault and encrypted at rest until the scheduled exam session starts ({sealedInfo.releaseAtDisplay || 'scheduled time'} IST).
          </p>
        </div>
        <div style={{ display: 'flex', justifyContent: 'center' }}>
          <button type="button" className="btn btn-primary btn-sm" onClick={onClose}>
            Close
          </button>
        </div>
      </div>
    </div>
  );
};

export const VaultReasonModal = ({
  sealedInfo,
  isAdmin,
  onClose,
  onUnlockWithReason,
  onEmergencyUnseal,
}) => {
  const [reason, setReason] = useState('PRINTING');
  const [reasonText, setReasonText] = useState('');
  const [emergencyReason, setEmergencyReason] = useState('');
  const [showEmergency, setShowEmergency] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  if (!sealedInfo) return null;

  const submitAccess = async (e) => {
    e.preventDefault();
    if (reasonText.trim().length < 3) {
      setError('Enter a short reason note (at least 3 characters).');
      return;
    }
    setSubmitting(true);
    setError('');
    try {
      await onUnlockWithReason(reason, reasonText.trim(), sealedInfo);
    } catch (err) {
      setError(err.message || 'Could not unlock sealed paper.');
    } finally {
      setSubmitting(false);
    }
  };

  const submitEmergency = async (e) => {
    e.preventDefault();
    if (emergencyReason.trim().length < 10) {
      setError('Emergency unseal requires at least 10 characters explaining the reason.');
      return;
    }
    setSubmitting(true);
    setError('');
    try {
      await onEmergencyUnseal(sealedInfo.examId, emergencyReason.trim());
    } catch (err) {
      setError(err.message || 'Emergency unseal failed.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div style={overlayStyle} onClick={onClose}>
      <div style={cardStyle} onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label="Vault access reason required">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <h3 style={{ margin: 0, fontSize: '17px', fontWeight: 700 }}>
            🔒 Locked until {sealedInfo.releaseAtDisplay || 'release time'}
          </h3>
          <span className="badge badge-amber">Audit Logged</span>
        </div>
        <p style={{ margin: 0, fontSize: '13px', color: '#526079' }}>
          State your access reason to decrypt this sealed paper. Exported PDFs/Word files will carry a confidential header.
        </p>

        {error && (
          <div style={{ background: '#FDECEB', border: '1px solid #F5C2BE', borderRadius: '8px', padding: '8px 10px', fontSize: '12.5px', color: '#B42318', fontWeight: 600 }}>
            {error}
          </div>
        )}

        <form onSubmit={submitAccess} style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
          <div>
            <label className="form-label">Access Category *</label>
            <select className="form-input" value={reason} onChange={(e) => setReason(e.target.value)}>
              <option value="PRINTING">PRINTING — Exam Cell Printing / Proofing</option>
              <option value="REVIEW">REVIEW — Authorised Scrutiny / Audit</option>
              <option value="OTHER">OTHER — Specify Justification</option>
            </select>
          </div>
          <div>
            <label className="form-label">Short Reason Note *</label>
            <input
              type="text"
              className="form-input"
              required
              placeholder="e.g. Printing question copies for Hall 1-4"
              value={reasonText}
              onChange={(e) => setReasonText(e.target.value)}
            />
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: '4px' }}>
            {isAdmin ? (
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                style={{ color: '#B42318', borderColor: '#F5C2BE' }}
                onClick={() => setShowEmergency((v) => !v)}
              >
                {showEmergency ? 'Hide Emergency Unseal' : 'Admin Emergency Unseal'}
              </button>
            ) : <span />}
            <div style={{ display: 'flex', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={onClose} disabled={submitting}>
                Cancel
              </button>
              <button type="submit" className="btn btn-primary btn-sm" disabled={submitting}>
                {submitting ? 'Decrypting…' : 'Verify & Access'}
              </button>
            </div>
          </div>
        </form>

        {isAdmin && showEmergency && (
          <form onSubmit={submitEmergency} style={{ borderTop: '1px solid #DCE2EC', paddingTop: '12px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
            <div style={{ fontSize: '12.5px', fontWeight: 700, color: '#B42318' }}>
              Emergency Unseal (Admin Only — Permanently releases paper &amp; notifies HOD)
            </div>
            <textarea
              rows={2}
              className="form-input"
              required
              minLength={10}
              placeholder="Written justification (minimum 10 characters)…"
              value={emergencyReason}
              onChange={(e) => setEmergencyReason(e.target.value)}
            />
            <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
              <button type="submit" className="btn btn-danger btn-sm" disabled={submitting}>
                Execute Emergency Unseal
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
};
