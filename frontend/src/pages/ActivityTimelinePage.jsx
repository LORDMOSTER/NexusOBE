import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../components/PageHeader';
import { SkeletonList } from '../components/Skeleton';
import StatePanel from '../components/StatePanel';
import { useToast } from '../components/Notifications';

const ACTION_LABELS = {
  EXAM_CREATED:                  { label: 'Created Paper',      bg: '#E8EDF7', color: '#1D4ED8', icon: '✦' },
  EXAM_GENERATED:                { label: 'AI Generated',       bg: '#E8EDF7', color: '#1D4ED8', icon: '⚡' },
  EXAM_EDITED_MANUAL:            { label: 'Manual Edit',        bg: '#EEF1F4', color: '#334155', icon: '✎' },
  EXAM_EDITED_AI:                { label: 'AI Chat Edit',       bg: '#E0F2FE', color: '#0369A1', icon: '✧' },
  EXAM_DRAFT_SAVED:              { label: 'Saved Draft',        bg: '#EEF1F4', color: '#334155', icon: '▣' },
  EXAM_COMPLETED:                { label: 'Completed Paper',    bg: '#EDF5EE', color: '#2F6B35', icon: '✓' },
  EXAM_EXPORTED_PDF:             { label: 'Exported PDF',       bg: '#EDF5EE', color: '#2F6B35', icon: '⇩' },
  EXAM_SNAPSHOT_RESTORED:        { label: 'Restored Version',   bg: '#FFF0C2', color: '#6A4600', icon: '↺' },
  PAPER_REQUEST_CREATED:         { label: 'Request Sent',       bg: '#FFF0C2', color: '#6A4600', icon: '➤' },
  PAPER_REQUEST_STARTED:         { label: 'Request Started',    bg: '#E8EDF7', color: '#1D4ED8', icon: '▶' },
  PAPER_REQUEST_DECLINED:        { label: 'Request Declined',   bg: '#FEF2F2', color: '#B42318', icon: '✕' },
  PAPER_REQUEST_SUBMITTED:       { label: 'Request Submitted',  bg: '#EDF5EE', color: '#2F6B35', icon: '↑' },
  PAPER_REQUEST_APPROVED:        { label: 'Request Approved',   bg: '#EDF5EE', color: '#2F6B35', icon: '★' },
  PAPER_REQUEST_CHANGES_REQUESTED:{ label: 'Changes Requested', bg: '#FEF2F2', color: '#B42318', icon: '!' },
  PAPER_REQUEST_CANCELLED:       { label: 'Request Cancelled',  bg: '#EEF1F4', color: '#475569', icon: '—' },
  ARCHIVE_UPLOADED:              { label: 'Archive Uploaded',   bg: '#E8EDF7', color: '#1D4ED8', icon: '⊞' },
  ARCHIVE_TAGS_CONFIRMED:        { label: 'Tags Confirmed',     bg: '#EDF5EE', color: '#2F6B35', icon: '✓' },
};

function formatDayHeading(isoStr) {
  if (!isoStr) return 'Other';
  const d = new Date(isoStr);
  if (Number.isNaN(d.getTime())) return 'Other';
  const now = new Date();
  const key = (dt) => `${dt.getFullYear()}-${dt.getMonth()}-${dt.getDate()}`;
  const yest = new Date(now);
  yest.setDate(now.getDate() - 1);
  if (key(d) === key(now)) return 'Today';
  if (key(d) === key(yest)) return 'Yesterday';
  return d.toLocaleDateString('en-IN', { weekday: 'short', day: '2-digit', month: 'short', year: 'numeric' });
}

function formatTimeOnly(isoStr) {
  if (!isoStr) return '';
  const d = new Date(isoStr);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' });
}

