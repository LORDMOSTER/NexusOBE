import React, { useState, useEffect } from 'react';

const Curriculum = () => {
  const [subjects, setSubjects] = useState([]);
  const [selectedSubject, setSelectedSubject] = useState(null);
  
  const [isSubjectModalOpen, setIsSubjectModalOpen] = useState(false);
  const [isSyllabusModalOpen, setIsSyllabusModalOpen] = useState(false);
  
  const [subjectCode, setSubjectCode] = useState('');
  const [subjectName, setSubjectName] = useState('');
  const [departmentCode, setDepartmentCode] = useState('CSE');

  const [moduleName, setModuleName] = useState('');
  const [description, setDescription] = useState('');

  const fetchSubjects = async () => {
    try {
      const response = await fetch('http://localhost:8080/api/curriculum/subject/all');
      if (response.ok) {
        const data = await response.json();
        setSubjects(data);
      }
    } catch (err) {
      console.error('Error fetching subjects:', err);
    }
  };

  useEffect(() => {
    fetchSubjects();
  }, []);

  const handleAddSubject = async (e) => {
    e.preventDefault();
    try {
      const response = await fetch('http://localhost:8080/api/curriculum/subject/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ 
          subjectCode, 
          subjectName, 
          department: { departmentCode }
        })
      });
      if (response.ok) {
        setIsSubjectModalOpen(false);
        setSubjectCode('');
        setSubjectName('');
        fetchSubjects();
      }
    } catch (err) {
      console.error('Error adding subject:', err);
    }
  };

  const handleAddSyllabus = async (e) => {
    e.preventDefault();
    if (!selectedSubject) return;
    try {
      const response = await fetch('http://localhost:8080/api/curriculum/syllabus/add', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ 
          moduleName, 
          description, 
          subject: { subjectCode: selectedSubject.subjectCode } 
        })
      });
      if (response.ok) {
        setIsSyllabusModalOpen(false);
        setModuleName('');
        setDescription('');
        alert('Syllabus module added successfully!');
      }
    } catch (err) {
      console.error('Error adding syllabus:', err);
    }
  };

  return (
    <div style={{ display: 'flex', gap: '32px', height: '100%' }}>
      {/* Left Pane - 30% */}
      <div className="neo-surface" style={{ flex: '0 0 30%', padding: '24px', display: 'flex', flexDirection: 'column' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '24px' }}>
          <h3 style={{ margin: 0, color: 'var(--text-primary)', fontSize: '20px' }}>Subjects</h3>
          <button className="neo-button" style={{ color: 'var(--accent-primary)', padding: '6px 12px', fontSize: '13px' }} onClick={() => setIsSubjectModalOpen(true)}>
            + Add
          </button>
        </div>
        
        <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '12px' }}>
          {subjects.length === 0 ? (
            <div style={{ color: 'var(--text-secondary)', fontSize: '14px', textAlign: 'center', marginTop: '20px' }}>No subjects added yet.</div>
          ) : (
            subjects.map(sub => (
              <div 
                key={sub.subjectCode} 
                className="neo-button" 
                style={{ 
                  textAlign: 'left', 
                  padding: '16px', 
                  color: selectedSubject?.subjectCode === sub.subjectCode ? 'var(--accent-primary)' : 'var(--text-primary)',
                  boxShadow: selectedSubject?.subjectCode === sub.subjectCode 
                    ? 'inset 4px 4px 8px var(--shadow-dark), inset -4px -4px 8px var(--shadow-light)' 
                    : undefined
                }}
                onClick={() => setSelectedSubject(sub)}
              >
                <div style={{ fontWeight: '700', fontSize: '15px' }}>{sub.subjectCode}</div>
                <div style={{ fontSize: '13px', marginTop: '4px', color: 'var(--text-secondary)' }}>{sub.subjectName}</div>
              </div>
            ))
          )}
        </div>
      </div>

      {/* Right Pane - 70% */}
      <div className="neo-surface" style={{ flex: '1', padding: '24px', display: 'flex', flexDirection: 'column' }}>
        {selectedSubject ? (
          <>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: '32px' }}>
              <div>
                <h2 style={{ margin: '0 0 8px 0', color: 'var(--text-primary)', fontSize: '28px' }}>{selectedSubject.subjectName}</h2>
                <div style={{ color: 'var(--text-secondary)', fontSize: '14px', fontWeight: '600' }}>
                  {selectedSubject.subjectCode} • Dept: {selectedSubject.department?.departmentCode}
                </div>
              </div>
              <button className="neo-button" style={{ color: 'var(--accent-success)' }} onClick={() => setIsSyllabusModalOpen(true)}>
                + Add Module
              </button>
            </div>
            
            <div style={{ flex: 1, border: '2px dashed var(--border-color)', borderRadius: '12px', padding: '24px', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
               <div style={{ color: 'var(--text-secondary)', textAlign: 'center' }}>
                  <p>Syllabus modules for this subject will be displayed here.</p>
                  <p style={{ fontSize: '12px' }}>(Syllabus fetch API endpoint not specified in instructions)</p>
               </div>
            </div>
          </>
        ) : (
          <div style={{ height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--text-secondary)', fontSize: '18px' }}>
            Select a subject from the left pane to view details
          </div>
        )}
      </div>

      {isSubjectModalOpen && (
        <div style={modalOverlayStyle}>
          <form className="neo-surface" style={modalContentStyle} onSubmit={handleAddSubject}>
            <h3 style={{ margin: '0 0 24px 0', color: 'var(--text-primary)' }}>Add New Subject</h3>
            
            <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', marginBottom: '32px' }}>
              <div>
                <label style={{ fontSize: '13px', fontWeight: '600', marginLeft: '4px', display: 'block', marginBottom: '8px', color: 'var(--text-primary)' }}>Course Code</label>
                <input className="neo-input" placeholder="e.g. CS101" value={subjectCode} onChange={e => setSubjectCode(e.target.value)} required />
              </div>
              <div>
                <label style={{ fontSize: '13px', fontWeight: '600', marginLeft: '4px', display: 'block', marginBottom: '8px', color: 'var(--text-primary)' }}>Course Name</label>
                <input className="neo-input" placeholder="e.g. Data Structures" value={subjectName} onChange={e => setSubjectName(e.target.value)} required />
              </div>
              <div>
                <label style={{ fontSize: '13px', fontWeight: '600', marginLeft: '4px', display: 'block', marginBottom: '8px', color: 'var(--text-primary)' }}>Department</label>
                <select className="neo-input" value={departmentCode} onChange={e => setDepartmentCode(e.target.value)} style={selectStyle}>
                  <option value="CSE">CSE</option>
                  <option value="IT">IT</option>
                  <option value="ECE">ECE</option>
                  <option value="MECH">MECH</option>
                  <option value="CIVIL">CIVIL</option>
                </select>
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '16px' }}>
              <button type="button" className="neo-button" onClick={() => setIsSubjectModalOpen(false)}>Cancel</button>
              <button type="submit" className="neo-button" style={{ color: 'var(--accent-primary)' }}>Save Subject</button>
            </div>
          </form>
        </div>
      )}

      {isSyllabusModalOpen && (
        <div style={modalOverlayStyle}>
          <form className="neo-surface" style={modalContentStyle} onSubmit={handleAddSyllabus}>
            <h3 style={{ margin: '0 0 24px 0', color: 'var(--text-primary)' }}>Add Syllabus Module</h3>
            
            <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', marginBottom: '32px' }}>
              <div>
                <label style={{ fontSize: '13px', fontWeight: '600', marginLeft: '4px', display: 'block', marginBottom: '8px', color: 'var(--text-primary)' }}>Module Name</label>
                <input className="neo-input" placeholder="e.g. Unit 1: Introduction" value={moduleName} onChange={e => setModuleName(e.target.value)} required />
              </div>
              <div>
                <label style={{ fontSize: '13px', fontWeight: '600', marginLeft: '4px', display: 'block', marginBottom: '8px', color: 'var(--text-primary)' }}>Description</label>
                <textarea 
                  className="neo-input" 
                  placeholder="Enter module topics and syllabus details..." 
                  rows="4" 
                  value={description} 
                  onChange={e => setDescription(e.target.value)} 
                  required 
                  style={{ resize: 'none' }}
                />
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '16px' }}>
              <button type="button" className="neo-button" onClick={() => setIsSyllabusModalOpen(false)}>Cancel</button>
              <button type="submit" className="neo-button" style={{ color: 'var(--accent-success)' }}>Save Module</button>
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

export default Curriculum;
