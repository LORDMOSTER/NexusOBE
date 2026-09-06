import React, { useContext, useState, useEffect } from 'react';
import { SettingsContext } from '../context/SettingsContext';
import { useToast, useConfirm } from '../components/Notifications';

const CollegeSettings = ({ currentUser }) => {
  const toast   = useToast();
  const confirm = useConfirm();
  const { headerText, setHeaderText } = useContext(SettingsContext);
  
  const [colleges, setColleges] = useState([]);
  const [departments, setDepartments] = useState([]);
  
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

  const handleUpdateCollege = async (collegeCode) => {
    try {
      const response = await fetch(`http://localhost:8080/api/college/update/${collegeCode}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ collegeName: editCollegeName })
      });
      if (response.ok) {
        setEditingCollege(null);
        fetchData();
      }
    } catch (err) {
      console.error("Error updating college", err);
    }
  };

  const handleAddDepartment = async (e) => {
    e.preventDefault();
    if (!currentUser?.college) return;
    
    try {
      const response = await fetch('http://localhost:8080/api/department/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ 
          departmentCode: newDeptCode, 
          departmentName: newDeptName,
          college: { collegeCode: currentUser.college.collegeCode }
        })
      });
      if (response.ok) {
        setIsDeptModalOpen(false);
        setNewDeptCode('');
        setNewDeptName('');
        fetchData();
      } else {
        toast('Failed to add department. Code may already exist.', 'error');
      }
    } catch (err) {
      console.error("Error adding department", err);
    }
  };

  const handleUpdateDepartment = async (deptCode) => {
    try {
      const response = await fetch(`http://localhost:8080/api/department/update/${deptCode}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ departmentName: editDeptName })
      });
      if (response.ok) {
        setEditingDeptCode(null);
        fetchData();
      }
    } catch (err) {
      console.error("Error updating department", err);
    }
  };

  const handleDeleteDepartment = async (deptCode) => {
    const ok = await confirm({ title: 'Delete Department', message: `Delete department ${deptCode}? This will fail if faculty are still assigned to it.` });
    if (!ok) return;
    try {
      const response = await fetch(`http://localhost:8080/api/department/delete/${deptCode}`, {
        method: 'DELETE'
      });
      if (response.ok) {
        fetchData();
        toast('Department deleted.', 'success');
      } else {
        toast('Failed to delete department. Ensure no faculty are assigned to it.', 'error');
      }
    } catch (err) {
      console.error("Error deleting department", err);
      toast('Network error.', 'error');
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '32px', height: '100%', position: 'relative' }}>
      <h2 style={{ margin: 0, fontSize: '28px', color: 'var(--text-primary)' }}>College Settings</h2>
      
      <div style={{ display: 'flex', gap: '32px', flexWrap: 'wrap' }}>
        
        {/* UI Settings */}
        <div className="neo-surface" style={{ flex: '1 1 400px', padding: '32px', display: 'flex', flexDirection: 'column', gap: '32px' }}>
          <h3 style={{ margin: 0, fontSize: '20px', color: 'var(--text-primary)', borderBottom: '1px solid var(--border-color)', paddingBottom: '16px' }}>
            Portal Configuration
          </h3>
          <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
            <label style={{ fontSize: '14px', fontWeight: '600', color: 'var(--text-secondary)' }}>Global Header Text</label>
            <input 
              type="text" 
              className="neo-input" 
              value={headerText}
              onChange={(e) => setHeaderText(e.target.value)}
              placeholder="e.g. Nandha College of Technology"
            />
          </div>
        </div>

        {/* College Data */}
        <div className="neo-surface" style={{ flex: '1 1 400px', padding: '32px', display: 'flex', flexDirection: 'column', gap: '32px' }}>
          <h3 style={{ margin: 0, fontSize: '20px', color: 'var(--text-primary)', borderBottom: '1px solid var(--border-color)', paddingBottom: '16px' }}>
            College Details
          </h3>
          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
            {colleges.map(college => (
              <div key={college.collegeCode} style={{ display: 'flex', flexDirection: 'column', gap: '8px', padding: '16px', border: '1px solid var(--border-color)', borderRadius: '12px' }}>
                <div style={{ fontSize: '12px', color: 'var(--text-secondary)', fontWeight: '700' }}>COLLEGE CODE: {college.collegeCode}</div>
                {editingCollege === college.collegeCode ? (
                  <div style={{ display: 'flex', gap: '8px' }}>
                    <input 
                      className="neo-input" 
                      value={editCollegeName} 
                      onChange={e => setEditCollegeName(e.target.value)}
                      style={{ padding: '8px 12px', fontSize: '14px' }}
                    />
                    <button className="neo-button" style={{ padding: '8px 16px', color: 'var(--accent-success)' }} onClick={() => handleUpdateCollege(college.collegeCode)}>Save</button>
                    <button className="neo-button" style={{ padding: '8px 16px' }} onClick={() => setEditingCollege(null)}>Cancel</button>
                  </div>
                ) : (
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <div style={{ fontSize: '16px', fontWeight: '600', color: 'var(--text-primary)' }}>{college.collegeName}</div>
                    <button className="neo-button" style={{ padding: '6px 12px', fontSize: '12px' }} onClick={() => { setEditingCollege(college.collegeCode); setEditCollegeName(college.collegeName); }}>Edit</button>
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Departments Section */}
      <div className="neo-surface" style={{ padding: '32px', display: 'flex', flexDirection: 'column', gap: '24px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', borderBottom: '1px solid var(--border-color)', paddingBottom: '16px' }}>
          <h3 style={{ margin: 0, fontSize: '20px', color: 'var(--text-primary)' }}>
            Departments Directory
          </h3>
          <button className="neo-button" style={{ color: 'var(--accent-primary)', padding: '8px 16px', fontSize: '14px' }} onClick={() => setIsDeptModalOpen(true)}>
            + Add Department
          </button>
        </div>

        <div style={{ overflowX: 'auto' }}>
          <table style={{ width: '100%', borderCollapse: 'collapse', textAlign: 'left' }}>
            <thead>
              <tr>
                <th style={{ padding: '16px', color: 'var(--text-secondary)', fontSize: '13px', textTransform: 'uppercase', borderBottom: '2px solid var(--border-color)' }}>Dept Code</th>
                <th style={{ padding: '16px', color: 'var(--text-secondary)', fontSize: '13px', textTransform: 'uppercase', borderBottom: '2px solid var(--border-color)' }}>Department Name</th>
                <th style={{ padding: '16px', color: 'var(--text-secondary)', fontSize: '13px', textTransform: 'uppercase', borderBottom: '2px solid var(--border-color)', textAlign: 'right' }}>Actions</th>
              </tr>
            </thead>
            <tbody>
              {departments.length === 0 ? (
                <tr><td colSpan="3" style={{ padding: '32px', textAlign: 'center', color: 'var(--text-secondary)' }}>No departments found.</td></tr>
              ) : (
                departments.map(dept => (
                  <tr key={dept.departmentCode} style={{ borderBottom: '1px solid var(--border-color)' }}>
                    <td style={{ padding: '16px', fontWeight: '700', color: 'var(--text-primary)' }}>{dept.departmentCode}</td>
                    <td style={{ padding: '16px', color: 'var(--text-primary)' }}>
                      {editingDeptCode === dept.departmentCode ? (
                        <input 
                          className="neo-input" 
                          value={editDeptName} 
                          onChange={e => setEditDeptName(e.target.value)}
                          style={{ padding: '8px 12px', fontSize: '14px', width: '100%', maxWidth: '300px' }}
                        />
                      ) : (
                        dept.departmentName
                      )}
                    </td>
                    <td style={{ padding: '16px', textAlign: 'right' }}>
                      {editingDeptCode === dept.departmentCode ? (
                        <div style={{ display: 'flex', gap: '8px', justifyContent: 'flex-end' }}>
                          <button className="neo-button" style={{ padding: '8px 12px', fontSize: '12px', color: 'var(--accent-success)' }} onClick={() => handleUpdateDepartment(dept.departmentCode)}>Save</button>
                          <button className="neo-button" style={{ padding: '8px 12px', fontSize: '12px' }} onClick={() => setEditingDeptCode(null)}>Cancel</button>
                        </div>
                      ) : (
                        <div style={{ display: 'flex', gap: '8px', justifyContent: 'flex-end' }}>
                          <button className="neo-button" style={{ padding: '8px 12px', fontSize: '12px' }} onClick={() => { setEditingDeptCode(dept.departmentCode); setEditDeptName(dept.departmentName); }}>Edit</button>
                          <button className="neo-button" style={{ padding: '8px 12px', fontSize: '12px', color: 'var(--accent-danger)' }} onClick={() => handleDeleteDepartment(dept.departmentCode)}>Remove</button>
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

      {isDeptModalOpen && (
        <div style={modalOverlayStyle}>
          <form className="neo-surface" style={modalContentStyle} onSubmit={handleAddDepartment}>
            <h3 style={{ margin: '0 0 24px 0', color: 'var(--text-primary)' }}>Add New Department</h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', marginBottom: '24px' }}>
              <div>
                <label style={labelStyle}>Department Code (ID)</label>
                <input className="neo-input" placeholder="e.g. 108" required value={newDeptCode} onChange={e => setNewDeptCode(e.target.value)} />
              </div>
              <div>
                <label style={labelStyle}>Department Name</label>
                <input className="neo-input" placeholder="e.g. Biomedical Engineering" required value={newDeptName} onChange={e => setNewDeptName(e.target.value)} />
              </div>
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '16px' }}>
              <button type="button" className="neo-button" onClick={() => setIsDeptModalOpen(false)}>Cancel</button>
              <button type="submit" className="neo-button" style={{ color: 'var(--accent-primary)' }}>Save Department</button>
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

const labelStyle = { 
  fontSize: '13px', 
  fontWeight: '600', 
  marginLeft: '4px', 
  display: 'block', 
  marginBottom: '8px', 
  color: 'var(--text-secondary)' 
};

export default CollegeSettings;
