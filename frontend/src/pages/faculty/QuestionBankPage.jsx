import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../../components/PageHeader';
import { SkeletonList } from '../../components/Skeleton';
import StatePanel from '../../components/StatePanel';
import { useToast } from '../../components/Notifications';

const STATUS_BADGE = {
  APPROVED:         { label: 'Approved',         cls: 'badge badge-green' },
  PENDING_APPROVAL: { label: 'Pending Approval', cls: 'badge badge-amber' },
  DRAFT:            { label: 'Draft',            cls: 'badge badge-gray' },
  RETIRED:          { label: 'Retired',          cls: 'badge badge-gray' },
};

const QuestionBankPage = ({ currentUser }) => {
  const toast = useToast();
  const role = String(currentUser?.role || '').toUpperCase();
  const isHodOrAdmin = role === 'ROLE_HOD' || role === 'ROLE_ADMIN';

  const [items, setItems] = useState([]);
  const [total, setTotal] = useState(0);
  const [coolingHiddenCount, setCoolingHiddenCount] = useState(0);
  const [cooldownWindow, setCooldownWindow] = useState(2);
  const [courses, setCourses] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Filters
  const [courseFilter, setCourseFilter] = useState('ALL');
  const [unitFilter, setUnitFilter] = useState('');
  const [coFilter, setCoFilter] = useState('ALL');
  const [kFilter, setKFilter] = useState('ALL');
  const [marksFilter, setMarksFilter] = useState('');
  const [partFilter, setPartFilter] = useState('ALL');
  const [sourceFilter, setSourceFilter] = useState('ALL');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [keyword, setKeyword] = useState('');
  const [showCooling, setShowCooling] = useState(false);
  const [sortOrder, setSortOrder] = useState('lru');

  // Manual Add modal
  const [showAdd, setShowAdd] = useState(false);
  const [savingAdd, setSavingAdd] = useState(false);
  const [addForm, setAddForm] = useState({
    courseId: '',
    part: 'A',
    unit: 1,
    co: 'CO1',
    kLevel: 'K1',
    marks: 2,
    stem: '',
    useSubparts: false,
    subpart1Text: '',
    subpart1Marks: 7,
    subpart2Text: '',
    subpart2Marks: 6,
  });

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
      .then((list) => {
        const arr = Array.isArray(list) ? list : [];
        setCourses(arr);
        if (arr.length > 0 && !addForm.courseId) {
          setAddForm((p) => ({ ...p, courseId: arr[0].courseId }));
        }
      })
      .catch(() => setCourses([]));
  }, [authHeaders]); // eslint-disable-line react-hooks/exhaustive-deps

  const loadBank = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const params = new URLSearchParams({
        sort: sortOrder,
        showCooling: String(showCooling),
        size: '50',
      });
      if (courseFilter !== 'ALL') params.set('course', courseFilter);
      if (unitFilter) params.set('unit', unitFilter);
      if (coFilter !== 'ALL') params.set('co', coFilter);
      if (kFilter !== 'ALL') params.set('kLevel', kFilter);
      if (marksFilter) params.set('marks', marksFilter);
      if (partFilter !== 'ALL') params.set('part', partFilter);
      if (sourceFilter !== 'ALL') params.set('source', sourceFilter);
      if (statusFilter !== 'ALL') params.set('status', statusFilter);
      if (keyword.trim()) params.set('q', keyword.trim());

      const res = await fetch(`http://localhost:8080/api/question-bank?${params.toString()}`, {
        headers: authHeaders,
      });
      if (!res.ok) {
        const d = await res.json().catch(() => ({}));
        throw new Error(d.error || 'Could not load question bank.');
      }
      const data = await res.json();
      setItems(Array.isArray(data.items) ? data.items : []);
      setTotal(Number(data.total || 0));
      setCoolingHiddenCount(Number(data.coolingHiddenCount || 0));
      setCooldownWindow(Number(data.cooldownWindow || 2));
    } catch (err) {
      setError(err.message || 'Network error loading question bank.');
    } finally {
      setLoading(false);
    }
  }, [courseFilter, unitFilter, coFilter, kFilter, marksFilter, partFilter, sourceFilter, statusFilter, keyword, showCooling, sortOrder, authHeaders]);

  useEffect(() => {
    const t = setTimeout(loadBank, 150);
    return () => clearTimeout(t);
  }, [loadBank]);

  const handleManualAdd = async (e) => {
    e.preventDefault();
    setSavingAdd(true);
    try {
      const payload = {
        courseId: addForm.courseId,
        part: addForm.part,
        unit: Number(addForm.unit),
        co: addForm.co,
        kLevel: addForm.kLevel,
        bloom: addForm.kLevel,
        marks: Number(addForm.marks),
        stem: addForm.useSubparts ? '' : addForm.stem,
        subparts: addForm.useSubparts
          ? [
              { text: addForm.subpart1Text, marks: Number(addForm.subpart1Marks) },
              { text: addForm.subpart2Text, marks: Number(addForm.subpart2Marks) },
            ].filter((s) => s.text.trim())
          : [],
        source: 'MANUAL',
      };
      const res = await fetch('http://localhost:8080/api/question-bank', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify(payload),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || 'Could not add question.');
      toast?.(
        data.status === 'APPROVED'
          ? 'Question added and approved in the bank.'
          : 'Question submitted for HOD approval.',
        'success'
      );
      setShowAdd(false);
      setAddForm((p) => ({ ...p, stem: '', subpart1Text: '', subpart2Text: '' }));
      loadBank();
    } catch (err) {
      toast?.(err.message || 'Failed to add question.', 'error');
    } finally {
      setSavingAdd(false);
    }
  };

  const handleStatusAction = async (id, action) => {
    try {
      const res = await fetch(`http://localhost:8080/api/question-bank/${id}/${action}`, {
        method: 'POST',
        headers: authHeaders,
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || data.message || `Failed to ${action} question.`);
      toast?.(action === 'approve' ? 'Question approved.' : 'Question retired.', 'success');
      loadBank();
    } catch (err) {
      toast?.(err.message || 'Action failed.', 'error');
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', width: '100%' }}>
      <PageHeader
        title="Question Bank"
        description="Verified repository of OBE-tagged questions with LRU fairness and cooldown tracking."
        actions={
          <button type="button" className="btn btn-primary btn-sm" onClick={() => setShowAdd(true)}>
            + Add Question
          </button>
        }
      />

      <div style={{ display: 'grid', gridTemplateColumns: '280px minmax(0, 1fr)', gap: '18px', alignItems: 'start' }} className="nx-qb-grid">
        {/* Filter Sidebar */}
        <aside className="card" style={{ padding: '18px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
          <div style={{ fontSize: '12px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.06em', color: 'var(--text-muted)' }}>
            Filters
          </div>
          <div>
            <label className="form-label">Keyword</label>
            <input
              type="search"
              className="form-input"
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="Search stem text…"
            />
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
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
            <div>
              <label className="form-label">Part</label>
              <select className="form-input" value={partFilter} onChange={(e) => setPartFilter(e.target.value)}>
                <option value="ALL">All</option>
                <option value="A">Part A</option>
                <option value="B">Part B</option>
                <option value="C">Part C</option>
              </select>
            </div>
            <div>
              <label className="form-label">Unit</label>
              <select className="form-input" value={unitFilter} onChange={(e) => setUnitFilter(e.target.value)}>
                <option value="">All</option>
                {[1, 2, 3, 4, 5].map((u) => <option key={u} value={u}>Unit {u}</option>)}
              </select>
            </div>
            <div>
              <label className="form-label">CO</label>
              <select className="form-input" value={coFilter} onChange={(e) => setCoFilter(e.target.value)}>
                <option value="ALL">All</option>
                {['CO1', 'CO2', 'CO3', 'CO4', 'CO5'].map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            </div>
            <div>
              <label className="form-label">K Level</label>
              <select className="form-input" value={kFilter} onChange={(e) => setKFilter(e.target.value)}>
                <option value="ALL">All</option>
                {['K1', 'K2', 'K3', 'K4', 'K5', 'K6'].map((k) => <option key={k} value={k}>{k}</option>)}
              </select>
            </div>
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
            <div>
              <label className="form-label">Marks</label>
              <select className="form-input" value={marksFilter} onChange={(e) => setMarksFilter(e.target.value)}>
                <option value="">All</option>
                {[2, 13, 15, 16].map((m) => <option key={m} value={m}>{m}</option>)}
              </select>
            </div>
            <div>
              <label className="form-label">Source</label>
              <select className="form-input" value={sourceFilter} onChange={(e) => setSourceFilter(e.target.value)}>
                <option value="ALL">All</option>
                <option value="ARCHIVE">Archive</option>
                <option value="MANUAL">Manual</option>
                <option value="GENERATED_PAPER">Generated</option>
              </select>
            </div>
          </div>
          <div>
            <label className="form-label">Status</label>
            <select className="form-input" value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
              <option value="ALL">All Visible</option>
              <option value="APPROVED">Approved</option>
              <option value="PENDING_APPROVAL">Pending Approval</option>
              <option value="RETIRED">Retired</option>
            </select>
          </div>
          <div>
            <label className="form-label">Sort Order</label>
            <select className="form-input" value={sortOrder} onChange={(e) => setSortOrder(e.target.value)}>
              <option value="lru">Least recently used first</option>
              <option value="recent">Newest added first</option>
            </select>
          </div>

          <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '13px', cursor: 'pointer', paddingTop: '6px', borderTop: '1px solid var(--border-subtle)' }}>
            <input
              type="checkbox"
              checked={showCooling}
              onChange={(e) => setShowCooling(e.target.checked)}
              style={{ accentColor: 'var(--primary)' }}
            />
            <span>Show cooling questions ({coolingHiddenCount} hidden)</span>
          </label>
          <div style={{ fontSize: '11.5px', color: 'var(--text-muted)' }}>
            Cooldown hides questions used in the last {cooldownWindow} exams of the same course and exam type.
          </div>
        </aside>

        {/* Main Question Cards */}
        <section style={{ display: 'flex', flexDirection: 'column', gap: '12px', minWidth: 0 }}>
          {loading ? (
            <div className="card" style={{ padding: '24px' }}><SkeletonList rows={5} /></div>
          ) : error ? (
            <StatePanel variant="error" title="Could not load Question Bank" message={error} onRetry={loadBank} />
          ) : items.length === 0 ? (
            <StatePanel
              variant="empty"
              title="No bank questions match these filters"
              message="Promote confirmed questions from Curriculum → Historical Papers Archive or add a question manually."
            />
          ) : (
            <>
              <div style={{ fontSize: '12.5px', color: 'var(--text-muted)', fontFamily: 'var(--font-mono)' }}>
                Showing {items.length} of {total} questions {coolingHiddenCount > 0 && !showCooling ? `(${coolingHiddenCount} cooling hidden)` : ''}
              </div>
              {items.map((q) => {
                const st = STATUS_BADGE[q.status] || STATUS_BADGE.DRAFT;
                return (
                  <div key={q.id} className="card" style={{ padding: '18px 22px', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                      <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', alignItems: 'center' }}>
                        <span className="badge badge-code">{q.courseId}</span>
                        <span className="badge badge-blue">Part {q.part} · {q.marks}m</span>
                        <span className="badge badge-gray">Unit {q.unit}</span>
                        <span className="badge badge-gray">{q.co}</span>
                        <span className="badge badge-gray">{q.kLevel}</span>
                        <span className="badge badge-gray">{q.source}</span>
                        <span className={st.cls}>{st.label}</span>
                        {q.cooling && <span className="badge badge-amber">Cooling</span>}
                      </div>
                      <span style={{ fontSize: '12px', color: 'var(--text-muted)', fontFamily: 'var(--font-mono)' }}>
                        {q.usageSummary}
                      </span>
                    </div>

                    <div style={{ fontSize: '14.5px', lineHeight: 1.55, color: 'var(--text)' }}>
                      {q.subparts && q.subparts.length > 0 ? (
                        <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                          {q.subparts.map((sp, i) => (
                            <div key={i}>
                              <strong>({['i', 'ii', 'iii', 'iv'][i] || i + 1})</strong> {sp.text} <span style={{ color: 'var(--text-muted)' }}>({sp.marks})</span>
                            </div>
                          ))}
                        </div>
                      ) : (
                        q.stem
                      )}
                    </div>

                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '10px', borderTop: '1px solid var(--border-subtle)', paddingTop: '8px', fontSize: '12px', color: 'var(--text-muted)' }}>
                      <span>Added by {q.createdBy}{q.approvedBy ? ` · Approved by ${q.approvedBy}` : ''}</span>
                      {isHodOrAdmin && (
                        <div style={{ display: 'flex', gap: '8px' }}>
                          {q.status === 'PENDING_APPROVAL' && (
                            <button type="button" className="btn btn-success btn-sm" onClick={() => handleStatusAction(q.id, 'approve')}>
                              Approve
                            </button>
                          )}
                          {q.status !== 'RETIRED' && (
                            <button type="button" className="btn btn-secondary btn-sm" onClick={() => handleStatusAction(q.id, 'retire')}>
                              Retire
                            </button>
                          )}
                        </div>
                      )}
                    </div>
                  </div>
                );
              })}
            </>
          )}
        </section>
      </div>

      {/* Manual Add Question Modal */}
      {showAdd && (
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
          onClick={(e) => { if (e.target === e.currentTarget) setShowAdd(false); }}
        >
          <form
            onSubmit={handleManualAdd}
            className="card"
            style={{ width: '100%', maxWidth: '640px', maxHeight: '88vh', overflowY: 'auto', padding: '24px', display: 'flex', flexDirection: 'column', gap: '14px' }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <h3 style={{ margin: 0, fontFamily: 'var(--font-serif)', fontSize: '21px' }}>
                Add Question to Bank
              </h3>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setShowAdd(false)}>Close</button>
            </div>
            <p style={{ margin: 0, fontSize: '12.5px', color: 'var(--text-muted)' }}>
              {isHodOrAdmin
                ? 'HOD/Admin submissions are approved immediately.'
                : 'Faculty submissions start in Pending Approval until reviewed by your HOD or Admin.'}
            </p>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(140px, 1fr))', gap: '10px' }}>
              <div>
                <label className="form-label">Course *</label>
                <select className="form-input" value={addForm.courseId} onChange={(e) => setAddForm((p) => ({ ...p, courseId: e.target.value }))} required>
                  {courses.map((c) => <option key={c.courseId} value={c.courseId}>{c.courseId}</option>)}
                </select>
              </div>
              <div>
                <label className="form-label">Part *</label>
                <select className="form-input" value={addForm.part} onChange={(e) => setAddForm((p) => ({ ...p, part: e.target.value }))}>
                  <option value="A">Part A</option>
                  <option value="B">Part B</option>
                  <option value="C">Part C</option>
                </select>
              </div>
              <div>
                <label className="form-label">Unit *</label>
                <select className="form-input" value={addForm.unit} onChange={(e) => setAddForm((p) => ({ ...p, unit: Number(e.target.value) }))}>
                  {[1, 2, 3, 4, 5].map((u) => <option key={u} value={u}>Unit {u}</option>)}
                </select>
              </div>
              <div>
                <label className="form-label">CO *</label>
                <select className="form-input" value={addForm.co} onChange={(e) => setAddForm((p) => ({ ...p, co: e.target.value }))}>
                  {['CO1', 'CO2', 'CO3', 'CO4', 'CO5'].map((c) => <option key={c} value={c}>{c}</option>)}
                </select>
              </div>
              <div>
                <label className="form-label">K Level *</label>
                <select className="form-input" value={addForm.kLevel} onChange={(e) => setAddForm((p) => ({ ...p, kLevel: e.target.value }))}>
                  {['K1', 'K2', 'K3', 'K4', 'K5', 'K6'].map((k) => <option key={k} value={k}>{k}</option>)}
                </select>
              </div>
              <div>
                <label className="form-label">Marks *</label>
                <input type="number" min={1} max={30} className="form-input" value={addForm.marks} onChange={(e) => setAddForm((p) => ({ ...p, marks: Number(e.target.value) }))} required />
              </div>
            </div>

            <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '13px', cursor: 'pointer' }}>
              <input type="checkbox" checked={addForm.useSubparts} onChange={(e) => setAddForm((p) => ({ ...p, useSubparts: e.target.checked }))} />
              <span>Two sub-parts (i) and (ii)</span>
            </label>

            {!addForm.useSubparts ? (
              <div>
                <label className="form-label">Question Text *</label>
                <textarea
                  className="form-input"
                  rows={4}
                  required
                  value={addForm.stem}
                  onChange={(e) => setAddForm((p) => ({ ...p, stem: e.target.value }))}
                  placeholder="Enter clean exam question stem…"
                />
              </div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                <div style={{ display: 'flex', gap: '8px' }}>
                  <input className="form-input" placeholder="Sub-part (i) text" value={addForm.subpart1Text} onChange={(e) => setAddForm((p) => ({ ...p, subpart1Text: e.target.value }))} required />
                  <input type="number" className="form-input" style={{ width: '90px' }} value={addForm.subpart1Marks} onChange={(e) => setAddForm((p) => ({ ...p, subpart1Marks: e.target.value }))} required />
                </div>
                <div style={{ display: 'flex', gap: '8px' }}>
                  <input className="form-input" placeholder="Sub-part (ii) text" value={addForm.subpart2Text} onChange={(e) => setAddForm((p) => ({ ...p, subpart2Text: e.target.value }))} required />
                  <input type="number" className="form-input" style={{ width: '90px' }} value={addForm.subpart2Marks} onChange={(e) => setAddForm((p) => ({ ...p, subpart2Marks: e.target.value }))} required />
                </div>
              </div>
            )}

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setShowAdd(false)}>Cancel</button>
              <button type="submit" className="btn btn-primary btn-sm" disabled={savingAdd}>
                {savingAdd ? 'Saving…' : 'Save Question'}
              </button>
            </div>
          </form>
        </div>
      )}

      <style>{`
        @media (max-width: 920px) {
          .nx-qb-grid { grid-template-columns: 1fr !important; }
        }
      `}</style>
    </div>
  );
};

export default QuestionBankPage;
