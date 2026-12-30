import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../../components/PageHeader';
import { SkeletonList } from '../../components/Skeleton';
import StatePanel from '../../components/StatePanel';
import { useToast, useConfirm } from '../../components/Notifications';

const STATUS_BADGE = {
  REQUESTED:         { label: 'Requested',         cls: 'badge badge-amber' },
  IN_PROGRESS:       { label: 'In Progress',       cls: 'badge badge-blue' },
  SUBMITTED:         { label: 'Submitted',         cls: 'badge badge-green' },
  APPROVED:          { label: 'Approved',          cls: 'badge badge-green' },
  CHANGES_REQUESTED: { label: 'Changes Requested', cls: 'badge badge-red' },
  DECLINED:          { label: 'Declined',          cls: 'badge badge-gray' },
  CANCELLED:         { label: 'Cancelled',         cls: 'badge badge-gray' },
};

function todayLocalStr() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const PaperRequestsPage = ({ currentUser, onOpenWizardExam }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const role = String(currentUser?.role || '').toUpperCase();
  const isHodOrAdmin = role === 'ROLE_HOD' || role === 'ROLE_ADMIN';

  const [view, setView] = useState(isHodOrAdmin ? 'department' : 'assigned');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [requests, setRequests] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Create Request form state (HOD / Admin)
  const [showCreate, setShowCreate] = useState(false);
  const [courses, setCourses] = useState([]);
  const [courseAllocations, setCourseAllocations] = useState([]);
  const [creating, setCreating] = useState(false);
  const [form, setForm] = useState({
    courseId: '',
    assigneeId: '',
    examType: 'CAT1',
    examDate: todayLocalStr(),
    session: 'FN',
    dueDate: todayLocalStr(),
    note: '',
  });

  // Decline / Request Changes prompt modal state
  const [reasonModal, setReasonModal] = useState(null); // { mode: 'decline' | 'changes', req }
  const [reasonText, setReasonText] = useState('');
  const [actingId, setActingId] = useState(null);

  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  const loadRequests = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const params = new URLSearchParams({ view });
      if (statusFilter && statusFilter !== 'ALL') params.set('status', statusFilter);
      const res = await fetch(`http://localhost:8080/api/paper-requests?${params.toString()}`, {
        headers: authHeaders,
      });
      if (!res.ok) {
        const d = await res.json().catch(() => ({}));
        throw new Error(d.error || 'Could not load paper requests.');
      }
      const data = await res.json();
      setRequests(Array.isArray(data) ? data : []);
    } catch (err) {
      setError(err.message || 'Network error loading paper requests.');
    } finally {
      setLoading(false);
    }
  }, [view, statusFilter, authHeaders]);

  useEffect(() => {
    loadRequests();
  }, [loadRequests]);

  useEffect(() => {
    if (!isHodOrAdmin) return;
    fetch('http://localhost:8080/api/courses/all', { headers: authHeaders })
      .then((r) => (r.ok ? r.json() : []))
      .then((list) => {
        const arr = Array.isArray(list) ? list : [];
        setCourses(arr);
        if (arr.length > 0 && !form.courseId) {
          setForm((prev) => ({ ...prev, courseId: arr[0].courseId }));
        }
      })
      .catch(() => setCourses([]));
  }, [isHodOrAdmin, authHeaders]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!isHodOrAdmin || !form.courseId) {
      setCourseAllocations([]);
      return;
    }
    fetch(`http://localhost:8080/api/courses/${encodeURIComponent(form.courseId)}/allocations`, {
      headers: authHeaders,
    })
      .then((r) => (r.ok ? r.json() : []))
      .then((list) => {
        const arr = Array.isArray(list) ? list : [];
        setCourseAllocations(arr);
        setForm((prev) => ({
          ...prev,
          assigneeId: arr.some((a) => a.facultyId === prev.assigneeId)
            ? prev.assigneeId
            : (arr[0]?.facultyId || ''),
        }));
      })
      .catch(() => setCourseAllocations([]));
  }, [isHodOrAdmin, form.courseId, authHeaders]);

  const handleCreate = async (e) => {
    e.preventDefault();
    if (!form.courseId || !form.assigneeId || !form.examDate || !form.dueDate) {
      toast?.('Fill in course, allocated faculty assignee, exam date, and due date.', 'warning');
      return;
    }
    if (form.dueDate > form.examDate) {
      toast?.('Due date must be on or before the exam date.', 'error');
      return;
    }
    setCreating(true);
    try {
      const res = await fetch('http://localhost:8080/api/paper-requests', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify(form),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Could not create paper request.');
      toast?.(`Paper request sent to ${data.assigneeName || form.assigneeId}.`, 'success');
      setShowCreate(false);
      setForm((prev) => ({ ...prev, note: '' }));
      loadRequests();
    } catch (err) {
      toast?.(err.message || 'Failed to send paper request.', 'error');
    } finally {
      setCreating(false);
    }
  };

  const handleStart = async (req) => {
    setActingId(req.id);
    try {
      const res = await fetch(`http://localhost:8080/api/paper-requests/${req.id}/start`, {
        method: 'POST',
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Could not start request.');
      toast?.(`Started paper request (${data.paperCode || req.courseId}).`, 'success');
      onOpenWizardExam?.(data.examId, {
        paperRequestId: req.id,
        lockedFields: data.lockedFields || ['courseId', 'examType', 'examDate', 'session', 'dueDate'],
        bannerText: data.bannerText,
        reviewComment: req.reviewComment,
      });
    } catch (err) {
      toast?.(err.message || 'Could not start paper request.', 'error');
    } finally {
      setActingId(null);
    }
  };

  const handleSimpleAction = async (req, actionPath, confirmOpts) => {
    if (confirmOpts) {
      const ok = await confirm?.(confirmOpts);
      if (!ok) return;
    }
    setActingId(req.id);
    try {
      const res = await fetch(`http://localhost:8080/api/paper-requests/${req.id}/${actionPath}`, {
        method: 'POST',
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || `Action ${actionPath} failed.`);
      toast?.('Request updated.', 'success');
      loadRequests();
    } catch (err) {
      toast?.(err.message || 'Action failed.', 'error');
    } finally {
      setActingId(null);
    }
  };

  const submitReasonModal = async (e) => {
    e.preventDefault();
    if (!reasonModal || !reasonText.trim()) {
      toast?.('Please enter a reason or comment.', 'warning');
      return;
    }
    const { mode, req } = reasonModal;
    const endpoint = mode === 'decline' ? 'decline' : 'request-changes';
    const payload = mode === 'decline' ? { reason: reasonText.trim() } : { comment: reasonText.trim() };

    setActingId(req.id);
    try {
      const res = await fetch(`http://localhost:8080/api/paper-requests/${req.id}/${endpoint}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify(payload),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Failed to update request.');
      toast?.(mode === 'decline' ? 'Request declined.' : 'Changes requested.', 'info');
      setReasonModal(null);
      setReasonText('');
      loadRequests();
    } catch (err) {
      toast?.(err.message || 'Request update failed.', 'error');
    } finally {
      setActingId(null);
    }
  };

  const uniqueAllocatedAssignees = useMemo(() => {
    const map = new Map();
    courseAllocations.forEach((a) => {
      if (a.facultyId && !map.has(a.facultyId)) map.set(a.facultyId, a);
    });
    return Array.from(map.values());
  }, [courseAllocations]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', width: '100%' }}>
      <PageHeader
        title="Paper Requests"
        description={
          isHodOrAdmin
            ? 'Assign question papers to allocated department faculty, track progress, and review submissions.'
            : 'Accept paper requests from your HOD, launch pre-filled exam drafts, and address revision notes.'
        }
        actions={
          isHodOrAdmin && (
            <button type="button" className="btn btn-primary btn-sm" onClick={() => setShowCreate((v) => !v)}>
              {showCreate ? 'Close form' : '+ Request a paper'}
            </button>
          )
        }
      />

      {/* HOD / Admin Request Creation Form */}
      {isHodOrAdmin && showCreate && (
        <form onSubmit={handleCreate} className="card nx-fade-in" style={{ padding: '24px', display: 'flex', flexDirection: 'column', gap: '16px' }}>
          <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px', color: 'var(--text)' }}>
            New Paper Request
          </h3>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(210px, 1fr))', gap: '14px' }}>
            <div>
              <label className="form-label">Course *</label>
              <select
                className="form-input"
                value={form.courseId}
                onChange={(e) => setForm((p) => ({ ...p, courseId: e.target.value }))}
                required
              >
                <option value="">Select course…</option>
                {courses.map((c) => (
                  <option key={c.courseId} value={c.courseId}>{c.courseId} — {c.courseName}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="form-label">Allocated Faculty Assignee *</label>
              <select
                className="form-input"
                value={form.assigneeId}
                onChange={(e) => setForm((p) => ({ ...p, assigneeId: e.target.value }))}
                required
              >
                <option value="">
                  {uniqueAllocatedAssignees.length === 0 ? 'No faculty allocated to course' : 'Select assignee…'}
                </option>
                {uniqueAllocatedAssignees.map((a) => (
                  <option key={a.facultyId} value={a.facultyId}>
                    {a.facultyName || a.facultyId} ({a.facultyId} · {a.semester})
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="form-label">Exam Type *</label>
              <select
                className="form-input"
                value={form.examType}
                onChange={(e) => setForm((p) => ({ ...p, examType: e.target.value }))}
              >
                <option value="CAT1">CAT-1</option>
                <option value="CAT2">CAT-2</option>
                <option value="ESE">End Semester (ESE)</option>
              </select>
            </div>
            <div>
              <label className="form-label">Session *</label>
              <select
                className="form-input"
                value={form.session}
                onChange={(e) => setForm((p) => ({ ...p, session: e.target.value }))}
              >
                <option value="FN">FN (Forenoon)</option>
                <option value="AN">AN (Afternoon)</option>
              </select>
            </div>
            <div>
              <label className="form-label">Exam Date *</label>
              <input
                type="date"
                className="form-input"
                min={todayLocalStr()}
                value={form.examDate}
                onChange={(e) => setForm((p) => ({ ...p, examDate: e.target.value }))}
                required
              />
            </div>
            <div>
              <label className="form-label">Due Date (on or before exam) *</label>
              <input
                type="date"
                className="form-input"
                max={form.examDate || undefined}
                value={form.dueDate}
                onChange={(e) => setForm((p) => ({ ...p, dueDate: e.target.value }))}
                required
              />
            </div>
          </div>
          <div>
            <label className="form-label">Note / Special Instructions (optional)</label>
            <textarea
              className="form-input"
              rows={2}
              value={form.note}
              onChange={(e) => setForm((p) => ({ ...p, note: e.target.value }))}
              placeholder="e.g. Focus Unit II derivations; ensure Pattern 2 case study for Part C."
            />
          </div>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => setShowCreate(false)}>
              Cancel
            </button>
            <button
              type="submit"
              className="btn btn-primary btn-sm"
              disabled={creating || uniqueAllocatedAssignees.length === 0}
            >
              {creating ? 'Sending…' : 'Send Paper Request'}
            </button>
          </div>
        </form>
      )}

      {/* View Switch & Status Filter */}
      <div className="card" style={{ padding: '14px 18px', display: 'flex', gap: '12px', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between' }}>
        <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
          {[
            { id: 'assigned', label: 'Assigned to Me' },
            ...(isHodOrAdmin ? [
              { id: 'created', label: 'Sent by Me' },
              { id: 'department', label: 'Department Requests' },
            ] : []),
          ].map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setView(tab.id)}
              className={view === tab.id ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
              style={{ borderRadius: '9999px' }}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <select
          className="form-input"
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          style={{ width: '210px' }}
        >
          <option value="ALL">All Statuses</option>
          <option value="REQUESTED">Requested</option>
          <option value="IN_PROGRESS">In Progress</option>
          <option value="SUBMITTED">Submitted</option>
          <option value="CHANGES_REQUESTED">Changes Requested</option>
          <option value="APPROVED">Approved</option>
          <option value="DECLINED">Declined</option>
          <option value="CANCELLED">Cancelled</option>
        </select>
      </div>

      {/* Request List */}
      {loading ? (
        <div className="card" style={{ padding: '24px' }}>
          <SkeletonList rows={4} />
        </div>
      ) : error ? (
        <StatePanel variant="error" title="Could not load requests" message={error} onRetry={loadRequests} />
      ) : requests.length === 0 ? (
        <StatePanel
          variant="empty"
          title="No paper requests found"
          message={
            view === 'assigned'
              ? 'You have no matching paper assignments right now.'
              : 'Use "+ Request a paper" above to assign an exam paper to an allocated faculty member.'
          }
        />
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
          {requests.map((r) => {
            const st = STATUS_BADGE[r.status] || { label: r.status, cls: 'badge badge-gray' };
            const isAssignee = currentUser?.facultyId === r.assigneeId;
            const isRequester = currentUser?.facultyId === r.requestedBy;
            const isOpen = ['REQUESTED', 'IN_PROGRESS', 'SUBMITTED', 'CHANGES_REQUESTED'].includes(r.status);

            return (
              <div key={r.id} className="card" style={{ padding: '18px 22px', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '12px', flexWrap: 'wrap' }}>
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                      <span className="badge badge-code">{r.courseId}</span>
                      <span className="badge badge-blue">{r.examType} · {r.session}</span>
                      <span className={st.cls}>{st.label}</span>
                      {r.linkedPaperCode && (
                        <span className="badge badge-gray" style={{ fontFamily: 'var(--font-mono)' }}>{r.linkedPaperCode}</span>
                      )}
                    </div>
                    <h4 style={{ margin: '4px 0 0', fontFamily: 'var(--font-serif)', fontSize: '18px', fontWeight: 600, color: 'var(--text)' }}>
                      {r.courseName}
                    </h4>
                  </div>

                  <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                    {isAssignee && (r.status === 'REQUESTED' || r.status === 'CHANGES_REQUESTED') && (
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        disabled={actingId === r.id}
                        onClick={() => handleStart(r)}
                      >
                        {r.status === 'CHANGES_REQUESTED' ? 'Revise Paper' : 'Start Paper'}
                      </button>
                    )}
                    {isAssignee && r.status === 'IN_PROGRESS' && r.linkedExamId && (
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        onClick={() => onOpenWizardExam?.(r.linkedExamId, {
                          paperRequestId: r.id,
                          lockedFields: r.lockedFields,
                          bannerText: r.bannerText,
                          reviewComment: r.reviewComment,
                        })}
                      >
                        Continue Draft
                      </button>
                    )}
                    {isAssignee && r.status === 'REQUESTED' && (
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        disabled={actingId === r.id}
                        onClick={() => { setReasonModal({ mode: 'decline', req: r }); setReasonText(''); }}
                      >
                        Decline
                      </button>
                    )}

                    {isRequester && r.status === 'SUBMITTED' && (
                      <>
                        {r.linkedExamId && (
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => onOpenWizardExam?.(r.linkedExamId, {
                              paperRequestId: r.id,
                              lockedFields: r.lockedFields,
                              bannerText: r.bannerText,
                            })}
                          >
                            Inspect Paper
                          </button>
                        )}
                        <button
                          type="button"
                          className="btn btn-success btn-sm"
                          disabled={actingId === r.id}
                          onClick={() => handleSimpleAction(r, 'approve')}
                        >
                          Approve
                        </button>
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          disabled={actingId === r.id}
                          onClick={() => { setReasonModal({ mode: 'changes', req: r }); setReasonText(''); }}
                        >
                          Request Changes
                        </button>
                      </>
                    )}

                    {isRequester && isOpen && (
                      <button
                        type="button"
                        className="btn btn-danger btn-sm"
                        disabled={actingId === r.id}
                        onClick={() => handleSimpleAction(r, 'cancel', {
                          title: 'Cancel paper request?',
                          message: `Cancel the ${r.courseId} (${r.examType}) request assigned to ${r.assigneeName}?`,
                        })}
                      >
                        Cancel Request
                      </button>
                    )}
                  </div>
                </div>

                <div style={{ display: 'flex', gap: '18px', flexWrap: 'wrap', fontSize: '12.5px', color: 'var(--text-muted)' }}>
                  <span>Requester: <strong style={{ color: 'var(--text)' }}>{r.requestedByName}</strong></span>
                  <span>Assignee: <strong style={{ color: 'var(--text)' }}>{r.assigneeName}</strong></span>
                  <span>Exam Date: <strong style={{ color: 'var(--text)' }}>{r.examDate}</strong></span>
                  <span>Due Date: <strong style={{ color: 'var(--text)' }}>{r.dueDate}</strong></span>
                </div>

                {r.note && (
                  <div style={{ fontSize: '13px', color: 'var(--text)', background: 'var(--canvas)', padding: '8px 12px', borderRadius: '10px', border: '1px solid var(--border)' }}>
                    <strong>Note:</strong> {r.note}
                  </div>
                )}
                {r.reviewComment && (
                  <div style={{ fontSize: '13px', color: '#991B1B', background: '#FEF2F2', padding: '8px 12px', borderRadius: '10px', border: '1px solid #FECACA' }}>
                    <strong>Changes requested:</strong> {r.reviewComment}
                  </div>
                )}
                {r.declineReason && (
                  <div style={{ fontSize: '13px', color: 'var(--text-muted)', background: 'var(--canvas)', padding: '8px 12px', borderRadius: '10px', border: '1px solid var(--border)' }}>
                    <strong>Decline reason:</strong> {r.declineReason}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}

      {/* Reason / Revision Comment Modal */}
      {reasonModal && (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            background: 'rgba(15, 23, 42, 0.5)',
            zIndex: 420,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: '16px',
          }}
          onClick={(e) => { if (e.target === e.currentTarget) setReasonModal(null); }}
        >
          <form
            onSubmit={submitReasonModal}
            className="card"
            style={{ width: '100%', maxWidth: '460px', padding: '24px', display: 'flex', flexDirection: 'column', gap: '14px' }}
          >
            <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '20px' }}>
              {reasonModal.mode === 'decline' ? 'Decline Paper Request' : 'Request Paper Revisions'}
            </h3>
            <p style={{ margin: 0, fontSize: '13px', color: 'var(--text-muted)' }}>
              {reasonModal.mode === 'decline'
                ? `Explain briefly why you are unable to take up ${reasonModal.req.courseId} (${reasonModal.req.examType}).`
                : `Describe what should be revised on ${reasonModal.req.courseId} (${reasonModal.req.examType}).`}
            </p>
            <textarea
              className="form-input"
              rows={3}
              required
              autoFocus
              value={reasonText}
              onChange={(e) => setReasonText(e.target.value)}
              placeholder={reasonModal.mode === 'decline' ? 'Enter decline reason…' : 'Enter revision feedback…'}
            />
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setReasonModal(null)}>
                Cancel
              </button>
              <button type="submit" className="btn btn-primary btn-sm" disabled={actingId === reasonModal.req.id}>
                {reasonModal.mode === 'decline' ? 'Confirm Decline' : 'Send Revision Request'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};

export default PaperRequestsPage;
