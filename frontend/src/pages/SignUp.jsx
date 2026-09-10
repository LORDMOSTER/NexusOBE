import React from 'react';

const SignUp = ({ onNavigateToLogin }) => {
  /* Neumorphic inset input style */
  const neoInput = {
    width: '100%', padding: '11px 14px',
    border: 'none',
    borderRadius: '10px', background: '#E8EDF3',
    color: '#2D3748', fontSize: '14px',
    fontFamily: "'Inter', sans-serif",
    outline: 'none', transition: 'all 0.20s ease',
    boxSizing: 'border-box',
    boxShadow: 'inset 3px 3px 8px rgba(163,177,198,0.60), inset -3px -3px 8px rgba(255,255,255,0.85)',
  };

  return (
    <div style={{
      minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center',
      background: '#E8EDF3', padding: '24px', position: 'relative', overflow: 'hidden',
    }}>
      {/* Background ambient circles */}
      <div style={{
        position: 'absolute', width: '600px', height: '600px', borderRadius: '50%',
        background: 'radial-gradient(circle, rgba(91,141,239,0.06) 0%, transparent 70%)',
        top: '-150px', left: '-150px', pointerEvents: 'none',
      }}/>
      <div style={{
        position: 'absolute', width: '500px', height: '500px', borderRadius: '50%',
        background: 'radial-gradient(circle, rgba(124,108,248,0.05) 0%, transparent 70%)',
        bottom: '-120px', right: '-120px', pointerEvents: 'none',
      }}/>

      {/* Neumorphic card */}
      <div style={{
        width: '100%', maxWidth: '440px', position: 'relative', zIndex: 1,
        background: '#EEF2F7',
        border: 'none',
        borderRadius: '22px', padding: '40px',
        boxShadow: '10px 10px 24px rgba(163,177,198,0.70), -10px -10px 24px rgba(255,255,255,0.95)',
      }}>
        {/* Header */}
        <div style={{ textAlign: 'center', marginBottom: '32px' }}>
          <div style={{
            width: 52, height: 52, borderRadius: '14px',
            background: '#EEF2F7',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            margin: '0 auto 16px',
            boxShadow: '6px 6px 14px rgba(163,177,198,0.65), -6px -6px 14px rgba(255,255,255,0.90)',
          }}>
            <span style={{
              fontSize: '24px', fontWeight: 700, fontFamily: "'Space Grotesk', sans-serif",
              background: 'linear-gradient(135deg, #5B8DEF, #7C6CF8)',
              WebkitBackgroundClip: 'text', WebkitTextFillColor: 'transparent',
            }}>N</span>
          </div>
          <h2 style={{ fontFamily: "'Space Grotesk', sans-serif", fontSize: '24px', fontWeight: 700, color: '#2D3748', marginBottom: '6px' }}>
            Register Institution
          </h2>
          <p style={{ fontFamily: "'Inter', sans-serif", fontSize: '13px', color: '#718096' }}>
            Onboard your college to Nexus OBE
          </p>
        </div>

        {/* Form fields */}
        <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
          {[
            { label: 'College Name', type: 'text', placeholder: 'e.g. Nandha College of Technology', id: 'su-college-name' },
            { label: 'College Code', type: 'text', placeholder: 'e.g. 7321', id: 'su-college-code' },
            { label: 'Admin Full Name', type: 'text', placeholder: 'Enter full name', id: 'su-admin-name' },
            { label: 'Admin Email', type: 'email', placeholder: 'Enter email', id: 'su-admin-email' },
            { label: 'Master Password', type: 'password', placeholder: 'Create master password', id: 'su-password' },
          ].map(f => (
            <div key={f.id}>
              <label style={{ display: 'block', fontSize: '12px', fontWeight: 500, color: '#718096', marginBottom: '6px', fontFamily: "'Inter', sans-serif" }}>
                {f.label}
              </label>
              <input id={f.id} type={f.type} placeholder={f.placeholder}
                style={neoInput}
                onFocus={e => { e.currentTarget.style.boxShadow = 'inset 4px 4px 10px rgba(163,177,198,0.65), inset -4px -4px 10px rgba(255,255,255,0.90), 0 0 0 2px rgba(91,141,239,0.25)'; }}
                onBlur={e => { e.currentTarget.style.boxShadow = 'inset 3px 3px 8px rgba(163,177,198,0.60), inset -3px -3px 8px rgba(255,255,255,0.85)'; }}
              />
            </div>
          ))}

          <button id="btn-register-institution" style={{
            marginTop: '8px',
            background: 'linear-gradient(135deg, #5B8DEF, #7C6CF8)',
            color: '#fff', border: 'none', borderRadius: '12px',
            padding: '14px', fontSize: '15px', fontWeight: 600, width: '100%',
            cursor: 'pointer', fontFamily: "'Inter', sans-serif",
            boxShadow: '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)',
            transition: 'all 0.20s ease',
          }}
          onMouseEnter={e => e.currentTarget.style.boxShadow = '8px 8px 20px rgba(91,141,239,0.45), -4px -4px 12px rgba(255,255,255,0.70)'}
          onMouseLeave={e => e.currentTarget.style.boxShadow = '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)'}
          onMouseDown={e => e.currentTarget.style.boxShadow = 'inset 4px 4px 10px rgba(91,141,239,0.35), inset -2px -2px 8px rgba(255,255,255,0.40)'}
          onMouseUp={e => e.currentTarget.style.boxShadow = '6px 6px 14px rgba(91,141,239,0.35), -3px -3px 10px rgba(255,255,255,0.60)'}
          >
            Register Institution
          </button>

          <div style={{ textAlign: 'center', fontFamily: "'Inter', sans-serif", fontSize: '13px', color: '#718096' }}>
            Already registered?{' '}
            <button onClick={onNavigateToLogin} style={{
              background: 'none', border: 'none', color: '#5B8DEF',
              fontWeight: 600, cursor: 'pointer', padding: 0,
              fontFamily: 'inherit', fontSize: 'inherit',
              textDecoration: 'underline', textUnderlineOffset: '3px',
              transition: 'color 0.2s ease',
            }}
            onMouseEnter={e => e.currentTarget.style.color = '#7C6CF8'}
            onMouseLeave={e => e.currentTarget.style.color = '#5B8DEF'}
            >
              Sign in here
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

export default SignUp;
