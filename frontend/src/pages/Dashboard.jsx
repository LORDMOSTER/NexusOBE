import React, { useState, useEffect } from 'react';

const StatCard = ({ label, value, color, loading, icon }) => (
  <div className="card" style={{ padding: '20px 24px', flex: 1, display: 'flex', flexDirection: 'column', gap: '12px' }}>
    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
      <span style={{ fontSize: '12px', fontWeight: '600', color: 'var(--text-secondary)', textTransform: 'uppercase', letterSpacing: '0.06em' }}>{label}</span>
      <div style={{
        width: 32, height: 32, borderRadius: '8px',
        background: color + '20', color: color,
        display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: '16px'
      }}>{icon}</div>
    </div>
    <div style={{ fontSize: '32px', fontWeight: '700', color: loading ? 'var(--text-muted)' : color, letterSpacing: '-1px' }}>
      {loading ? '—' : value}
    </div>
  </div>
);

const Dashboard = () => {
  const [stats, setStats] = useState({ totalFaculty: 0, departments: 0, courses: 0 });
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const fetchStats = async () => {
      try {
        const [facultyRes, coursesRes] = await Promise.all([
          fetch('http://localhost:8080/api/faculty/all'),
          fetch('http://localhost:8080/api/courses/all'),
        ]);
        const facultyData = await facultyRes.json();
        const coursesData = await coursesRes.json();

        const totalFaculty = facultyData.length;
        const uniqueDepts = new Set(facultyData.map(u => u.department?.departmentCode).filter(Boolean)).size;

        setStats({ totalFaculty, departments: uniqueDepts, courses: coursesData.length });
      } catch (err) {
        console.error('Dashboard fetch error:', err);
      } finally {
        setLoading(false);
      }
    };
    fetchStats();
  }, []);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px' }}>
      {/* Page header */}
      <div>
        <h1 style={{ fontSize: '22px', fontWeight: '700', color: 'var(--text-primary)' }}>Overview</h1>
        <p style={{ fontSize: '13px', color: 'var(--text-secondary)', marginTop: '4px' }}>Welcome back. Here's what's happening today.</p>
      </div>

      {/* Stat cards */}
      <div style={{ display: 'flex', gap: '16px', flexWrap: 'wrap' }}>
        <StatCard label="Total Faculty"  value={stats.totalFaculty}  color="var(--accent)"   loading={loading} icon="👥" />
        <StatCard label="Departments"    value={stats.departments}    color="var(--success)"  loading={loading} icon="🏢" />
        <StatCard label="Courses"        value={stats.courses}        color="var(--warning)"  loading={loading} icon="📚" />
        <div className="card" style={{ padding: '20px 24px', flex: 1, display: 'flex', flexDirection: 'column', gap: '12px', minWidth: '160px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
            <span style={{ fontSize: '12px', fontWeight: '600', color: 'var(--text-secondary)', textTransform: 'uppercase', letterSpacing: '0.06em' }}>System</span>
            <div style={{ width: 32, height: 32, borderRadius: '8px', background: 'var(--success-light)', display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: '16px' }}>✅</div>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginTop: '4px' }}>
            <div style={{ width: 8, height: 8, borderRadius: '50%', background: 'var(--success)', boxShadow: '0 0 6px var(--success)' }} />
            <span style={{ fontSize: '18px', fontWeight: '700', color: 'var(--success)' }}>Online</span>
          </div>
        </div>
      </div>

      {/* Quick actions */}
      <div className="card" style={{ padding: '20px 24px' }}>
        <h3 style={{ fontSize: '14px', fontWeight: '600', color: 'var(--text-primary)', marginBottom: '16px' }}>Platform Capabilities</h3>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))', gap: '12px' }}>
          {[
            { icon: '🔐', title: 'Role Management',     desc: 'Assign HOD or Faculty roles dynamically across departments.' },
            { icon: '🔑', title: 'Password Control',    desc: 'Securely reset faculty credentials to department defaults.' },
            { icon: '🏫', title: 'College Onboarding',  desc: 'Add departments and onboard staff to new institutions.' },
            { icon: '📖', title: 'Curriculum Builder',  desc: 'Build 5-unit syllabus modules with OCR image extraction.' },
          ].map((c, i) => (
            <div key={i} style={{ padding: '14px 16px', borderRadius: 'var(--radius-md)', border: '1px solid var(--border)', display: 'flex', gap: '12px', alignItems: 'flex-start' }}>
              <span style={{ fontSize: '20px', flexShrink: 0 }}>{c.icon}</span>
              <div>
                <div style={{ fontSize: '13px', fontWeight: '600', color: 'var(--text-primary)', marginBottom: '3px' }}>{c.title}</div>
                <div style={{ fontSize: '12px', color: 'var(--text-secondary)', lineHeight: '1.5' }}>{c.desc}</div>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

export default Dashboard;
