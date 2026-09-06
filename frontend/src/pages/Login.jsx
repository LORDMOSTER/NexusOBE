import React, { useState } from 'react';

const EyeIcon = () => (
  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"></path>
    <circle cx="12" cy="12" r="3"></circle>
  </svg>
);
const EyeOffIcon = () => (
  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19m-6.72-1.07a3 3 0 1 1-4.24-4.24"></path>
    <line x1="1" y1="1" x2="23" y2="23"></line>
  </svg>
);

const Login = ({ onLogin, onNavigateToSignUp }) => {
  const [facultyId, setFacultyId] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  const handleLogin = async (e) => {
    e.preventDefault();
    setLoading(true);
    setError('');
    try {
      const response = await fetch('http://localhost:8080/api/faculty/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ facultyId, password })
      });
      if (!response.ok) throw new Error('Invalid Faculty ID or Password');
      const user = await response.json();
      onLogin(user);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', height: '100vh', width: '100%' }}>
      <form onSubmit={handleLogin} className="neo-surface" style={{ padding: '48px', width: '100%', maxWidth: '420px', display: 'flex', flexDirection: 'column', gap: '24px' }}>
        
        <div style={{ textAlign: 'center', marginBottom: '8px' }}>
          <h2 style={{ margin: 0, fontSize: '28px', fontWeight: '800', color: '#2d3748' }}>Welcome Back</h2>
          <p style={{ margin: '8px 0 0', fontSize: '14px', color: '#718096' }}>Please enter your details to sign in</p>
        </div>
        
        {error && <div style={{ color: '#e53e3e', fontSize: '14px', textAlign: 'center', fontWeight: '600' }}>{error}</div>}

        <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
          <label style={{ fontSize: '13px', fontWeight: '600', marginLeft: '4px' }}>Faculty ID</label>
          <input 
            type="text" 
            placeholder="e.g., 7321CSE001" 
            className="neo-input" 
            value={facultyId}
            onChange={(e) => setFacultyId(e.target.value)}
            required
          />
        </div>
        
        <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
          <label style={{ fontSize: '13px', fontWeight: '600', marginLeft: '4px' }}>Password</label>
          <div style={{ position: 'relative' }}>
            <input 
              type={showPassword ? 'text' : 'password'} 
              placeholder="Enter your password" 
              className="neo-input" 
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              style={{ paddingRight: '46px' }}
              required
            />
            <button 
              type="button"
              onClick={() => setShowPassword(!showPassword)}
              style={{
                position: 'absolute', right: '12px', top: '50%', transform: 'translateY(-50%)',
                background: 'none', border: 'none', cursor: 'pointer', color: '#a0aec0',
                padding: '4px', display: 'flex', alignItems: 'center', justifyContent: 'center'
              }}
            >
              {showPassword ? <EyeOffIcon /> : <EyeIcon />}
            </button>
          </div>
        </div>
        
        <button type="submit" className="neo-button" style={{ marginTop: '16px', padding: '14px', color: '#3182ce', fontSize: '16px' }} disabled={loading}>
          {loading ? 'Authenticating...' : 'Sign In'}
        </button>
        
        <div style={{ textAlign: 'center', fontSize: '14px', marginTop: '8px' }}>
          <span style={{ color: '#718096' }}>New College? </span>
          <button type="button" onClick={onNavigateToSignUp} style={{ background: 'none', border: 'none', color: '#3182ce', fontWeight: '600', cursor: 'pointer', padding: 0 }}>
            Register here
          </button>
        </div>
      </form>
    </div>
  );
};
export default Login;
