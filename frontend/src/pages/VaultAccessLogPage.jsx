import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../components/PageHeader';
import { SkeletonList } from '../components/Skeleton';
import StatePanel from '../components/StatePanel';

const ACTION_BADGE = {
  VIEW: 'badge badge-blue',
  EXPORT_PDF: 'badge badge-blue',
  EXPORT_DOCX: 'badge badge-blue',
  SEAL: 'badge badge-amber',
  RELEASE: 'badge badge-green',
  EMERGENCY_UNSEAL: 'badge badge-red',
};

const VaultAccessLogPage = ({ currentUser }) => {
  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  const [logs, setLogs] = useState([]);
  const [page, setPage] = useState(0);
  const [total, setTotal] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [actionFilter, setActionFilter] = useState('ALL');
  const [successFilter, setSuccessFilter] = useState('ALL');
  const [examIdFilter, setExamIdFilter] = useState('');
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadLogs = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const params = new URLSearchParams({
        page: String(page),
        size: '25',
      });
      if (actionFilter !== 'ALL') params.set('action', actionFilter);
      if (successFilter === 'SUCCESS') params.set('success', 'true');
      if (successFilter === 'BLOCKED') params.set('success', 'false');
      if (examIdFilter.trim() && !Number.isNaN(Number(examIdFilter.trim()))) {
        params.set('examId', examIdFilter.trim());
      }
      if (search.trim()) params.set('q', search.trim());

      const res = await fetch(`http://localhost:8080/api/vault/access-logs?${params.toString()}`, {
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not load vault access logs.');
      setLogs(Array.isArray(data.items) ? data.items : []);
      setTotal(data.total || 0);
      setTotalPages(data.totalPages || 0);
    } catch (err) {
      setError(err.message || 'Network error loading vault logs.');
    } finally {
      setLoading(false);
    }
  }, [page, actionFilter, successFilter, examIdFilter, search, authHeaders]);

  useEffect(() => {
    const tId = setTimeout(() => loadLogs(), 150);
    return () => clearTimeout(tId);
  }, [loadLogs]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
      <PageHeader
        title="Vault Access Log"
        subtitle="Append-only security audit log of sealed paper views, exports, auto-releases, and emergency unseals."
      />

      <div className="card" style={{ padding: '16px 20px', display: 'flex', gap: '12px', flexWrap: 'wrap', alignItems: 'center' }}>
        <input
          type="search"
          className="form-input"
          placeholder="Search paper code, course, user, or reason…"
          value={search}
          onChange={(e) => { setPage(0); setSearch(e.target.value); }}
          style={{ flex: '1 1 240px' }}
        />
        <input
          type="text"
          className="form-input"
          placeholder="Exam ID"
          value={examIdFilter}
          onChange={(e) => { setPage(0); setExamIdFilter(e.target.value); }}
          style={{ width: '110px' }}
        />
        <select
          className="form-input"
          value={actionFilter}
          onChange={(e) => { setPage(0); setActionFilter(e.target.value); }}
          style={{ width: '185px' }}
        >
          <option value="ALL">All Actions</option>
          <option value="VIEW">VIEW</option>
          <option value="EXPORT_PDF">EXPORT_PDF</option>
          <option value="EXPORT_DOCX">EXPORT_DOCX</option>
          <option value="SEAL">SEAL</option>
          <option value="RELEASE">RELEASE</option>
          <option value="EMERGENCY_UNSEAL">EMERGENCY_UNSEAL</option>
        </select>
        <select
          className="form-input"
          value={successFilter}
          onChange={(e) => { setPage(0); setSuccessFilter(e.target.value); }}
          style={{ width: '150px' }}
        >
          <option value="ALL">All Outcomes</option>
          <option value="SUCCESS">Allowed</option>
          <option value="BLOCKED">Blocked (423)</option>
        </select>
        <button type="button" className="btn btn-secondary btn-sm" onClick={loadLogs}>
          Refresh
        </button>
      </div>

      {loading ? (
        <div className="card" style={{ padding: '20px' }}>
          <SkeletonList rows={5} />
        </div>
      ) : error ? (
        <StatePanel kind="error" title="Could not load Vault Access Log" message={error} onRetry={loadLogs} />
      ) : logs.length === 0 ? (
        <StatePanel kind="empty" title="No vault access events match filters" message="Seal or access a paper to record audit events." />
      ) : (
        <div className="card" style={{ padding: '18px 20px', overflowX: 'auto', display: 'flex', flexDirection: 'column', gap: '12px' }}>
          <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '13px' }}>
            <thead>
              <tr style={{ background: 'var(--canvas)', textAlign: 'left' }}>
                <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>Timestamp (IST)</th>
                <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>Paper</th>
                <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>User / Role</th>
                <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>Action</th>
                <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>Reason &amp; Details</th>
                <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>Outcome</th>
                <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>IP</th>
              </tr>
            </thead>
            <tbody>
              {logs.map((row) => (
                <tr key={row.id} style={{ borderBottom: '1px solid var(--border-subtle)' }}>
                  <td style={{ padding: '9px 10px', whiteSpace: 'nowrap', fontSize: '12px', fontFamily: 'var(--font-mono)' }}>
                    {row.occurredAt ? new Date(row.occurredAt).toLocaleString('en-IN', { timeZone: 'Asia/Kolkata' }) : '—'}
                  </td>
                  <td style={{ padding: '9px 10px' }}>
                    <div style={{ fontWeight: 700, fontFamily: 'var(--font-mono)', fontSize: '12.5px' }}>{row.paperCode || `#${row.examId}`}</div>
                    <div style={{ fontSize: '11.5px', color: 'var(--text-muted)' }}>{row.courseId || ''}</div>
                  </td>
                  <td style={{ padding: '9px 10px' }}>
                    <div style={{ fontWeight: 600 }}>{row.userName || row.facultyId || 'System'}</div>
                    <div style={{ fontSize: '11.5px', color: 'var(--text-muted)' }}>{row.role || ''}</div>
                  </td>
                  <td style={{ padding: '9px 10px' }}>
                    <span className={ACTION_BADGE[row.action] || 'badge badge-gray'}>{row.action}</span>
                  </td>
                  <td style={{ padding: '9px 10px', maxWidth: '280px' }}>
                    <div style={{ fontWeight: 600, fontSize: '12px' }}>{row.reason || '—'}</div>
                    {row.reasonText && (
                      <div style={{ fontSize: '12px', color: 'var(--text-muted)', wordBreak: 'break-word' }}>{row.reasonText}</div>
                    )}
                  </td>
                  <td style={{ padding: '9px 10px' }}>
                    {row.success ? (
                      <span className="badge badge-green">Allowed</span>
                    ) : (
                      <span className="badge badge-red">{row.failureCode || 'Blocked'}</span>
                    )}
                  </td>
                  <td style={{ padding: '9px 10px', fontFamily: 'var(--font-mono)', fontSize: '11.5px', color: 'var(--text-muted)' }}>
                    {row.ip || '—'}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>

          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '12.5px', color: 'var(--text-muted)' }}>
            <span>Showing page {page + 1} of {Math.max(1, totalPages)} ({total} total events)</span>
            <div style={{ display: 'flex', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" disabled={page <= 0} onClick={() => setPage((p) => Math.max(0, p - 1))}>
                Previous
              </button>
              <button type="button" className="btn btn-secondary btn-sm" disabled={page + 1 >= totalPages} onClick={() => setPage((p) => p + 1)}>
                Next
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default VaultAccessLogPage;
