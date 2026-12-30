import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../../components/PageHeader';
import { SkeletonList } from '../../components/Skeleton';
import StatePanel from '../../components/StatePanel';
import HistoricalPapersArchive from '../../components/HistoricalPapersArchive';
import { useToast } from '../../components/Notifications';

const READINESS_META = {
  READY: { label: 'Ready', cls: 'badge badge-green' },
  GOOD:  { label: 'Good',  cls: 'badge badge-blue' },
  LOW:   { label: 'Low',   cls: 'badge badge-amber' },
  EMPTY: { label: 'Empty', cls: 'badge badge-gray' },
};

const MyCourses = ({ currentUser, onGenerateForCourse }) => {
  const toast = useToast();
  const [allocations, setAllocations] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [search, setSearch] = useState('');
  const [activeCourseModal, setActiveCourseModal] = useState(null); // { course, initialTab: 'archive' | 'past' }

  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  const loadMyCourses = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await fetch('http://localhost:8080/api/me/courses', { headers: authHeaders });
      if (!res.ok) {
        const d = await res.json().catch(() => ({}));
        throw new Error(d.error || 'Could not load allocated courses.');
      }
      const data = await res.json();
      setAllocations(Array.isArray(data) ? data : []);
    } catch (err) {
      setError(err.message || 'Network error loading your courses.');
    } finally {
      setLoading(false);
    }
  }, [authHeaders]);

  useEffect(() => {
    loadMyCourses();
  }, [loadMyCourses]);

  useEffect(() => {
    if (!activeCourseModal) return;
    const onKey = (e) => {
      if (e.key === 'Escape') setActiveCourseModal(null);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [activeCourseModal]);

  const openCourseModal = async (courseId, initialTab) => {
    try {
      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(courseId)}`, {
        headers: authHeaders,
      });
      if (!res.ok) throw new Error('Unable to load course details.');
      const course = await res.json();
      setActiveCourseModal({ course, initialTab });
    } catch (err) {
      toast?.(err.message || 'Could not open course archive.', 'error');
    }
  };

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return allocations;
    return allocations.filter((a) =>
      (a.courseId || '').toLowerCase().includes(q)
      || (a.courseName || '').toLowerCase().includes(q)
      || (a.semester || '').toLowerCase().includes(q)
    );
  }, [allocations, search]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', width: '100%' }}>
      <PageHeader
        title="My Courses"
        description="Read-only view of your assigned semester courses with direct paper generation and archive shortcuts."
        actions={
          <input
            type="search"
            className="form-input"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Filter by code, name, or semester…"
            style={{ width: '260px' }}
          />
        }
      />

      {loading ? (
        <div className="card" style={{ padding: '24px' }}>
          <SkeletonList rows={4} />
        </div>
      ) : error ? (
        <StatePanel variant="error" title="Could not load courses" message={error} onRetry={loadMyCourses} />
      ) : filtered.length === 0 ? (
        <StatePanel
          variant="empty"
          title={allocations.length === 0 ? 'No courses allocated yet' : 'No matching courses'}
          message={
            allocations.length === 0
              ? 'Ask your HOD or Admin to assign courses to you inside Curriculum & Allocations.'
              : 'Try clearing the search filter to see all allocated courses.'
          }
        />
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(330px, 1fr))', gap: '16px' }}>
          {filtered.map((item) => {
            const rd = item.readiness;
            const rm = rd ? (READINESS_META[rd.level] || READINESS_META.EMPTY) : null;
            return (
              <div
                key={item.allocationId}
                className="card"
                style={{
                  padding: '22px',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '14px',
                  justifyContent: 'space-between',
                }}
              >
                <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '8px', flexWrap: 'wrap' }}>
                    <span className="badge badge-code" style={{ fontSize: '12px' }}>{item.courseId}</span>
                    <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                      <span className="badge badge-blue">{item.semester}</span>
                      {rm && <span className={rm.cls}>{rm.label} Archive</span>}
                    </div>
                  </div>
                  <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '19px', fontWeight: 600, color: 'var(--text)', lineHeight: 1.3 }}>
                    {item.courseName}
                  </h3>
                  <div style={{ fontSize: '12.5px', color: 'var(--text-muted)', display: 'flex', gap: '12px', flexWrap: 'wrap' }}>
                    <span>{item.unitCount || 0} Syllabus Units</span>
                    <span>Assigned by {item.assignedBy || 'HOD'}</span>
                  </div>
                  {rd && (
                    <div style={{ fontSize: '12px', color: 'var(--text-muted)', background: 'var(--canvas)', padding: '8px 10px', borderRadius: '10px', border: '1px solid var(--border)' }}>
                      Visible papers: <strong>{rd.papersVisible || 0}</strong> · Confirmed Qs: <strong>{rd.confirmed || 0}</strong>/{rd.questionsTotal || 0}
                    </div>
                  )}
                </div>

                <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', paddingTop: '6px', borderTop: '1px solid var(--border-subtle)' }}>
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={() => onGenerateForCourse?.(item.courseId)}
                  >
                    Generate paper
                  </button>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => openCourseModal(item.courseId, 'archive')}
                  >
                    Archive
                  </button>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => openCourseModal(item.courseId, 'past')}
                  >
                    Past papers
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Read-only Course Archive & Past Papers Modal */}
      {activeCourseModal && (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            background: 'rgba(15, 23, 42, 0.55)',
            zIndex: 400,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: '20px',
          }}
          onClick={(e) => { if (e.target === e.currentTarget) setActiveCourseModal(null); }}
        >
          <div
            className="card"
            style={{
              width: '100%',
              maxWidth: '960px',
              maxHeight: '88vh',
              overflowY: 'auto',
              padding: '24px',
              display: 'flex',
              flexDirection: 'column',
              gap: '16px',
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px' }}>
              <div>
                <span className="badge badge-code">{activeCourseModal.course.courseId}</span>
                <h2 style={{ margin: '6px 0 0', fontFamily: 'var(--font-serif)', fontSize: '22px' }}>
                  {activeCourseModal.course.courseName} — {activeCourseModal.initialTab === 'past' ? 'Past Question Papers' : 'Syllabus & Archive'}
                </h2>
              </div>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setActiveCourseModal(null)}>
                Close
              </button>
            </div>

            {activeCourseModal.initialTab === 'archive' && Array.isArray(activeCourseModal.course.syllabusUnits) && (
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(240px, 1fr))', gap: '10px' }}>
                {activeCourseModal.course.syllabusUnits
                  .slice()
                  .sort((a, b) => (a.unitNumber || 0) - (b.unitNumber || 0))
                  .map((u) => (
                    <div key={u.id || u.unitNumber} style={{ background: 'var(--canvas)', border: '1px solid var(--border)', borderRadius: '12px', padding: '12px' }}>
                      <div style={{ fontSize: '11px', fontFamily: 'var(--font-mono)', fontWeight: 700, color: 'var(--primary)' }}>
                        UNIT {u.unitNumber} · {u.unitTitle || 'Unit'}
                      </div>
                      <div style={{ fontSize: '12.5px', color: 'var(--text)', marginTop: '4px', lineHeight: 1.45, maxHeight: '76px', overflow: 'hidden' }}>
                        {u.content}
                      </div>
                    </div>
                  ))}
              </div>
            )}

            <HistoricalPapersArchive
              course={activeCourseModal.course}
              currentUser={currentUser}
              onExamChanged={loadMyCourses}
            />
          </div>
        </div>
      )}
    </div>
  );
};

export default MyCourses;
