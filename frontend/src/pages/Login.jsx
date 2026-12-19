import React, { useState } from 'react';
import NexusLogo from '../components/NexusLogo';
import './Login.css';

const EyeIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" strokeLinejoin="round">
    <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
    <circle cx="12" cy="12" r="3" />
  </svg>
);

const EyeOffIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" strokeLinejoin="round">
    <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19m-6.72-1.07a3 3 0 1 1-4.24-4.24" />
    <line x1="1" y1="1" x2="23" y2="23" />
  </svg>
);

const Login = ({ onLogin, onNavigateToSignUp }) => {
  const [facultyId, setFacultyId] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [capsLockOn, setCapsLockOn] = useState(false);
  const [fieldErrors, setFieldErrors] = useState({ facultyId: '', password: '' });
  const [authError, setAuthError] = useState('');
  const [loading, setLoading] = useState(false);

  const checkCapsLock = (e) => {
    if (typeof e.getModifierState === 'function') {
      setCapsLockOn(e.getModifierState('CapsLock'));
    }
  };

  const handleLogin = async (e) => {
    e.preventDefault();
    const nextErrors = { facultyId: '', password: '' };
    if (!facultyId.trim()) nextErrors.facultyId = 'Enter your Faculty ID.';
    if (!password) nextErrors.password = 'Enter your password.';
    setFieldErrors(nextErrors);
    setAuthError('');
    if (nextErrors.facultyId || nextErrors.password) return;

    setLoading(true);
    try {
      const response = await fetch('http://localhost:8080/api/faculty/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ facultyId, password }),
      });
      if (!response.ok) throw new Error('Invalid Faculty ID or password.');
      const user = await response.json();
      if (user.role === 'ROLE_ADMIN') {
        onLogin(user, 'selector');
      } else {
        onLogin(user, 'faculty');
      }
    } catch (err) {
      setAuthError(err.message || 'Unable to sign in. Please try again.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <section className="lg-right">
        <div className="lg-form-wrap">
          <div className="lg-mobile-logo">
            <NexusLogo size={28} color="#1D4ED8" />
            <span style={{ fontFamily: 'var(--font-serif)', fontSize: '20px', fontWeight: 600, color: '#0B1324' }}>
              Nexus OBE
            </span>
          </div>

          <h1 className="lg-heading">Welcome back</h1>
          <p className="lg-subtext">Sign in to your Nexus OBE account.</p>

          <form className="lg-form" onSubmit={handleLogin} noValidate>
            <div>
              <label className="lg-label" htmlFor="input-faculty-id">
                Faculty ID
              </label>
              <input
                id="input-faculty-id"
                type="text"
                className={`lg-input${fieldErrors.facultyId ? ' lg-input-error' : ''}`}
                placeholder="e.g. 7321CSE001"
                value={facultyId}
                onChange={e => {
                  setFacultyId(e.target.value);
                  if (fieldErrors.facultyId) setFieldErrors(prev => ({ ...prev, facultyId: '' }));
                  if (authError) setAuthError('');
                }}
                autoComplete="username"
                autoFocus
                aria-invalid={Boolean(fieldErrors.facultyId)}
              />
              {fieldErrors.facultyId && (
                <div className="lg-field-msg" role="alert">{fieldErrors.facultyId}</div>
              )}
            </div>

            <div>
              <label className="lg-label" htmlFor="input-password">
                Password
              </label>
              <div className="lg-pw-wrap">
                <input
                  id="input-password"
                  type={showPassword ? 'text' : 'password'}
                  className={`lg-input lg-pw-input${fieldErrors.password || authError ? ' lg-input-error' : ''}`}
                  placeholder="Enter your password"
                  value={password}
                  onChange={e => {
                    setPassword(e.target.value);
                    if (fieldErrors.password) setFieldErrors(prev => ({ ...prev, password: '' }));
                    if (authError) setAuthError('');
                  }}
                  onKeyDown={checkCapsLock}
                  onKeyUp={checkCapsLock}
                  onBlur={() => setCapsLockOn(false)}
                  autoComplete="current-password"
                  aria-invalid={Boolean(fieldErrors.password || authError)}
                />
                <button
                  type="button"
                  id="btn-toggle-password"
                  className="lg-eye-btn"
                  onClick={() => setShowPassword(prev => !prev)}
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                >
                  {showPassword ? <EyeOffIcon /> : <EyeIcon />}
                </button>
              </div>
              {capsLockOn && (
                <div className="lg-caps-warn" role="status">
                  Caps Lock is on
                </div>
              )}
              {fieldErrors.password && (
                <div className="lg-field-msg" role="alert">{fieldErrors.password}</div>
              )}
              {!fieldErrors.password && authError && (
                <div className="lg-field-msg" role="alert">{authError}</div>
              )}
            </div>

            <button
              id="btn-sign-in"
              type="submit"
              disabled={loading}
              className="btn btn-primary btn-lg lg-submit-btn"
            >
              {loading ? 'Signing in…' : 'Sign In →'}
            </button>

            <div className="lg-register-row">
              New college?{' '}
              <button
                type="button"
                id="btn-register-link"
                className="lg-register-link"
                onClick={onNavigateToSignUp}
              >
                Register here
              </button>
            </div>
          </form>
        </div>
      </section>
  );
};

export default Login;
