import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../../components/PageHeader';
import { SkeletonList } from '../../components/Skeleton';
import StatePanel from '../../components/StatePanel';
import { useToast, useConfirm } from '../../components/Notifications';

const DEFAULT_SETTINGS = {
  targetPercent: 60,
  level3Threshold: 70,
  level2Threshold: 60,
  level1Threshold: 50,
  internalWeight: 40,
  externalWeight: 60,
};

function HorizontalBarChart({ title, rows, valueKey, labelKey, maxVal = 3 }) {
  if (!Array.isArray(rows) || rows.length === 0) return null;
  const barHeight = 20;
  const gap = 8;
  const leftMargin = 62;
  const chartW = 360;
  const svgH = rows.length * (barHeight + gap) + 16;

  return (
    <div className="card" style={{ padding: '18px 20px' }}>
      <h3 style={{ margin: '0 0 12px 0', fontSize: '15px', fontWeight: 700, color: 'var(--text)' }}>
        {title}
      </h3>
      <svg
        viewBox={`0 0 ${leftMargin + chartW + 52} ${svgH}`}
        style={{ width: '100%', height: 'auto', display: 'block' }}
        role="img"
        aria-label={title}
      >
        {rows.map((r, idx) => {
          const val = Number(r[valueKey] || 0);
          const pct = Math.max(0, Math.min(1, val / maxVal));
          const y = idx * (barHeight + gap) + 6;
          const w = Math.round(pct * chartW);
          const fill = val >= 2.2 ? '#2F6B35' : val >= 1.2 ? '#1D4ED8' : (val > 0 ? '#C2410C' : '#CBD5E1');
          return (
            <g key={r[labelKey]}>
              <text x={0} y={y + 14} fontSize="11.5" fontWeight="700" fill="#0B1324" fontFamily="monospace">
                {r[labelKey]}
              </text>
              <rect x={leftMargin} y={y} width={chartW} height={barHeight} rx={5} fill="#EEF2F8" />
              <rect x={leftMargin} y={y} width={Math.max(val > 0 ? 4 : 0, w)} height={barHeight} rx={5} fill={fill} />
              <text
                x={leftMargin + chartW + 10}
                y={y + 14}
                fontSize="11.5"
                fontWeight="700"
                fill="#0B1324"
                fontFamily="monospace"
              >
                {val.toFixed(2)}
              </text>
            </g>
          );
        })}
      </svg>
    </div>
  );
}

