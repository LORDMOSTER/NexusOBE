import React, { useContext, useState, useEffect, useCallback } from 'react';
import { SettingsContext } from '../context/SettingsContext';
import { useToast, useConfirm } from '../components/Notifications';
import PageHeader from '../components/PageHeader';
import { SkeletonList } from '../components/Skeleton';
import StatePanel from '../components/StatePanel';
import StickySaveBar from '../components/StickySaveBar';

const SECTIONS = [
  { id: 'branding',    label: 'Branding',    desc: 'Portal header text shown across both portals' },
  { id: 'institution', label: 'Institution', desc: 'Registered college name and code' },
  { id: 'departments', label: 'Departments', desc: 'Academic divisions and codes' },
];

const CollegeSettings = ({ currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();
  const { headerText, setHeaderText } = useContext(SettingsContext);

  const [section, setSection] = useState('branding');
  const [colleges, setColleges] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Branding state
  const [headerInput, setHeaderInput] = useState(headerText || '');

  // Institution edit state
  const [editingCollege, setEditingCollege] = useState(null);
  const [editCollegeName, setEditCollegeName] = useState('');
  const [collegeErr, setCollegeErr] = useState('');

  // Department add/edit state
  const [isDeptModalOpen, setIsDeptModalOpen] = useState(false);
  const [newDeptCode, setNewDeptCode] = useState('');
  const [newDeptName, setNewDeptName] = useState('');
  const [deptErr, setDeptErr] = useState('');
  const [editingDeptCode, setEditingDeptCode] = useState(null);
  const [editDeptName, setEditDeptName] = useState('');

  useEffect(() => {
    setHeaderInput(headerText || '');
  }, [headerText]);

  const fetchData = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [colRes, depRes] = await Promise.all([
        fetch('http://localhost:8080/api/college/all'),
        fetch('http://localhost:8080/api/department/all'),
      ]);
      if (!colRes.ok || !depRes.ok) throw new Error('Unable to load college settings.');
      const colData = await colRes.json();
      const depData = await depRes.json();

      setColleges(Array.isArray(colData) ? colData : []);
      const filteredDepts = currentUser?.college
        ? depData.filter(d => d.college?.collegeCode === currentUser.college.collegeCode)
        : depData;
      setDepartments(Array.isArray(filteredDepts) ? filteredDepts : []);
    } catch (err) {
      setError(err.message || 'Network error loading settings.');
    } finally {
      setLoading(false);
    }
  }, [currentUser]);

  useEffect(() => { fetchData(); }, [fetchData]);

  // Esc closes modal
  useEffect(() => {
    if (!isDeptModalOpen) return;
    const onKey = (e) => { if (e.key === 'Escape') setIsDeptModalOpen(false); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [isDeptModalOpen]);

  const brandingDirty = headerInput !== (headerText || '');

  const handleSaveBranding = () => {
    setHeaderText(headerInput);
    toast('Global portal header updated successfully.', 'success');
  };

  const handleUpdateCollege = async (collegeCode) => {
    if (!editCollegeName.trim()) { setCollegeErr('College name cannot be blank.'); return; }
    setCollegeErr('');
    try {
      const res = await fetch(`http://localhost:8080/api/college/update/${collegeCode}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ collegeName: editCollegeName.trim() }),
      });
      if (res.ok) {
        setEditingCollege(null);
        await fetchData();
        toast('Institution details saved successfully.', 'success');
      } else {
        toast('Failed to update college details.', 'error');
      }
    } catch {
      toast('Network error updating college.', 'error');
    }
  };

  const handleAddDepartment = async (e) => {
    e.preventDefault();
    if (!currentUser?.college) { setDeptErr('No active college context.'); return; }
    if (!newDeptCode.trim() || !newDeptName.trim()) { setDeptErr('Both department code and name are required.'); return; }
    setDeptErr('');
    try {
      const res = await fetch('http://localhost:8080/api/department/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          departmentCode: newDeptCode.trim(),
          departmentName: newDeptName.trim(),
          college: { collegeCode: currentUser.college.collegeCode },
        }),
      });
      if (res.ok) {
        setIsDeptModalOpen(false);
        setNewDeptCode('');
        setNewDeptName('');
        await fetchData();
        toast('Department registered successfully.', 'success');
      } else {
        setDeptErr('Failed to add department. Code may already exist.');
      }
    } catch {
      toast('Network error adding department.', 'error');
    }
  };

  const handleUpdateDepartment = async (deptCode) => {
    if (!editDeptName.trim()) { toast('Department name cannot be blank.', 'warning'); return; }
    try {
      const res = await fetch(`http://localhost:8080/api/department/update/${deptCode}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ departmentName: editDeptName.trim() }),
      });
      if (res.ok) {
        setEditingDeptCode(null);
        await fetchData();
        toast('Department updated successfully.', 'success');
      } else {
        toast('Failed to update department.', 'error');
      }
    } catch {
      toast('Network error updating department.', 'error');
    }
  };

  const handleDeleteDepartment = async (deptCode) => {
    const ok = await confirm({
      title: 'Delete Department',
      message: `Permanently delete department ${deptCode}? Note that this will fail if faculty accounts or courses are currently associated with it.`,
    });
    if (!ok) return;
    try {
      const res = await fetch(`http://localhost:8080/api/department/delete/${deptCode}`, { method: 'DELETE' });
      if (res.ok) {
        await fetchData();
        toast('Department removed.', 'success');
      } else {
        toast('Failed to delete department. Ensure no faculty are assigned to it.', 'error');
      }
    } catch {
      toast('Network error deleting department.', 'error');
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', width: '100%' }}>
      <PageHeader
        title="College Settings"
        description="Manage portal branding, institution records, and academic departments."
      />

      <div className="nx-settings-grid" style={{
        display: 'grid',
        gridTemplateColumns: 'minmax(220px, 260px) minmax(0, 1fr)',
        gap: '24px',
        alignItems: 'start',
      }}>
        {/* ── LEFT SECTION MENU ── */}
        <nav className="card" style={{ padding: '12px', display: 'flex', flexDirection: 'column', gap: '4px', position: 'sticky', top: '96px' }} aria-label="Settings sections">
          {SECTIONS.map(s => {
            const active = section === s.id;
            return (
              <button
                key={s.id}
                type="button"
                onClick={() => setSection(s.id)}
                style={{
                  width: '100%',
                  padding: '12px 14px',
                  borderRadius: '14px',
                  border: `1px solid ${active ? 'var(--border)' : 'transparent'}`,
                  background: active ? 'var(--tint)' : 'transparent',
                  color: active ? 'var(--primary)' : 'var(--text)',
                  textAlign: 'left',
                  cursor: 'pointer',
                  transition: 'background 150ms ease, color 150ms ease',
                }}
              >
                <div style={{ fontSize: '14px', fontWeight: active ? 600 : 500 }}>{s.label}</div>
                <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px' }}>{s.desc}</div>
              </button>
            );
          })}
        </nav>

        {/* ── RIGHT: SINGLE ACTIVE SECTION ── */}
        <div className="card nx-fade-in" key={section} style={{ padding: '32px', minWidth: 0 }}>
          {error && section !== 'branding' ? (
            <StatePanel tone="error" title="Could not load settings" description={error} actionLabel="Retry" onAction={fetchData} />
          ) : section === 'branding' ? (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', maxWidth: '580px' }}>
              <div>
                <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', margin: 0 }}>
                  Portal Branding
                </h2>
                <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginTop: '4px' }}>
                  Global header label displayed above workspace pages in both Admin and Faculty portals.
                </p>
              </div>
              <div>
                <label className="form-label" htmlFor="cs-header-text">Global Header Text</label>
                <input
                  id="cs-header-text"
                  className="form-input"
                  value={headerInput}
                  onChange={e => setHeaderInput(e.target.value)}
                  placeholder="e.g. Nandha College of Technology"
                />
              </div>
              <div>
                <button type="button" className="btn btn-primary" onClick={handleSaveBranding} disabled={!brandingDirty}>
                  Save Branding
                </button>
              </div>
            </div>
          ) : section === 'institution' ? (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
              <div>
                <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', margin: 0 }}>
                  Institution Details
                </h2>
                <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginTop: '4px' }}>
                  View or update the registered name of your institution.
                </p>
              </div>

              {loading ? (
                <SkeletonList rows={2} rowHeight="64px" />
              ) : colleges.length === 0 ? (
                <StatePanel title="No institution found" description="No colleges are currently registered in the database." />
              ) : (
                <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
                  {colleges.map(c => {
                    const isEditing = editingCollege === c.collegeCode;
                    return (
                      <div key={c.collegeCode} style={{
                        padding: '18px 20px',
                        borderRadius: '16px',
                        border: '1px solid var(--border)',
                        background: 'var(--canvas)',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: '16px',
                        flexWrap: 'wrap',
                      }}>
                        <div style={{ flex: 1, minWidth: '220px' }}>
                          <span className="badge badge-code">{c.collegeCode}</span>
                          {isEditing ? (
                            <div style={{ marginTop: '10px' }}>
                              <input
                                className="form-input"
                                value={editCollegeName}
                                onChange={e => setEditCollegeName(e.target.value)}
                              />
                              {collegeErr && <div className="nx-field-error">{collegeErr}</div>}
                            </div>
                          ) : (
                            <div style={{ fontFamily: 'var(--font-serif)', fontSize: '19px', fontWeight: 600, color: 'var(--text)', marginTop: '6px' }}>
                              {c.collegeName}
                            </div>
                          )}
                        </div>
                        <div style={{ display: 'flex', gap: '8px' }}>
                          {isEditing ? (
                            <>
                              <button type="button" className="btn btn-primary btn-sm" onClick={() => handleUpdateCollege(c.collegeCode)}>Save</button>
                              <button type="button" className="btn btn-secondary btn-sm" onClick={() => { setEditingCollege(null); setCollegeErr(''); }}>Cancel</button>
                            </>
                          ) : (
                            <button type="button" className="btn btn-secondary btn-sm" onClick={() => { setEditingCollege(c.collegeCode); setEditCollegeName(c.collegeName || ''); setCollegeErr(''); }}>
                              Edit Name
                            </button>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '12px', flexWrap: 'wrap' }}>
                <div>
                  <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', margin: 0 }}>
                    Departments
                  </h2>
                  <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginTop: '4px' }}>
                    {departments.length} academic departments registered.
                  </p>
                </div>
                <button type="button" className="btn btn-primary btn-sm" onClick={() => { setDeptErr(''); setIsDeptModalOpen(true); }}>
                  + Add Department
                </button>
              </div>

              {loading ? (
                <SkeletonList rows={4} rowHeight="56px" />
              ) : departments.length === 0 ? (
                <StatePanel
                  title="No departments yet"
                  description="Add your first academic department to start assigning faculty and courses."
                  actionLabel="+ Add Department"
                  actionVariant="primary"
                  onAction={() => setIsDeptModalOpen(true)}
                />
              ) : (
                <div className="nx-table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th>Code</th>
                        <th>Department Name</th>
                        <th style={{ textAlign: 'right' }}>Actions</th>
                      </tr>
                    </thead>
                    <tbody>
                      {departments.map(d => {
                        const isEditing = editingDeptCode === d.departmentCode;
                        return (
                          <tr key={d.departmentCode}>
                            <td><span className="badge badge-code">{d.departmentCode}</span></td>
                            <td>
                              {isEditing ? (
                                <input className="form-input" value={editDeptName} onChange={e => setEditDeptName(e.target.value)} style={{ maxWidth: '340px' }} />
                              ) : (
                                <span style={{ fontWeight: 600, color: 'var(--text)' }}>{d.departmentName}</span>
                              )}
                            </td>
                            <td style={{ textAlign: 'right' }}>
                              <div style={{ display: 'inline-flex', gap: '8px' }}>
                                {isEditing ? (
                                  <>
                                    <button type="button" className="btn btn-primary btn-sm" onClick={() => handleUpdateDepartment(d.departmentCode)}>Save</button>
                                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => setEditingDeptCode(null)}>Cancel</button>
                                  </>
                                ) : (
                                  <>
                                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => { setEditingDeptCode(d.departmentCode); setEditDeptName(d.departmentName || ''); }}>Edit</button>
                                    <button type="button" className="btn btn-danger btn-sm" onClick={() => handleDeleteDepartment(d.departmentCode)}>Delete</button>
                                  </>
                                )}
                              </div>
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          )}
        </div>
      </div>

      {/* Add Department Modal */}
      {isDeptModalOpen && (
        <div className="nx-modal-overlay" onClick={() => setIsDeptModalOpen(false)}>
          <div className="nx-modal-card" onClick={e => e.stopPropagation()}>
            <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', marginBottom: '16px' }}>
              Add Department
            </h2>
            <form onSubmit={handleAddDepartment} style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
              <div>
                <label className="form-label" htmlFor="cs-dept-code">Department Code</label>
                <input id="cs-dept-code" className="form-input" value={newDeptCode} onChange={e => setNewDeptCode(e.target.value)} placeholder="e.g. CSE" />
              </div>
              <div>
                <label className="form-label" htmlFor="cs-dept-name">Department Name</label>
                <input id="cs-dept-name" className="form-input" value={newDeptName} onChange={e => setNewDeptName(e.target.value)} placeholder="e.g. Computer Science and Engineering" />
              </div>
              {deptErr && <div className="nx-field-error">{deptErr}</div>}
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '8px' }}>
                <button type="button" className="btn btn-secondary" onClick={() => setIsDeptModalOpen(false)}>Cancel</button>
                <button type="submit" className="btn btn-primary">Add Department</button>
              </div>
            </form>
          </div>
        </div>
      )}

      <StickySaveBar
        visible={section === 'branding' && brandingDirty}
        message="Unsaved portal branding change"
        saveLabel="Save Branding"
        onSave={handleSaveBranding}
        onDiscard={() => setHeaderInput(headerText || '')}
      />

      <style>{`
        @media (max-width: 860px) {
          .nx-settings-grid { grid-template-columns: 1fr !important; }
        }
      `}</style>
    </div>
  );
};

export default CollegeSettings;
