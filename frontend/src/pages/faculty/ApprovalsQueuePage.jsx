import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../../components/PageHeader';
import { SkeletonList } from '../../components/Skeleton';
import StatePanel from '../../components/StatePanel';
import { useToast, useConfirm } from '../../components/Notifications';
import { buildExamPdfDocumentHtml } from '../../utils/examPdf';

const APPROVAL_BADGE = {
  NOT_SUBMITTED:     { label: 'Not Submitted',     cls: 'badge badge-gray' },
  PENDING_APPROVAL:  { label: 'Pending Approval',  cls: 'badge badge-amber' },
  CHANGES_REQUESTED: { label: 'Changes Requested', cls: 'badge badge-red' },
  APPROVED:          { label: 'Approved & Frozen', cls: 'badge badge-green' },
};

const ApprovalsQueuePage = ({ currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const [statusFilter, setStatusFilter] = useState('PENDING_APPROVAL');
  const [queue, setQueue] = useState([]);
  const [selectedId, setSelectedId] = useState(null);
  const [detail, setDetail] = useState(null);
  const [loading, setLoading] = useState(true);
  const [detailLoading, setDetailLoading] = useState(false);
  const [acting, setActing] = useState(false);

  const [commentText, setCommentText] = useState('');
  const [commentSlotId, setCommentSlotId] = useState('');
  const [changeReasonModal, setChangeReasonModal] = useState(false);
  const [changeReasonText, setChangeReasonText] = useState('');

  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  const loadQueue = useCallback(async () => {
    setLoading(true);
    try {
      const params = statusFilter && statusFilter !== 'ALL' ? `?status=${statusFilter}` : '';
      const res = await fetch(`http://localhost:8080/api/approvals${params}`, { headers: authHeaders });
      if (!res.ok) throw new Error('Could not load approval queue.');
      const list = await res.json();
      const arr = Array.isArray(list) ? list : [];
      setQueue(arr);
      if (arr.length > 0 && (!selectedId || !arr.some((x) => x.examId === selectedId))) {
        setSelectedId(arr[0].examId);
      } else if (arr.length === 0) {
        setSelectedId(null);
        setDetail(null);
      }
    } catch (err) {
      toast?.(err.message || 'Failed to load approvals.', 'error');
    } finally {
      setLoading(false);
    }
  }, [statusFilter, authHeaders]); // eslint-disable-line react-hooks/exhaustive-deps

  const loadDetail = useCallback(async (examId) => {
    if (!examId) return;
    setDetailLoading(true);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${examId}/approval`, { headers: authHeaders });
      if (!res.ok) throw new Error('Could not load approval details.');
      setDetail(await res.json());
    } catch (err) {
      toast?.(err.message || 'Error loading exam preview.', 'error');
    } finally {
      setDetailLoading(false);
    }
  }, [authHeaders, toast]);

  useEffect(() => {
    loadQueue();
  }, [loadQueue]);

  useEffect(() => {
    if (selectedId) loadDetail(selectedId);
  }, [selectedId, loadDetail]);

  const handleAddComment = async (e) => {
    e.preventDefault();
    if (!selectedId || !commentText.trim()) return;
    setActing(true);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${selectedId}/approval/comments`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ slotId: commentSlotId.trim() || null, text: commentText.trim() }),
      });
      if (!res.ok) throw new Error('Could not post comment.');
      setCommentText('');
      setCommentSlotId('');
      loadDetail(selectedId);
      loadQueue();
    } catch (err) {
      toast?.(err.message || 'Failed to add comment.', 'error');
    } finally {
      setActing(false);
    }
  };

  const handleResolveComment = async (commentId) => {
    if (!selectedId) return;
    try {
      await fetch(`http://localhost:8080/api/exams/${selectedId}/approval/comments/${commentId}/resolve`, {
        method: 'POST',
        headers: authHeaders,
      });
      loadDetail(selectedId);
      loadQueue();
    } catch {}
  };

  const handleApprove = async () => {
    if (!detail) return;
    const ok = await confirm?.({
      title: `Approve & Sign Off ${detail.paperCode || detail.courseId}?`,
      message: 'Approval records your name, timestamp, and a SHA-256 content hash, and freezes the paper from further edits.',
    });
    if (!ok) return;
    setActing(true);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${detail.examId}/approval/approve`, {
        method: 'POST',
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Approval failed.');
      toast?.('Paper approved and signed off.', 'success');
      setDetail(data);
      loadQueue();
    } catch (err) {
      toast?.(err.message || 'Could not approve paper.', 'error');
    } finally {
      setActing(false);
    }
  };

  const handleRequestChanges = async (e) => {
    e.preventDefault();
    if (!detail) return;
    setActing(true);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${detail.examId}/approval/request-changes`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ comment: changeReasonText.trim() }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Could not request changes.');
      toast?.('Returned paper to author with change requests.', 'info');
      setChangeReasonModal(false);
      setChangeReasonText('');
      setDetail(data);
      loadQueue();
    } catch (err) {
      toast?.(err.message || 'Action failed.', 'error');
    } finally {
      setActing(false);
    }
  };

  const handleReopen = async () => {
    if (!detail) return;
    const ok = await confirm?.({
      title: `Reopen ${detail.paperCode || detail.courseId}?`,
      message: 'Reopening clears the approval sign-off and SHA-256 hash so the author can edit the paper again.',
    });
    if (!ok) return;
    setActing(true);
    try {
      const res = await fetch(`http://localhost:8080/api/exams/${detail.examId}/approval/reopen`, {
        method: 'POST',
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Reopen failed.');
      toast?.('Paper reopened for editing.', 'info');
      setDetail(data);
      loadQueue();
    } catch (err) {
      toast?.(err.message || 'Could not reopen paper.', 'error');
    } finally {
      setActing(false);
    }
  };

  const previewHtmlDoc = useMemo(() => {
    if (!detail?.htmlContent) return '';
    return buildExamPdfDocumentHtml(detail.htmlContent, detail.paperCode || 'Paper Preview', {
      autoPrint: false,
      qpCode: detail.paperCode || '',
      approvalFooter: detail.approvalFooter || '',
    });
  }, [detail]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', width: '100%' }}>
      <PageHeader
        title="HOD Approval Queue"
        description="Review submitted question papers, annotate specific slots, and sign off with a tamper-evident SHA-256 hash."
      />

      <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
        {['PENDING_APPROVAL', 'CHANGES_REQUESTED', 'APPROVED', 'ALL'].map((st) => (
          <button
            key={st}
            type="button"
            onClick={() => setStatusFilter(st)}
            className={statusFilter === st ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
            style={{ borderRadius: '9999px' }}
          >
            {(APPROVAL_BADGE[st] && APPROVAL_BADGE[st].label) || 'All Reviewed'}
          </button>
        ))}
      </div>

      {loading ? (
        <div className="card" style={{ padding: '24px' }}><SkeletonList rows={4} /></div>
      ) : queue.length === 0 ? (
        <StatePanel
          variant="empty"
          title="No papers in this approval state"
          message="Papers appear here once faculty complete generation and click 'Submit for approval'."
        />
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: '320px minmax(0, 1fr)', gap: '18px', alignItems: 'start' }} className="nx-app-grid">
          {/* Left Queue List */}
          <div className="card" style={{ padding: '10px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
            {queue.map((item) => {
              const active = item.examId === selectedId;
              const badge = APPROVAL_BADGE[item.approvalStatus] || APPROVAL_BADGE.NOT_SUBMITTED;
              return (
                <button
                  key={item.examId}
                  type="button"
                  onClick={() => setSelectedId(item.examId)}
                  style={{
                    textAlign: 'left',
                    padding: '12px 14px',
                    borderRadius: '12px',
                    border: `1.5px solid ${active ? 'var(--primary)' : 'var(--border)'}`,
                    background: active ? 'var(--tint)' : 'var(--surface)',
                    cursor: 'pointer',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '4px',
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '6px' }}>
                    <span className="badge badge-code" style={{ fontSize: '11px' }}>{item.paperCode || item.courseId}</span>
                    <span className={badge.cls} style={{ fontSize: '10.5px' }}>{badge.label}</span>
                  </div>
                  <div style={{ fontSize: '14px', fontWeight: 700, color: 'var(--text)' }}>{item.title}</div>
                  <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                    By {item.authorName} · {item.examDate} ({item.session})
                  </div>
                  {item.unresolvedComments > 0 && (
                    <div style={{ fontSize: '11.5px', fontWeight: 600, color: '#B42318' }}>
                      {item.unresolvedComments} open comment(s)
                    </div>
                  )}
                </button>
              );
            })}
          </div>

          {/* Right Preview + Sign-off Controls + Comments */}
          <div className="card" style={{ padding: '22px', display: 'flex', flexDirection: 'column', gap: '16px', minWidth: 0 }}>
            {detailLoading || !detail ? (
              <SkeletonList rows={5} />
            ) : (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '12px', flexWrap: 'wrap' }}>
                  <div>
                    <div style={{ display: 'flex', gap: '8px', alignItems: 'center', flexWrap: 'wrap' }}>
                      <span className="badge badge-code">{detail.paperCode}</span>
                      <span className={(APPROVAL_BADGE[detail.approvalStatus] || APPROVAL_BADGE.NOT_SUBMITTED).cls}>
                        {(APPROVAL_BADGE[detail.approvalStatus] || APPROVAL_BADGE.NOT_SUBMITTED).label}
                      </span>
                      {detail.verification && detail.approvalStatus === 'APPROVED' && (
                        <span className={detail.verification.matches ? 'badge badge-green' : 'badge badge-red'}>
                          Hash {detail.verification.message}
                        </span>
                      )}
                    </div>
                    <h3 style={{ margin: '6px 0 0', fontFamily: 'var(--font-serif)', fontSize: '21px' }}>{detail.title}</h3>
                    <div style={{ fontSize: '12.5px', color: 'var(--text-muted)', marginTop: '4px' }}>
                      Author: {detail.authorName} · Exam Date: {detail.examDate} ({detail.session})
                      {detail.approvalFooter ? ` · ${detail.approvalFooter}` : ''}
                    </div>
                  </div>

                  <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                    {detail.approvalStatus === 'PENDING_APPROVAL' && (
                      <>
                        <button type="button" className="btn btn-success btn-sm" disabled={acting} onClick={handleApprove}>
                          Approve &amp; Sign Off
                        </button>
                        <button type="button" className="btn btn-danger btn-sm" disabled={acting} onClick={() => setChangeReasonModal(true)}>
                          Request Changes
                        </button>
                      </>
                    )}
                    {detail.approvalStatus === 'APPROVED' && (
                      <button type="button" className="btn btn-secondary btn-sm" disabled={acting} onClick={handleReopen}>
                        Reopen for Editing
                      </button>
                    )}
                  </div>
                </div>

                {/* Read-only A4 Preview */}
                {previewHtmlDoc ? (
                  <iframe
                    title={`Preview ${detail.paperCode}`}
                    srcDoc={previewHtmlDoc}
                    style={{ width: '100%', height: '480px', border: '1px solid var(--border)', borderRadius: '12px', background: '#D8DEE9' }}
                  />
                ) : (
                  <div style={{ padding: '24px', background: 'var(--canvas)', borderRadius: '12px', fontSize: '13px', color: 'var(--text-muted)' }}>
                    No rendered question paper HTML stored yet.
                  </div>
                )}

                {/* Per-Question Comment Thread */}
                <div style={{ borderTop: '1px solid var(--border)', paddingTop: '14px', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                  <h4 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '17px' }}>
                    Review Comments ({detail.comments?.length || 0})
                  </h4>
                  {(detail.comments || []).map((c) => (
                    <div
                      key={c.id}
                      style={{
                        padding: '10px 12px',
                        borderRadius: '10px',
                        border: '1px solid var(--border)',
                        background: c.resolved ? 'var(--canvas)' : '#FFFBEB',
                        display: 'flex',
                        justifyContent: 'space-between',
                        gap: '10px',
                        alignItems: 'center',
                      }}
                    >
                      <div style={{ fontSize: '13px' }}>
                        <div style={{ fontWeight: 700 }}>
                          {c.slotId ? <span className="badge badge-code" style={{ marginRight: 6 }}>{c.slotId}</span> : null}
                          {c.authorName}
                          <span style={{ fontWeight: 400, color: 'var(--text-muted)', marginLeft: 8, fontSize: '11.5px' }}>
                            {c.resolved ? 'Resolved' : 'Open'}
                          </span>
                        </div>
                        <div style={{ marginTop: '3px' }}>{c.text}</div>
                      </div>
                      {!c.resolved && (
                        <button type="button" className="btn btn-secondary btn-sm" onClick={() => handleResolveComment(c.id)}>
                          Resolve
                        </button>
                      )}
                    </div>
                  ))}

                  <form onSubmit={handleAddComment} style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                    <input
                      className="form-input"
                      style={{ width: '110px' }}
                      value={commentSlotId}
                      onChange={(e) => setCommentSlotId(e.target.value)}
                      placeholder="Slot (e.g. B11a)"
                    />
                    <input
                      className="form-input"
                      style={{ flex: 1, minWidth: '200px' }}
                      value={commentText}
                      onChange={(e) => setCommentText(e.target.value)}
                      placeholder="Add a review comment…"
                      required
                    />
                    <button type="submit" className="btn btn-primary btn-sm" disabled={acting}>
                      Post Comment
                    </button>
                  </form>
                </div>
              </>
            )}
          </div>
        </div>
      )}

      {changeReasonModal && (
        <div
          style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,0.5)', zIndex: 430, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '16px' }}
          onClick={(e) => { if (e.target === e.currentTarget) setChangeReasonModal(false); }}
        >
          <form onSubmit={handleRequestChanges} className="card" style={{ width: '100%', maxWidth: '460px', padding: '22px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
            <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px' }}>Request Changes</h3>
            <p style={{ margin: 0, fontSize: '13px', color: 'var(--text-muted)' }}>
              Enter feedback for the author (or leave blank if open review comments already explain what to change).
            </p>
            <textarea
              className="form-input"
              rows={3}
              value={changeReasonText}
              onChange={(e) => setChangeReasonText(e.target.value)}
              placeholder="Describe required corrections…"
            />
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setChangeReasonModal(false)}>Cancel</button>
              <button type="submit" className="btn btn-danger btn-sm" disabled={acting}>Send Back to Author</button>
            </div>
          </form>
        </div>
      )}

      <style>{`
        @media (max-width: 960px) {
          .nx-app-grid { grid-template-columns: 1fr !important; }
        }
      `}</style>
    </div>
  );
};

export default ApprovalsQueuePage;
