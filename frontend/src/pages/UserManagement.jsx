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
  const [addFacultyId, setAddFacultyId] = useState('');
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
    const matchesSearch = u.fullName.toLowerCase().includes(searchTerm.toLowerCase()) || 
                          u.facultyId.toLowerCase().includes(searchTerm.toLowerCase());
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
        toast('User updated successfully.', 'success');
      } else {
        toast('Failed to update user.', 'error');
      }
    } catch (err) {
      console.error('Error updating user:', err);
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
      }
    } catch (err) {
      console.error('Error updating role:', err);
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
      }
    } catch (err) {
      console.error('Error resetting password:', err);
    }
  };

  const handleDeleteUser = async (facultyId) => {
    const ok = await confirm({ title: 'Delete User', message: `Permanently delete user ${facultyId}? This cannot be undone.` });
    if (!ok) return;
    try {
      const response = await fetch(`http://localhost:8080/api/faculty/delete/${facultyId}`, {
        method: 'DELETE'
      });
      if (response.ok) {
        fetchData();
        toast('User deleted.', 'success');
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
        setAddFullName(''); setAddEmail('');
        toast(`User added successfully. ID: ${createdUser.facultyId}, Password: ${createdUser.passwordHash}`, 'success');
      } else {
        toast('Failed to add user.', 'error');
      }
    } catch (err) {
      console.error('Error adding user:', err);
    }
  };

  const SortIcon = ({ columnKey }) => {
    if (sortConfig.key !== columnKey) return <span style={{ opacity: 0.3, marginLeft: '4px' }}>↕</span>;
    return <span style={{ marginLeft: '4px', color: 'var(--accent-primary)' }}>{sortConfig.direction === 'asc' ? '↑' : '↓'}</span>;
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '32px', position: 'relative' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h2 style={{ margin: 0, fontSize: '28px',  }}>Manage Users</h2>
        <button className="neo-button" style={{ color: 'var(--accent-primary)' }} onClick={() => setIsAddModalOpen(true)}>+ Add New User</button>
      </div>

      <div style={{ display: 'flex', gap: '16px', alignItems: 'center' }}>
        <input 
          className="neo-input" 
          placeholder="Search by name or ID..." 
          style={{ maxWidth: '300px' }}
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
        />
        <select 
          className="neo-input" 
          style={selectStyle}
          value={filterDept}
          onChange={(e) => setFilterDept(e.target.value)}
        >
          <option value="ALL">All Departments</option>
          {departments.map(d => (
            <option key={d.departmentCode} value={d.departmentCode}>{d.departmentName}</option>
          ))}
        </select>
      </div>

      <div className="neo-surface" style={{ padding: '24px', overflowX: 'auto' }}>
        <table style={{ width: '100%', borderCollapse: 'collapse', textAlign: 'left' }}>
          <thead>
            <tr>
              <th onClick={() => handleSort('facultyId')} style={{ cursor: 'pointer', padding: '16px', color: 'var(--text-muted)', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid var(--border-color)' }}>
                Faculty ID <SortIcon columnKey="facultyId" />
              </th>
              <th onClick={() => handleSort('fullName')} style={{ cursor: 'pointer', padding: '16px', color: 'var(--text-muted)', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid var(--border-color)' }}>
                Full Name <SortIcon columnKey="fullName" />
              </th>
              <th onClick={() => handleSort('department')} style={{ cursor: 'pointer', padding: '16px', color: 'var(--text-muted)', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid var(--border-color)' }}>
                Department <SortIcon columnKey="department" />
              </th>
              <th onClick={() => handleSort('role')} style={{ cursor: 'pointer', padding: '16px', color: 'var(--text-muted)', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid var(--border-color)' }}>
                Role <SortIcon columnKey="role" />
              </th>
              <th style={{ padding: '16px', color: 'var(--text-muted)', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid var(--border-color)', textAlign: 'right' }}>Actions</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr><td colSpan="5" style={{ padding: '32px', textAlign: 'center', color: 'var(--text-muted)' }}>Loading users...</td></tr>
            ) : filteredUsers.length === 0 ? (
              <tr><td colSpan="5" style={{ padding: '32px', textAlign: 'center', color: 'var(--text-muted)' }}>No users found matching filters.</td></tr>
            ) : (
              filteredUsers.map((user) => (
                <tr key={user.facultyId} style={{ borderBottom: '1px solid var(--border-color)' }}>
                  <td style={{ padding: '16px', fontWeight: '600',  }}>{user.facultyId}</td>
                  <td style={{ padding: '16px' }}>
                    <div style={{ fontWeight: '600',  }}>{user.fullName}</div>
                    <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '4px' }}>{user.email}</div>
                  </td>
                  <td style={{ padding: '16px', color: 'var(--text-muted)' }}>{user.department?.departmentName || user.department?.departmentCode || 'N/A'}</td>
                  <td style={{ padding: '16px' }}>
                    <span style={{ 
                      padding: '4px 10px', borderRadius: '12px', fontSize: '11px', fontWeight: '700',
                      boxShadow: 'inset 3px 3px 6px var(--shadow-dark), inset -3px -3px 6px var(--shadow-light)',
                      color: user.role === 'ROLE_ADMIN' ? 'var(--accent-primary)' : 'var(--accent-success)'
                    }}>
                      {user.role?.replace('ROLE_', '')}
                    </span>
                  </td>
                  <td style={{ padding: '16px', textAlign: 'right' }}>
                    <div style={{ display: 'flex', gap: '8px', justifyContent: 'flex-end' }}>
                      <select 
                        className="neo-input" 
                        style={{ ...selectStyle, padding: '6px 30px 6px 12px', fontSize: '12px', height: '32px', width: 'auto' }}
                        value=""
                        onChange={(e) => {
                          const action = e.target.value;
                          if (action === 'update') openUpdateModal(user);
                          else if (action === 'role') openRoleModal(user);
                          else if (action === 'reset') openResetModal(user);
                          else if (action === 'transfer') openTransferModal(user);
                          else if (action === 'delete') handleDeleteUser(user.facultyId);
                        }}
                      >
                        <option value="" disabled>Actions</option>
                        <option value="update">Update</option>
                        <option value="role">Role</option>
                        <option value="reset">Reset</option>
                        <option value="transfer">Transfer</option>
                        <option value="delete">Delete</option>
                      </select>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {isAddModalOpen && (
        <div style={modalOverlayStyle}>
          <form className="neo-surface" style={modalContentStyle} onSubmit={handleAddUser}>
            <h3 style={{ margin: '0 0 24px 0',  }}>Add New Faculty</h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', marginBottom: '24px' }}>
              <div>
                <label style={labelStyle}>Faculty ID</label>
                <div style={{ padding: '10px 12px', background: 'var(--surface-hover)', borderRadius: 'var(--radius-sm)', fontSize: '13px', color: 'var(--text-muted)' }}>
                  Auto-generated upon creation (e.g., 7321CSE001)
                </div>
              </div>
              <div>
                <label style={labelStyle}>Full Name</label>
                <input className="neo-input" placeholder="e.g. John Doe" required value={addFullName} onChange={e => setAddFullName(e.target.value)} />
              </div>
              <div>
                <label style={labelStyle}>Email</label>
                <input className="neo-input" type="email" placeholder="john@nandha.edu.in" required value={addEmail} onChange={e => setAddEmail(e.target.value)} />
              </div>
              <div style={{ display: 'flex', gap: '16px' }}>
                <div style={{ flex: 1 }}>
                  <label style={labelStyle}>Department</label>
                  <select className="neo-input" style={selectStyle} value={addDepartment} onChange={e => setAddDepartment(e.target.value)} required>
                    {departments.map(d => (
                      <option key={d.departmentCode} value={d.departmentCode}>{d.departmentName}</option>
                    ))}
                  </select>
                </div>
                <div style={{ flex: 1 }}>
                  <label style={labelStyle}>Role</label>
                  <select className="neo-input" style={selectStyle} value={addRole} onChange={e => setAddRole(e.target.value)}>
                    <option value="ROLE_FACULTY">FACULTY</option>
                    <option value="ROLE_HOD">HOD</option>
                    <option value="ROLE_ADMIN">ADMIN</option>
                  </select>
                </div>
              </div>
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '16px' }}>
              <button type="button" className="neo-button" onClick={() => setIsAddModalOpen(false)}>Cancel</button>
              <button type="submit" className="neo-button" style={{ color: 'var(--accent-primary)' }}>Create User</button>
            </div>
          </form>
        </div>
      )}

      {isRoleModalOpen && (
        <div style={modalOverlayStyle}>
          <div className="neo-surface" style={modalContentStyle}>
            <h3 style={{ margin: '0 0 16px 0',  }}>Change Role</h3>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '24px' }}>
              Update role for <strong>{selectedUser?.fullName}</strong>.
            </p>
            <select 
              className="neo-input"
              value={newRole}
              onChange={(e) => setNewRole(e.target.value)}
              style={{ ...selectStyle, marginBottom: '24px' }}
            >
              <option value="ROLE_ADMIN">ADMIN</option>
              <option value="ROLE_HOD">HOD</option>
              <option value="ROLE_FACULTY">FACULTY</option>
            </select>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '16px' }}>
              <button className="neo-button" onClick={() => setIsRoleModalOpen(false)}>Cancel</button>
              <button className="neo-button" style={{ color: 'var(--accent-primary)' }} onClick={handleUpdateRole}>Save</button>
            </div>
          </div>
        </div>
      )}

      {isResetModalOpen && (
        <div style={modalOverlayStyle}>
          <div className="neo-surface" style={modalContentStyle}>
            <h3 style={{ margin: '0 0 16px 0', color: 'var(--accent-danger)' }}>Reset Password</h3>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '24px', lineHeight: '1.5' }}>
              Are you sure you want to reset the password for <strong>{selectedUser?.fullName}</strong>? 
              <br/><br/>
              It will be reset to the default format: <code>DepartmentCode + FacultyID</code>.
            </p>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '16px' }}>
              <button className="neo-button" onClick={() => setIsResetModalOpen(false)}>Cancel</button>
              <button className="neo-button" style={{ color: 'var(--accent-danger)' }} onClick={handleResetPassword}>Confirm Reset</button>
            </div>
          </div>
        </div>
      )}

      {isTransferModalOpen && (
        <div style={modalOverlayStyle}>
          <div className="neo-surface" style={modalContentStyle}>
            <h3 style={{ margin: '0 0 16px 0',  }}>Transfer Department</h3>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '24px' }}>
              Transfer <strong>{selectedUser?.fullName}</strong> to a new department. A new ID and password will be generated.
            </p>
            <select 
              className="neo-input"
              value={transferDeptCode}
              onChange={(e) => setTransferDeptCode(e.target.value)}
              style={{ ...selectStyle, marginBottom: '24px' }}
            >
              {departments.map(d => (
                <option key={d.departmentCode} value={d.departmentCode}>{d.departmentName}</option>
              ))}
            </select>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '16px' }}>
              <button className="neo-button" onClick={() => setIsTransferModalOpen(false)}>Cancel</button>
              <button className="neo-button" style={{ color: 'var(--accent-primary)' }} onClick={handleTransfer}>Transfer User</button>
            </div>
          </div>
        </div>
      )}

      {isUpdateModalOpen && (
        <div style={modalOverlayStyle}>
          <form className="neo-surface" style={modalContentStyle} onSubmit={handleUpdateUser}>
            <h3 style={{ margin: '0 0 24px 0' }}>Update Faculty</h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', marginBottom: '24px' }}>
              <div>
                <label style={labelStyle}>Full Name</label>
                <input className="neo-input" placeholder="e.g. John Doe" required value={updateFullName} onChange={e => setUpdateFullName(e.target.value)} />
              </div>
              <div>
                <label style={labelStyle}>Email</label>
                <input className="neo-input" type="email" placeholder="john@nandha.edu.in" required value={updateEmail} onChange={e => setUpdateEmail(e.target.value)} />
              </div>
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '16px' }}>
              <button type="button" className="neo-button" onClick={() => setIsUpdateModalOpen(false)}>Cancel</button>
              <button type="submit" className="neo-button" style={{ color: 'var(--accent-primary)' }}>Save Changes</button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};

const modalOverlayStyle = {
  position: 'fixed',
  top: 0, left: 0, right: 0, bottom: 0,
  backgroundColor: 'rgba(0,0,0, 0.4)',
  backdropFilter: 'blur(4px)',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  zIndex: 100
};

const modalContentStyle = {
  padding: '32px',
  width: '100%',
  maxWidth: '450px',
  display: 'flex',
  flexDirection: 'column'
};

const selectStyle = {
  cursor: 'pointer',
  appearance: 'none',
  WebkitAppearance: 'none',
  backgroundImage: `url("data:image/svg+xml;charset=UTF-8,%3csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='%23718096' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'%3e%3cpolyline points='6 9 12 15 18 9'%3e%3c/polyline%3e%3c/svg%3e")`,
  backgroundRepeat: 'no-repeat',
  backgroundPosition: 'right 16px center',
  backgroundSize: '16px',
  paddingRight: '40px'
};

const labelStyle = { 
  fontSize: '13px', 
  fontWeight: '600', 
  marginLeft: '4px', 
  display: 'block', 
  marginBottom: '8px', 
  color: 'var(--text-muted)' 
};

export default UserManagement;
