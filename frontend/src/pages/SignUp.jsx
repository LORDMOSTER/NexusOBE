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

const SignUp = ({ onNavigateToLogin }) => {
  const [collegeName, setCollegeName] = useState('');
  const [collegeCode, setCollegeCode] = useState('');
  const [adminName, setAdminName] = useState('');
  const [adminEmail, setAdminEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [capsLockOn, setCapsLockOn] = useState(false);
  const [errors, setErrors] = useState({});
  const [loading, setLoading] = useState(false);

  const checkCapsLock = (e) => {
    if (typeof e.getModifierState === 'function') {
      setCapsLockOn(e.getModifierState('CapsLock'));
    }
  };

  const clearError = (key) => {
    if (errors[key]) {
      setErrors(prev => ({ ...prev, [key]: '' }));
    }
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    const next = {};
    if (!collegeName.trim()) next.collegeName = 'Enter the college name.';
    if (!collegeCode.trim()) next.collegeCode = 'Enter the college code.';
    if (!adminName.trim()) next.adminName = 'Enter the admin full name.';
    if (!adminEmail.trim() || !adminEmail.includes('@')) next.adminEmail = 'Enter a valid email address.';
    if (!password || password.length < 6) next.password = 'Enter at least 6 characters.';
    setErrors(next);
    if (Object.keys(next).length > 0) return;

    // Preserves existing UI-only registration flow (no new API invented)
    setLoading(true);
    setTimeout(() => setLoading(false), 400);
  };

  return (
    <section className="lg-right">
        <div className="lg-form-wrap lg-form-wrap--register">
          <div className="lg-mobile-logo">
            <NexusLogo size={28} color="#1D4ED8" />
          </div>

          <h1 className="lg-heading">Register institution</h1>
          <p className="lg-subtext">Set up your college on Nexus OBE</p>

          <form className="lg-form lg-form--register" onSubmit={handleSubmit} noValidate>
            {/* Row 1: College name */}
            <div>
              <label className="lg-label" htmlFor="su-college-name">College name</label>
              <input
                id="su-college-name"
                type="text"
                className={`lg-input${errors.collegeName ? ' lg-input-error' : ''}`}
                placeholder="e.g. Your College Name"
                value={collegeName}
                onChange={e => { setCollegeName(e.target.value); clearError('collegeName'); }}
                autoFocus
                aria-invalid={Boolean(errors.collegeName)}
              />
              {errors.collegeName && <div className="lg-field-msg" role="alert">{errors.collegeName}</div>}
            </div>

            {/* Row 2: College code + Admin full name */}
            <div className="lg-row-2">
              <div>
                <label className="lg-label" htmlFor="su-college-code">College code</label>
                <input
                  id="su-college-code"
                  type="text"
                  className={`lg-input${errors.collegeCode ? ' lg-input-error' : ''}`}
                  placeholder="e.g. 7321"
                  value={collegeCode}
                  onChange={e => { setCollegeCode(e.target.value); clearError('collegeCode'); }}
                  aria-invalid={Boolean(errors.collegeCode)}
                />
                {errors.collegeCode && <div className="lg-field-msg" role="alert">{errors.collegeCode}</div>}
              </div>

              <div>
                <label className="lg-label" htmlFor="su-admin-name">Admin full name</label>
                <input
                  id="su-admin-name"
                  type="text"
                  className={`lg-input${errors.adminName ? ' lg-input-error' : ''}`}
                  placeholder="Enter full name"
                  value={adminName}
                  onChange={e => { setAdminName(e.target.value); clearError('adminName'); }}
                  aria-invalid={Boolean(errors.adminName)}
                />
                {errors.adminName && <div className="lg-field-msg" role="alert">{errors.adminName}</div>}
              </div>
            </div>

            {/* Row 3: Admin email */}
            <div>
              <label className="lg-label" htmlFor="su-admin-email">Admin email</label>
              <input
                id="su-admin-email"
                type="email"
                className={`lg-input${errors.adminEmail ? ' lg-input-error' : ''}`}
                placeholder="admin@college.edu"
                value={adminEmail}
                onChange={e => { setAdminEmail(e.target.value); clearError('adminEmail'); }}
                autoComplete="email"
                aria-invalid={Boolean(errors.adminEmail)}
              />
              {errors.adminEmail && <div className="lg-field-msg" role="alert">{errors.adminEmail}</div>}
            </div>

            {/* Row 4: Master password with eye toggle */}
            <div>
              <label className="lg-label" htmlFor="su-password">Master password</label>
              <div className="lg-pw-wrap">
                <input
                  id="su-password"
                  type={showPassword ? 'text' : 'password'}
                  className={`lg-input lg-pw-input${errors.password ? ' lg-input-error' : ''}`}
                  placeholder="Create master password"
                  value={password}
                  onChange={e => { setPassword(e.target.value); clearError('password'); }}
                  onKeyDown={checkCapsLock}
                  onKeyUp={checkCapsLock}
                  onBlur={() => setCapsLockOn(false)}
                  autoComplete="new-password"
                  aria-invalid={Boolean(errors.password)}
                />
                <button
                  type="button"
                  id="su-toggle-password"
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
              {errors.password && <div className="lg-field-msg" role="alert">{errors.password}</div>}
            </div>

            <button
              id="btn-register-institution"
              type="submit"
              disabled={loading}
              className="btn btn-primary btn-lg lg-submit-btn"
            >
              {loading ? 'Registering…' : 'Register Institution'}
            </button>

            <div className="lg-register-row">
              Already registered?{' '}
              <button
                type="button"
                className="lg-register-link"
                onClick={onNavigateToLogin}
              >
                Sign in
              </button>
            </div>
          </form>
        </div>
      </section>
  );
};

export default SignUp;
