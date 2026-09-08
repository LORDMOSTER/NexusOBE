import React from 'react';

const ExamGenerator = () => {
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '800px', margin: '0 auto' }}>
      
      {/* Header */}
      <div style={{ textAlign: 'center', marginBottom: '16px' }}>
        <h2 style={{ fontSize: '28px', margin: 0, color: 'var(--text-primary)', fontWeight: '800' }}>
          Outcome-Based Exam Generator
        </h2>
        <p style={{ color: 'var(--text-secondary)', marginTop: '8px', fontSize: '14px' }}>
          Select a course to begin the AI-assisted exam generation wizard. The wizard will help you balance COs, bloom's taxonomy levels, and syllabus units.
        </p>
      </div>

      {/* Main Selection Card */}
      <div className="card" style={{ padding: '40px', display: 'flex', flexDirection: 'column', gap: '24px', alignItems: 'center' }}>
        
        <div style={{ width: '100%', maxWidth: '400px' }}>
          <label className="form-label">Select Course</label>
          <select 
            className="neo-input" 
            style={{ 
              cursor: 'pointer', appearance: 'none', background: 'var(--surface-hover)',
              backgroundImage: `url("data:image/svg+xml;charset=UTF-8,%3csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='%23718096' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'%3e%3cpolyline points='6 9 12 15 18 9'%3e%3c/polyline%3e%3c/svg%3e")`,
              backgroundRepeat: 'no-repeat', backgroundPosition: 'right 16px center', backgroundSize: '16px', paddingRight: '40px'
            }}
          >
            <option value="">-- Choose a Course --</option>
            <option value="CS3351">CS3351 - Digital Principles and Computer Organization</option>
            <option value="CS3352">CS3352 - Foundations of Data Science</option>
            <option value="CS3301">CS3301 - Data Structures</option>
            <option value="CS3391">CS3391 - Object Oriented Programming</option>
          </select>
        </div>

        <button 
          className="btn btn-primary" 
          style={{ padding: '14px 32px', fontSize: '16px', borderRadius: '30px', boxShadow: 'var(--shadow-md)' }}
        >
          Start Wizard 🚀
        </button>

      </div>
      
    </div>
  );
};

export default ExamGenerator;
