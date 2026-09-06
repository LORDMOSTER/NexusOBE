import React, { useState, useEffect } from 'react';

const Dashboard = () => {
  const [stats, setStats] = useState({ totalFaculty: 0, departments: 0 });
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const fetchUsers = async () => {
      try {
        const response = await fetch('http://localhost:8080/api/faculty/all');
        const data = await response.json();
        const depts = new Set(data.map(u => u.department?.departmentCode));
        setStats({ totalFaculty: data.length, departments: depts.size });
      } catch (err) {
        console.error('Error fetching stats:', err);
      } finally {
        setLoading(false);
      }
    };
    fetchUsers();
  }, []);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '32px' }}>
      <h2 style={{ margin: 0, fontSize: '28px', color: '#2d3748' }}>Admin Overview</h2>
      
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(280px, 1fr))', gap: '32px' }}>
        <div className="neo-surface" style={{ padding: '32px', display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
          <div style={{ fontSize: '16px', color: '#718096', fontWeight: '600', marginBottom: '16px' }}>Total Faculty</div>
          <div style={{ fontSize: '48px', fontWeight: '800', color: '#3182ce' }}>
            {loading ? '...' : stats.totalFaculty}
          </div>
        </div>
        
        <div className="neo-surface" style={{ padding: '32px', display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
          <div style={{ fontSize: '16px', color: '#718096', fontWeight: '600', marginBottom: '16px' }}>Departments</div>
          <div style={{ fontSize: '48px', fontWeight: '800', color: '#3182ce' }}>
            {loading ? '...' : stats.departments}
          </div>
        </div>
        
        <div className="neo-surface" style={{ padding: '32px', display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
          <div style={{ fontSize: '16px', color: '#718096', fontWeight: '600', marginBottom: '16px' }}>System Health</div>
          <div style={{ fontSize: '32px', fontWeight: '800', color: '#38a169', display: 'flex', alignItems: 'center', gap: '12px', marginTop: '8px' }}>
            <span style={{ fontSize: '24px' }}>●</span> Online
          </div>
        </div>
      </div>

      <div className="neo-surface" style={{ padding: '32px' }}>
        <h3 style={{ margin: '0 0 24px 0', fontSize: '20px', color: '#2d3748' }}>Admin Capabilities</h3>
        <ul style={{ margin: 0, paddingLeft: '24px', color: '#4a5568', display: 'flex', flexDirection: 'column', gap: '12px', fontSize: '16px' }}>
          <li>Seamless Role Management and Assignment</li>
          <li>Instant Password Resets for Security</li>
          <li>New College and Department Onboarding</li>
        </ul>
      </div>
    </div>
  );
};
export default Dashboard;
