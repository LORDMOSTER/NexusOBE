import React, { useState, useContext } from 'react';
import { SettingsContext } from '../context/SettingsContext';
import StrokeText from '../components/StrokeText';
import GradientWaves from '../components/GradientWaves';

/* ── SVG Icons ── */
const SunIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <circle cx="12" cy="12" r="5"/>
    <line x1="12" y1="1" x2="12" y2="3"/><line x1="12" y1="21" x2="12" y2="23"/>
    <line x1="4.22" y1="4.22" x2="5.64" y2="5.64"/><line x1="18.36" y1="18.36" x2="19.78" y2="19.78"/>
    <line x1="1" y1="12" x2="3" y2="12"/><line x1="21" y1="12" x2="23" y2="12"/>
    <line x1="4.22" y1="19.78" x2="5.64" y2="18.36"/><line x1="18.36" y1="5.64" x2="19.78" y2="4.22"/>
  </svg>
);
const MoonIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>
  </svg>
);
const EyeIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/>
    <circle cx="12" cy="12" r="3"/>
  </svg>
);
const EyeOffIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19m-6.72-1.07a3 3 0 1 1-4.24-4.24"/>
    <line x1="1" y1="1" x2="23" y2="23"/>
  </svg>
);

/* ── Curriculum Lattice — CO-PO outcome-mapping illustration ── */
const CurriculumLattice = () => {
  const coY = 72, poY = 192;
  const coNodes = [58, 138, 218, 298];
  const poNodes = [28, 88, 148, 208, 268, 328];

  const connections = [
    [0,0],[0,1],[0,2],
    [1,1],[1,2],[1,3],[1,4],
    [2,1],[2,2],[2,3],[2,4],
    [3,3],[3,4],[3,5],
  ];

  const filled = new Set(['co1','co2','po2','po3','po4']);

  return (
    <svg viewBox="0 0 356 260" xmlns="http://www.w3.org/2000/svg"
      style={{ width: '100%', maxWidth: '320px' }}>

      {/* Background ledger rules */}
      {[40, 80, 120, 160, 200, 240].map(y => (
        <line key={y} x1="0" y1={y} x2="356" y2={y}
          stroke="rgba(237,233,221,0.07)" strokeWidth="0.75"/>
      ))}

      {/* Connection lines */}
      <g stroke="rgba(237,233,221,0.22)" strokeWidth="0.8" fill="none">
        {connections.map(([ci, pi], i) => (
          <line key={i}
            x1={coNodes[ci]} y1={coY}
            x2={poNodes[pi]} y2={poY}/>
        ))}
      </g>

      {/* Row labels */}
      <text x="8" y={coY - 18} fill="rgba(237,233,221,0.35)"
        fontSize="9" fontFamily="IBM Plex Mono, monospace" letterSpacing="0.08em">
        COURSE OUTCOMES
      </text>
      <text x="8" y={poY + 28} fill="rgba(237,233,221,0.35)"
        fontSize="9" fontFamily="IBM Plex Mono, monospace" letterSpacing="0.08em">
        PROGRAM OUTCOMES
      </text>

      {/* PO nodes */}
      {poNodes.map((x, i) => {
        const key = `po${i}`;
        const isFilled = filled.has(key);
        return (
          <g key={key}>
            <circle cx={x} cy={poY} r={isFilled ? 7 : 5.5}
              fill={isFilled ? '#B9862F' : 'none'}
              stroke={isFilled ? '#B9862F' : 'rgba(237,233,221,0.4)'}
              strokeWidth="1.5"/>
            <text x={x} y={poY + 18} textAnchor="middle"
              fill="rgba(237,233,221,0.3)" fontSize="8"
              fontFamily="IBM Plex Mono, monospace">
              PO{i + 1}
            </text>
          </g>
        );
      })}

      {/* CO nodes */}
      {coNodes.map((x, i) => {
        const key = `co${i}`;
        const isFilled = filled.has(key);
        return (
          <g key={key}>
            <circle cx={x} cy={coY} r={isFilled ? 8 : 6}
              fill={isFilled ? '#B9862F' : 'none'}
              stroke={isFilled ? '#B9862F' : 'rgba(237,233,221,0.45)'}
              strokeWidth="1.5"/>
            <text x={x} y={coY - 14} textAnchor="middle"
              fill="rgba(237,233,221,0.35)" fontSize="8"
              fontFamily="IBM Plex Mono, monospace">
              CO{i + 1}
            </text>
          </g>
        );
      })}
    </svg>
  );
};