const WeeklyBarChart = ({ series }) => {
  if (!Array.isArray(series) || series.length === 0) return null;
  const maxVal = Math.max(1, ...series.map((b) => Number(b.count || 0)));
  const width = 560;
  const height = 110;
  const barGap = 14;
  const barWidth = Math.floor((width - barGap * (series.length + 1)) / series.length);

  return (
    <div className="card" style={{ padding: '18px 22px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', flexWrap: 'wrap', gap: '8px' }}>
        <span style={{ fontSize: '12px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.06em', color: 'var(--text-muted)' }}>
          Weekly Activity (Last 8 Weeks)
        </span>
        <span style={{ fontSize: '12px', color: 'var(--text-muted)', fontFamily: 'var(--font-mono)' }}>
          Total events: {series.reduce((acc, s) => acc + Number(s.count || 0), 0)}
        </span>
      </div>
      <svg viewBox={`0 0 ${width} ${height + 24}`} style={{ width: '100%', height: '134px', display: 'block' }} role="img" aria-label="Weekly activity bar chart">
        <line x1="0" y1={height} x2={width} y2={height} stroke="#DCE2EC" strokeWidth="1" />
        {series.map((b, idx) => {
          const val = Number(b.count || 0);
          const barH = Math.max(val > 0 ? 4 : 0, Math.round((val / maxVal) * (height - 18)));
          const x = barGap + idx * (barWidth + barGap);
          const y = height - barH;
          return (
            <g key={b.weekStart || idx}>
              <rect
                x={x}
                y={y}
                width={barWidth}
                height={barH}
                rx="6"
                fill={val > 0 ? '#1D4ED8' : '#E8EDF7'}
              />
              {val > 0 && (
                <text
                  x={x + barWidth / 2}
                  y={Math.max(11, y - 4)}
                  textAnchor="middle"
                  fontSize="10"
                  fontWeight="700"
                  fill="#0B1324"
                >
                  {val}
                </text>
              )}
              <text
                x={x + barWidth / 2}
                y={height + 15}
                textAnchor="middle"
                fontSize="10"
                fill="#526079"
              >
                {b.weekLabel}
              </text>
            </g>
          );
        })}
      </svg>
    </div>
  );
};

