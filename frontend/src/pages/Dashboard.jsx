import React, { useState, useEffect } from 'react';

const Dashboard = () => {
  const [stats, setStats] = useState({ totalFaculty: 0, departments: 0 });
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const fetchUsers = async () => {
      try {
        const response = await fetch('http://localhost:8080/api/faculty/all');
        const data = await response.json();
        
        const totalFaculty = data.length;
        const uniqueDepartments = new Set(
          data.map(user => user.department?.departmentCode).filter(Boolean)
        ).size;

        setStats({ totalFaculty, departments: uniqueDepartments });
      } catch (err) {
        console.error('Error fetching dashboard stats:', err);
      } finally {
        setLoading(false);
      }
    };
    fetchUsers();
  }, []);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '32px' }}>
      <h2 style={{ margin: 0, fontSize: '28px', color: 'var(--text-primary)' }}>Overview Dashboard</h2>
      
      <div style={{ display: 'flex', gap: '32px' }}>
        
        {/* Total Faculty Card */}
        <div className="neo-surface" style={{ flex: 1, padding: '32px', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center' }}>
          <div style={{ fontSize: '14px', color: 'var(--text-secondary)', textTransform: 'uppercase', letterSpacing: '0.1em', fontWeight: '600' }}>
            Total Faculty
          </div>
          {loading ? (
            <div style={{ fontSize: '48px', fontWeight: '800', color: 'var(--text-primary)', marginTop: '8px' }}>...</div>
          ) : (
            <div style={{ fontSize: '48px', fontWeight: '800', color: 'var(--accent-primary)', marginTop: '8px' }}>
              {stats.totalFaculty}
            </div>
          )}
        </div>

        {/* Departments Card */}
        <div className="neo-surface" style={{ flex: 1, padding: '32px', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center' }}>
          <div style={{ fontSize: '14px', color: 'var(--text-secondary)', textTransform: 'uppercase', letterSpacing: '0.1em', fontWeight: '600' }}>
            Departments
          </div>
          {loading ? (
            <div style={{ fontSize: '48px', fontWeight: '800', color: 'var(--text-primary)', marginTop: '8px' }}>...</div>
          ) : (
            <div style={{ fontSize: '48px', fontWeight: '800', color: 'var(--accent-success)', marginTop: '8px' }}>
              {stats.departments}
            </div>
          )}
        </div>

        {/* System Health Card */}
        <div className="neo-surface" style={{ flex: 1, padding: '32px', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center' }}>
          <div style={{ fontSize: '14px', color: 'var(--text-secondary)', textTransform: 'uppercase', letterSpacing: '0.1em', fontWeight: '600' }}>
            System Health
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px', marginTop: '16px' }}>
            <div style={{ width: '16px', height: '16px', borderRadius: '50%', backgroundColor: 'var(--accent-success)', boxShadow: '0 0 12px var(--accent-success)' }} />
            <span style={{ fontSize: '24px', fontWeight: '700', color: 'var(--text-primary)' }}>Online</span>
          </div>
        </div>

      </div>

      <div className="neo-surface" style={{ padding: '32px' }}>
        <h3 style={{ margin: '0 0 16px 0', color: 'var(--text-primary)' }}>Admin Capabilities</h3>
        <ul style={{ color: 'var(--text-secondary)', lineHeight: '1.8', margin: 0, paddingLeft: '24px' }}>
          <li><strong>Role Management:</strong> Assign HOD or Faculty roles dynamically.</li>
          <li><strong>Password Resets:</strong> Securely reset faculty passwords to department defaults.</li>
          <li><strong>College Onboarding:</strong> Add new departments and onboard entire institutions.</li>
          <li><strong>Curriculum Control:</strong> Build subject lists and nested syllabus modules seamlessly.</li>
        </ul>
      </div>
    </div>
  );
};

export default Dashboard;
