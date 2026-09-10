import React, { useState, useEffect } from 'react';

const HeaderConfig = () => {
    const [settings, setSettings] = useState({
        institutionName: 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)',
        affiliationText: '(Approved by AICTE, New Delhi | Affiliated to Anna University)',
        logoUrl: ''
    });
    const [loading, setLoading] = useState(true);
    const [saveStatus, setSaveStatus] = useState('');

    useEffect(() => {
        fetch('http://localhost:8080/api/settings')
            .then(res => res.json())
            .then(data => {
                setSettings(data);
                setLoading(false);
            })
            .catch(err => {
                console.error("Error fetching settings:", err);
                setLoading(false);
            });
    }, []);

    const handleChange = (e) => {
        setSettings({ ...settings, [e.target.name]: e.target.value });
    };

    const handleSave = () => {
        setSaveStatus('Saving...');
        fetch('http://localhost:8080/api/settings', {
            method: 'PUT',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify(settings)
        })
        .then(res => res.json())
        .then(data => {
            setSaveStatus('Saved successfully!');
            setTimeout(() => setSaveStatus(''), 3000);
        })
        .catch(err => {
            console.error("Error saving:", err);
            setSaveStatus('Error saving');
        });
    };

    if (loading) return <div>Loading...</div>;

    return (
        <div style={{ padding: '2rem', fontFamily: 'Inter, sans-serif' }}>
            <h2 style={{ fontSize: '1.5rem', fontWeight: 'bold', marginBottom: '2rem', color: '#1a202c' }}>Header Configuration</h2>
            
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '2rem' }}>
                <div style={{ background: 'white', padding: '2rem', borderRadius: '1rem', boxShadow: '0 4px 6px -1px rgba(0, 0, 0, 0.1), 0 2px 4px -1px rgba(0, 0, 0, 0.06)' }}>
                    <h3 style={{ fontSize: '1.25rem', fontWeight: '600', marginBottom: '1.5rem', color: '#2d3748' }}>Edit Details</h3>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.5rem' }}>
                        <div>
                            <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#A0AEC0', marginBottom: '0.5rem' }}>Institution Name</label>
                            <input 
                                type="text"
                                name="institutionName"
                                value={settings.institutionName}
                                onChange={handleChange}
                                style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', outline: 'none', transition: 'border-color 0.2s' }}
                                onFocus={(e) => e.target.style.borderColor = '#4299e1'}
                                onBlur={(e) => e.target.style.borderColor = '#e2e8f0'}
                            />
                        </div>
                        <div>
                            <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#A0AEC0', marginBottom: '0.5rem' }}>Affiliation Text</label>
                            <input 
                                type="text"
                                name="affiliationText"
                                value={settings.affiliationText}
                                onChange={handleChange}
                                style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', outline: 'none', transition: 'border-color 0.2s' }}
                                onFocus={(e) => e.target.style.borderColor = '#4299e1'}
                                onBlur={(e) => e.target.style.borderColor = '#e2e8f0'}
                            />
                        </div>
                        <div>
                            <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#A0AEC0', marginBottom: '0.5rem' }}>Logo URL</label>
                            <input 
                                type="text"
                                name="logoUrl"
                                value={settings.logoUrl}
                                onChange={handleChange}
                                style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', outline: 'none', transition: 'border-color 0.2s' }}
                                onFocus={(e) => e.target.style.borderColor = '#4299e1'}
                                onBlur={(e) => e.target.style.borderColor = '#e2e8f0'}
                            />
                        </div>
                        <button 
                            onClick={handleSave}
                            style={{ padding: '0.75rem 1.5rem', background: '#3182ce', color: 'white', fontWeight: '600', borderRadius: '0.5rem', border: 'none', cursor: 'pointer', transition: 'background-color 0.2s', alignSelf: 'flex-start' }}
                            onMouseOver={(e) => e.target.style.background = '#2b6cb0'}
                            onMouseOut={(e) => e.target.style.background = '#3182ce'}
                        >
                            Save Settings
                        </button>
                        {saveStatus && <span style={{ fontSize: '0.875rem', color: saveStatus.includes('Error') ? '#e53e3e' : '#38a169', marginTop: '0.5rem' }}>{saveStatus}</span>}
                    </div>
                </div>

                <div style={{ background: '#f7fafc', padding: '2rem', borderRadius: '1rem', border: '1px dashed #cbd5e0', display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
                    <h3 style={{ fontSize: '1.25rem', fontWeight: '600', marginBottom: '1.5rem', color: '#2d3748', width: '100%', textAlign: 'left' }}>Live Preview</h3>
                    <div style={{ 
                        border: '1px solid black', 
                        padding: '1.5rem', 
                        background: 'white',
                        width: '100%',
                        maxWidth: '800px',
                        boxShadow: '0 10px 15px -3px rgba(0, 0, 0, 0.1)'
                    }}>
                        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: '1rem', marginBottom: '1.5rem' }}>
                            {settings.logoUrl && (
                                <img src={settings.logoUrl} alt="Logo" style={{ width: '60px', height: '60px', objectFit: 'contain' }} />
                            )}
                            <div style={{ textAlign: 'center' }}>
                                <h1 style={{ fontSize: '1.2rem', fontWeight: 'bold', margin: '0 0 0.25rem 0', fontFamily: 'Times New Roman, serif' }}>{settings.institutionName || 'INSTITUTION NAME'}</h1>
                                <p style={{ fontSize: '0.9rem', margin: 0, fontFamily: 'Times New Roman, serif' }}>{settings.affiliationText || 'Affiliation Text'}</p>
                            </div>
                        </div>
                        
                        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '1.5rem', fontFamily: 'Times New Roman, serif', fontSize: '12px', fontWeight: 'bold' }}>
                            <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
                                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                                    <span>REGISTER No. :</span>
                                    <div style={{ display: 'flex', gap: '1px' }}>
                                        {[...Array(13)].map((_, i) => <div key={i} style={{ width: '16px', height: '20px', border: '1px solid black' }}></div>)}
                                    </div>
                                </div>
                                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                                    <span>ACADEMIC YEAR :</span>
                                    <div style={{ width: '150px', height: '20px', border: '1px solid black' }}></div>
                                </div>
                                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                                    <span>EXAM TYPE :</span>
                                    <div style={{ width: '150px', height: '20px', border: '1px solid black' }}></div>
                                </div>
                                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                                    <span>DEPARTMENT :</span>
                                    <div style={{ width: '150px', height: '20px', border: '1px solid black' }}></div>
                                </div>
                                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                                    <span>DATE :</span>
                                    <div style={{ width: '150px', height: '20px', border: '1px solid black' }}></div>
                                </div>
                            </div>
                            <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
                                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                                    <span>CODE :</span>
                                    <div style={{ display: 'flex', gap: '1px' }}>
                                        {[...Array(5)].map((_, i) => <div key={i} style={{ width: '16px', height: '20px', border: '1px solid black' }}></div>)}
                                    </div>
                                </div>
                                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                                    <span>YEAR / SEM :</span>
                                    <div style={{ width: '120px', height: '20px', border: '1px solid black' }}></div>
                                </div>
                                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                                    <span>MAX MARKS :</span>
                                    <div style={{ width: '120px', height: '20px', border: '1px solid black' }}></div>
                                </div>
                                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                                    <span>DURATION :</span>
                                    <div style={{ width: '120px', height: '20px', border: '1px solid black' }}></div>
                                </div>
                            </div>
                        </div>
                        <div style={{ marginTop: '1.5rem', borderTop: '1px solid black', paddingTop: '1rem', display: 'flex', alignItems: 'center', gap: '1rem', fontFamily: 'Times New Roman, serif', fontSize: '12px', fontWeight: 'bold' }}>
                            <span>SUBJECT CODE & NAME :</span>
                            <div style={{ flex: 1, height: '20px', border: '1px solid black' }}></div>
                        </div>
                    </div>
                </div>
            </div>
        </div>
    );
};

export default HeaderConfig;
