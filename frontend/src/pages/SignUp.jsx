import React from 'react';

const SignUp = ({ onNavigateToLogin }) => {
  return (
    <div style={{
      minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center',
      background: 'linear-gradient(135deg, #F8FAFC 0%, #EEF2F6 100%)', padding: '24px', position: 'relative', overflow: 'hidden',
    }}>
      {/* Background ambient accents */}
      <div style={{
        position: 'absolute', width: '600px', height: '600px', borderRadius: '50%',
        background: 'radial-gradient(circle, rgba(37,99,235,0.06) 0%, transparent 70%)',
        top: '-150px', left: '-150px', pointerEvents: 'none',
      }}/>
      <div style={{
        position: 'absolute', width: '500px', height: '500px', borderRadius: '50%',
        background: 'radial-gradient(circle, rgba(99,102,241,0.05) 0%, transparent 70%)',
        bottom: '-120px', right: '-120px', pointerEvents: 'none',
      }}/>

      {/* Modern High-Contrast Card */}
      <div 
        className="card"
        style={{
          width: '100%', maxWidth: '460px', position: 'relative', zIndex: 1,
          background: '#FFFFFF',
          border: '1px solid #E2E8F0',
          borderRadius: '20px', padding: '40px',
          boxShadow: '0 20px 25px -5px rgba(0, 0, 0, 0.08), 0 8px 10px -6px rgba(0, 0, 0, 0.04)',
        }}
      >
        {/* Header */}
        <div style={{ textAlign: 'center', marginBottom: '32px' }}>
          <div style={{
            width: 56, height: 56, borderRadius: '16px',
            background: 'linear-gradient(135deg, #2563EB, #4F46E5)',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            margin: '0 auto 16px',
            boxShadow: '0 4px 12px rgba(37,99,235,0.3)',
          }}>
            <span style={{
              fontSize: '26px', fontWeight: 800, fontFamily: "var(--font-headline, 'Space Grotesk', sans-serif)",
              color: '#FFFFFF',
            }}>N</span>
          </div>
          <h2 style={{ fontFamily: "var(--font-headline, 'Space Grotesk', sans-serif)", fontSize: '24px', fontWeight: 700, color: '#0F172A', marginBottom: '6px' }}>
            Register Institution
          </h2>
          <p style={{ fontFamily: "var(--font-body, 'Inter', sans-serif)", fontSize: '14px', color: '#64748B' }}>
            Onboard your college to Nexus OBE platform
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
              <label style={{ display: 'block', fontSize: '12px', fontWeight: 600, color: '#475569', marginBottom: '6px', fontFamily: "var(--font-body, 'Inter', sans-serif)" }}>
                {f.label}
              </label>
              <input 
                id={f.id} 
                type={f.type} 
                placeholder={f.placeholder}
                className="form-input"
                style={{
                  width: '100%', padding: '11px 14px',
                  borderRadius: '10px', background: '#FFFFFF',
                  color: '#0F172A', fontSize: '14px',
                  border: '1px solid #CBD5E1',
                  fontFamily: "var(--font-body, 'Inter', sans-serif)",
                  outline: 'none', transition: 'border-color 0.15s, box-shadow 0.15s',
                  boxSizing: 'border-box',
                }}
                onFocus={e => {
                  e.currentTarget.style.borderColor = '#2563EB';
                  e.currentTarget.style.boxShadow = '0 0 0 3px rgba(37,99,235,0.15)';
                }}
                onBlur={e => {
                  e.currentTarget.style.borderColor = '#CBD5E1';
                  e.currentTarget.style.boxShadow = 'none';
                }}
              />
            </div>
          ))}

          {/* 3D Tactile Pill Button */}
          <button 
            id="btn-register-institution" 
            className="btn btn-primary"
            style={{
              marginTop: '10px',
              padding: '14px', fontSize: '15px', fontWeight: 600, width: '100%',
              borderRadius: '9999px',
            }}
          >
            Register Institution
          </button>

          <div style={{ textAlign: 'center', fontFamily: "var(--font-body, 'Inter', sans-serif)", fontSize: '13px', color: '#64748B', marginTop: '6px' }}>
            Already registered?{' '}
            <button onClick={onNavigateToLogin} style={{
              background: 'none', border: 'none', color: '#2563EB',
              fontWeight: 600, cursor: 'pointer', padding: 0,
              fontFamily: 'inherit', fontSize: 'inherit',
              textDecoration: 'underline', textUnderlineOffset: '3px',
              transition: 'color 0.2s ease',
            }}>
              Sign in to portal
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

export default SignUp;
