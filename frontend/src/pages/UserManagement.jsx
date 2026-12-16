import React, { useState, useEffect } from 'react';
import { useToast, useConfirm } from '../components/Notifications';

const UserManagement = ({ currentUser }) => {
  const toast   = useToast();
  const confirm = useConfirm();
  const [users, setUsers] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [loading, setLoading] = useState(true);
  
  // Filtering & Sorting
  const [searchTerm, setSearchTerm] = useState('');
  const [filterDept, setFilterDept] = useState('ALL');
  const [sortConfig, setSortConfig] = useState({ key: 'facultyId', direction: 'asc' });
  
  // Modal states
  const [isRoleModalOpen, setIsRoleModalOpen] = useState(false);
  const [isResetModalOpen, setIsResetModalOpen] = useState(false);
  const [isAddModalOpen, setIsAddModalOpen] = useState(false);
  const [isTransferModalOpen, setIsTransferModalOpen] = useState(false);
  const [isUpdateModalOpen, setIsUpdateModalOpen] = useState(false);
  
  const [selectedUser, setSelectedUser] = useState(null);
  const [newRole, setNewRole] = useState('ROLE_FACULTY');
  const [transferDeptCode, setTransferDeptCode] = useState('');
  const [updateFullName, setUpdateFullName] = useState('');
  const [updateEmail, setUpdateEmail] = useState('');

  // Add User State
  const [addFullName, setAddFullName] = useState('');
  const [addEmail, setAddEmail] = useState('');
  const [addDepartment, setAddDepartment] = useState('');
  const [addRole, setAddRole] = useState('ROLE_FACULTY');

  const fetchData = async () => {
    setLoading(true);
    try {
      const [userRes, deptRes] = await Promise.all([
        fetch('http://localhost:8080/api/faculty/all'),
        fetch('http://localhost:8080/api/department/all')
      ]);
      const userData = await userRes.json();
      const deptData = await deptRes.json();
      
      const collegeUsers = userData.filter(u => u.college?.collegeCode === currentUser?.college?.collegeCode);
      const collegeDepts = deptData.filter(d => d.college?.collegeCode === currentUser?.college?.collegeCode);
      
      setUsers(collegeUsers);
      setDepartments(collegeDepts);
      if (collegeDepts.length > 0 && !addDepartment) {
          setAddDepartment(collegeDepts[0].departmentCode);
      }
    } catch (err) {
      console.error('Error fetching data:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (currentUser) {
       fetchData();
    }
  }, [currentUser]);

  const handleSort = (key) => {
    let direction = 'asc';
    if (sortConfig.key === key && sortConfig.direction === 'asc') {
      direction = 'desc';
    }
    setSortConfig({ key, direction });
  };

  const filteredUsers = users.filter(u => {
    const matchesSearch = (u.fullName || '').toLowerCase().includes(searchTerm.toLowerCase()) || 
                          (u.facultyId || '').toLowerCase().includes(searchTerm.toLowerCase()) ||
                          (u.email || '').toLowerCase().includes(searchTerm.toLowerCase());
    const matchesDept = filterDept === 'ALL' || String(u.department?.departmentCode) === filterDept;
    return matchesSearch && matchesDept;
  }).sort((a, b) => {
    let aVal = a[sortConfig.key] || '';
    let bVal = b[sortConfig.key] || '';
    
    if (sortConfig.key === 'department') {
        aVal = a.department?.departmentName || '';
        bVal = b.department?.departmentName || '';
    }
    
    if (aVal < bVal) return sortConfig.direction === 'asc' ? -1 : 1;
    if (aVal > bVal) return sortConfig.direction === 'asc' ? 1 : -1;
    return 0;
  });

  // Metrics
  const totalCount   = users.length;
  const facultyCount = users.filter(u => u.role === 'ROLE_FACULTY').length;
  const hodCount     = users.filter(u => u.role === 'ROLE_HOD').length;
  const adminCount   = users.filter(u => u.role === 'ROLE_ADMIN').length;

  const openRoleModal = (user) => {
    setSelectedUser(user);
    setNewRole(user.role);
    setIsRoleModalOpen(true);
  };

  const openResetModal = (user) => {
    setSelectedUser(user);
    setIsResetModalOpen(true);
  };

  const openTransferModal = (user) => {
    setSelectedUser(user);
    setTransferDeptCode(user.department?.departmentCode || departments[0]?.departmentCode);
    setIsTransferModalOpen(true);
  };

  const openUpdateModal = (user) => {
    setSelectedUser(user);
    setUpdateFullName(user.fullName);
    setUpdateEmail(user.email);
    setIsUpdateModalOpen(true);
  };

  const handleUpdateUser = async (e) => {
    e.preventDefault();
    if (!selectedUser) return;
    try {
      const response = await fetch(`http://localhost:8080/api/faculty/update/${selectedUser.facultyId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ fullName: updateFullName, email: updateEmail })
      });
      if (response.ok) {
        fetchData();
        setIsUpdateModalOpen(false);
        toast('User details updated successfully.', 'success');
      } else {
        toast('Failed to update user.', 'error');
      }
    } catch (err) {
      console.error('Error updating user:', err);
      toast('Network error updating user.', 'error');
    }
  };

  const handleTransfer = async () => {
    if (!selectedUser || !transferDeptCode) return;
    try {
      const response = await fetch(`http://localhost:8080/api/faculty/${selectedUser.id}/transfer?newDeptCode=${transferDeptCode}`, {
        method: 'PUT'
      });
      if (response.ok) {
        const updatedUser = await response.json();
        fetchData();
        setIsTransferModalOpen(false);
        toast(`Transferred! New ID: ${updatedUser.facultyId}, Password: ${updatedUser.passwordHash}`, 'success');
      } else {
        toast('Failed to transfer user.', 'error');
      }
    } catch (err) {
      console.error('Error transferring user:', err);
      toast('Network error transferring user.', 'error');
    }
  };

  const handleUpdateRole = async () => {
    if (!selectedUser) return;
    try {
      const response = await fetch(`http://localhost:8080/api/faculty/updateRole/${selectedUser.facultyId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ role: newRole })
      });
      if (response.ok) {
        fetchData(); 
        setIsRoleModalOpen(false);
        toast('User role updated successfully.', 'success');
      } else {
        toast('Failed to update role.', 'error');
      }
    } catch (err) {
      console.error('Error updating role:', err);
      toast('Network error updating role.', 'error');
    }
  };

  const handleResetPassword = async () => {
    if (!selectedUser) return;
    try {
      const response = await fetch(`http://localhost:8080/api/faculty/resetPassword/${selectedUser.facultyId}`, {
        method: 'PUT'
      });
      if (response.ok) {
        toast('Password successfully reset to default format.', 'success');
        setIsResetModalOpen(false);
      } else {
        toast('Failed to reset password.', 'error');
      }
    } catch (err) {
      console.error('Error resetting password:', err);
      toast('Network error resetting password.', 'error');
    }
  };

  const handleDeleteUser = async (facultyId) => {
    const ok = await confirm({ title: 'Delete Faculty Member', message: `Permanently delete user ${facultyId}? This action cannot be undone.` });
    if (!ok) return;
    try {
      const response = await fetch(`http://localhost:8080/api/faculty/delete/${facultyId}`, {
        method: 'DELETE'
      });
      if (response.ok) {
        fetchData();
        toast('User successfully deleted.', 'success');
      } else {
        toast('Failed to delete user.', 'error');
      }
    } catch (err) {
      console.error('Error deleting user:', err);
      toast('Network error.', 'error');
    }
  };

  const handleAddUser = async (e) => {
    e.preventDefault();
    const newUser = {
      fullName: addFullName,
      email: addEmail,
      role: addRole,
      college: { collegeCode: currentUser.college.collegeCode },
      department: { departmentCode: addDepartment }
    };

    try {
      const response = await fetch('http://localhost:8080/api/faculty/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(newUser)
      });
      if (response.ok) {
        const createdUser = await response.json();
        fetchData();
        setIsAddModalOpen(false);
        setAddFullName(''); 
        setAddEmail('');
        toast(`User added. Faculty ID: ${createdUser.facultyId}, Password: ${createdUser.passwordHash}`, 'success');
      } else {
        toast('Failed to add user.', 'error');
      }
    } catch (err) {
      console.error('Error adding user:', err);
      toast('Network error adding user.', 'error');
    }
  };

  const SortIcon = ({ columnKey }) => {
    if (sortConfig.key !== columnKey) return <span style={{ opacity: 0.35, marginLeft: '6px', fontSize: '11px' }}>↕</span>;
    return <span style={{ marginLeft: '6px', color: 'var(--primary-600)', fontWeight: '700' }}>{sortConfig.direction === 'asc' ? '↑' : '↓'}</span>;
  };

  const renderRoleBadge = (role) => {
    const cleanRole = (role || '').replace('ROLE_', '');
    if (cleanRole === 'ADMIN') {
      return <span className="badge badge-admin">ADMIN</span>;
    }
    if (cleanRole === 'HOD') {
      return <span className="badge badge-hod">HOD</span>;
    }
    return <span className="badge badge-faculty">FACULTY</span>;
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '1280px', margin: '0 auto', width: '100%' }}>
      
      {/* ── Page Header ── */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: '16px' }}>
        <div>
          <h1 style={{ margin: 0, fontSize: '26px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)', letterSpacing: '-0.02em' }}>
            Faculty & User Directory
          </h1>
          <p style={{ margin: '4px 0 0', fontSize: '13px', color: 'var(--text-muted)' }}>
            Manage faculty allocations, roles, institutional credentials, and departmental transfers.
          </p>
        </div>
        <button 
          className="btn btn-primary"
          onClick={() => setIsAddModalOpen(true)}
          style={{ display: 'flex', alignItems: 'center', gap: '8px' }}
        >
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
            <line x1="12" y1="5" x2="12" y2="19"></line>
            <line x1="5" y1="12" x2="19" y2="12"></line>
          </svg>
          Add New Faculty
        </button>
      </div>

      {/* ── Metric Summary Cards ── */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(210px, 1fr))', gap: '16px' }}>
        <div className="nx-stat-card">
          <div className="nx-stat-icon-wrap" style={{ background: 'var(--primary-50)', color: 'var(--primary-600)' }}>
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"></path>
              <circle cx="9" cy="7" r="4"></circle>
              <path d="M23 21v-2a4 4 0 0 0-3-3.87"></path>
              <path d="M16 3.13a4 4 0 0 1 0 7.75"></path>
            </svg>
          </div>
          <div>
            <div className="nx-stat-val">{totalCount}</div>
            <div className="nx-stat-lbl">Total Registered</div>
          </div>
        </div>

        <div className="nx-stat-card">
          <div className="nx-stat-icon-wrap" style={{ background: 'var(--secondary-50)', color: 'var(--secondary-600)' }}>
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"></path>
              <circle cx="12" cy="7" r="4"></circle>
            </svg>
          </div>
          <div>
            <div className="nx-stat-val">{facultyCount}</div>
            <div className="nx-stat-lbl">Active Faculty</div>
          </div>
        </div>

        <div className="nx-stat-card">
          <div className="nx-stat-icon-wrap" style={{ background: '#ecfdf5', color: '#059669' }}>
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"></polygon>
            </svg>
          </div>
          <div>
            <div className="nx-stat-val">{hodCount}</div>
            <div className="nx-stat-lbl">Heads of Dept</div>
          </div>
        </div>

        <div className="nx-stat-card">
          <div className="nx-stat-icon-wrap" style={{ background: '#eff6ff', color: '#2563eb' }}>
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <rect x="3" y="11" width="18" height="11" rx="2" ry="2"></rect>
              <path d="M7 11V7a5 5 0 0 1 10 0v4"></path>
            </svg>
          </div>
          <div>
            <div className="nx-stat-val">{adminCount}</div>
            <div className="nx-stat-lbl">System Admins</div>
          </div>
        </div>
      </div>

      {/* ── Search & Filter Controls ── */}
      <div className="card" style={{ padding: '16px 20px', display: 'flex', gap: '14px', alignItems: 'center', flexWrap: 'wrap' }}>
        <div style={{ position: 'relative', flex: '1 1 280px', maxWidth: '360px' }}>
          <svg style={{ position: 'absolute', left: '12px', top: '50%', transform: 'translateY(-50%)', color: 'var(--neutral-400)', pointerEvents: 'none' }} width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
            <circle cx="11" cy="11" r="8"></circle>
            <line x1="21" y1="21" x2="16.65" y2="16.65"></line>
          </svg>
          <input 
            className="form-input" 
            placeholder="Search by faculty ID, name, or email..." 
            style={{ paddingLeft: '38px', height: '40px' }}
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
          />
        </div>

        <div style={{ minWidth: '220px' }}>
          <select 
            className="form-input" 
            style={{ height: '40px', cursor: 'pointer', appearance: 'auto' }}
            value={filterDept}
            onChange={(e) => setFilterDept(e.target.value)}
          >
            <option value="ALL">All Departments ({users.length})</option>
            {departments.map(d => {
              const deptUsersCount = users.filter(u => String(u.department?.departmentCode) === String(d.departmentCode)).length;
              return (
                <option key={d.departmentCode} value={d.departmentCode}>
                  {d.departmentName} ({deptUsersCount})
                </option>
              );
            })}
          </select>
        </div>

        {searchTerm && (
          <button 
            className="btn btn-secondary btn-sm"
            onClick={() => setSearchTerm('')}
            style={{ height: '40px', padding: '0 12px' }}
          >
            Clear Filter
          </button>
        )}

        <div style={{ marginLeft: 'auto', fontSize: '13px', color: 'var(--text-muted)' }}>
          Showing <strong>{filteredUsers.length}</strong> of <strong>{users.length}</strong> members
        </div>
      </div>

      {/* ── High-Contrast Enterprise Data Table ── */}
      <div className="nx-table-wrap">
        <table>
          <thead>
            <tr>
              <th onClick={() => handleSort('facultyId')} style={{ cursor: 'pointer' }}>
                Faculty ID <SortIcon columnKey="facultyId" />
              </th>
              <th onClick={() => handleSort('fullName')} style={{ cursor: 'pointer' }}>
                Full Name & Email <SortIcon columnKey="fullName" />
              </th>
              <th onClick={() => handleSort('department')} style={{ cursor: 'pointer' }}>
                Department <SortIcon columnKey="department" />
              </th>
              <th onClick={() => handleSort('role')} style={{ cursor: 'pointer' }}>
                Role <SortIcon columnKey="role" />
              </th>
              <th style={{ textAlign: 'right' }}>Actions</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr>
                <td colSpan="5" style={{ padding: '48px', textAlign: 'center', color: 'var(--text-muted)' }}>
                  <div style={{ display: 'inline-block', width: '24px', height: '24px', border: '3px solid var(--primary-200)', borderTopColor: 'var(--primary-600)', borderRadius: '50%', animation: 'aurora-spin 0.8s linear infinite', marginBottom: '8px' }}></div>
                  <div style={{ fontSize: '13px' }}>Loading faculty records…</div>
                </td>
              </tr>
            ) : filteredUsers.length === 0 ? (
              <tr>
                <td colSpan="5" style={{ padding: '48px', textAlign: 'center', color: 'var(--text-muted)' }}>
                  <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" style={{ margin: '0 auto 8px', display: 'block', color: 'var(--neutral-400)' }}>
                    <circle cx="11" cy="11" r="8"/>
                    <line x1="21" y1="21" x2="16.65" y2="16.65"/>
                  </svg>
                  <div style={{ fontWeight: '600', color: 'var(--text-primary)', marginBottom: '4px' }}>No users found</div>
                  <div style={{ fontSize: '13px' }}>No faculty records matched your search criteria.</div>
                </td>
              </tr>
            ) : (
              filteredUsers.map((user) => (
                <tr key={user.facultyId}>
                  <td>
                    <span className="badge badge-code" style={{ fontSize: '12px' }}>
                      {user.facultyId}
                    </span>
                  </td>
                  <td>
                    <div style={{ fontWeight: '600', color: 'var(--text-primary)', fontSize: '14px' }}>
                      {user.fullName}
                    </div>
                    <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px' }}>
                      {user.email || 'No email registered'}
                    </div>
                  </td>
                  <td>
                    <div style={{ color: 'var(--text-secondary)', fontWeight: '500' }}>
                      {user.department?.departmentName || 'Unassigned'}
                    </div>
                    <div style={{ fontSize: '11px', color: 'var(--text-muted)', fontFamily: 'var(--font-mono)' }}>
                      Code: {user.department?.departmentCode || 'N/A'}
                    </div>
                  </td>
                  <td>
                    {renderRoleBadge(user.role)}
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    <div style={{ display: 'inline-flex', gap: '6px', alignItems: 'center' }}>
                      <button 
                        className="btn btn-secondary btn-sm" 
                        title="Update Name / Email"
                        onClick={() => openUpdateModal(user)}
                      >
                        Edit
                      </button>

                      <select 
                        className="form-input" 
                        style={{ width: 'auto', padding: '5px 8px', fontSize: '12px', height: '30px', cursor: 'pointer', appearance: 'auto' }}
                        value=""
                        onChange={(e) => {
                          const action = e.target.value;
                          if (action === 'role') openRoleModal(user);
                          else if (action === 'reset') openResetModal(user);
                          else if (action === 'transfer') openTransferModal(user);
                          else if (action === 'delete') handleDeleteUser(user.facultyId);
                        }}
                      >
                        <option value="" disabled>More ▾</option>
                        <option value="role">Change Role</option>
                        <option value="transfer">Transfer Department</option>
                        <option value="reset">Reset Password</option>
                        <option value="delete">Delete Account</option>
                      </select>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {/* ── Modal: Add New Faculty ── */}
      {isAddModalOpen && (
        <div className="nx-modal-overlay" onClick={(e) => { if (e.target === e.currentTarget) setIsAddModalOpen(false); }}>
          <form className="nx-modal-card" onSubmit={handleAddUser}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '18px', borderBottom: '1px solid var(--border-subtle)', paddingBottom: '12px' }}>
              <h3 style={{ margin: 0, fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
                Add New Faculty
              </h3>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setIsAddModalOpen(false)} style={{ border: 'none' }}>✕</button>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: '14px', marginBottom: '22px' }}>
              <div>
                <label className="form-label">Faculty ID Generation</label>
                <div style={{ padding: '9px 12px', background: 'var(--neutral-100)', borderRadius: 'var(--radius-sm)', fontSize: '12px', color: 'var(--neutral-700)', border: '1px solid var(--border-default)' }}>
                  Auto-formatted by system upon creation (e.g., <code>7321AID005</code>)
                </div>
              </div>

              <div>
                <label className="form-label">Full Name *</label>
                <input 
                  className="form-input" 
                  placeholder="e.g. Dr. K. Anand" 
                  required 
                  value={addFullName} 
                  onChange={e => setAddFullName(e.target.value)} 
                />
              </div>

              <div>
                <label className="form-label">Email Address *</label>
                <input 
                  className="form-input" 
                  type="email" 
                  placeholder="anand@nandhatech.org" 
                  required 
                  value={addEmail} 
                  onChange={e => setAddEmail(e.target.value)} 
                />
              </div>

              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
                <div>
                  <label className="form-label">Department *</label>
                  <select 
                    className="form-input" 
                    value={addDepartment} 
                    onChange={e => setAddDepartment(e.target.value)} 
                    required
                  >
                    {departments.map(d => (
                      <option key={d.departmentCode} value={d.departmentCode}>
                        {d.departmentName}
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label className="form-label">Institutional Role *</label>
                  <select 
                    className="form-input" 
                    value={addRole} 
                    onChange={e => setAddRole(e.target.value)}
                  >
                    <option value="ROLE_FACULTY">Faculty Member</option>
                    <option value="ROLE_HOD">Head of Department (HOD)</option>
                    <option value="ROLE_ADMIN">System Administrator</option>
                  </select>
                </div>
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setIsAddModalOpen(false)}>Cancel</button>
              <button type="submit" className="btn btn-primary">Create Faculty Account</button>
            </div>
          </form>
        </div>
      )}

      {/* ── Modal: Change Role ── */}
      {isRoleModalOpen && (
        <div className="nx-modal-overlay" onClick={(e) => { if (e.target === e.currentTarget) setIsRoleModalOpen(false); }}>
          <div className="nx-modal-card">
            <h3 style={{ margin: '0 0 8px', fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)' }}>
              Modify Role Permissions
            </h3>
            <p style={{ fontSize: '13px', color: 'var(--text-muted)', marginBottom: '18px' }}>
              Adjust institutional access privileges for <strong>{selectedUser?.fullName}</strong> ({selectedUser?.facultyId}).
            </p>

            <div style={{ marginBottom: '22px' }}>
              <label className="form-label">Assign Role</label>
              <select 
                className="form-input"
                value={newRole}
                onChange={(e) => setNewRole(e.target.value)}
              >
                <option value="ROLE_FACULTY">Faculty Member (Standard Question & Paper Generator)</option>
                <option value="ROLE_HOD">HOD (Departmental Reviewer & Overseer)</option>
                <option value="ROLE_ADMIN">Administrator (Full Campus & Curriculum Management)</option>
              </select>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
              <button className="btn btn-secondary" onClick={() => setIsRoleModalOpen(false)}>Cancel</button>
              <button className="btn btn-primary" onClick={handleUpdateRole}>Save Role</button>
            </div>
          </div>
        </div>
      )}

      {/* ── Modal: Reset Password ── */}
      {isResetModalOpen && (
        <div className="nx-modal-overlay" onClick={(e) => { if (e.target === e.currentTarget) setIsResetModalOpen(false); }}>
          <div className="nx-modal-card">
            <h3 style={{ margin: '0 0 8px', fontSize: '18px', fontWeight: '700', color: 'var(--error-text)' }}>
              Reset Faculty Password
            </h3>
            <p style={{ fontSize: '13px', color: 'var(--text-secondary)', marginBottom: '16px', lineHeight: '1.6' }}>
              Are you sure you want to reset credentials for <strong>{selectedUser?.fullName}</strong> ({selectedUser?.facultyId})?
            </p>
            <div style={{ padding: '12px 14px', background: 'var(--warning-surface)', border: '1px solid var(--warning-border)', borderRadius: 'var(--radius-sm)', marginBottom: '22px' }}>
              <div style={{ fontSize: '12px', color: 'var(--warning-text)', fontWeight: '600' }}>
                New Password Formula:
              </div>
              <div style={{ fontSize: '12px', color: 'var(--warning-text)', marginTop: '2px' }}>
                <code>DepartmentCode + FacultyID</code> (e.g., <code>1047321CSE001</code>)
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
              <button className="btn btn-secondary" onClick={() => setIsResetModalOpen(false)}>Cancel</button>
              <button className="btn btn-danger" onClick={handleResetPassword}>Confirm Password Reset</button>
            </div>
          </div>
        </div>
      )}

      {/* ── Modal: Transfer Department ── */}
      {isTransferModalOpen && (
        <div className="nx-modal-overlay" onClick={(e) => { if (e.target === e.currentTarget) setIsTransferModalOpen(false); }}>
          <div className="nx-modal-card">
            <h3 style={{ margin: '0 0 8px', fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)' }}>
              Transfer Department
            </h3>
            <p style={{ fontSize: '13px', color: 'var(--text-muted)', marginBottom: '18px', lineHeight: '1.5' }}>
              Transferring <strong>{selectedUser?.fullName}</strong> will automatically generate a new Department-specific Faculty ID and update their login credentials.
            </p>

            <div style={{ marginBottom: '22px' }}>
              <label className="form-label">Destination Department</label>
              <select 
                className="form-input"
                value={transferDeptCode}
                onChange={(e) => setTransferDeptCode(e.target.value)}
              >
                {departments.map(d => (
                  <option key={d.departmentCode} value={d.departmentCode}>
                    {d.departmentName} (Code: {d.departmentCode})
                  </option>
                ))}
              </select>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
              <button className="btn btn-secondary" onClick={() => setIsTransferModalOpen(false)}>Cancel</button>
              <button className="btn btn-primary" onClick={handleTransfer}>Confirm Transfer</button>
            </div>
          </div>
        </div>
      )}

      {/* ── Modal: Update Details ── */}
      {isUpdateModalOpen && (
        <div className="nx-modal-overlay" onClick={(e) => { if (e.target === e.currentTarget) setIsUpdateModalOpen(false); }}>
          <form className="nx-modal-card" onSubmit={handleUpdateUser}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '16px', borderBottom: '1px solid var(--border-subtle)', paddingBottom: '10px' }}>
              <h3 style={{ margin: 0, fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)' }}>
                Edit Faculty Details
              </h3>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setIsUpdateModalOpen(false)} style={{ border: 'none' }}>✕</button>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: '14px', marginBottom: '22px' }}>
              <div>
                <label className="form-label">Faculty ID (Read Only)</label>
                <input 
                  className="form-input" 
                  disabled 
                  value={selectedUser?.facultyId || ''} 
                  style={{ background: 'var(--neutral-100)', color: 'var(--neutral-600)' }} 
                />
              </div>

              <div>
                <label className="form-label">Full Name *</label>
                <input 
                  className="form-input" 
                  required 
                  value={updateFullName} 
                  onChange={e => setUpdateFullName(e.target.value)} 
                />
              </div>

              <div>
                <label className="form-label">Email Address *</label>
                <input 
                  className="form-input" 
                  type="email" 
                  required 
                  value={updateEmail} 
                  onChange={e => setUpdateEmail(e.target.value)} 
                />
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setIsUpdateModalOpen(false)}>Cancel</button>
              <button type="submit" className="btn btn-primary">Save Changes</button>
            </div>
          </form>
        </div>
      )}

    </div>
  );
};

export default UserManagement;