const AttainmentPage = ({ currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();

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
  const [subTab, setSubTab] = useState('report'); // report | matrix | marks | settings
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Data
  const [matrixState, setMatrixState] = useState({ cos: [], pos: [], matrix: {} });
  const [savingMatrix, setSavingMatrix] = useState(false);

  const [settingsForm, setSettingsForm] = useState(DEFAULT_SETTINGS);
  const [savingSettings, setSavingSettings] = useState(false);

  const [assessments, setAssessments] = useState([]);
  const [courseExams, setCourseExams] = useState([]);
  const [newAssessment, setNewAssessment] = useState({
    name: '',
    type: 'CAT1',
    examId: '',
    maxMarks: '100',
    semester: '2026-27 ODD',
  });
  const [creatingAssessment, setCreatingAssessment] = useState(false);

  // CSV upload state
  const [importTargetId, setImportTargetId] = useState('');
  const [csvText, setCsvText] = useState('');
  const [importingCsv, setImportingCsv] = useState(false);
  const [importErrors, setImportErrors] = useState([]);

  // Computed report
  const [report, setReport] = useState(null);

  // Load role-scoped course list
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
        list = (Array.isArray(data) ? data : [])
          .filter((a) => a.course)
          .map((a) => a.course);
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

  const loadCourseAttainmentData = useCallback(async () => {
    if (!selectedCourseId) return;
    setError('');
    try {
      const encCourse = encodeURIComponent(selectedCourseId);
      const semQuery = semester.trim() ? `?semester=${encodeURIComponent(semester.trim())}` : '';
      const [matRes, setRes, assRes, repRes, exRes] = await Promise.all([
        fetch(`http://localhost:8080/api/courses/${encCourse}/co-po-matrix`, { headers: authHeaders }),
        fetch(`http://localhost:8080/api/courses/${encCourse}/attainment/settings`, { headers: authHeaders }),
        fetch(`http://localhost:8080/api/courses/${encCourse}/assessments${semQuery}`, { headers: authHeaders }),
        fetch(`http://localhost:8080/api/courses/${encCourse}/attainment/report${semQuery}`, { headers: authHeaders }),
        fetch(`http://localhost:8080/api/courses/${encCourse}/course-file/manifest${semQuery}`, { headers: authHeaders }),
      ]);

      if (matRes.ok) setMatrixState(await matRes.json());
      if (setRes.ok) {
        const s = await setRes.json();
        setSettingsForm({
          targetPercent: s.targetPercent ?? 60,
          level3Threshold: s.level3Threshold ?? 70,
          level2Threshold: s.level2Threshold ?? 60,
          level1Threshold: s.level1Threshold ?? 50,
          internalWeight: s.internalWeight ?? 40,
          externalWeight: s.externalWeight ?? 60,
        });
      }
      if (assRes.ok) {
        const assList = await assRes.json();
        const arr = Array.isArray(assList) ? assList : [];
        setAssessments(arr);
        if (arr.length > 0 && !arr.some((a) => String(a.id) === String(importTargetId))) {
          setImportTargetId(String(arr[0].id));
        }
      }
      if (repRes.ok) setReport(await repRes.json());
      if (exRes.ok) {
        const man = await exRes.json();
        setCourseExams(Array.isArray(man?.papers) ? man.papers : []);
      }
    } catch (err) {
      setError(err.message || 'Could not load attainment data.');
    }
  }, [selectedCourseId, semester, authHeaders, importTargetId]);

  useEffect(() => {
    loadCourseAttainmentData();
  }, [loadCourseAttainmentData]);

  const handleMatrixCellChange = (co, po, val) => {
    const level = Math.max(0, Math.min(3, Number(val) || 0));
    setMatrixState((prev) => ({
      ...prev,
      matrix: {
        ...prev.matrix,
        [`${co}_${po}`]: level,
      },
    }));
  };

  const handleSaveMatrix = async () => {
    if (!selectedCourseId) return;
    setSavingMatrix(true);
    try {
      const entries = [];
      (matrixState.cos || []).forEach((co) => {
        (matrixState.pos || []).forEach((po) => {
          entries.push({
            coCode: co,
            poCode: po,
            level: Number(matrixState.matrix?.[`${co}_${po}`] ?? 0),
          });
        });
      });
      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(selectedCourseId)}/co-po-matrix`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ entries }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not save CO-PO matrix.');
      setMatrixState(data);
      toast?.('CO-PO mapping matrix saved.', 'success');
      loadCourseAttainmentData();
    } catch (err) {
      toast?.(err.message || 'Save failed.', 'error');
    } finally {
      setSavingMatrix(false);
    }
  };

  const handleSaveSettings = async (e) => {
    e.preventDefault();
    if (!selectedCourseId) return;
    setSavingSettings(true);
    try {
      const payload = {
        targetPercent: Number(settingsForm.targetPercent),
        level3Threshold: Number(settingsForm.level3Threshold),
        level2Threshold: Number(settingsForm.level2Threshold),
        level1Threshold: Number(settingsForm.level1Threshold),
        internalWeight: Number(settingsForm.internalWeight),
        externalWeight: Number(settingsForm.externalWeight),
      };
      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(selectedCourseId)}/attainment/settings`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify(payload),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not save attainment settings.');
      toast?.('Attainment thresholds & weights saved.', 'success');
      loadCourseAttainmentData();
    } catch (err) {
      toast?.(err.message || 'Settings update failed.', 'error');
    } finally {
      setSavingSettings(false);
    }
  };

  const handleCreateAssessment = async (e) => {
    e.preventDefault();
    if (!selectedCourseId) return;
    setCreatingAssessment(true);
    try {
      const payload = {
        name: newAssessment.name.trim(),
        type: newAssessment.type,
        examId: newAssessment.examId ? Number(newAssessment.examId) : null,
        maxMarks: Number(newAssessment.maxMarks),
        semester: newAssessment.semester.trim(),
      };
      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(selectedCourseId)}/assessments`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify(payload),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not create assessment.');
      setNewAssessment((prev) => ({ ...prev, name: '' }));
      setImportTargetId(String(data.id));
      toast?.(`Created assessment "${data.name}".`, 'success');
      loadCourseAttainmentData();
    } catch (err) {
      toast?.(err.message || 'Creation failed.', 'error');
    } finally {
      setCreatingAssessment(false);
    }
  };

  const handleDeleteAssessment = async (assId, assName) => {
    const ok = await confirm?.({
      title: `Delete assessment "${assName}"?`,
      message: 'All uploaded student roll-number scores for this assessment will be removed.',
    });
    if (!ok) return;
    try {
      const res = await fetch(`http://localhost:8080/api/courses/${encodeURIComponent(selectedCourseId)}/assessments/${assId}`, {
        method: 'DELETE',
        headers: authHeaders,
      });
      if (!res.ok) throw new Error('Delete failed.');
      toast?.('Assessment removed.', 'info');
      loadCourseAttainmentData();
    } catch (err) {
      toast?.(err.message || 'Could not delete assessment.', 'error');
    }
  };

  const submitCsvImport = async (textToUpload) => {
    if (!importTargetId) {
      toast?.('Create or select an assessment first.', 'warning');
      return;
    }
    if (!textToUpload || !textToUpload.trim()) {
      toast?.('Provide CSV content or upload a CSV file.', 'warning');
      return;
    }
    setImportingCsv(true);
    setImportErrors([]);
    try {
      const res = await fetch(`http://localhost:8080/api/assessments/${importTargetId}/scores/import`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ csv: textToUpload }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        setImportErrors(Array.isArray(data.rowErrors) ? data.rowErrors : []);
        throw new Error(data.error || 'CSV validation failed.');
      }
      toast?.(`Imported ${data.studentsImported} students (${data.scoresSaved} CO score entries).`, 'success');
      setImportErrors([]);
      loadCourseAttainmentData();
    } catch (err) {
      toast?.(err.message || 'CSV import failed.', 'error');
    } finally {
      setImportingCsv(false);
    }
  };

  const handleFileInput = (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      const text = String(reader.result || '');
      setCsvText(text);
    };
    reader.readAsText(file);
  };

  const handleExportPdf = () => {
    if (!report) return;
    const win = window.open('', '_blank', 'width=980,height=840');
    if (!win) {
      toast?.('Pop-up blocked. Allow pop-ups to print the Attainment Report PDF.', 'error');
      return;
    }
    const esc = (v) => String(v == null ? '' : v).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    const s = report.settings || DEFAULT_SETTINGS;
    const coRowsHtml = (report.coTable || []).map((r) => `
      <tr>
        <td><strong>${esc(r.coCode)}</strong></td>
        <td style="text-align:center;">${r.internalLevel != null ? esc(r.internalLevel) : '—'} (${esc(r.percentAttainingInternal)}%)</td>
        <td style="text-align:center;">${r.externalLevel != null ? esc(r.externalLevel) : '—'} (${esc(r.percentAttainingExternal)}%)</td>
        <td style="text-align:center;font-weight:700;">${esc(Number(r.finalLevel).toFixed(2))}</td>
      </tr>
    `).join('');
    const poRowsHtml = (report.poTable || []).map((r) => `
      <tr>
        <td><strong>${esc(r.poCode)}</strong></td>
        <td style="text-align:center;">${esc(Number(r.weightedNumerator).toFixed(2))}</td>
        <td style="text-align:center;">${esc(r.mappingSum)}</td>
        <td style="text-align:center;font-weight:700;">${esc(Number(r.attainment).toFixed(2))}</td>
      </tr>
    `).join('');

    win.document.open();
    win.document.write(`<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <title>${esc(report.courseId)}-Attainment-Report</title>
  <style>
    @page { size: A4 portrait; margin: 16mm; }
    body { font-family: 'Times New Roman', serif; color: #000; background: #fff; font-size: 11pt; line-height: 1.4; }
    table { width: 100%; border-collapse: collapse; margin: 10px 0 18px; }
    th, td { border: 1px solid #000; padding: 5px 8px; }
    th { background: #F3F4F6; }
  </style>
</head>
<body>
  <h2 style="text-align:center;margin:0 0 6px;">CO-PO ATTAINMENT REPORT</h2>
  <p style="text-align:center;margin:0 0 14px;"><strong>${esc(report.courseId)} — ${esc(report.courseName)}</strong> · Semester: ${esc(report.semester || 'ALL')}</p>
  <p style="font-size:10pt;border:1px solid #000;padding:6px 10px;">
    <strong>Thresholds &amp; Weights:</strong> Target &ge; ${esc(s.targetPercent)}% | Level 3 &ge; ${esc(s.level3Threshold)}% | Level 2 &ge; ${esc(s.level2Threshold)}% | Level 1 &ge; ${esc(s.level1Threshold)}% | Internal ${esc(s.internalWeight)}% / External ${esc(s.externalWeight)}%
  </p>
  <h3>1. Course Outcome (CO) Attainment</h3>
  <table>
    <thead><tr><th>CO</th><th>Internal (Level / %)</th><th>External (Level / %)</th><th>Final Level (0-3)</th></tr></thead>
    <tbody>${coRowsHtml}</tbody>
  </table>
  <h3>2. Program Outcome &amp; PSO Attainment</h3>
  <table>
    <thead><tr><th>PO / PSO</th><th>&Sigma;(CO &times; Map)</th><th>&Sigma;(Map)</th><th>Attainment (0-3)</th></tr></thead>
    <tbody>${poRowsHtml}</tbody>
  </table>
  <script>setTimeout(function(){ window.focus(); window.print(); }, 220);</script>
</body>
</html>`);
    win.document.close();
  };

  if (loading && courses.length === 0) return <SkeletonList count={4} />;
  if (error && courses.length === 0) return <StatePanel kind="error" title="Could not load attainment workspace" message={error} onRetry={loadCourses} />;

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
      <PageHeader
        title="CO-PO Attainment"
        subtitle="Configure mapping matrices, upload roll-number marks CSVs, compute weighted direct attainment, and export reports."
      />

      {courses.length === 0 ? (
        <StatePanel
          kind="empty"
          title="No courses in your scope"
          message={isHodOrAdmin ? 'Create courses in Curriculum to start tracking attainment.' : 'Ask your HOD to allocate a course to you under Course Allocation.'}
        />
      ) : (
        <>
          {/* Scope & Navigation Bar */}
          <div className="card" style={{ padding: '16px 20px', display: 'flex', flexWrap: 'wrap', gap: '12px', alignItems: 'flex-end', justifyContent: 'space-between' }}>
            <div style={{ display: 'flex', gap: '12px', flexWrap: 'wrap', flex: 1 }}>
              <div style={{ minWidth: '260px', flex: '1 1 260px' }}>
                <label className="form-label">Course</label>
                <select
                  className="form-input"
                  value={selectedCourseId}
                  onChange={(e) => setSelectedCourseId(e.target.value)}
                >
                  {courses.map((c) => (
                    <option key={c.courseId} value={c.courseId}>
                      {c.courseId} — {c.courseName}
                    </option>
                  ))}
                </select>
              </div>
              <div style={{ minWidth: '180px' }}>
                <label className="form-label">Semester Filter (Optional)</label>
                <input
                  className="form-input"
                  placeholder="e.g. 2026-27 ODD"
                  value={semester}
                  onChange={(e) => setSemester(e.target.value)}
                />
              </div>
            </div>

            <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
              {[
                { id: 'report', label: 'Attainment Report' },
                { id: 'matrix', label: 'CO-PO Matrix' },
                { id: 'marks', label: 'Marks & CSV Import' },
                { id: 'settings', label: 'Thresholds & Weights' },
              ].map((t) => (
                <button
                  key={t.id}
                  type="button"
                  className={subTab === t.id ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                  onClick={() => setSubTab(t.id)}
                >
                  {t.label}
                </button>
              ))}
            </div>
          </div>

          {/* SUBTAB 1: REPORT & CHARTS */}
          {subTab === 'report' && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '18px' }}>
              <div className="card" style={{ padding: '16px 20px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '12px' }}>
                <div style={{ fontSize: '13.5px', color: 'var(--text-muted)' }}>
                  Active rule: Student attains CO when score &ge; <strong>{settingsForm.targetPercent}%</strong> · Internal{' '}
                  <strong>{settingsForm.internalWeight}%</strong> / External <strong>{settingsForm.externalWeight}%</strong>
                </div>
                <button type="button" className="btn btn-primary btn-sm" onClick={handleExportPdf} disabled={!report}>
                  Export Attainment PDF
                </button>
              </div>

              {!report ? (
                <SkeletonList count={3} />
              ) : (
                <>
                  <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(340px, 1fr))', gap: '16px' }}>
                    <HorizontalBarChart
                      title="CO Attainment Levels (0 – 3)"
                      rows={report.coTable || []}
                      labelKey="coCode"
                      valueKey="finalLevel"
                    />
                    <HorizontalBarChart
                      title="PO / PSO Attainment Levels (0 – 3)"
                      rows={report.poTable || []}
                      labelKey="poCode"
                      valueKey="attainment"
                    />
                  </div>

                  {/* CO Attainment Table */}
                  <div className="card" style={{ padding: '20px', overflowX: 'auto' }}>
                    <h3 style={{ margin: '0 0 12px 0', fontSize: '16px', fontWeight: 700 }}>Course Outcome (CO) Attainment Working</h3>
                    <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '13px' }}>
                      <thead>
                        <tr style={{ background: 'var(--canvas)', textAlign: 'left' }}>
                          <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>CO</th>
                          <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>Internal Assessments</th>
                          <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>Internal Level</th>
                          <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>External Level</th>
                          <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>Final Weighted Level</th>
                        </tr>
                      </thead>
                      <tbody>
                        {(report.coTable || []).map((row) => (
                          <tr key={row.coCode} style={{ borderBottom: '1px solid var(--border-subtle)' }}>
                            <td style={{ padding: '10px', fontWeight: 700 }}>{row.coCode}</td>
                            <td style={{ padding: '10px', color: 'var(--text-muted)' }}>
                              {(row.assessments || []).length === 0
                                ? 'No scores uploaded'
                                : row.assessments.map((a) => `${a.assessmentName}: ${a.studentsAttaining}/${a.studentsEvaluated} (${a.percentAttaining}% → L${a.level})`).join(' · ')}
                            </td>
                            <td style={{ padding: '10px' }}>
                              {row.internalLevel != null ? `${Number(row.internalLevel).toFixed(2)} (${row.percentAttainingInternal}%)` : '—'}
                            </td>
                            <td style={{ padding: '10px' }}>
                              {row.externalLevel != null ? `${Number(row.externalLevel).toFixed(2)} (${row.percentAttainingExternal}%)` : '—'}
                            </td>
                            <td style={{ padding: '10px', fontWeight: 700, color: 'var(--primary)' }}>
                              {Number(row.finalLevel || 0).toFixed(2)}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  {/* PO / PSO Attainment Table */}
                  <div className="card" style={{ padding: '20px', overflowX: 'auto' }}>
                    <h3 style={{ margin: '0 0 12px 0', fontSize: '16px', fontWeight: 700 }}>
                      Program Outcome (PO / PSO) Attainment — &Sigma;(CO Level &times; Mapping) / &Sigma;(Mapping)
                    </h3>
                    <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '13px' }}>
                      <thead>
                        <tr style={{ background: 'var(--canvas)', textAlign: 'left' }}>
                          <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>PO / PSO</th>
                          <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>&Sigma;(CO &times; Map)</th>
                          <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>&Sigma;(Mapping)</th>
                          <th style={{ padding: '10px', borderBottom: '1px solid var(--border)' }}>Attainment Level</th>
                        </tr>
                      </thead>
                      <tbody>
                        {(report.poTable || []).map((row) => (
                          <tr key={row.poCode} style={{ borderBottom: '1px solid var(--border-subtle)' }}>
                            <td style={{ padding: '10px', fontWeight: 700 }}>{row.poCode}</td>
                            <td style={{ padding: '10px', fontFamily: 'var(--font-mono)' }}>{Number(row.weightedNumerator || 0).toFixed(2)}</td>
                            <td style={{ padding: '10px', fontFamily: 'var(--font-mono)' }}>{row.mappingSum ?? 0}</td>
                            <td style={{ padding: '10px', fontWeight: 700, color: 'var(--primary)' }}>{Number(row.attainment || 0).toFixed(2)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </>
              )}
            </div>
          )}

          {/* SUBTAB 2: CO-PO MATRIX EDITOR */}
          {subTab === 'matrix' && (
            <div className="card" style={{ padding: '22px', display: 'flex', flexDirection: 'column', gap: '16px' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '12px' }}>
                <div>
                  <h3 style={{ margin: 0, fontSize: '17px', fontWeight: 700 }}>CO–PO &amp; PSO Articulation Matrix (0 – 3)</h3>
                  <p style={{ margin: '4px 0 0 0', fontSize: '13px', color: 'var(--text-muted)' }}>
                    0 = None, 1 = Slight (Low), 2 = Moderate (Medium), 3 = Substantial (High)
                  </p>
                </div>
                <button type="button" className="btn btn-primary btn-sm" onClick={handleSaveMatrix} disabled={savingMatrix}>
                  {savingMatrix ? 'Saving Matrix…' : 'Save Matrix'}
                </button>
              </div>

              <div style={{ overflowX: 'auto' }}>
                <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '12.5px' }}>
                  <thead>
                    <tr style={{ background: 'var(--canvas)' }}>
                      <th style={{ padding: '8px 10px', border: '1px solid var(--border)', textAlign: 'left' }}>CO</th>
                      {(matrixState.pos || []).map((po) => (
                        <th key={po} style={{ padding: '8px 6px', border: '1px solid var(--border)', textAlign: 'center' }}>{po}</th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {(matrixState.cos || []).map((co) => (
                      <tr key={co}>
                        <td style={{ padding: '8px 10px', border: '1px solid var(--border)', fontWeight: 700 }}>{co}</td>
                        {(matrixState.pos || []).map((po) => {
                          const key = `${co}_${po}`;
                          const val = matrixState.matrix?.[key] ?? 0;
                          return (
                            <td key={key} style={{ padding: '4px', border: '1px solid var(--border)', textAlign: 'center' }}>
                              <select
                                aria-label={`${co} to ${po} mapping level`}
                                value={val}
                                onChange={(e) => handleMatrixCellChange(co, po, e.target.value)}
                                style={{
                                  padding: '4px 6px',
                                  borderRadius: '6px',
                                  border: '1px solid var(--border)',
                                  fontWeight: val > 0 ? 700 : 400,
                                  background: val === 3 ? '#E3ECFD' : val === 2 ? '#EEF6EE' : val === 1 ? '#FFF8E1' : '#FFFFFF',
                                }}
                              >
                                <option value={0}>0</option>
                                <option value={1}>1</option>
                                <option value={2}>2</option>
                                <option value={3}>3</option>
                              </select>
                            </td>
                          );
                        })}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {/* SUBTAB 3: ASSESSMENTS & CSV IMPORT */}
          {subTab === 'marks' && (
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(360px, 1fr))', gap: '18px' }}>
              <div className="card" style={{ padding: '20px', display: 'flex', flexDirection: 'column', gap: '14px' }}>
                <h3 style={{ margin: 0, fontSize: '16px', fontWeight: 700 }}>1. Create Assessment</h3>
                <form onSubmit={handleCreateAssessment} style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                  <div>
                    <label className="form-label">Assessment Name *</label>
                    <input
                      className="form-input"
                      required
                      placeholder="e.g. CAT-1 December 2026"
                      value={newAssessment.name}
                      onChange={(e) => setNewAssessment({ ...newAssessment, name: e.target.value })}
                    />
                  </div>
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }}>
                    <div>
                      <label className="form-label">Type *</label>
                      <select
                        className="form-input"
                        value={newAssessment.type}
                        onChange={(e) => setNewAssessment({ ...newAssessment, type: e.target.value })}
                      >
                        <option value="CAT1">CAT1 (Internal)</option>
                        <option value="CAT2">CAT2 (Internal)</option>
                        <option value="ASSIGNMENT">Assignment (Internal)</option>
                        <option value="ESE">End Semester (External)</option>
                      </select>
                    </div>
                    <div>
                      <label className="form-label">Max Marks *</label>
                      <input
                        className="form-input"
                        type="number"
                        min={1}
                        required
                        value={newAssessment.maxMarks}
                        onChange={(e) => setNewAssessment({ ...newAssessment, maxMarks: e.target.value })}
                      />
                    </div>
                  </div>
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }}>
                    <div>
                      <label className="form-label">Link Question Paper (for CO Map)</label>
                      <select
                        className="form-input"
                        value={newAssessment.examId}
                        onChange={(e) => setNewAssessment({ ...newAssessment, examId: e.target.value })}
                      >
                        <option value="">None (Use CO1..CO5 headers in CSV)</option>
                        {courseExams.map((p) => (
                          <option key={p.id} value={p.id}>
                            {p.paperCode || p.title}
                          </option>
                        ))}
                      </select>
                    </div>
                    <div>
                      <label className="form-label">Semester *</label>
                      <input
                        className="form-input"
                        required
                        value={newAssessment.semester}
                        onChange={(e) => setNewAssessment({ ...newAssessment, semester: e.target.value })}
                      />
                    </div>
                  </div>
                  <button type="submit" className="btn btn-primary btn-sm" disabled={creatingAssessment}>
                    {creatingAssessment ? 'Creating…' : 'Create Assessment'}
                  </button>
                </form>

                {assessments.length > 0 && (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '8px', marginTop: '6px' }}>
                    <div style={{ fontSize: '12.5px', fontWeight: 700, color: 'var(--text-muted)' }}>Existing Assessments</div>
                    {assessments.map((a) => (
                      <div key={a.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '8px 12px', borderRadius: '10px', border: '1px solid var(--border)' }}>
                        <div>
                          <div style={{ fontWeight: 600, fontSize: '13px' }}>{a.name}</div>
                          <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                            {a.type} · {a.semester} · {a.scoreRowCount} score rows
                            {a.examPaperCode ? ` · Paper ${a.examPaperCode}` : ''}
                          </div>
                        </div>
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          style={{ color: 'var(--danger-edge, #B42318)' }}
                          onClick={() => handleDeleteAssessment(a.id, a.name)}
                        >
                          Delete
                        </button>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <div className="card" style={{ padding: '20px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
                <h3 style={{ margin: 0, fontSize: '16px', fontWeight: 700 }}>2. Import Student Marks CSV</h3>
                <p style={{ margin: 0, fontSize: '12.5px', color: 'var(--text-muted)' }}>
                  Privacy rule: Upload <strong>roll_no</strong> only (no student names). Headers match linked paper question numbers (e.g. <code>roll_no,A1,A2,B11a</code>) or direct CO columns (<code>roll_no,CO1,CO2</code>).
                </p>
                <div>
                  <label className="form-label">Target Assessment</label>
                  <select className="form-input" value={importTargetId} onChange={(e) => setImportTargetId(e.target.value)}>
                    <option value="">Select assessment…</option>
                    {assessments.map((a) => (
                      <option key={a.id} value={a.id}>
                        {a.name} ({a.type} · {a.semester})
                      </option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="form-label">Upload .csv File</label>
                  <input type="file" accept=".csv,text/csv" onChange={handleFileInput} />
                </div>
                <div>
                  <label className="form-label">Or Paste CSV</label>
                  <textarea
                    rows={7}
                    className="form-input"
                    style={{ fontFamily: 'var(--font-mono)', fontSize: '12px' }}
                    placeholder={'roll_no,A1,A2,B11a,B13a\n21CS001,2,2,10,11\n21CS002,1,2,9,12'}
                    value={csvText}
                    onChange={(e) => setCsvText(e.target.value)}
                  />
                </div>
                {importErrors.length > 0 && (
                  <div style={{ background: '#FDECEB', border: '1px solid #F5C2BE', borderRadius: '10px', padding: '10px 12px', color: '#B42318', fontSize: '12px' }}>
                    <strong>Row validation errors:</strong>
                    <ul style={{ margin: '6px 0 0 18px', padding: 0 }}>
                      {importErrors.slice(0, 10).map((err, i) => (
                        <li key={i}>Row {err.row} ({err.column}): {err.message}</li>
                      ))}
                    </ul>
                  </div>
                )}
                <button type="button" className="btn btn-primary btn-sm" onClick={() => submitCsvImport(csvText)} disabled={importingCsv || !importTargetId}>
                  {importingCsv ? 'Importing…' : 'Import CSV Scores'}
                </button>
              </div>
            </div>
          )}

          {/* SUBTAB 4: SETTINGS (THRESHOLDS & WEIGHTS WITH DEFAULTS SHOWN) */}
          {subTab === 'settings' && (
            <form onSubmit={handleSaveSettings} className="card" style={{ padding: '22px', maxWidth: '680px', display: 'flex', flexDirection: 'column', gap: '16px' }}>
              <div>
                <h3 style={{ margin: 0, fontSize: '17px', fontWeight: 700 }}>Course Attainment Thresholds &amp; Weights</h3>
                <p style={{ margin: '4px 0 0 0', fontSize: '13px', color: 'var(--text-muted)' }}>
                  Defaults: Target = 60%, Level 3 &ge; 70%, Level 2 &ge; 60%, Level 1 &ge; 50%, Internal 40% / External 60%.
                </p>
              </div>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: '14px' }}>
                <div>
                  <label className="form-label">Target Percentage (%)</label>
                  <input type="number" step="0.5" min="1" max="100" className="form-input" value={settingsForm.targetPercent} onChange={(e) => setSettingsForm({ ...settingsForm, targetPercent: e.target.value })} />
                </div>
                <div>
                  <label className="form-label">Level 3 Threshold (%)</label>
                  <input type="number" step="0.5" min="1" max="100" className="form-input" value={settingsForm.level3Threshold} onChange={(e) => setSettingsForm({ ...settingsForm, level3Threshold: e.target.value })} />
                </div>
                <div>
                  <label className="form-label">Level 2 Threshold (%)</label>
                  <input type="number" step="0.5" min="1" max="100" className="form-input" value={settingsForm.level2Threshold} onChange={(e) => setSettingsForm({ ...settingsForm, level2Threshold: e.target.value })} />
                </div>
                <div>
                  <label className="form-label">Level 1 Threshold (%)</label>
                  <input type="number" step="0.5" min="1" max="100" className="form-input" value={settingsForm.level1Threshold} onChange={(e) => setSettingsForm({ ...settingsForm, level1Threshold: e.target.value })} />
                </div>
                <div>
                  <label className="form-label">Internal Weight (%)</label>
                  <input type="number" step="1" min="0" max="100" className="form-input" value={settingsForm.internalWeight} onChange={(e) => setSettingsForm({ ...settingsForm, internalWeight: e.target.value })} />
                </div>
                <div>
                  <label className="form-label">External Weight (%)</label>
                  <input type="number" step="1" min="0" max="100" className="form-input" value={settingsForm.externalWeight} onChange={(e) => setSettingsForm({ ...settingsForm, externalWeight: e.target.value })} />
                </div>
              </div>
              <div style={{ display: 'flex', gap: '10px' }}>
                <button type="submit" className="btn btn-primary btn-sm" disabled={savingSettings}>
                  {savingSettings ? 'Saving…' : 'Save Course Settings'}
                </button>
                <button type="button" className="btn btn-secondary btn-sm" onClick={() => setSettingsForm(DEFAULT_SETTINGS)}>
                  Reset to Defaults
                </button>
              </div>
            </form>
          )}
        </>
      )}
    </div>
  );
};

export default AttainmentPage;
