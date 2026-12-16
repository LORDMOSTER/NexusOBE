import React, { useContext, useState, useEffect } from 'react';
import { SettingsContext } from '../context/SettingsContext';
import { useToast, useConfirm } from '../components/Notifications';

const CollegeSettings = ({ currentUser }) => {
  const toast   = useToast();
  const confirm = useConfirm();
  const { headerText, setHeaderText } = useContext(SettingsContext);
  
  const [colleges, setColleges] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [headerInput, setHeaderInput] = useState(headerText || '');
  
  // Edit College State
  const [editingCollege, setEditingCollege] = useState(null);
  const [editCollegeName, setEditCollegeName] = useState('');

  // Add Department State
  const [isDeptModalOpen, setIsDeptModalOpen] = useState(false);
  const [newDeptCode, setNewDeptCode] = useState('');
  const [newDeptName, setNewDeptName] = useState('');

  // Edit Department State
  const [editingDeptCode, setEditingDeptCode] = useState(null);
  const [editDeptName, setEditDeptName] = useState('');

  useEffect(() => {
    setHeaderInput(headerText || '');
  }, [headerText]);

  const fetchData = async () => {
    try {
      const [colRes, depRes] = await Promise.all([
        fetch('http://localhost:8080/api/college/all'),
        fetch('http://localhost:8080/api/department/all')
      ]);
      const colData = await colRes.json();
      const depData = await depRes.json();
      
      setColleges(colData);
      
      if (currentUser?.college) {
        setDepartments(depData.filter(d => d.college?.collegeCode === currentUser.college.collegeCode));
      } else {
        setDepartments(depData);
      }
    } catch (err) {
      console.error("Error fetching settings data", err);
    }
  };

  useEffect(() => {
    fetchData();
  }, [currentUser]);

  const handleSaveHeader = () => {
    setHeaderText(headerInput);
    toast('Global portal header updated successfully.', 'success');
  };

  const handleUpdateCollege = async (collegeCode) => {
    if (!editCollegeName.trim()) {
      toast('College name cannot be blank.', 'warning');
      return;
    }
    try {
      const response = await fetch(`http://localhost:8080/api/college/update/${collegeCode}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ collegeName: editCollegeName.trim() })
      });
      if (response.ok) {
        setEditingCollege(null);
        fetchData();
        toast('Institution details saved successfully.', 'success');
      } else {
        toast('Failed to update college details.', 'error');
      }
    } catch (err) {
      console.error("Error updating college", err);
      toast('Network error updating college.', 'error');
    }
  };

  const handleAddDepartment = async (e) => {
    e.preventDefault();
    if (!currentUser?.college) {
      toast('No active college context.', 'error');
      return;
    }
    if (!newDeptCode.trim() || !newDeptName.trim()) {
      toast('Please enter both code and name.', 'warning');
      return;
    }
    
    try {
      const response = await fetch('http://localhost:8080/api/department/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ 
          departmentCode: newDeptCode.trim(), 
          departmentName: newDeptName.trim(),
          college: { collegeCode: currentUser.college.collegeCode }
        })
      });
      if (response.ok) {
        setIsDeptModalOpen(false);
        setNewDeptCode('');
        setNewDeptName('');
        fetchData();
        toast('Department registered successfully.', 'success');
      } else {
        toast('Failed to add department. Code may already exist.', 'error');
      }
    } catch (err) {
      console.error("Error adding department", err);
      toast('Network error adding department.', 'error');
    }
  };

  const handleUpdateDepartment = async (deptCode) => {
    if (!editDeptName.trim()) {
      toast('Department name cannot be blank.', 'warning');
      return;
    }
    try {
      const response = await fetch(`http://localhost:8080/api/department/update/${deptCode}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ departmentName: editDeptName.trim() })
      });
      if (response.ok) {
        setEditingDeptCode(null);
        fetchData();
        toast('Department updated successfully.', 'success');
      } else {
        toast('Failed to update department.', 'error');
      }
    } catch (err) {
      console.error("Error updating department", err);
      toast('Network error updating department.', 'error');
    }
  };

  const handleDeleteDepartment = async (deptCode) => {
    const ok = await confirm({ 
      title: 'Delete Department', 
      message: `Permanently delete department ${deptCode}? Note that this will fail if faculty accounts or courses are currently associated with it.` 
    });
    if (!ok) return;
    try {
      const response = await fetch(`http://localhost:8080/api/department/delete/${deptCode}`, {
        method: 'DELETE'
      });
      if (response.ok) {
        fetchData();
        toast('Department removed.', 'success');
      } else {
        toast('Failed to delete department. Ensure no faculty are assigned to it.', 'error');
      }
    } catch (err) {
      console.error("Error deleting department", err);
      toast('Network error deleting department.', 'error');
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '1280px', margin: '0 auto', width: '100%' }}>
      
      {/* ── Page Header ── */}
      <div>
        <h1 style={{ margin: 0, fontSize: '26px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)', letterSpacing: '-0.02em' }}>
          College & System Settings
        </h1>
        <p style={{ margin: '4px 0 0', fontSize: '13px', color: 'var(--text-muted)' }}>
          Configure institution identity, portal header branding, and departmental structure.
        </p>
      </div>

      {/* ── Top Row: Configuration Cards ── */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(420px, 1fr))', gap: '20px' }}>
        
        {/* Portal Branding Card */}
        <div className="card" style={{ padding: '24px', display: 'flex', flexDirection: 'column', gap: '18px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px', borderBottom: '1px solid var(--border-subtle)', paddingBottom: '14px' }}>
            <div style={{ width: 36, height: 36, borderRadius: 'var(--radius-sm)', background: 'var(--primary-50)', color: 'var(--primary-600)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <rect x="3" y="3" width="18" height="18" rx="2" ry="2"></rect>
                <line x1="3" y1="9" x2="21" y2="9"></line>
                <line x1="9" y1="21" x2="9" y2="9"></line>
              </svg>
            </div>
            <div>
              <h2 style={{ margin: 0, fontSize: '16px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
                Portal Branding & Header
              </h2>
              <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                Global banner text shown on the top bar of all portals
              </div>
            </div>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
            <label className="form-label">Global Topbar Header Text</label>
            <div style={{ display: 'flex', gap: '10px' }}>
              <input 
                type="text" 
                className="form-input" 
                value={headerInput}
                onChange={(e) => setHeaderInput(e.target.value)}
                placeholder="e.g. Nandha College of Technology"
              />
              <button className="btn btn-primary" onClick={handleSaveHeader}>
                Save
              </button>
            </div>
            <div style={{ fontSize: '11px', color: 'var(--text-muted)', marginTop: '2px' }}>
              Current Active: <strong>{headerText}</strong>
            </div>
          </div>
        </div>

        {/* Institution Details Card */}
        <div className="card" style={{ padding: '24px', display: 'flex', flexDirection: 'column', gap: '18px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px', borderBottom: '1px solid var(--border-subtle)', paddingBottom: '14px' }}>
            <div style={{ width: 36, height: 36, borderRadius: 'var(--radius-sm)', background: 'var(--secondary-50)', color: 'var(--secondary-600)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M3 9l9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"></path>
                <polyline points="9 22 9 12 15 12 15 22"></polyline>
              </svg>
            </div>
            <div>
              <h2 style={{ margin: 0, fontSize: '16px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
                Institution Profile
              </h2>
              <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                Registered institution affiliation & code
              </div>
            </div>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
            {colleges.map(college => (
              <div key={college.collegeCode} style={{ display: 'flex', flexDirection: 'column', gap: '10px', padding: '14px 16px', background: 'var(--neutral-50)', border: '1px solid var(--border-subtle)', borderRadius: 'var(--radius-md)' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                  <span className="badge badge-admin">CODE {college.collegeCode}</span>
                  <span style={{ fontSize: '11px', color: 'var(--text-muted)' }}>Autonomous Institution</span>
                </div>
                {editingCollege === college.collegeCode ? (
                  <div style={{ display: 'flex', gap: '8px', marginTop: '4px' }}>
                    <input 
                      className="form-input" 
                      value={editCollegeName} 
                      onChange={e => setEditCollegeName(e.target.value)}
                      style={{ fontSize: '13px' }}
                    />
                    <button className="btn btn-primary btn-sm" onClick={() => handleUpdateCollege(college.collegeCode)}>Save</button>
                    <button className="btn btn-secondary btn-sm" onClick={() => setEditingCollege(null)}>Cancel</button>
                  </div>
                ) : (
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <div style={{ fontSize: '15px', fontWeight: '700', color: 'var(--text-primary)' }}>
                      {college.collegeName}
                    </div>
                    <button 
                      className="btn btn-secondary btn-sm"
                      onClick={() => { setEditingCollege(college.collegeCode); setEditCollegeName(college.collegeName); }}
                    >
                      Edit Name
                    </button>
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* ── Departments Section ── */}
      <div className="card" style={{ padding: '24px', display: 'flex', flexDirection: 'column', gap: '18px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', borderBottom: '1px solid var(--border-subtle)', paddingBottom: '14px', flexWrap: 'wrap', gap: '12px' }}>
          <div>
            <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
              <h2 style={{ margin: 0, fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
                Departments Directory
              </h2>
              <span className="badge badge-gray">{departments.length} DEPARTMENTS</span>
            </div>
            <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '2px' }}>
              Academic departments registered under your institution
            </div>
          </div>
          <button className="btn btn-primary" onClick={() => setIsDeptModalOpen(true)}>
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <line x1="12" y1="5" x2="12" y2="19"></line>
              <line x1="5" y1="12" x2="19" y2="12"></line>
            </svg>
            Add Department
          </button>
        </div>

        <div className="nx-table-wrap">
          <table>
            <thead>
              <tr>
                <th style={{ width: '160px' }}>Dept Code</th>
                <th>Department Name</th>
                <th style={{ textAlign: 'right', width: '200px' }}>Actions</th>
              </tr>
            </thead>
            <tbody>
              {departments.length === 0 ? (
                <tr>
                  <td colSpan="3" style={{ padding: '36px', textAlign: 'center', color: 'var(--text-muted)' }}>
                    No departments found. Click "+ Add Department" to register one.
                  </td>
                </tr>
              ) : (
                departments.map(dept => (
                  <tr key={dept.departmentCode}>
                    <td>
                      <span className="badge badge-code" style={{ fontSize: '12px' }}>
                        {dept.departmentCode}
                      </span>
                    </td>
                    <td>
                      {editingDeptCode === dept.departmentCode ? (
                        <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
                          <input 
                            className="form-input" 
                            value={editDeptName} 
                            onChange={e => setEditDeptName(e.target.value)}
                            style={{ maxWidth: '360px', height: '34px', fontSize: '13px' }}
                          />
                          <button className="btn btn-primary btn-sm" onClick={() => handleUpdateDepartment(dept.departmentCode)}>Save</button>
                          <button className="btn btn-secondary btn-sm" onClick={() => setEditingDeptCode(null)}>Cancel</button>
                        </div>
                      ) : (
                        <div style={{ fontWeight: '600', color: 'var(--text-primary)', fontSize: '14px' }}>
                          {dept.departmentName}
                        </div>
                      )}
                    </td>
                    <td style={{ textAlign: 'right' }}>
                      {editingDeptCode !== dept.departmentCode && (
                        <div style={{ display: 'inline-flex', gap: '8px' }}>
                          <button 
                            className="btn btn-secondary btn-sm"
                            onClick={() => { setEditingDeptCode(dept.departmentCode); setEditDeptName(dept.departmentName); }}
                          >
                            Edit
                          </button>
                          <button 
                            className="btn btn-danger btn-sm"
                            onClick={() => handleDeleteDepartment(dept.departmentCode)}
                          >
                            Remove
                          </button>
                        </div>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* ── Modal: Add Department ── */}
      {isDeptModalOpen && (
        <div className="nx-modal-overlay" onClick={(e) => { if (e.target === e.currentTarget) setIsDeptModalOpen(false); }}>
          <form className="nx-modal-card" onSubmit={handleAddDepartment}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '18px', borderBottom: '1px solid var(--border-subtle)', paddingBottom: '12px' }}>
              <h3 style={{ margin: 0, fontSize: '18px', fontWeight: '700', color: 'var(--text-primary)', fontFamily: 'var(--font-headline)' }}>
                Add New Department
              </h3>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setIsDeptModalOpen(false)} style={{ border: 'none' }}>✕</button>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', marginBottom: '24px' }}>
              <div>
                <label className="form-label">Department Code (ID) *</label>
                <input 
                  className="form-input" 
                  placeholder="e.g. 108" 
                  required 
                  value={newDeptCode} 
                  onChange={e => setNewDeptCode(e.target.value)} 
                />
                <span style={{ fontSize: '11px', color: 'var(--text-muted)', marginTop: '3px', display: 'block' }}>
                  Institutional numeric or alpha code (e.g. 104, 108, CSE)
                </span>
              </div>
              <div>
                <label className="form-label">Department Name *</label>
                <input 
                  className="form-input" 
                  placeholder="e.g. Biomedical Engineering" 
                  required 
                  value={newDeptName} 
                  onChange={e => setNewDeptName(e.target.value)} 
                />
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setIsDeptModalOpen(false)}>Cancel</button>
              <button type="submit" className="btn btn-primary">Save Department</button>
            </div>
          </form>
        </div>
      )}

    </div>
  );
};

export default CollegeSettings;
