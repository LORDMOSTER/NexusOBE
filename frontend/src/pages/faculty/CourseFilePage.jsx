import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../../components/PageHeader';
import { SkeletonList } from '../../components/Skeleton';
import StatePanel from '../../components/StatePanel';
import { useToast } from '../../components/Notifications';
import { buildCourseFileSectionFiles } from '../../utils/courseFilePdf';

const CourseFilePage = ({ currentUser, onNavigateTab }) => {
  const toast = useToast();
  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  const roleUpper = String(currentUser?.role || '').toUpperCase();
  const isHodOrAdmin = roleUpper === 'ROLE_HOD' || roleUpper === 'ROLE_ADMIN';

  const [courses, setCourses] = useState([]);
  const [selectedCourseId, setSelectedCourseId] = useState('');
  const [semester, setSemester] = useState('');
  const [manifest, setManifest] = useState(null);
  const [loading, setLoading] = useState(true);
  const [manifestLoading, setManifestLoading] = useState(false);
  const [buildingPdf, setBuildingPdf] = useState(false);
  const [error, setError] = useState('');

  const loadCourses = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      let list = [];
      if (isHodOrAdmin) {
        const res = await fetch('http://localhost:8080/api/courses/all', { headers: authHeaders });
        if (!res.ok) throw new Error('Could not load courses.');
        const data = await res.json();
        list = Array.isArray(data) ? data : [];
        if (roleUpper === 'ROLE_HOD' && currentUser?.departmentCode) {
          const dept = String(currentUser.departmentCode).toUpperCase();
          list = list.filter((c) => !c.department || String(c.department.departmentCode || '').toUpperCase() === dept);
        }
      } else {
        const res = await fetch('http://localhost:8080/api/me/courses', { headers: authHeaders });
        if (!res.ok) throw new Error('Could not load allocated courses.');
        const data = await res.json();
        list = (Array.isArray(data) ? data : []).filter((a) => a.course).map((a) => a.course);
      }
      const unique = [];
      const seen = new Set();
      list.forEach((c) => {
        if (c?.courseId && !seen.has(c.courseId)) {
          seen.add(c.courseId);
          unique.push(c);
        }
      });
      setCourses(unique);
      if (unique.length > 0 && !selectedCourseId) {
        setSelectedCourseId(unique[0].courseId);
      }
    } catch (err) {
      setError(err.message || 'Failed to load courses.');
    } finally {
      setLoading(false);
    }
  }, [isHodOrAdmin, roleUpper, currentUser?.departmentCode, authHeaders, selectedCourseId]);

  useEffect(() => {
    loadCourses();
  }, [loadCourses]);

  const loadManifest = useCallback(async () => {
    if (!selectedCourseId) return;
    setManifestLoading(true);
    setError('');
    try {
      const q = semester.trim() ? `?semester=${encodeURIComponent(semester.trim())}` : '';
      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(selectedCourseId)}/course-file/manifest${q}`, {
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not load course file manifest.');
      setManifest(data);
    } catch (err) {
      setError(err.message || 'Failed to load course file checklist.');
    } finally {
      setManifestLoading(false);
    }
  }, [selectedCourseId, semester, authHeaders]);

  useEffect(() => {
    loadManifest();
  }, [loadManifest]);

  const handleBuildCourseFilePdf = async () => {
    if (!manifest || !selectedCourseId) return;
    setBuildingPdf(true);
    try {
      const { files, sectionTitles } = buildCourseFileSectionFiles(manifest);
      if (files.length === 0) {
        throw new Error('Nothing to merge into a Course File PDF yet.');
      }

      const formData = new FormData();
      files.forEach((f) => formData.append('files', f));
      sectionTitles.forEach((t) => formData.append('sectionTitles', t));

      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(selectedCourseId)}/course-file/merge`, {
        method: 'POST',
        headers: authHeaders,
        body: formData,
      });
      if (!res.ok) {
        const errData = await res.json().catch(() => ({}));
        throw new Error(errData.error || 'Course file merge failed.');
      }

      const blob = await res.blob();
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `${selectedCourseId.replace(/[^A-Za-z0-9_-]/g, '')}-NBA-Course-File.pdf`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      window.URL.revokeObjectURL(url);
      toast?.('NBA / NAAC Course File PDF compiled and downloaded!', 'success');
    } catch (err) {
      toast?.(err.message || 'Could not build Course File PDF.', 'error');
    } finally {
      setBuildingPdf(false);
    }
  };

  const resolveFixTarget = (fixTab) => {
    if (!onNavigateTab) return;
    if (fixTab === 'matrix' || fixTab === 'attainment') {
      onNavigateTab('attainment');
    } else if (fixTab === 'papers' || fixTab === 'answerKey') {
      onNavigateTab('generate');
    } else {
      onNavigateTab('dashboard');
    }
  };

  if (loading && courses.length === 0) return <SkeletonList count={4} />;
  if (error && !manifest) return <StatePanel kind="error" title="Course File unavailable" message={error} onRetry={loadManifest} />;

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
      <PageHeader
        title="NBA / NAAC Course File"
        subtitle="Audit required accreditation artifacts per course and compile one bookmarked, page-numbered PDF dossier."
      />

      {courses.length === 0 ? (
        <StatePanel
          kind="empty"
          title="No courses in scope"
          message="Allocate or select a course to assemble its accreditation dossier."
        />
      ) : (
        <>
          <div className="card" style={{ padding: '16px 20px', display: 'flex', flexWrap: 'wrap', gap: '12px', alignItems: 'flex-end', justifyContent: 'space-between' }}>
            <div style={{ display: 'flex', gap: '12px', flexWrap: 'wrap', flex: 1 }}>
              <div style={{ minWidth: '260px', flex: '1 1 260px' }}>
                <label className="form-label">Course</label>
                <select className="form-input" value={selectedCourseId} onChange={(e) => setSelectedCourseId(e.target.value)}>
                  {courses.map((c) => (
                    <option key={c.courseId} value={c.courseId}>
                      {c.courseId} — {c.courseName}
                    </option>
                  ))}
                </select>
              </div>
              <div style={{ minWidth: '180px' }}>
                <label className="form-label">Semester Label (Optional)</label>
                <input
                  className="form-input"
                  placeholder="e.g. 2026-27 ODD"
                  value={semester}
                  onChange={(e) => setSemester(e.target.value)}
                />
              </div>
            </div>
            <div style={{ display: 'flex', gap: '10px', alignItems: 'center' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={loadManifest} disabled={manifestLoading}>
                Refresh Checklist
              </button>
              <button type="button" className="btn btn-primary btn-sm" onClick={handleBuildCourseFilePdf} disabled={buildingPdf || !manifest}>
                {buildingPdf ? 'Merging PDF…' : 'Build PDF'}
              </button>
            </div>
          </div>

          {manifestLoading && !manifest ? (
            <SkeletonList count={4} />
          ) : manifest && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
              <div className="card" style={{ padding: '16px 20px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '12px' }}>
                <div>
                  <div style={{ fontWeight: 700, fontSize: '15px' }}>{manifest.courseId} — {manifest.courseName}</div>
                  <div style={{ fontSize: '13px', color: 'var(--text-muted)' }}>{manifest.collegeName}</div>
                </div>
                <span className={manifest.requiredCompleteCount === manifest.requiredTotalCount ? 'badge badge-green' : 'badge badge-amber'}>
                  {manifest.requiredCompleteCount} / {manifest.requiredTotalCount} Required Sections Ready
                </span>
              </div>

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(300px, 1fr))', gap: '14px' }}>
                {(manifest.sections || []).map((sec) => (
                  <div
                    key={sec.id}
                    className="card"
                    style={{
                      padding: '18px 20px',
                      borderColor: sec.complete ? 'var(--success-border)' : (sec.required ? '#F6D88C' : 'var(--border)'),
                      display: 'flex',
                      flexDirection: 'column',
                      justifyContent: 'space-between',
                      gap: '12px',
                    }}
                  >
                    <div>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', marginBottom: '6px' }}>
                        <span style={{ fontWeight: 700, fontSize: '14.5px' }}>{sec.title}</span>
                        <span className={sec.complete ? 'badge badge-green' : (sec.required ? 'badge badge-amber' : 'badge badge-gray')}>
                          {sec.complete ? 'Ready' : (sec.required ? 'Missing' : 'Optional')}
                        </span>
                      </div>
                      <p style={{ margin: 0, fontSize: '13px', color: 'var(--text-muted)', lineHeight: 1.5 }}>
                        {sec.summary}
                      </p>
                    </div>
                    {!sec.complete && sec.fixTab && (
                      <div>
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => resolveFixTarget(sec.fixTab)}
                        >
                          Complete this section →
                        </button>
                      </div>
                    )}
                  </div>
                ))}
              </div>
            </div>
          )}
        </>
      )}
    </div>
  );
};

export default CourseFilePage;
