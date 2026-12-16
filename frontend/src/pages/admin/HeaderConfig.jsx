import React, { useState, useEffect, useRef } from 'react';

const HeaderConfig = () => {
    const [settings, setSettings] = useState({
        institutionName: 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)',
        affiliationText: '(Approved by AICTE, New Delhi | Affiliated to Anna University)',
        logoUrl: '',
        rollNoBoxes: 13,
        qpCodeBoxes: 5,
    });
    const [logoFile, setLogoFile] = useState(null);
    const [previewUrl, setPreviewUrl] = useState('');
    const [isDragging, setIsDragging] = useState(false);
    const [loading, setLoading] = useState(true);
    const [saveStatus, setSaveStatus] = useState('');
    const [isSaving, setIsSaving] = useState(false);

    const fileInputRef = useRef(null);

    useEffect(() => {
        fetch('http://localhost:8080/api/settings')
            .then(res => res.json())
            .then(data => {
                setSettings({
                    institutionName: data.institutionName || 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)',
                    affiliationText: data.affiliationText || '(Approved by AICTE, New Delhi | Affiliated to Anna University)',
                    logoUrl: data.logoUrl || '',
                    rollNoBoxes: data.rollNoBoxes != null ? data.rollNoBoxes : 13,
                    qpCodeBoxes: data.qpCodeBoxes != null ? data.qpCodeBoxes : 5,
                });
                if (data.logoUrl) {
                    setPreviewUrl(data.logoUrl);
                }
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

    const handleFileChange = (file) => {
        if (!file) return;
        if (!file.type.startsWith('image/')) {
            alert('Please select an image file (PNG, JPG, SVG, WebP).');
            return;
        }
        if (file.size > 5 * 1024 * 1024) {
            alert('Image file size must be less than 5MB.');
            return;
        }
        setLogoFile(file);
        const localPreview = URL.createObjectURL(file);
        setPreviewUrl(localPreview);
    };

    const handleDragOver = (e) => {
        e.preventDefault();
        setIsDragging(true);
    };

    const handleDragLeave = (e) => {
        e.preventDefault();
        setIsDragging(false);
    };

    const handleDrop = (e) => {
        e.preventDefault();
        setIsDragging(false);
        if (e.dataTransfer.files && e.dataTransfer.files[0]) {
            handleFileChange(e.dataTransfer.files[0]);
        }
    };

    const handleRemoveLogo = (e) => {
        e.stopPropagation();
        setLogoFile(null);
        setPreviewUrl('');
        setSettings(prev => ({ ...prev, logoUrl: '' }));
        if (fileInputRef.current) {
            fileInputRef.current.value = '';
        }
    };

    const handleSave = async () => {
        setIsSaving(true);
        setSaveStatus('Saving changes...');

        try {
            const formData = new FormData();
            formData.append('institutionName', settings.institutionName || '');
            formData.append('affiliationText', settings.affiliationText || '');
            formData.append('rollNoBoxes', settings.rollNoBoxes || 13);
            formData.append('qpCodeBoxes', settings.qpCodeBoxes || 5);
            
            if (logoFile) {
                formData.append('logoFile', logoFile);
            } else if (settings.logoUrl) {
                formData.append('logoUrl', settings.logoUrl);
            }

            const res = await fetch('http://localhost:8080/api/settings', {
                method: 'PUT',
                body: formData,
            });

            if (res.ok) {
                const data = await res.json();
                setSettings({
                    ...data,
                    rollNoBoxes: data.rollNoBoxes != null ? data.rollNoBoxes : 13,
                    qpCodeBoxes: data.qpCodeBoxes != null ? data.qpCodeBoxes : 5,
                });
                setLogoFile(null);
                setPreviewUrl(data.logoUrl || '');
                setSaveStatus('Settings & logo saved successfully!');
                setTimeout(() => setSaveStatus(''), 3500);
            } else {
                setSaveStatus('Error saving settings to server.');
            }
        } catch (err) {
            console.error("Error saving settings:", err);
            setSaveStatus('Network error while saving settings.');
        } finally {
            setIsSaving(false);
        }
    };

    if (loading) {
        return (
            <div style={{ padding: '2rem', display: 'flex', alignItems: 'center', gap: '10px', color: '#475569' }}>
                <div style={{ width: '20px', height: '20px', border: '3px solid #CBD5E1', borderTopColor: '#2563EB', borderRadius: '50%', animation: 'spin 1s linear infinite' }} />
                <span>Loading institution settings...</span>
            </div>
        );
    }

    return (
        <div style={{ padding: '0.5rem 0', fontFamily: "var(--font-body, 'Inter', sans-serif)", width: '100%' }}>
            <div style={{ marginBottom: '1.75rem' }}>
                <h1 style={{ fontSize: '26px', fontWeight: '700', color: 'var(--text-primary, #0F172A)', margin: 0, fontFamily: "var(--font-headline, 'Space Grotesk', sans-serif)" }}>
                    Header Configuration & Institution Branding
                </h1>
                <p style={{ fontSize: '14px', color: 'var(--text-secondary, #475569)', margin: '4px 0 0 0' }}>
                    Configure autonomous institution title, university affiliation tagline, and upload the official emblem.
                </p>
            </div>
            
            <div style={{ display: 'grid', gridTemplateColumns: '1.05fr 1.35fr', gap: '2rem', alignItems: 'start' }}>
                
                {/* ── LEFT: EDIT DETAILS (DESIGN SYSTEM V2.0 CARD) ── */}
                <div 
                    className="card"
                    style={{
                        background: 'var(--surface-card, #FFFFFF)',
                        borderRadius: 'var(--radius-xl, 16px)',
                        padding: '26px',
                        border: '1px solid var(--border-subtle, #E2E8F0)',
                        boxShadow: 'var(--shadow-1, 0 1px 3px rgba(0,0,0,0.06))',
                    }}
                >
                    <h3 style={{ fontSize: '17px', fontWeight: '700', marginBottom: '1.5rem', color: '#0F172A', fontFamily: "var(--font-headline, 'Space Grotesk', sans-serif)" }}>
                        Institutional Identity
                    </h3>

                    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.25rem' }}>
                        <div>
                            <label style={{ display: 'block', fontSize: '12px', fontWeight: '700', color: '#475569', marginBottom: '6px', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                                Institution Name
                            </label>
                            <input 
                                type="text"
                                name="institutionName"
                                value={settings.institutionName}
                                onChange={handleChange}
                                placeholder="e.g. NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)"
                                className="form-input"
                                style={{
                                    width: '100%',
                                    padding: '10px 14px',
                                    borderRadius: '10px',
                                    background: '#FFFFFF',
                                    border: '1px solid #CBD5E1',
                                    fontSize: '14px',
                                    color: '#0F172A',
                                    boxSizing: 'border-box',
                                    outline: 'none',
                                    transition: 'border-color 0.15s, box-shadow 0.15s',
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

                        <div>
                            <label style={{ display: 'block', fontSize: '12px', fontWeight: '700', color: '#475569', marginBottom: '6px', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                                Affiliation Tagline
                            </label>
                            <input 
                                type="text"
                                name="affiliationText"
                                value={settings.affiliationText}
                                onChange={handleChange}
                                placeholder="e.g. (Approved by AICTE, New Delhi | Affiliated to Anna University)"
                                className="form-input"
                                style={{
                                    width: '100%',
                                    padding: '10px 14px',
                                    borderRadius: '10px',
                                    background: '#FFFFFF',
                                    border: '1px solid #CBD5E1',
                                    fontSize: '14px',
                                    color: '#0F172A',
                                    boxSizing: 'border-box',
                                    outline: 'none',
                                    transition: 'border-color 0.15s, box-shadow 0.15s',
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

                        {/* ── LOGO UPLOAD DROPZONE ── */}
                        <div>
                            <label style={{ display: 'block', fontSize: '12px', fontWeight: '700', color: '#475569', marginBottom: '6px', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                                Institutional Seal / Emblem
                            </label>

                            <input 
                                type="file" 
                                ref={fileInputRef}
                                accept="image/*"
                                style={{ display: 'none' }}
                                onChange={(e) => {
                                    if (e.target.files && e.target.files[0]) {
                                        handleFileChange(e.target.files[0]);
                                    }
                                }}
                            />

                            <div
                                onDragOver={handleDragOver}
                                onDragLeave={handleDragLeave}
                                onDrop={handleDrop}
                                onClick={() => fileInputRef.current?.click()}
                                style={{
                                    border: isDragging ? '2px dashed #2563EB' : '2px dashed #CBD5E1',
                                    borderRadius: '12px',
                                    padding: '20px',
                                    textAlign: 'center',
                                    cursor: 'pointer',
                                    background: isDragging ? '#EFF6FF' : '#F8FAFC',
                                    transition: 'all 0.2s ease',
                                    display: 'flex',
                                    flexDirection: 'column',
                                    alignItems: 'center',
                                    justifyContent: 'center',
                                    minHeight: '130px',
                                }}
                            >
                                {previewUrl ? (
                                    <div style={{ display: 'flex', alignItems: 'center', gap: '16px', width: '100%', justifyContent: 'center' }}>
                                        <div style={{
                                            width: '74px',
                                            height: '74px',
                                            borderRadius: '10px',
                                            background: '#FFFFFF',
                                            border: '1px solid #E2E8F0',
                                            padding: '6px',
                                            boxShadow: '0 2px 6px rgba(0,0,0,0.06)',
                                            display: 'flex',
                                            alignItems: 'center',
                                            justifyContent: 'center',
                                        }}>
                                            <img 
                                                src={previewUrl} 
                                                alt="Seal Preview" 
                                                style={{ width: '100%', height: '100%', objectFit: 'contain' }} 
                                            />
                                        </div>
                                        <div style={{ textAlign: 'left' }}>
                                            <div style={{ fontSize: '14px', fontWeight: 700, color: '#0F172A' }}>
                                                {logoFile ? logoFile.name : 'Institutional Emblem Active'}
                                            </div>
                                            <div style={{ fontSize: '12px', color: '#64748B', margin: '2px 0 10px 0' }}>
                                                {logoFile ? `${(logoFile.size / 1024).toFixed(1)} KB (New file)` : 'Stored as Base64 in PostgreSQL'}
                                            </div>
                                            <div style={{ display: 'flex', gap: '10px' }}>
                                                <button
                                                    type="button"
                                                    onClick={(e) => { e.stopPropagation(); fileInputRef.current?.click(); }}
                                                    className="btn btn-secondary btn-sm"
                                                    style={{ padding: '6px 14px', fontSize: '12px' }}
                                                >
                                                    Replace
                                                </button>
                                                <button
                                                    type="button"
                                                    onClick={handleRemoveLogo}
                                                    className="btn btn-danger btn-sm"
                                                    style={{ padding: '6px 14px', fontSize: '12px' }}
                                                >
                                                    Remove
                                                </button>
                                            </div>
                                        </div>
                                    </div>
                                ) : (
                                    <>
                                        <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="#2563EB" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" style={{ marginBottom: '8px' }}>
                                            <path d="M4 14.899A7 7 0 1 1 15.71 8h1.79a4.5 4.5 0 0 1 2.5 8.242"/>
                                            <path d="M12 12v9"/>
                                            <path d="m16 16-4-4-4 4"/>
                                        </svg>
                                        <div style={{ fontSize: '14px', fontWeight: 600, color: '#0F172A' }}>
                                            Click or drag emblem here
                                        </div>
                                        <div style={{ fontSize: '12px', color: '#64748B', marginTop: '4px' }}>
                                            Supports PNG, JPG, WebP, SVG (Max 5MB)
                                        </div>
                                    </>
                                )}
                            </div>
                        </div>

                        {/* ── EXAM HEADER BOX COUNTS ── */}
                        <div style={{
                            background: '#F8FAFC',
                            border: '1px solid #E2E8F0',
                            borderRadius: '12px',
                            padding: '16px',
                            display: 'flex',
                            flexDirection: 'column',
                            gap: '14px',
                        }}>
                            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                                <span style={{ fontSize: '12px', fontWeight: '700', color: '#1E293B', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                                    Exam Header Box Counts
                                </span>
                                <span style={{ fontSize: '11px', fontWeight: '600', color: '#2563EB', background: '#EFF6FF', border: '1px solid #DBEAFE', padding: '2px 8px', borderRadius: '6px' }}>
                                    Live Preview Sync
                                </span>
                            </div>

                            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '14px' }}>
                                {/* Roll Number Box Count */}
                                <div>
                                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px' }}>
                                        <label style={{ fontSize: '11px', fontWeight: '700', color: '#475569', textTransform: 'uppercase', letterSpacing: '0.03em' }}>
                                            Roll No. Boxes
                                        </label>
                                        <span style={{ fontSize: '10px', fontWeight: '700', color: '#2563EB', background: '#DBEAFE', padding: '1px 6px', borderRadius: '4px' }}>
                                            Max 15
                                        </span>
                                    </div>
                                    <input 
                                        type="number"
                                        name="rollNoBoxes"
                                        min="1"
                                        max="15"
                                        value={settings.rollNoBoxes ?? 13}
                                        onChange={(e) => {
                                            const raw = e.target.value;
                                            if (raw === '') {
                                                setSettings(prev => ({ ...prev, rollNoBoxes: '' }));
                                                return;
                                            }
                                            const num = parseInt(raw, 10);
                                            const clamped = Math.max(1, Math.min(15, isNaN(num) ? 13 : num));
                                            setSettings(prev => ({ ...prev, rollNoBoxes: clamped }));
                                        }}
                                        onBlur={() => {
                                            if (!settings.rollNoBoxes || settings.rollNoBoxes < 1) {
                                                setSettings(prev => ({ ...prev, rollNoBoxes: 13 }));
                                            }
                                        }}
                                        className="form-input"
                                        style={{
                                            width: '100%',
                                            padding: '8px 12px',
                                            borderRadius: '8px',
                                            background: '#FFFFFF',
                                            border: '1px solid #CBD5E1',
                                            fontSize: '14px',
                                            fontWeight: '600',
                                            color: '#0F172A',
                                            boxSizing: 'border-box',
                                            outline: 'none',
                                        }}
                                    />
                                    <span style={{ fontSize: '11px', color: '#64748B', marginTop: '4px', display: 'block' }}>
                                        Register No boxes (1–15)
                                    </span>
                                </div>

                                {/* Question Paper Code Box Count */}
                                <div>
                                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px' }}>
                                        <label style={{ fontSize: '11px', fontWeight: '700', color: '#475569', textTransform: 'uppercase', letterSpacing: '0.03em' }}>
                                            QP Code Boxes
                                        </label>
                                        <span style={{ fontSize: '10px', fontWeight: '700', color: '#2563EB', background: '#DBEAFE', padding: '1px 6px', borderRadius: '4px' }}>
                                            Max 7
                                        </span>
                                    </div>
                                    <input 
                                        type="number"
                                        name="qpCodeBoxes"
                                        min="1"
                                        max="7"
                                        value={settings.qpCodeBoxes ?? 5}
                                        onChange={(e) => {
                                            const raw = e.target.value;
                                            if (raw === '') {
                                                setSettings(prev => ({ ...prev, qpCodeBoxes: '' }));
                                                return;
                                            }
                                            const num = parseInt(raw, 10);
                                            const clamped = Math.max(1, Math.min(7, isNaN(num) ? 5 : num));
                                            setSettings(prev => ({ ...prev, qpCodeBoxes: clamped }));
                                        }}
                                        onBlur={() => {
                                            if (!settings.qpCodeBoxes || settings.qpCodeBoxes < 1) {
                                                setSettings(prev => ({ ...prev, qpCodeBoxes: 5 }));
                                            }
                                        }}
                                        className="form-input"
                                        style={{
                                            width: '100%',
                                            padding: '8px 12px',
                                            borderRadius: '8px',
                                            background: '#FFFFFF',
                                            border: '1px solid #CBD5E1',
                                            fontSize: '14px',
                                            fontWeight: '600',
                                            color: '#0F172A',
                                            boxSizing: 'border-box',
                                            outline: 'none',
                                        }}
                                    />
                                    <span style={{ fontSize: '11px', color: '#64748B', marginTop: '4px', display: 'block' }}>
                                        QP Code boxes (1–7)
                                    </span>
                                </div>
                            </div>
                        </div>

                        {/* Save Button (3D tactile pill button) */}
                        <div style={{ marginTop: '0.75rem', display: 'flex', alignItems: 'center', gap: '16px' }}>
                            <button 
                                onClick={handleSave}
                                disabled={isSaving}
                                className="btn btn-primary"
                                style={{ padding: '12px 28px', fontSize: '14px' }}
                            >
                                {isSaving ? 'Saving...' : 'Save Settings'}
                            </button>
                            {saveStatus && (
                                <span style={{ 
                                    fontSize: '13px', 
                                    fontWeight: 600,
                                    color: saveStatus.includes('Error') ? '#DC2626' : '#059669',
                                }}>
                                    {saveStatus}
                                </span>
                            )}
                        </div>
                    </div>
                </div>

                {/* ── RIGHT: LIVE A4 PREVIEW (FLAT ACADEMIC REPLICA CONTAINER) ── */}
                <div 
                    className="card"
                    style={{
                        background: 'var(--surface-card, #FFFFFF)',
                        borderRadius: 'var(--radius-xl, 16px)',
                        padding: '26px',
                        border: '1px solid var(--border-subtle, #E2E8F0)',
                        boxShadow: 'var(--shadow-1, 0 1px 3px rgba(0,0,0,0.06))',
                        display: 'flex',
                        flexDirection: 'column',
                        alignItems: 'center',
                    }}
                >
                    <div style={{ width: '100%', display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '16px' }}>
                        <h3 style={{ fontSize: '17px', fontWeight: '700', color: '#0F172A', margin: 0, fontFamily: "var(--font-headline, 'Space Grotesk', sans-serif)" }}>
                            Live A4 Examination Preview
                        </h3>
                        <span style={{ fontSize: '12px', fontWeight: 600, color: '#475569', background: '#F1F5F9', border: '1px solid #E2E8F0', padding: '4px 10px', borderRadius: '6px' }}>
                            A4 Paper Format
                        </span>
                    </div>

                    <div style={{ 
                        border: '1.5px solid #000', 
                        padding: '28px 32px', 
                        background: '#FFFFFF',
                        width: '100%',
                        boxShadow: '0 4px 16px rgba(0, 0, 0, 0.08)',
                        boxSizing: 'border-box',
                        color: '#000',
                    }}>
                        {/* ── TOP SECTION: FLEXBOX WITH ABSOLUTE LEFT LOGO & CENTERED TEXT ── */}
                        <div style={{
                            position: 'relative',
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                            minHeight: '85px',
                            marginBottom: '14px',
                            borderBottom: '1.5px solid #000',
                            paddingBottom: '12px',
                        }}>
                            {/* Base64 Logo on absolute left */}
                            {previewUrl ? (
                                <div style={{
                                    position: 'absolute',
                                    left: 0,
                                    top: '50%',
                                    transform: 'translateY(-50%)',
                                    width: '80px',
                                    height: '80px',
                                    display: 'flex',
                                    alignItems: 'center',
                                    justifyContent: 'center',
                                }}>
                                    <img 
                                        src={previewUrl} 
                                        alt="Emblem" 
                                        style={{ width: '80px', height: '80px', objectFit: 'contain' }} 
                                    />
                                </div>
                            ) : null}

                            {/* Centered Institution Name and Affiliation relative to entire container */}
                            <div style={{
                                textAlign: 'center',
                                width: '100%',
                                paddingLeft: previewUrl ? '90px' : '0',
                                paddingRight: previewUrl ? '90px' : '0',
                                boxSizing: 'border-box',
                            }}>
                                <h1 style={{
                                    fontSize: '15px',
                                    fontWeight: 'bold',
                                    margin: '0 0 4px 0',
                                    fontFamily: "'Times New Roman', serif",
                                    textTransform: 'uppercase',
                                    letterSpacing: '0.02em',
                                    lineHeight: 1.25,
                                }}>
                                    {settings.institutionName || 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)'}
                                </h1>
                                <p style={{
                                    fontSize: '11.5px',
                                    margin: '2px 0 0 0',
                                    fontStyle: 'italic',
                                    fontFamily: "'Times New Roman', serif",
                                    color: '#222',
                                }}>
                                    {settings.affiliationText || '(Approved by AICTE, New Delhi | Affiliated to Anna University)'}
                                </p>
                            </div>
                        </div>
                        
                        {/* ── METADATA BOXES: STRICT CSS GRID (CLEAN ALIGNMENT) ── */}
                        <div style={{
                            display: 'grid',
                            gridTemplateColumns: '1.14fr 0.86fr',
                            gap: '1.25rem',
                            fontFamily: "'Times New Roman', serif",
                            fontSize: '11.5px',
                            fontWeight: 'bold',
                            color: '#000',
                        }}>
                            {/* Left Column */}
                            <div style={{ display: 'flex', flexDirection: 'column', gap: '0.6rem' }}>
                                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: '24px' }}>
                                    <span style={{ whiteSpace: 'nowrap', marginRight: '6px', minWidth: '105px' }}>REGISTER No. :</span>
                                    <div style={{ display: 'flex', gap: '2px', marginLeft: 'auto' }}>
                                        {[...Array(Math.max(1, Math.min(15, Number(settings.rollNoBoxes) || 13)))].map((_, i) => (
                                            <div 
                                                key={i} 
                                                style={{ 
                                                    width: (Number(settings.rollNoBoxes) || 13) > 12 ? '13px' : '15px', 
                                                    height: '22px', 
                                                    border: '1px solid black', 
                                                    boxSizing: 'border-box' 
                                                }} 
                                            />
                                        ))}
                                    </div>
                                </div>
                                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: '24px' }}>
                                    <span style={{ whiteSpace: 'nowrap', marginRight: '6px', minWidth: '105px' }}>ACADEMIC YEAR :</span>
                                    <div style={{ flex: 1, height: '22px', border: '1px solid black', boxSizing: 'border-box', textAlign: 'center', lineHeight: '20px' }}></div>
                                </div>
                                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: '24px' }}>
                                    <span style={{ whiteSpace: 'nowrap', marginRight: '6px', minWidth: '105px' }}>EXAM TYPE :</span>
                                    <div style={{ flex: 1, height: '22px', border: '1px solid black', boxSizing: 'border-box', textAlign: 'center', lineHeight: '20px' }}></div>
                                </div>
                                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: '24px' }}>
                                    <span style={{ whiteSpace: 'nowrap', marginRight: '6px', minWidth: '105px' }}>DEPARTMENT :</span>
                                    <div style={{ flex: 1, height: '22px', border: '1px solid black', boxSizing: 'border-box', textAlign: 'center', lineHeight: '20px' }}></div>
                                </div>
                                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: '24px' }}>
                                    <span style={{ whiteSpace: 'nowrap', marginRight: '6px', minWidth: '105px' }}>DATE :</span>
                                    <div style={{ flex: 1, height: '22px', border: '1px solid black', boxSizing: 'border-box', textAlign: 'center', lineHeight: '20px' }}></div>
                                </div>
                            </div>

                            {/* Right Column */}
                            <div style={{ display: 'flex', flexDirection: 'column', gap: '0.6rem' }}>
                                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: '24px' }}>
                                    <span style={{ whiteSpace: 'nowrap', marginRight: '6px', minWidth: '160px' }}>QUESTION PAPER CODE :</span>
                                    <div style={{ display: 'flex', gap: '2px', marginLeft: 'auto' }}>
                                        {[...Array(Math.max(1, Math.min(7, Number(settings.qpCodeBoxes) || 5)))].map((_, i) => (
                                             <div 
                                                key={i} 
                                                style={{ 
                                                    width: (Number(settings.qpCodeBoxes) || 5) > 5 ? '13px' : '15px', 
                                                    height: '22px', 
                                                    border: '1px solid black', 
                                                    boxSizing: 'border-box' 
                                                }} 
                                            />
                                        ))}
                                    </div>
                                </div>
                                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: '24px' }}>
                                    <span style={{ whiteSpace: 'nowrap', marginRight: '6px', minWidth: '160px' }}>YEAR / SEM :</span>
                                    <div style={{ flex: 1, height: '22px', border: '1px solid black', boxSizing: 'border-box', textAlign: 'center', lineHeight: '20px' }}></div>
                                </div>
                                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: '24px' }}>
                                    <span style={{ whiteSpace: 'nowrap', marginRight: '6px', minWidth: '160px' }}>MAX MARKS :</span>
                                    <div style={{ flex: 1, height: '22px', border: '1px solid black', boxSizing: 'border-box', textAlign: 'center', lineHeight: '20px' }}></div>
                                </div>
                                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: '24px' }}>
                                    <span style={{ whiteSpace: 'nowrap', marginRight: '6px', minWidth: '160px' }}>DURATION :</span>
                                    <div style={{ flex: 1, height: '22px', border: '1px solid black', boxSizing: 'border-box', textAlign: 'center', lineHeight: '20px' }}></div>
                                </div>
                            </div>
                        </div>

                        {/* Subject Row */}
                        <div style={{
                            marginTop: '12px',
                            borderTop: '1px solid black',
                            paddingTop: '8px',
                            display: 'flex',
                            alignItems: 'center',
                            gap: '10px',
                            fontFamily: "'Times New Roman', serif",
                            fontSize: '11.5px',
                            fontWeight: 'bold',
                        }}>
                            <span style={{ whiteSpace: 'nowrap' }}>SUBJECT CODE & NAME :</span>
                            <div style={{ flex: 1, height: '22px', border: '1px solid black', boxSizing: 'border-box', padding: '2px 8px', lineHeight: '18px' }}></div>
                        </div>
                    </div>
                </div>

            </div>
        </div>
    );
};

export default HeaderConfig;
