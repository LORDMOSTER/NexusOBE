import React from 'react';

const SignUp = ({ onNavigateToLogin }) => {
  return (
    <div style={styles.container}>
      <div style={styles.card}>
        <h2 style={styles.title}>Register Institution</h2>
        
        <div style={styles.inputGroup}>
          <label style={styles.label}>College Name</label>
          <input type="text" placeholder="Enter College Name" style={styles.input} />
        </div>
        
        <div style={styles.inputGroup}>
          <label style={styles.label}>College Code</label>
          <input type="text" placeholder="e.g., 7321" style={styles.input} />
        </div>
        
        <div style={styles.inputGroup}>
          <label style={styles.label}>Admin Full Name</label>
          <input type="text" placeholder="Enter Full Name" style={styles.input} />
        </div>
        
        <div style={styles.inputGroup}>
          <label style={styles.label}>Admin Email</label>
          <input type="email" placeholder="Enter Email" style={styles.input} />
        </div>

        <div style={styles.inputGroup}>
          <label style={styles.label}>Master Password</label>
          <input type="password" placeholder="Enter Password" style={styles.input} />
        </div>

        <button style={styles.button}>Register Institution</button>
        
        <div style={styles.footer}>
          <span style={styles.linkText}>Already registered? </span>
          <button onClick={onNavigateToLogin} style={styles.linkButton}>Sign In here.</button>
        </div>
      </div>
    </div>
  );
};

const styles = {
  container: {
    display: 'flex',
    justifyContent: 'center',
    alignItems: 'center',
    minHeight: '100vh',
    backgroundColor: '#0f172a',
    fontFamily: 'system-ui, -apple-system, sans-serif',
    padding: '20px'
  },
  card: {
    backgroundColor: '#ffffff',
    padding: '40px',
    borderRadius: '8px',
    boxShadow: '0 4px 6px -1px rgba(0, 0, 0, 0.1), 0 2px 4px -1px rgba(0, 0, 0, 0.06)',
    width: '100%',
    maxWidth: '450px'
  },
  title: {
    margin: '0 0 24px 0',
    color: '#0f172a',
    textAlign: 'center',
    fontSize: '24px',
    fontWeight: '600'
  },
  inputGroup: {
    marginBottom: '16px'
  },
  label: {
    display: 'block',
    marginBottom: '8px',
    color: '#334155',
    fontSize: '14px',
    fontWeight: '500'
  },
  input: {
    width: '100%',
    padding: '10px 12px',
    borderRadius: '6px',
    border: '1px solid #cbd5e1',
    fontSize: '14px',
    boxSizing: 'border-box',
    outline: 'none',
    transition: 'border-color 0.2s'
  },
  button: {
    width: '100%',
    padding: '12px',
    backgroundColor: '#0f172a',
    color: '#ffffff',
    border: 'none',
    borderRadius: '6px',
    fontSize: '16px',
    fontWeight: '500',
    cursor: 'pointer',
    marginTop: '8px',
    transition: 'background-color 0.2s'
  },
  footer: {
    marginTop: '20px',
    textAlign: 'center',
    fontSize: '14px'
  },
  linkText: {
    color: '#475569'
  },
  linkButton: {
    background: 'none',
    border: 'none',
    color: '#3b82f6',
    cursor: 'pointer',
    padding: 0,
    fontSize: '14px',
    fontWeight: '500',
    textDecoration: 'underline'
  }
};

export default SignUp;
