import React, { useState, useEffect, useCallback, useMemo } from 'react';
import PageHeader from '../components/PageHeader';
import { SkeletonList } from '../components/Skeleton';
import StatePanel from '../components/StatePanel';
import StickySaveBar from '../components/StickySaveBar';
import { useToast, useConfirm } from '../components/Notifications';

const getInitials = (name) => {
  if (!name) return 'U';
  const parts = name.trim().split(/\s+/);
  if (parts.length === 1) return parts[0].charAt(0).toUpperCase();
  return (parts[0].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase();
};

const roleBadgeClass = (role) => {
  if (role === 'ROLE_ADMIN') return 'badge badge-admin';
  if (role === 'ROLE_HOD') return 'badge badge-hod';
  return 'badge badge-faculty';
};

const UserManagement = ({ currentUser }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const [users, setUsers] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Filtering
  const [searchTerm, setSearchTerm] = useState('');
  const [filterDept, setFilterDept] = useState('ALL');

  // Master-detail selection
  const [selectedId, setSelectedId] = useState(null);

  // Inline detail edit form state (dirty tracking for sticky save bar)
  const [editName, setEditName] = useState('');
  const [editEmail, setEditEmail] = useState('');
  const [editError, setEditError] = useState('');
  const [savingEdit, setSavingEdit] = useState(false);

  // Dialog states
  const [activeDialog, setActiveDialog] = useState(null); // 'add' | 'role' | 'transfer' | 'reset'
  const [newRole, setNewRole] = useState('ROLE_FACULTY');
  const [transferDeptCode, setTransferDeptCode] = useState('');

  // Add User state
  const [addFullName, setAddFullName] = useState('');
  const [addEmail, setAddEmail] = useState('');
  const [addDepartment, setAddDepartment] = useState('');
  const [addRole, setAddRole] = useState('ROLE_FACULTY');
  const [addError, setAddError] = useState('');

  const fetchData = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [userRes, deptRes] = await Promise.all([
        fetch('http://localhost:8080/api/faculty/all'),
        fetch('http://localhost:8080/api/department/all'),
      ]);
      if (!userRes.ok || !deptRes.ok) throw new Error('Unable to load faculty directory.');
      const userData = await userRes.json();
      const deptData = await deptRes.json();

      const collegeCode = currentUser?.college?.collegeCode;
      const collegeUsers = userData.filter(u => !collegeCode || u.college?.collegeCode === collegeCode);
      const collegeDepts = deptData.filter(d => !collegeCode || d.college?.collegeCode === collegeCode);

      setUsers(collegeUsers);
      setDepartments(collegeDepts);
      if (collegeDepts.length > 0 && !addDepartment) {
        setAddDepartment(collegeDepts[0].departmentCode);
      }
    } catch (err) {
      setError(err.message || 'Network error loading users.');
    } finally {
      setLoading(false);
    }
  }, [currentUser, addDepartment]);

  useEffect(() => {
    if (currentUser) fetchData();
  }, [currentUser]); // eslint-disable-line react-hooks/exhaustive-deps

  const filteredUsers = useMemo(() => {
    const q = searchTerm.trim().toLowerCase();
    return users
      .filter(u => {
        const matchesSearch = !q ||
          (u.fullName || '').toLowerCase().includes(q) ||
          (u.facultyId || '').toLowerCase().includes(q) ||
          (u.email || '').toLowerCase().includes(q);
        const matchesDept = filterDept === 'ALL' || String(u.department?.departmentCode) === filterDept;
        return matchesSearch && matchesDept;
      })
      .sort((a, b) => (a.facultyId || '').localeCompare(b.facultyId || ''));
  }, [users, searchTerm, filterDept]);

  const selectedUser = useMemo(
    () => users.find(u => u.facultyId === selectedId) || null,
    [users, selectedId]
  );

  // Sync edit form when selection changes
  useEffect(() => {
    if (selectedUser) {
      setEditName(selectedUser.fullName || '');
      setEditEmail(selectedUser.email || '');
      setEditError('');
    }
  }, [selectedUser]);

  // Esc closes dialogs and drawer
  useEffect(() => {
    const onKey = (e) => {
      if (e.key !== 'Escape') return;
      if (activeDialog) setActiveDialog(null);
      else if (selectedId) setSelectedId(null);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [activeDialog, selectedId]);

  const isDirty = Boolean(
    selectedUser &&
    (editName !== (selectedUser.fullName || '') || editEmail !== (selectedUser.email || ''))
  );

  const handleSaveDetails = async () => {
    if (!selectedUser) return;
    if (!editName.trim()) { setEditError('Full name is required.'); return; }
    if (!editEmail.trim() || !editEmail.includes('@')) { setEditError('Enter a valid email address.'); return; }
    setEditError('');
    setSavingEdit(true);
    try {
      const res = await fetch(`http://localhost:8080/api/faculty/update/${selectedUser.facultyId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ fullName: editName.trim(), email: editEmail.trim() }),
      });
      if (res.ok) {
        await fetchData();
        toast('User details updated successfully.', 'success');
      } else {
        toast('Failed to update user.', 'error');
      }
    } catch {
      toast('Network error updating user.', 'error');
    } finally {
      setSavingEdit(false);
    }
  };

  const handleDiscardDetails = () => {
    if (!selectedUser) return;
    setEditName(selectedUser.fullName || '');
    setEditEmail(selectedUser.email || '');
    setEditError('');
  };

  const handleUpdateRole = async () => {
    if (!selectedUser) return;
    try {
      const res = await fetch(`http://localhost:8080/api/faculty/updateRole/${selectedUser.facultyId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ role: newRole }),
      });
      if (res.ok) {
        await fetchData();
        setActiveDialog(null);
        toast('User role updated successfully.', 'success');
      } else {
        toast('Failed to update role.', 'error');
      }
    } catch {
      toast('Network error updating role.', 'error');
    }
  };

  const handleTransfer = async () => {
    if (!selectedUser || !transferDeptCode) return;
    try {
      const res = await fetch(`http://localhost:8080/api/faculty/${selectedUser.id}/transfer?newDeptCode=${transferDeptCode}`, {
        method: 'PUT',
      });
      if (res.ok) {
        const updated = await res.json();
        await fetchData();
        setSelectedId(updated.facultyId);
        setActiveDialog(null);
        toast(`Transferred! New ID: ${updated.facultyId}, Password: ${updated.passwordHash}`, 'success');
      } else {
        toast('Failed to transfer user.', 'error');
      }
    } catch {
      toast('Network error transferring user.', 'error');
    }
  };

  const handleResetPassword = async () => {
    if (!selectedUser) return;
    try {
      const res = await fetch(`http://localhost:8080/api/faculty/resetPassword/${selectedUser.facultyId}`, {
        method: 'PUT',
      });
      if (res.ok) {
        toast('Password successfully reset to default format.', 'success');
        setActiveDialog(null);
      } else {
        toast('Failed to reset password.', 'error');
      }
    } catch {
      toast('Network error resetting password.', 'error');
    }
  };

  const handleDeleteUser = async (facultyId) => {
    const ok = await confirm({
      title: 'Delete Faculty Member',
      message: `Permanently delete user ${facultyId}? This action cannot be undone.`,
    });
    if (!ok) return;
    try {
      const res = await fetch(`http://localhost:8080/api/faculty/delete/${facultyId}`, { method: 'DELETE' });
      if (res.ok) {
        if (selectedId === facultyId) setSelectedId(null);
        await fetchData();
        toast('User successfully deleted.', 'success');
      } else {
        toast('Failed to delete user.', 'error');
      }
    } catch {
      toast('Network error.', 'error');
    }
  };

  const handleAddUser = async (e) => {
    e.preventDefault();
    if (!addFullName.trim()) { setAddError('Full name is required.'); return; }
    if (!addEmail.trim() || !addEmail.includes('@')) { setAddError('Enter a valid email address.'); return; }
    if (!addDepartment) { setAddError('Select a department.'); return; }
    setAddError('');
    try {
      const res = await fetch('http://localhost:8080/api/faculty/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          fullName: addFullName.trim(),
          email: addEmail.trim(),
          role: addRole,
          college: { collegeCode: currentUser?.college?.collegeCode },
          department: { departmentCode: addDepartment },
        }),
      });
      if (res.ok) {
        const created = await res.json();
        await fetchData();
        setSelectedId(created.facultyId);
        setActiveDialog(null);
        setAddFullName('');
        setAddEmail('');
        toast(`User added. Faculty ID: ${created.facultyId}, Password: ${created.passwordHash}`, 'success');
      } else {
        toast('Failed to add user.', 'error');
      }
    } catch {
      toast('Network error adding user.', 'error');
    }
  };

  const facultyCount = users.filter(u => u.role === 'ROLE_FACULTY').length;
  const hodCount = users.filter(u => u.role === 'ROLE_HOD').length;
  const adminCount = users.filter(u => u.role === 'ROLE_ADMIN').length;

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', width: '100%' }}>
      <PageHeader
        title="Manage Users"
        description={`${users.length} total · ${facultyCount} faculty · ${hodCount} HODs · ${adminCount} admins`}
        actions={
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => { setAddError(''); setActiveDialog('add'); }}
          >
            + Add Member
          </button>
        }
      />

      {/* ── SEARCH + DEPARTMENT FILTER CHIPS ── */}
      <div className="card" style={{ padding: '18px 22px', display: 'flex', flexDirection: 'column', gap: '14px' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>
          <input
            type="search"
            className="form-input"
            value={searchTerm}
            onChange={e => setSearchTerm(e.target.value)}
            placeholder="Search by name, Faculty ID, or email..."
            style={{ maxWidth: '400px' }}
          />
          <span style={{ fontSize: '13px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)' }}>
            {filteredUsers.length} shown
          </span>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
          <button
            type="button"
            className={`nx-filter-chip${filterDept === 'ALL' ? ' active' : ''}`}
            onClick={() => setFilterDept('ALL')}
          >
            All Departments
          </button>
          {departments.map(d => (
            <button
              key={d.departmentCode}
              type="button"
              className={`nx-filter-chip${filterDept === String(d.departmentCode) ? ' active' : ''}`}
              onClick={() => setFilterDept(String(d.departmentCode))}
            >
              {d.departmentCode}
            </button>
          ))}
        </div>
      </div>

      {/* ── MASTER-DETAIL SPLIT ── */}
      {error ? (
        <StatePanel tone="error" title="Could not load users" description={error} actionLabel="Retry" onAction={fetchData} />
      ) : (
        <div className="nx-md-grid" style={{
          display: 'grid',
          gridTemplateColumns: selectedUser ? 'minmax(0, 1.15fr) minmax(0, 0.85fr)' : 'minmax(0, 1fr)',
          gap: '24px',
          alignItems: 'start',
        }}>
          {/* Master List */}
          <div className="card" style={{ overflow: 'hidden' }}>
            {loading ? (
              <div style={{ padding: '20px' }}><SkeletonList rows={6} rowHeight="58px" /></div>
            ) : filteredUsers.length === 0 ? (
              <div style={{ padding: '20px' }}>
                <StatePanel
                  title="No matching users"
                  description="Try clearing your search or choosing another department chip."
                  actionLabel={searchTerm || filterDept !== 'ALL' ? 'Clear filters' : undefined}
                  onAction={() => { setSearchTerm(''); setFilterDept('ALL'); }}
                />
              </div>
            ) : (
              <div>
                {filteredUsers.map(u => {
                  const isSelected = selectedId === u.facultyId;
                  return (
                    <button
                      key={u.facultyId}
                      type="button"
                      className="nx-list-row"
                      onClick={() => setSelectedId(u.facultyId)}
                      style={{
                        background: isSelected ? 'var(--tint)' : undefined,
                        padding: '14px 20px',
                      }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', gap: '14px', minWidth: 0 }}>
                        <div style={{
                          width: 40,
                          height: 40,
                          borderRadius: '9999px',
                          background: isSelected ? 'var(--primary)' : 'var(--tint)',
                          color: isSelected ? '#FFFFFF' : 'var(--primary)',
                          border: '1px solid var(--border)',
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          fontFamily: 'var(--font-serif)',
                          fontSize: '14px',
                          fontWeight: 600,
                          flexShrink: 0,
                        }}>
                          {getInitials(u.fullName)}
                        </div>
                        <div style={{ minWidth: 0 }}>
                          <div style={{ fontSize: '15px', fontWeight: 600, color: 'var(--text)', display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                            <span>{u.fullName}</span>
                            {u.department?.departmentCode && (
                              <span style={{ fontFamily: 'var(--font-mono)', fontSize: '11px', color: 'var(--text-muted)' }}>
                                {u.department.departmentCode}
                              </span>
                            )}
                          </div>
                          <div style={{ fontSize: '12px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)', marginTop: '2px' }}>
                            {u.facultyId}
                          </div>
                        </div>
                      </div>
                      <span className={roleBadgeClass(u.role)}>
                        {u.role?.replace('ROLE_', '')}
                      </span>
                    </button>
                  );
                })}
              </div>
            )}
          </div>

          {/* Right Detail Drawer */}
          {selectedUser && (
            <aside className="card nx-fade-in" style={{ padding: '28px', position: 'sticky', top: '96px', display: 'flex', flexDirection: 'column', gap: '20px' }}>
              <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: '12px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '14px', minWidth: 0 }}>
                  <div style={{
                    width: 52,
                    height: 52,
                    borderRadius: '9999px',
                    background: 'var(--tint)',
                    border: '1px solid var(--accent)',
                    color: 'var(--primary)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    fontFamily: 'var(--font-serif)',
                    fontSize: '20px',
                    fontWeight: 600,
                    flexShrink: 0,
                  }}>
                    {getInitials(selectedUser.fullName)}
                  </div>
                  <div style={{ minWidth: 0 }}>
                    <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '22px', fontWeight: 600, color: 'var(--text)', margin: 0, lineHeight: 1.2 }}>
                      {selectedUser.fullName}
                    </h2>
                    <div style={{ fontSize: '12px', fontFamily: 'var(--font-mono)', color: 'var(--text-muted)', marginTop: '4px' }}>
                      {selectedUser.facultyId}
                    </div>
                  </div>
                </div>
                <button
                  type="button"
                  className="nx-icon-circle-btn"
                  onClick={() => setSelectedId(null)}
                  title="Close (Esc)"
                  aria-label="Close detail panel"
                >
                  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                    <line x1="18" y1="6" x2="6" y2="18" />
                    <line x1="6" y1="6" x2="18" y2="18" />
                  </svg>
                </button>
              </div>

              <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                <span className={roleBadgeClass(selectedUser.role)}>{selectedUser.role?.replace('ROLE_', '')}</span>
                {selectedUser.department?.departmentName && (
                  <span className="badge badge-code">{selectedUser.department.departmentName}</span>
                )}
              </div>

              <div style={{ borderTop: '1px solid var(--border)', paddingTop: '18px', display: 'flex', flexDirection: 'column', gap: '14px' }}>
                <div>
                  <label className="form-label" htmlFor="um-edit-name">Full Name</label>
                  <input id="um-edit-name" className="form-input" value={editName} onChange={e => setEditName(e.target.value)} />
                </div>
                <div>
                  <label className="form-label" htmlFor="um-edit-email">Email Address</label>
                  <input id="um-edit-email" type="email" className="form-input" value={editEmail} onChange={e => setEditEmail(e.target.value)} />
                </div>
                {editError && <div className="nx-field-error">{editError}</div>}
              </div>

              {/* Existing Actions */}
              <div style={{ borderTop: '1px solid var(--border)', paddingTop: '18px', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                <div style={{ fontSize: '11px', fontWeight: 600, letterSpacing: '0.06em', textTransform: 'uppercase', color: 'var(--text-muted)' }}>
                  Account Actions
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }}>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => { setNewRole(selectedUser.role); setActiveDialog('role'); }}
                  >
                    Change Role
                  </button>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => { setTransferDeptCode(selectedUser.department?.departmentCode || departments[0]?.departmentCode || ''); setActiveDialog('transfer'); }}
                  >
                    Transfer Dept
                  </button>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => setActiveDialog('reset')}
                  >
                    Reset Password
                  </button>
                  <button
                    type="button"
                    className="btn btn-danger btn-sm"
                    onClick={() => handleDeleteUser(selectedUser.facultyId)}
                  >
                    Delete User
                  </button>
                </div>
              </div>
            </aside>
          )}
        </div>
      )}

      {/* ── STICKY SAVE BAR FOR UNSAVED PROFILE EDITS ── */}
      <StickySaveBar
        visible={isDirty}
        message={`Unsaved changes for ${selectedUser?.fullName || 'user'}`}
        saving={savingEdit}
        onSave={handleSaveDetails}
        onDiscard={handleDiscardDetails}
      />

      {/* ── DIALOGS (Esc closes) ── */}
      {activeDialog === 'add' && (
        <div className="nx-modal-overlay" onClick={() => setActiveDialog(null)}>
          <div className="nx-modal-card" onClick={e => e.stopPropagation()}>
            <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', marginBottom: '18px' }}>
              Add Faculty Member
            </h2>
            <form onSubmit={handleAddUser} style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
              <div>
                <label className="form-label" htmlFor="um-add-name">Full Name</label>
                <input id="um-add-name" className="form-input" value={addFullName} onChange={e => setAddFullName(e.target.value)} placeholder="e.g. Dr. Priya Kumar" />
              </div>
              <div>
                <label className="form-label" htmlFor="um-add-email">Email Address</label>
                <input id="um-add-email" type="email" className="form-input" value={addEmail} onChange={e => setAddEmail(e.target.value)} placeholder="priya@college.edu" />
              </div>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
                <div>
                  <label className="form-label" htmlFor="um-add-dept">Department</label>
                  <select id="um-add-dept" className="form-input" value={addDepartment} onChange={e => setAddDepartment(e.target.value)}>
                    {departments.map(d => (
                      <option key={d.departmentCode} value={d.departmentCode}>{d.departmentCode} — {d.departmentName}</option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="form-label" htmlFor="um-add-role">Role</label>
                  <select id="um-add-role" className="form-input" value={addRole} onChange={e => setAddRole(e.target.value)}>
                    <option value="ROLE_FACULTY">Faculty</option>
                    <option value="ROLE_HOD">HOD</option>
                    <option value="ROLE_ADMIN">Admin</option>
                  </select>
                </div>
              </div>
              {addError && <div className="nx-field-error">{addError}</div>}
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '8px' }}>
                <button type="button" className="btn btn-secondary" onClick={() => setActiveDialog(null)}>Cancel</button>
                <button type="submit" className="btn btn-primary">Create Member</button>
              </div>
            </form>
          </div>
        </div>
      )}

      {activeDialog === 'role' && selectedUser && (
        <div className="nx-modal-overlay" onClick={() => setActiveDialog(null)}>
          <div className="nx-modal-card" onClick={e => e.stopPropagation()}>
            <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', marginBottom: '12px' }}>
              Change Role
            </h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '16px' }}>
              Assign a new role for <strong>{selectedUser.fullName}</strong> ({selectedUser.facultyId}).
            </p>
            <select className="form-input" value={newRole} onChange={e => setNewRole(e.target.value)}>
              <option value="ROLE_FACULTY">Faculty</option>
              <option value="ROLE_HOD">HOD</option>
              <option value="ROLE_ADMIN">Admin</option>
            </select>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '20px' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setActiveDialog(null)}>Cancel</button>
              <button type="button" className="btn btn-primary" onClick={handleUpdateRole}>Update Role</button>
            </div>
          </div>
        </div>
      )}

      {activeDialog === 'transfer' && selectedUser && (
        <div className="nx-modal-overlay" onClick={() => setActiveDialog(null)}>
          <div className="nx-modal-card" onClick={e => e.stopPropagation()}>
            <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', marginBottom: '12px' }}>
              Transfer Department
            </h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '16px' }}>
              Move <strong>{selectedUser.fullName}</strong> to another department. Their Faculty ID will update automatically.
            </p>
            <select className="form-input" value={transferDeptCode} onChange={e => setTransferDeptCode(e.target.value)}>
              {departments.map(d => (
                <option key={d.departmentCode} value={d.departmentCode}>{d.departmentCode} — {d.departmentName}</option>
              ))}
            </select>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '20px' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setActiveDialog(null)}>Cancel</button>
              <button type="button" className="btn btn-primary" onClick={handleTransfer}>Transfer</button>
            </div>
          </div>
        </div>
      )}

      {activeDialog === 'reset' && selectedUser && (
        <div className="nx-modal-overlay" onClick={() => setActiveDialog(null)}>
          <div className="nx-modal-card" onClick={e => e.stopPropagation()}>
            <h2 style={{ fontFamily: 'var(--font-serif)', fontSize: '24px', fontWeight: 600, color: 'var(--text)', marginBottom: '12px' }}>
              Reset Password
            </h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)' }}>
              Reset password for <strong>{selectedUser.fullName}</strong> ({selectedUser.facultyId}) back to the default format?
            </p>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '24px' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setActiveDialog(null)}>Cancel</button>
              <button type="button" className="btn btn-danger" onClick={handleResetPassword}>Reset Password</button>
            </div>
          </div>
        </div>
      )}

      <style>{`
        @media (max-width: 960px) {
          .nx-md-grid { grid-template-columns: 1fr !important; }
        }
      `}</style>
    </div>
  );
};

export default UserManagement;