const ActivityTimelinePage = ({ currentUser }) => {
  const toast = useToast();
  const role = String(currentUser?.role || '').toUpperCase();
  const canFilterActor = role === 'ROLE_ADMIN' || role === 'ROLE_HOD';

  const [items, setItems] = useState([]);
  const [weeklySeries, setWeeklySeries] = useState([]);
  const [courses, setCourses] = useState([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState('');

  const [actorFilter, setActorFilter] = useState('');
  const [actionFilter, setActionFilter] = useState('ALL');
  const [courseFilter, setCourseFilter] = useState('ALL');
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [sortDir, setSortDir] = useState('desc');

  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  useEffect(() => {
    fetch('http://localhost:8080/api/courses/all', { headers: authHeaders })
      .then((r) => (r.ok ? r.json() : []))
      .then((list) => setCourses(Array.isArray(list) ? list : []))
      .catch(() => setCourses([]));
  }, [authHeaders]);

  const buildQueryParams = useCallback(() => {
    const params = new URLSearchParams({ sort: sortDir, size: '60' });
    if (canFilterActor && actorFilter.trim()) params.set('actor', actorFilter.trim());
    if (actionFilter && actionFilter !== 'ALL') params.set('action', actionFilter);
    if (courseFilter && courseFilter !== 'ALL') params.set('course', courseFilter);
    if (fromDate) params.set('from', fromDate);
    if (toDate) params.set('to', toDate);
    return params;
  }, [canFilterActor, actorFilter, actionFilter, courseFilter, fromDate, toDate, sortDir]);

  const loadActivity = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await fetch(`http://localhost:8080/api/activity?${buildQueryParams().toString()}`, {
        headers: authHeaders,
      });
      if (!res.ok) {
        const d = await res.json().catch(() => ({}));
        throw new Error(d.error || 'Could not load activity timeline.');
      }
      const data = await res.json();
      setItems(Array.isArray(data.items) ? data.items : []);
      setWeeklySeries(Array.isArray(data.weeklyActivity) ? data.weeklyActivity : []);
      setTotal(Number(data.total || 0));
    } catch (err) {
      setError(err.message || 'Network error loading activity timeline.');
    } finally {
      setLoading(false);
    }
  }, [buildQueryParams, authHeaders]);

  useEffect(() => {
    const t = setTimeout(loadActivity, 160);
    return () => clearTimeout(t);
  }, [loadActivity]);

  const handleExportCsv = async () => {
    setExporting(true);
    try {
      const res = await fetch(`http://localhost:8080/api/activity/export?${buildQueryParams().toString()}`, {
        headers: authHeaders,
      });
      if (!res.ok) throw new Error('CSV export failed.');
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'nexus-activity.csv';
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      toast?.('Activity CSV downloaded.', 'success');
    } catch (err) {
      toast?.(err.message || 'Export failed.', 'error');
    } finally {
      setExporting(false);
    }
  };

  const groupedDays = useMemo(() => {
    const groups = new Map();
    items.forEach((ev) => {
      const heading = formatDayHeading(ev.occurredAt);
      if (!groups.has(heading)) groups.set(heading, []);
      groups.get(heading).push(ev);
    });
    return Array.from(groups.entries());
  }, [items]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', width: '100%' }}>
      <PageHeader
        title="Activity Timeline"
        description={
          role === 'ROLE_ADMIN'
            ? 'Institution-wide audit history of papers, requests, versions, and archive actions.'
            : role === 'ROLE_HOD'
              ? 'Department-wide activity timeline across your faculty and paper workflows.'
              : 'Your chronological log of exam creation, AI edits, exports, and paper requests.'
        }
        actions={
          <button type="button" className="btn btn-secondary btn-sm" onClick={handleExportCsv} disabled={exporting}>
            {exporting ? 'Exporting…' : 'Export CSV'}
          </button>
        }
      />

      <WeeklyBarChart series={weeklySeries} />

      {/* Filters Bar */}
      <div className="card" style={{ padding: '16px 20px', display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(160px, 1fr))', gap: '12px', alignItems: 'end' }}>
        {canFilterActor && (
          <div>
            <label className="form-label">Actor / Faculty</label>
            <input
              type="text"
              className="form-input"
              value={actorFilter}
              onChange={(e) => setActorFilter(e.target.value)}
              placeholder="Name or ID…"
            />
          </div>
        )}
        <div>
          <label className="form-label">Action</label>
          <select className="form-input" value={actionFilter} onChange={(e) => setActionFilter(e.target.value)}>
            <option value="ALL">All Actions</option>
            {Object.entries(ACTION_LABELS).map(([k, v]) => (
              <option key={k} value={k}>{v.label}</option>
            ))}
          </select>
        </div>
        <div>
          <label className="form-label">Course</label>
          <select className="form-input" value={courseFilter} onChange={(e) => setCourseFilter(e.target.value)}>
            <option value="ALL">All Courses</option>
            {courses.map((c) => (
              <option key={c.courseId} value={c.courseId}>{c.courseId} — {c.courseName}</option>
            ))}
          </select>
        </div>
        <div>
          <label className="form-label">From Date</label>
          <input type="date" className="form-input" value={fromDate} onChange={(e) => setFromDate(e.target.value)} />
        </div>
        <div>
          <label className="form-label">To Date</label>
          <input type="date" className="form-input" value={toDate} onChange={(e) => setToDate(e.target.value)} />
        </div>
        <div>
          <label className="form-label">Sort Order</label>
          <select className="form-input" value={sortDir} onChange={(e) => setSortDir(e.target.value)}>
            <option value="desc">Newest first</option>
            <option value="asc">Oldest first</option>
          </select>
        </div>
      </div>

      {/* Grouped Events */}
      {loading ? (
        <div className="card" style={{ padding: '24px' }}>
          <SkeletonList rows={5} />
        </div>
      ) : error ? (
        <StatePanel variant="error" title="Could not load timeline" message={error} onRetry={loadActivity} />
      ) : groupedDays.length === 0 ? (
        <StatePanel variant="empty" title="No matching activity" message="Adjust the filters above or perform an exam or archive action to see history here." />
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
          <div style={{ fontSize: '12px', color: 'var(--text-muted)', fontFamily: 'var(--font-mono)' }}>
            Showing {items.length} of {total} events
          </div>
          {groupedDays.map(([dayLabel, dayEvents]) => (
            <div key={dayLabel} style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
              <div style={{ fontSize: '12px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.07em', color: 'var(--text-muted)', paddingLeft: '4px' }}>
                {dayLabel}
              </div>
              <div className="card" style={{ padding: '8px 0', overflow: 'hidden' }}>
                {dayEvents.map((ev, idx) => {
                  const meta = ACTION_LABELS[ev.action] || { label: ev.action, bg: '#EEF1F4', color: '#334155', icon: '•' };
                  return (
                    <div
                      key={ev.id}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: '14px',
                        padding: '12px 18px',
                        borderBottom: idx < dayEvents.length - 1 ? '1px solid var(--border-subtle)' : 'none',
                        flexWrap: 'wrap',
                      }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', gap: '12px', minWidth: 0, flex: 1 }}>
                        <span
                          aria-hidden="true"
                          style={{
                            width: '32px',
                            height: '32px',
                            borderRadius: '10px',
                            background: meta.bg,
                            color: meta.color,
                            display: 'inline-flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                            fontWeight: 700,
                            fontSize: '14px',
                            flexShrink: 0,
                          }}
                        >
                          {meta.icon}
                        </span>
                        <div style={{ minWidth: 0 }}>
                          <div style={{ fontSize: '14px', fontWeight: 600, color: 'var(--text)', display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                            <span>{ev.summary}</span>
                            {ev.count > 1 && (
                              <span className="badge badge-blue" style={{ fontFamily: 'var(--font-mono)', fontSize: '11px' }}>
                                ×{ev.count}
                              </span>
                            )}
                          </div>
                          <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px', display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
                            <span>{ev.actorName} ({ev.actorId})</span>
                            <span>{meta.label}</span>
                            {ev.courseId && <span style={{ fontFamily: 'var(--font-mono)', color: 'var(--primary)' }}>{ev.courseId}</span>}
                          </div>
                        </div>
                      </div>
                      <span style={{ fontSize: '12px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)', flexShrink: 0 }}>
                        {formatTimeOnly(ev.occurredAt)}
                      </span>
                    </div>
                  );
                })}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

export default ActivityTimelinePage;
