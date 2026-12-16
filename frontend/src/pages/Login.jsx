import React, { useState } from 'react';
import StrokeText from '../components/StrokeText';

/* ── SVG Icons ── */
const EyeIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/>
  </svg>
);
const EyeOffIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19m-6.72-1.07a3 3 0 1 1-4.24-4.24"/>
    <line x1="1" y1="1" x2="23" y2="23"/>
  </svg>
);

/* ── Animated CO-PO lattice — light palette ── */
const AuroraLattice = () => {
  const coNodes = [60, 150, 240, 330];
  const poNodes = [30, 100, 170, 240, 310, 380];
  const coY = 80, poY = 200;
  const connections = [[0,0],[0,1],[0,2],[1,1],[1,2],[1,3],[1,4],[2,1],[2,2],[2,3],[2,4],[3,3],[3,4],[3,5]];
  const activeNodes = new Set(['co1','co2','po2','po3','po4']);

  return (
    <svg viewBox="0 0 410 280" xmlns="http://www.w3.org/2000/svg" style={{ width: '100%', maxWidth: '380px', opacity: 0.9 }}>
      {/* Grid lines */}
      {[60,100,140,180,220,260].map(y => (
        <line key={y} x1="0" y1={y} x2="410" y2={y} stroke="rgba(91,141,239,0.07)" strokeWidth="1"/>
      ))}

      {/* Gradient defs */}
      <defs>
        <linearGradient id="lineGradLight" x1="0%" y1="0%" x2="0%" y2="100%">
          <stop offset="0%" stopColor="#2563eb" stopOpacity="0.40"/>
          <stop offset="100%" stopColor="#6366f1" stopOpacity="0.40"/>
        </linearGradient>
        <filter id="glowLight">
          <feGaussianBlur stdDeviation="2" result="coloredBlur"/>
          <feMerge><feMergeNode in="coloredBlur"/><feMergeNode in="SourceGraphic"/></feMerge>
        </filter>
      </defs>

      {/* Connection lines */}
      <g stroke="url(#lineGradLight)" strokeWidth="1" fill="none">
        {connections.map(([ci, pi], i) => (
          <line key={i} x1={coNodes[ci]} y1={coY} x2={poNodes[pi]} y2={poY}/>
        ))}
      </g>

      {/* Labels */}
      <text x="8" y={coY - 22} fill="rgba(113,128,150,0.70)" fontSize="9" fontFamily="JetBrains Mono, monospace" letterSpacing="0.1em">COURSE OUTCOMES</text>
      <text x="8" y={poY + 30} fill="rgba(113,128,150,0.70)" fontSize="9" fontFamily="JetBrains Mono, monospace" letterSpacing="0.1em">PROGRAM OUTCOMES</text>

      {/* PO nodes */}
      {poNodes.map((x, i) => {
        const active = activeNodes.has(`po${i}`);
        return (
          <g key={`po${i}`}>
            <circle cx={x} cy={poY} r={active ? 8 : 5}
              fill={active ? 'rgba(37,99,235,0.15)' : 'none'}
              stroke={active ? '#2563eb' : 'rgba(37,99,235,0.25)'}
              strokeWidth="1.5"
              filter={active ? 'url(#glowLight)' : undefined}/>
            {active && <circle cx={x} cy={poY} r="3" fill="#2563eb"/>}
            <text x={x} y={poY + 20} textAnchor="middle" fill="rgba(113,128,150,0.55)" fontSize="8" fontFamily="JetBrains Mono, monospace">PO{i+1}</text>
          </g>
        );
      })}

      {/* CO nodes */}
      {coNodes.map((x, i) => {
        const active = activeNodes.has(`co${i}`);
        return (
          <g key={`co${i}`}>
            <circle cx={x} cy={coY} r={active ? 9 : 6}
              fill={active ? 'rgba(99,102,241,0.15)' : 'none'}
              stroke={active ? '#6366f1' : 'rgba(99,102,241,0.25)'}
              strokeWidth="1.5"
              filter={active ? 'url(#glowLight)' : undefined}/>
            {active && <circle cx={x} cy={coY} r="3.5" fill="#6366f1"/>}
            <text x={x} y={coY - 18} textAnchor="middle" fill="rgba(113,128,150,0.55)" fontSize="8" fontFamily="JetBrains Mono, monospace">CO{i+1}</text>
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

  /* Design System v2.0 input style */
  const neoInput = {
    width: '100%',
    padding: '10px 12px',
    fontSize: '14px',
    fontFamily: "var(--font-body)",
    backgroundColor: 'var(--surface-card)',
    border: '1px solid var(--border-default)',
    borderRadius: 'var(--radius-sm)',
    color: 'var(--text-primary)',
    outline: 'none',
    transition: 'border-color 150ms ease, box-shadow 150ms ease',
    letterSpacing: '0',
  };

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', overflow: 'hidden', background: 'var(--surface)' }}>

      {/* ── LEFT PANEL — illustrated, neomorphic ── */}
      <div style={{
        width: '46%', flexShrink: 0,
        background: 'var(--neutral-900)',
        display: 'flex', flexDirection: 'column',
        alignItems: 'center', justifyContent: 'center',
        padding: '56px 48px', position: 'relative', overflow: 'hidden',
      }}>
        {/* Soft ambient circles */}
        <div style={{
          position: 'absolute', width: '500px', height: '500px',
          borderRadius: '50%',
          background: 'radial-gradient(circle, rgba(37,99,235,0.12) 0%, transparent 70%)',
          top: '-100px', left: '-100px',
          animation: 'aurora-pulse 4s ease-in-out infinite',
        }}/>
        <div style={{
          position: 'absolute', width: '400px', height: '400px',
          borderRadius: '50%',
          background: 'radial-gradient(circle, rgba(99,102,241,0.08) 0%, transparent 70%)',
          bottom: '-80px', right: '-80px',
          animation: 'aurora-pulse 5s ease-in-out infinite 1.5s',
        }}/>

        {/* Logo mark — big, centered, neumorphic raised */}
        <div style={{ textAlign: 'center', position: 'relative', zIndex: 1 }}>
          <div style={{
            width: 100, height: 100, borderRadius: 'var(--radius-xl)',
            background: 'var(--primary-600)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            margin: '0 auto 28px',
            boxShadow: '0 8px 24px rgba(37,99,235,0.40)',
          }}>
            <span style={{
              fontSize: '46px', fontWeight: 700, fontFamily: "var(--font-headline)",
              color: '#ffffff',
            }}>N</span>
          </div>
          <h1 style={{
            fontSize: '72px', fontWeight: 700,
            fontFamily: "var(--font-headline)",
            color: 'var(--neutral-0)', lineHeight: 1.05,
            letterSpacing: '-3px', margin: '0 0 32px',
          }}>
            Nexus OBE
          </h1>

          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '10px' }}>
            <span style={{ fontSize: '20px', color: 'var(--neutral-400)', fontFamily: "var(--font-body)", fontWeight: 400 }}>
              Outcome-Based Education made
            </span>
            <StrokeText
              text="Intelligent"
              strokeColor="var(--primary-600)"
              fillColor="var(--neutral-0)"
              strokeWidth={1.2}
              drawDuration={1.6}
              fillDelay={0.2}
              stagger={0.05}
              ease="power2.out"
              trigger="mount"
              fillMode="wipe"
              fontSize={48}
              fontWeight={700}
              letterSpacing={-1}
              reverse={false}
            />
          </div>
        </div>
      </div>

      {/* ── RIGHT PANEL — form ── */}
      <div style={{
        flex: 1,
        background: 'var(--surface-card)',
        display: 'flex', alignItems: 'center', justifyContent: 'center',
        position: 'relative', overflowY: 'auto', overflowX: 'hidden',
        padding: '48px 56px',
        borderLeft: '1px solid var(--border-subtle)',
      }}>
        {/* Subtle background glow */}
        <div style={{
          position: 'absolute', inset: 0, zIndex: 0,
          background: 'radial-gradient(ellipse at 70% 30%, rgba(37,99,235,0.04) 0%, transparent 60%)',
          pointerEvents: 'none',
        }}/>

        {/* Form container */}
        <div style={{
          width: '100%', maxWidth: '400px',
          margin: '0 auto', position: 'relative', zIndex: 1,
        }}>
          {/* Form header */}
          <div style={{ marginBottom: '36px' }}>
            <h2 style={{
              fontFamily: "var(--font-headline)",
              fontSize: '28px', fontWeight: 700,
              color: 'var(--text-primary)', marginBottom: '8px', lineHeight: 1.25,
            }}>
              Welcome back
            </h2>
            <p style={{ fontFamily: "var(--font-body)", fontSize: '14px', color: 'var(--text-muted)' }}>
              Sign in to your Nexus OBE account
            </p>
          </div>

          {/* Form */}
          <form onSubmit={handleLogin} style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>

            {/* Error message */}
            {error && (
              <div style={{
                background: 'var(--error-surface)',
                border: '1px solid var(--error-border)',
                borderRadius: 'var(--radius-sm)', padding: '10px 14px',
                color: 'var(--error-text)', fontSize: '13px',
                fontFamily: "var(--font-body)",
                display: 'flex', alignItems: 'center', gap: '8px',
              }}>
                <svg width="16" height="16" fill="none" stroke="currentColor" strokeWidth="2" viewBox="0 0 24 24"><circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>
                {error}
              </div>
            )}

            {/* Faculty ID field */}
            <div>
              <label style={{ display: 'block', fontSize: '13px', fontWeight: 500, color: 'var(--text-secondary)', marginBottom: '6px', fontFamily: "var(--font-body)" }}>
                Faculty ID
              </label>
              <input
                id="input-faculty-id"
                type="text"
                placeholder="e.g. 7321CSE001"
                value={facultyId}
                onChange={e => setFacultyId(e.target.value)}
                required
                autoComplete="username"
                style={neoInput}
                onFocus={e => { e.currentTarget.style.borderColor = 'var(--border-focus)'; e.currentTarget.style.boxShadow = 'var(--focus-ring)'; }}
                onBlur={e => { e.currentTarget.style.borderColor = 'var(--border-default)'; e.currentTarget.style.boxShadow = 'none'; }}
              />
            </div>

            {/* Password field */}
            <div>
              <label style={{ display: 'block', fontSize: '13px', fontWeight: 500, color: 'var(--text-secondary)', marginBottom: '6px', fontFamily: "var(--font-body)" }}>
                Password
              </label>
              <div style={{ position: 'relative' }}>
                <input
                  id="input-password"
                  type={showPassword ? 'text' : 'password'}
                  placeholder="Enter your password"
                  value={password}
                  onChange={e => setPassword(e.target.value)}
                  required
                  autoComplete="current-password"
                  style={{ ...neoInput, paddingRight: '44px' }}
                  onFocus={e => { e.currentTarget.style.borderColor = 'var(--border-focus)'; e.currentTarget.style.boxShadow = 'var(--focus-ring)'; }}
                  onBlur={e => { e.currentTarget.style.borderColor = 'var(--border-default)'; e.currentTarget.style.boxShadow = 'none'; }}
                />
                <button
                  type="button"
                  id="btn-toggle-password"
                  onClick={() => setShowPassword(!showPassword)}
                  style={{
                    position: 'absolute', right: '12px', top: '50%',
                    transform: 'translateY(-50%)', cursor: 'pointer',
                    background: 'none', border: 'none',
                    color: 'var(--neutral-400)', display: 'flex', alignItems: 'center', justifyContent: 'center',
                    transition: 'color 0.15s ease',
                  }}
                  onMouseEnter={e => e.currentTarget.style.color = 'var(--neutral-500)'}
                  onMouseLeave={e => e.currentTarget.style.color = 'var(--neutral-400)'}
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
                width: '100%', padding: '12px 0', marginTop: '8px',
                fontSize: '14px', fontWeight: 600,
                color: '#fff',
                background: loading ? 'var(--neutral-400)' : 'var(--primary-600)',
                border: '1px solid var(--primary-700)',
                borderRadius: 'var(--radius-sm)',
                cursor: loading ? 'not-allowed' : 'pointer',
                transition: 'background 150ms ease, transform 100ms ease',
                opacity: loading ? 0.7 : 1,
                boxShadow: '0 1px 2px rgba(0,0,0,0.05)',
                fontFamily: "var(--font-body)",
                letterSpacing: '0.01em',
              }}
              onMouseEnter={e => { if (!loading) e.currentTarget.style.background = 'var(--primary-700)'; }}
              onMouseLeave={e => { if (!loading) e.currentTarget.style.background = 'var(--primary-600)'; }}
              onMouseDown={e => { if (!loading) e.currentTarget.style.transform = 'translateY(1px)'; }}
              onMouseUp={e => e.currentTarget.style.transform = 'translateY(0)'}
            >
              {loading ? (
                <span style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: '8px' }}>
                  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ animation: 'aurora-spin 0.8s linear infinite' }}>
                    <path d="M21 12a9 9 0 11-18 0 9 9 0 0118 0z" strokeOpacity="0.3"/><path d="M21 12a9 9 0 00-9-9" />
                  </svg>
                  Authenticating…
                </span>
              ) : 'Sign In →'}
            </button>

            {/* Register link */}
            <div style={{ textAlign: 'center', fontFamily: "var(--font-body)", fontSize: '13px', color: 'var(--text-muted)' }}>
              New College?{' '}
              <button
                type="button"
                id="btn-register-link"
                onClick={onNavigateToSignUp}
                style={{
                  background: 'none', border: 'none', color: 'var(--primary-600)',
                  fontWeight: 600, cursor: 'pointer', padding: 0,
                  fontFamily: 'inherit', fontSize: 'inherit',
                  textDecoration: 'underline', textUnderlineOffset: '3px',
                  transition: 'color 0.15s ease',
                }}
                onMouseEnter={e => e.currentTarget.style.color = 'var(--primary-700)'}
                onMouseLeave={e => e.currentTarget.style.color = 'var(--primary-600)'}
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
