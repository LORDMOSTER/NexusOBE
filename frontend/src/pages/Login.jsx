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
          <stop offset="0%" stopColor="#5B8DEF" stopOpacity="0.35"/>
          <stop offset="100%" stopColor="#7C6CF8" stopOpacity="0.35"/>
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
              fill={active ? 'rgba(91,141,239,0.18)' : 'none'}
              stroke={active ? '#5B8DEF' : 'rgba(91,141,239,0.25)'}
              strokeWidth="1.5"
              filter={active ? 'url(#glowLight)' : undefined}/>
            {active && <circle cx={x} cy={poY} r="3" fill="#5B8DEF"/>}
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
              fill={active ? 'rgba(124,108,248,0.18)' : 'none'}
              stroke={active ? '#7C6CF8' : 'rgba(124,108,248,0.25)'}
              strokeWidth="1.5"
              filter={active ? 'url(#glowLight)' : undefined}/>
            {active && <circle cx={x} cy={coY} r="3.5" fill="#7C6CF8"/>}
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

  /* Neumorphic input style (inset) */
  const neoInput = {
    width: '100%',
    padding: '13px 16px',
    fontSize: '15px',
    fontFamily: "'JetBrains Mono', monospace",
    backgroundColor: '#EEF2F7',
    border: 'none',
    borderRadius: '10px',
    color: '#2D3748',
    outline: 'none',
    transition: 'all 0.20s ease',
    boxShadow: 'inset 3px 3px 8px rgba(163,177,198,0.60), inset -3px -3px 8px rgba(255,255,255,0.85)',
    letterSpacing: '0.03em',
  };

  return (
    <div style={{ display: 'flex', height: '100vh', width: '100%', overflow: 'hidden', background: '#E8EDF3' }}>

      {/* ── LEFT PANEL — illustrated, neomorphic ── */}
      <div style={{
        width: '46%', flexShrink: 0,
        background: '#E8EDF3',
        display: 'flex', flexDirection: 'column',
        alignItems: 'center', justifyContent: 'center',
        padding: '56px 48px', position: 'relative', overflow: 'hidden',
      }}>
        {/* Soft ambient circles */}
        <div style={{
          position: 'absolute', width: '500px', height: '500px',
          borderRadius: '50%',
          background: 'radial-gradient(circle, rgba(91,141,239,0.08) 0%, transparent 70%)',
          top: '-100px', left: '-100px',
          animation: 'aurora-pulse 4s ease-in-out infinite',
        }}/>
        <div style={{
          position: 'absolute', width: '400px', height: '400px',
          borderRadius: '50%',
          background: 'radial-gradient(circle, rgba(124,108,248,0.06) 0%, transparent 70%)',
          bottom: '-80px', right: '-80px',
          animation: 'aurora-pulse 5s ease-in-out infinite 1.5s',
        }}/>

        {/* Logo mark — big, centered, neumorphic raised */}
        <div style={{ textAlign: 'center', position: 'relative', zIndex: 1 }}>
          <div style={{
            width: 100, height: 100, borderRadius: '26px',
            background: '#EEF2F7',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            margin: '0 auto 28px',
            boxShadow: '10px 10px 24px rgba(163,177,198,0.65), -10px -10px 24px rgba(255,255,255,0.92)',
          }}>
            <span style={{
              fontSize: '46px', fontWeight: 700, fontFamily: "'Space Grotesk', sans-serif",
              background: 'linear-gradient(135deg, #5B8DEF, #7C6CF8)',
              WebkitBackgroundClip: 'text', WebkitTextFillColor: 'transparent',
            }}>N</span>
          </div>
          <h1 style={{
            fontSize: '72px', fontWeight: 700,
            fontFamily: "'Space Grotesk', sans-serif",
            color: '#2D3748', lineHeight: 1.05,
            letterSpacing: '-3px', margin: '0 0 32px',
          }}>
            Nexus OBE
          </h1>

          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '10px' }}>
            <span style={{ fontSize: '20px', color: '#718096', fontFamily: "'Inter', sans-serif", fontWeight: 400 }}>
              Outcome-Based Education made
            </span>
            <StrokeText
              text="Intelligent"
              strokeColor="#5B8DEF"
              fillColor="#2D3748"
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
        background: '#EEF2F7',
        display: 'flex', alignItems: 'center', justifyContent: 'center',
        position: 'relative', overflowY: 'auto', overflowX: 'hidden',
        padding: '48px 56px',
        boxShadow: '-6px 0 20px rgba(163,177,198,0.35)',
      }}>
        {/* Subtle background glow */}
        <div style={{
          position: 'absolute', inset: 0, zIndex: 0,
          background: 'radial-gradient(ellipse at 70% 30%, rgba(91,141,239,0.04) 0%, transparent 60%)',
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
              fontFamily: "'Space Grotesk', sans-serif",
              fontSize: '28px', fontWeight: 700,
              color: '#2D3748', marginBottom: '8px', lineHeight: 1.25,
            }}>
              Welcome back
            </h2>
            <p style={{ fontFamily: "'Inter', sans-serif", fontSize: '14px', color: '#718096' }}>
              Sign in to your Nexus OBE account
            </p>
          </div>

          {/* Form */}
          <form onSubmit={handleLogin} style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>

            {/* Error message */}
            {error && (
              <div style={{
                background: 'rgba(224,82,82,0.08)',
                border: '1px solid rgba(224,82,82,0.20)',
                borderRadius: '10px', padding: '12px 16px',
                color: '#E05252', fontSize: '13px',
                fontFamily: "'Inter', sans-serif",
                display: 'flex', alignItems: 'center', gap: '8px',
                boxShadow: 'inset 2px 2px 6px rgba(163,177,198,0.30), inset -2px -2px 6px rgba(255,255,255,0.60)',
              }}>
                <svg width="16" height="16" fill="none" stroke="currentColor" strokeWidth="2" viewBox="0 0 24 24"><circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>
                {error}
              </div>
            )}

            {/* Faculty ID field */}
            <div>
              <label style={{ display: 'block', fontSize: '13px', fontWeight: 500, color: '#718096', marginBottom: '8px', fontFamily: "'Inter', sans-serif" }}>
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
                onFocus={e => { e.currentTarget.style.boxShadow = 'inset 4px 4px 10px rgba(163,177,198,0.65), inset -4px -4px 10px rgba(255,255,255,0.90), 0 0 0 2px rgba(91,141,239,0.25)'; }}
                onBlur={e => { e.currentTarget.style.boxShadow = 'inset 3px 3px 8px rgba(163,177,198,0.60), inset -3px -3px 8px rgba(255,255,255,0.85)'; }}
              />
            </div>

            {/* Password field */}
            <div>
              <label style={{ display: 'block', fontSize: '13px', fontWeight: 500, color: '#718096', marginBottom: '8px', fontFamily: "'Inter', sans-serif" }}>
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
                  style={{ ...neoInput, paddingRight: '48px', fontFamily: "'Inter', sans-serif" }}
                  onFocus={e => { e.currentTarget.style.boxShadow = 'inset 4px 4px 10px rgba(163,177,198,0.65), inset -4px -4px 10px rgba(255,255,255,0.90), 0 0 0 2px rgba(91,141,239,0.25)'; }}
                  onBlur={e => { e.currentTarget.style.boxShadow = 'inset 3px 3px 8px rgba(163,177,198,0.60), inset -3px -3px 8px rgba(255,255,255,0.85)'; }}
                />
                <button
                  type="button"
                  id="btn-toggle-password"
                  onClick={() => setShowPassword(!showPassword)}
                  style={{
                    position: 'absolute', right: '14px', top: '50%',
                    transform: 'translateY(-50%)', cursor: 'pointer',
                    background: 'none', border: 'none',
                    color: '#A0AEC0', display: 'flex', alignItems: 'center', justifyContent: 'center',
                    transition: 'color 0.15s ease',
                  }}
                  onMouseEnter={e => e.currentTarget.style.color = '#718096'}
                  onMouseLeave={e => e.currentTarget.style.color = '#A0AEC0'}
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
                width: '100%', padding: '14px 0', marginTop: '8px',
                fontSize: '15px', fontWeight: 600,
                color: '#fff',
                background: 'linear-gradient(135deg, #5B8DEF, #7C6CF8)',
                border: 'none', borderRadius: '12px',
                cursor: loading ? 'not-allowed' : 'pointer',
                transition: 'all 0.20s ease',
                opacity: loading ? 0.7 : 1,
                boxShadow: '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)',
                fontFamily: "'Inter', sans-serif",
                letterSpacing: '0.01em',
              }}
              onMouseEnter={e => { if (!loading) e.currentTarget.style.boxShadow = '8px 8px 20px rgba(91,141,239,0.45), -4px -4px 12px rgba(255,255,255,0.70)'; }}
              onMouseLeave={e => e.currentTarget.style.boxShadow = '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)'}
              onMouseDown={e => { if (!loading) e.currentTarget.style.boxShadow = 'inset 4px 4px 10px rgba(91,141,239,0.35), inset -2px -2px 8px rgba(255,255,255,0.40)'; }}
              onMouseUp={e => e.currentTarget.style.boxShadow = '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)'}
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
            <div style={{ textAlign: 'center', fontFamily: "'Inter', sans-serif", fontSize: '13px', color: '#718096' }}>
              New College?{' '}
              <button
                type="button"
                id="btn-register-link"
                onClick={onNavigateToSignUp}
                style={{
                  background: 'none', border: 'none', color: '#5B8DEF',
                  fontWeight: 600, cursor: 'pointer', padding: 0,
                  fontFamily: 'inherit', fontSize: 'inherit',
                  textDecoration: 'underline', textUnderlineOffset: '3px',
                  transition: 'color 0.2s ease',
                }}
                onMouseEnter={e => e.currentTarget.style.color = '#7C6CF8'}
                onMouseLeave={e => e.currentTarget.style.color = '#5B8DEF'}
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
