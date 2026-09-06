import React, { useState, useEffect } from 'react';

const UserManagement = () => {
  const [users, setUsers] = useState([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const fetchUsers = async () => {
      try {
        const response = await fetch('http://localhost:8080/api/faculty/all');
        const data = await response.json();
        setUsers(data);
      } catch (err) {
        console.error('Error fetching users:', err);
      } finally {
        setLoading(false);
      }
    };
    fetchUsers();
  }, []);

  const handleResetPassword = (id) => {
    alert(`API Call to backend to reset password for ${id}`);
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '32px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h2 style={{ margin: 0, fontSize: '28px', color: '#2d3748' }}>Manage Users</h2>
        <button className="neo-button" style={{ color: '#3182ce' }}>+ Add New User</button>
      </div>

      <div className="neo-surface" style={{ padding: '24px', overflowX: 'auto' }}>
        <table style={{ width: '100%', borderCollapse: 'collapse', textAlign: 'left' }}>
          <thead>
            <tr>
              <th style={{ padding: '16px', color: '#718096', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid rgba(163,177,198,0.3)' }}>Faculty ID</th>
              <th style={{ padding: '16px', color: '#718096', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid rgba(163,177,198,0.3)' }}>Full Name</th>
              <th style={{ padding: '16px', color: '#718096', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid rgba(163,177,198,0.3)' }}>Department</th>
              <th style={{ padding: '16px', color: '#718096', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid rgba(163,177,198,0.3)' }}>Role</th>
              <th style={{ padding: '16px', color: '#718096', fontSize: '13px', textTransform: 'uppercase', letterSpacing: '0.05em', borderBottom: '2px solid rgba(163,177,198,0.3)', textAlign: 'right' }}>Actions</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr><td colSpan="5" style={{ padding: '32px', textAlign: 'center', color: '#718096' }}>Loading users...</td></tr>
            ) : (
              users.map((user) => (
                <tr key={user.facultyId} style={{ borderBottom: '1px solid rgba(163,177,198,0.2)' }}>
                  <td style={{ padding: '16px', fontWeight: '600', color: '#2d3748' }}>{user.facultyId}</td>
                  <td style={{ padding: '16px' }}>
                    <div style={{ fontWeight: '600', color: '#2d3748' }}>{user.fullName}</div>
                    <div style={{ fontSize: '12px', color: '#718096', marginTop: '4px' }}>{user.email}</div>
                  </td>
                  <td style={{ padding: '16px', color: '#4a5568' }}>{user.department?.name || 'N/A'}</td>
                  <td style={{ padding: '16px' }}>
                    <span style={{ 
                      padding: '4px 10px', borderRadius: '12px', fontSize: '11px', fontWeight: '700',
                      boxShadow: 'inset 3px 3px 6px rgba(163,177,198,0.4), inset -3px -3px 6px rgba(255,255,255,0.4)',
                      color: user.role === 'ROLE_ADMIN' ? '#3182ce' : '#38a169'
                    }}>
                      {user.role?.replace('ROLE_', '')}
                    </span>
                  </td>
                  <td style={{ padding: '16px', textAlign: 'right' }}>
                    <div style={{ display: 'flex', gap: '12px', justifyContent: 'flex-end' }}>
                      <button className="neo-button" style={{ padding: '8px 16px', fontSize: '12px' }}>Promote</button>
                      <button className="neo-button" style={{ padding: '8px 16px', fontSize: '12px', color: '#e53e3e' }} onClick={() => handleResetPassword(user.facultyId)}>Reset</button>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
};
export default UserManagement;