/* ── Main Login Component ── */
const Login = ({ onLogin, onNavigateToSignUp }) => {
  const [facultyId, setFacultyId]       = useState('');
  const [password, setPassword]         = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError]               = useState('');
  const [loading, setLoading]           = useState(false);
  const { theme, setTheme }             = useContext(SettingsContext);

  const toggleTheme = () => setTheme(t => t === 'light' ? 'dark' : 'light');

  const handleLogin = async (e) => {
    e.preventDefault();
    setLoading(true);
    setError('');
    try {
      const response = await fetch('http://localhost:8080/api/faculty/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ facultyId, password }),
      });
      if (!response.ok) throw new Error('Invalid Faculty ID or Password');
      const user = await response.json();
      if (user.role === 'ROLE_ADMIN') {
        onLogin(user, 'selector');
      } else {
        onLogin(user, 'faculty');
      }
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', overflow: 'hidden' }}>

      {/* ── LEFT PANEL ── dark ink, illustration, copy */}
      <div style={{
        width: '44%',
        flexShrink: 0,
        background: 'var(--bg-color)',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        padding: '56px 48px',
        position: 'relative',
        overflow: 'hidden',
      }}>
        {/* Decorative corner grain */}
        <div style={{
          position: 'absolute', inset: 0, opacity: 0.03,
          backgroundImage: `url("data:image/svg+xml,%3Csvg viewBox='0 0 200 200' xmlns='http://www.w3.org/2000/svg'%3E%3Cfilter id='n'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='0.65' numOctaves='3' stitchTiles='stitch'/%3E%3C/filter%3E%3Crect width='100%25' height='100%25' filter='url(%23n)'/%3E%3C/svg%3E")`,
        }}/>

        {/* Huge Nexus OBE Title */}
        <div style={{ width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <h1 style={{ 
            fontSize: '72px', 
            fontWeight: 800, 
            color: 'var(--text-main)', 
            lineHeight: 1.1, 
            textAlign: 'center', 
            margin: 0, 
            letterSpacing: '-2px',
            textShadow: '1px 1px 0 var(--primary-accent), 2px 2px 0 var(--primary-accent), 3px 3px 0 var(--primary-accent), 4px 4px 0 var(--primary-accent), 5px 5px 0 var(--primary-accent), 6px 6px 0 var(--primary-accent), 8px 8px 15px rgba(0,0,0,0.5)'
          }}>
            Nexus OBE
          </h1>
        </div>

        <div style={{ marginTop: '24px', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: '8px', fontSize: '24px', fontWeight: 500, color: 'var(--text-muted)', textAlign: 'center' }}>
          <span>Outcome-Based Education made</span>
          <StrokeText 
            text="Intelligent"
            strokeColor="var(--primary-accent)"
            fillColor="var(--text-main)"
            strokeWidth={1.4}
            drawDuration={1.6}
            fillDelay={0.2}
            stagger={0.05}
            ease="power2.out"
            trigger="mount"
            fillMode="wipe"
            fontSize={48}
            fontWeight={800}
            letterSpacing={-1}
            reverse={false}
          />
        </div>
      </div>

      {/* ── RIGHT PANEL ── form */}
      <div style={{
        flex: 1,
        background: 'var(--paper)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        position: 'relative',
        overflowY: 'auto',
        overflowX: 'hidden',
        padding: '48px 56px',
      }}>

        {/* Gradient Waves Background */}
        <div style={{ position: 'absolute', inset: 0, zIndex: 0 }}>
          <GradientWaves
            horizonColor="#5227FF"
            waveColor="#FF9FFC"
            crestColor="#FFFFFF"
            speed={0.4}
            amplitude={2.5}
            waveScale={0.6}
            waveRatio={0.9}
            swell={35}
            turbulence={20}
            tilt={1.11}
            zoom={1}
            height={5.5}
            fogDepth={15}
            detail="medium"
            brightness={1}
            opacity={0.8}
            mouseInteraction
            parallaxStrength={0.5}
            grain
            grainIntensity={0.05}
          />
        </div>

        {/* Theme toggle — top right */}
        <button
          id="btn-theme-toggle-login"
          className="theme-toggle-btn"
          onClick={toggleTheme}
          title={`Switch to ${theme === 'light' ? 'dark' : 'light'} theme`}
          style={{ position: 'absolute', top: '24px', right: '24px', zIndex: 2 }}
        >
          {theme === 'light' ? <MoonIcon /> : <SunIcon />}
        </button>

        {/* Form Container */}
        <div style={{ width: '100%', maxWidth: '400px', margin: '0 auto', display: 'flex', flexDirection: 'column', justifyContent: 'center', position: 'relative', zIndex: 1 }}>
          <div style={{ textAlign: 'center', marginBottom: '32px' }}>
          <h2 style={{
            fontFamily: "'IBM Plex Serif', Georgia, serif",
            fontSize: '28px',
            fontWeight: 600,
            color: 'var(--text-primary)',
            marginBottom: '8px',
            lineHeight: '1.25',
          }}>
            Welcome back
          </h2>
          <p style={{
            fontFamily: "'IBM Plex Sans', sans-serif",
            fontSize: '14px',
            color: 'var(--ink-muted)',
          }}>
            Sign in to your faculty account
          </p>
        </div>

        {/* Form */}
        <form
          onSubmit={handleLogin}
          style={{
            width: '100%',
            display: 'flex',
            flexDirection: 'column',
            marginTop: '32px',
            gap: '24px',
          }}
        >
          {/* Error message */}
          {error && (
            <div style={{
              background: 'var(--ledger-red-light)',
              border: '1px solid rgba(162,59,51,0.25)',
              borderRadius: '8px',
              padding: '10px 14px',
              color: 'var(--ledger-red)',
              fontSize: '13px',
              fontFamily: "'IBM Plex Sans', sans-serif",
              marginBottom: '20px',
            }}>
              {error}
            </div>
          )}

          {/* Faculty ID field */}
          <div>
            <label style={{
              display: 'block',
              fontSize: '16px',
              fontWeight: 500,
              color: 'var(--text-muted)',
              marginBottom: '8px',
              fontFamily: "'IBM Plex Sans', sans-serif"
            }}>
              Faculty ID
            </label>
            <input
              id="input-faculty-id"
              type="text"
              placeholder="e.g. 7321CSE001"
              className="ledger-input mono"
              value={facultyId}
              onChange={e => setFacultyId(e.target.value)}
              required
              autoComplete="username"
              style={{
                width: '100%', padding: '14px 16px', fontSize: '18px',
                backgroundColor: 'var(--surface-color)',
                border: '1px solid var(--border-subtle)',
                borderRadius: '12px', transition: 'all 0.2s', outline: 'none'
              }}
              onFocus={e => { e.currentTarget.style.borderColor = 'var(--primary-accent)'; e.currentTarget.style.boxShadow = '0 0 0 2px var(--primary-accent)'; }}
              onBlur={e => { e.currentTarget.style.borderColor = 'var(--border-subtle)'; e.currentTarget.style.boxShadow = 'none'; }}
            />
          </div>

          {/* Password field */}
          <div>
            <label style={{
              display: 'block',
              fontSize: '16px',
              fontWeight: 500,
              color: 'var(--text-muted)',
              marginBottom: '8px',
              fontFamily: "'IBM Plex Sans', sans-serif"
            }}>
              Password
            </label>
            <div style={{ position: 'relative' }}>
              <input
                id="input-password"
                type={showPassword ? 'text' : 'password'}
                placeholder="Enter your password"
                className="ledger-input"
                value={password}
                onChange={e => setPassword(e.target.value)}
                required
                autoComplete="current-password"
                style={{
                  width: '100%', padding: '14px 16px', paddingRight: '48px',
                  fontSize: '18px', backgroundColor: 'var(--surface-color)',
                  border: '1px solid var(--border-subtle)',
                  borderRadius: '12px', transition: 'all 0.2s', outline: 'none'
                }}
                onFocus={e => { e.currentTarget.style.borderColor = 'var(--primary-accent)'; e.currentTarget.style.boxShadow = '0 0 0 2px var(--primary-accent)'; }}
                onBlur={e => { e.currentTarget.style.borderColor = 'var(--border-subtle)'; e.currentTarget.style.boxShadow = 'none'; }}
              />
              <button
                type="button"
                id="btn-toggle-password"
                onClick={() => setShowPassword(!showPassword)}
                style={{
                  position: 'absolute', right: '16px', top: '50%',
                  transform: 'translateY(-50%)', cursor: 'pointer',
                  background: 'none', border: 'none',
                  color: 'var(--text-muted)', display: 'flex', alignItems: 'center', justifyContent: 'center',
                  transition: 'color 0.15s ease',
                }}
                onMouseEnter={e => e.currentTarget.style.color = 'var(--text-primary)'}
                onMouseLeave={e => e.currentTarget.style.color = 'var(--text-muted)'}
              >
                {showPassword ? <EyeOffIcon /> : <EyeIcon />}
              </button>
            </div>
          </div>

          {/* Sign In button */}
          <button
            id="btn-sign-in"
            type="submit"
            disabled={loading}
            style={{
              width: '100%', padding: '14px 0', marginTop: '16px',
              fontSize: '18px', fontWeight: 'bold', 
              color: theme === 'dark' ? '#ffffff' : '#000000',
              backgroundColor: theme === 'dark' ? 'rgba(255, 255, 255, 0.1)' : 'rgba(0, 0, 0, 0.05)',
              border: `1px solid ${theme === 'dark' ? 'rgba(255, 255, 255, 0.2)' : 'rgba(0, 0, 0, 0.1)'}`,
              backdropFilter: 'blur(10px)',
              borderRadius: '12px', cursor: 'pointer', transition: 'all 0.2s',
              opacity: loading ? 0.7 : 1, transform: 'scale(1)'
            }}
            onMouseEnter={e => e.currentTarget.style.backgroundColor = theme === 'dark' ? 'rgba(255, 255, 255, 0.2)' : 'rgba(0, 0, 0, 0.1)'}
            onMouseLeave={e => { e.currentTarget.style.backgroundColor = theme === 'dark' ? 'rgba(255, 255, 255, 0.1)' : 'rgba(0, 0, 0, 0.05)'; e.currentTarget.style.transform = 'scale(1)'; }}
            onMouseDown={e => e.currentTarget.style.transform = 'scale(0.98)'}
            onMouseUp={e => e.currentTarget.style.transform = 'scale(1)'}
          >
            {loading ? 'Authenticating…' : 'Sign In'}
          </button>

          {/* Register link */}
          <div style={{
            textAlign: 'center',
            marginTop: '24px',
            fontFamily: "'IBM Plex Sans', sans-serif",
            fontSize: '13px',
            color: 'var(--ink-muted)',
          }}>
            New College?{' '}
            <button
              type="button"
              id="btn-register-link"
              onClick={onNavigateToSignUp}
              style={{
                background: 'none', border: 'none',
                color: 'var(--text-muted)',
                fontWeight: 600,
                cursor: 'pointer',
                padding: 0,
                fontFamily: 'inherit',
                fontSize: 'inherit',
                textDecoration: 'underline',
                textUnderlineOffset: '2px',
                transition: 'color 0.2s ease'
              }}
              onMouseEnter={e => e.currentTarget.style.color = 'var(--text-primary)'}
              onMouseLeave={e => e.currentTarget.style.color = 'var(--text-muted)'}
            >
              Register here
            </button>
          </div>
        </form>
        </div>
      </div>
    </div>
  );
};

export default Login;
