import React, { useState, useEffect, useRef, useMemo } from 'react';
import PageHeader from '../../components/PageHeader';
import { SkeletonList } from '../../components/Skeleton';
import StickySaveBar from '../../components/StickySaveBar';

const A4_WIDTH = 794;

const HeaderConfig = () => {
    const [settings, setSettings] = useState({
        institutionName: 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)',
        affiliationText: '(Approved by AICTE, New Delhi | Affiliated to Anna University)',
        logoUrl: '',
        rollNoBoxes: 13,
        qpCodeBoxes: 5,
    });
    const [savedSnapshot, setSavedSnapshot] = useState(null);
    const [logoFile, setLogoFile] = useState(null);
    const [previewUrl, setPreviewUrl] = useState('');
    const [isDragging, setIsDragging] = useState(false);
    const [loading, setLoading] = useState(true);
    const [saveStatus, setSaveStatus] = useState('');
    const [logoWarning, setLogoWarning] = useState('');
    const [isSaving, setIsSaving] = useState(false);

    // Zoom controls ('fit' | numeric zoom factor 0.5..1.25)
    const [zoomMode, setZoomMode] = useState('fit');
    const [fitScale, setFitScale] = useState(1);
    const [sheetHeight, setSheetHeight] = useState(260);

    const fileInputRef = useRef(null);
    const viewportRef = useRef(null);
    const sheetRef = useRef(null);

    useEffect(() => {
        fetch('http://localhost:8080/api/settings')
            .then(res => res.json())
            .then(data => {
                const loaded = {
                    institutionName: data.institutionName || 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)',
                    affiliationText: data.affiliationText || '(Approved by AICTE, New Delhi | Affiliated to Anna University)',
                    logoUrl: data.logoUrl || '',
                    rollNoBoxes: data.rollNoBoxes != null ? data.rollNoBoxes : 13,
                    qpCodeBoxes: data.qpCodeBoxes != null ? data.qpCodeBoxes : 5,
                };
                setSettings(loaded);
                setSavedSnapshot(loaded);
                if (data.logoUrl) setPreviewUrl(data.logoUrl);
                setLoading(false);
            })
            .catch(() => setLoading(false));
    }, []);

    // Measure container width & sheet height via ResizeObserver
    useEffect(() => {
        if (loading) return;
        const viewportEl = viewportRef.current;
        const sheetEl = sheetRef.current;
        if (!viewportEl || !sheetEl) return;

        const update = () => {
            const availW = viewportEl.getBoundingClientRect().width;
            setFitScale(availW > 0 ? Math.min(1, availW / A4_WIDTH) : 1);
            setSheetHeight(sheetEl.offsetHeight || 260);
        };
        update();
        const ro = new ResizeObserver(update);
        ro.observe(viewportEl);
        ro.observe(sheetEl);
        return () => ro.disconnect();
    }, [loading, settings, previewUrl]);

    const activeScale = zoomMode === 'fit' ? fitScale : zoomMode;

    const isDirty = useMemo(() => {
        if (!savedSnapshot) return false;
        return Boolean(
            logoFile ||
            settings.institutionName !== savedSnapshot.institutionName ||
            settings.affiliationText !== savedSnapshot.affiliationText ||
            Number(settings.rollNoBoxes) !== Number(savedSnapshot.rollNoBoxes) ||
            Number(settings.qpCodeBoxes) !== Number(savedSnapshot.qpCodeBoxes) ||
            settings.logoUrl !== savedSnapshot.logoUrl
        );
    }, [settings, savedSnapshot, logoFile]);

    const handleChange = (e) => {
        setSettings({ ...settings, [e.target.name]: e.target.value });
    };

    const handleFileChange = (file) => {
        if (!file) return;
        if (!file.type.startsWith('image/')) {
            setSaveStatus('Error: Please select an image file (PNG, JPG, SVG, WebP).');
            return;
        }
        if (file.size > 5 * 1024 * 1024) {
            setSaveStatus('Error: Image file size must be less than 5MB.');
            return;
        }
        const objectUrl = URL.createObjectURL(file);
        setLogoFile(file);
        setPreviewUrl(objectUrl);
        setSaveStatus('');
        setLogoWarning('');

        const probe = new Image();
        probe.onload = () => {
            const minSide = Math.min(probe.naturalWidth || 0, probe.naturalHeight || 0);
            if (minSide > 0 && minSide < 300) {
                setLogoWarning(`Logo resolution is ${probe.naturalWidth}×${probe.naturalHeight} px. Use at least 300 px on the shorter side for a crisp PDF header.`);
            } else {
                setLogoWarning('');
            }
        };
        probe.src = objectUrl;
    };

    const handleRemoveLogo = (e) => {
        e.stopPropagation();
        setLogoFile(null);
        setPreviewUrl('');
        setLogoWarning('');
        setSettings(prev => ({ ...prev, logoUrl: '' }));
        if (fileInputRef.current) fileInputRef.current.value = '';
    };

    const handleDiscard = () => {
        if (!savedSnapshot) return;
        setSettings(savedSnapshot);
        setLogoFile(null);
        setPreviewUrl(savedSnapshot.logoUrl || '');
        setLogoWarning('');
        setSaveStatus('');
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
            if (logoFile) formData.append('logoFile', logoFile);
            else if (settings.logoUrl) formData.append('logoUrl', settings.logoUrl);

            const res = await fetch('http://localhost:8080/api/settings', { method: 'PUT', body: formData });
            if (res.ok) {
                const data = await res.json();
                const updated = {
                    institutionName: data.institutionName || '',
                    affiliationText: data.affiliationText || '',
                    logoUrl: data.logoUrl || '',
                    rollNoBoxes: data.rollNoBoxes != null ? data.rollNoBoxes : 13,
                    qpCodeBoxes: data.qpCodeBoxes != null ? data.qpCodeBoxes : 5,
                };
                setSettings(updated);
                setSavedSnapshot(updated);
                setLogoFile(null);
                setPreviewUrl(updated.logoUrl || '');
                setSaveStatus('Settings & logo saved successfully!');
                setTimeout(() => setSaveStatus(''), 3500);
            } else {
                setSaveStatus('Error saving settings to server.');
            }
        } catch {
            setSaveStatus('Network error while saving settings.');
        } finally {
            setIsSaving(false);
        }
    };

    const stepZoom = (delta) => {
        const base = zoomMode === 'fit' ? fitScale : zoomMode;
        const next = Math.max(0.5, Math.min(1.25, Math.round((base + delta) * 10) / 10));
        setZoomMode(next);
    };

    const rollCount = Math.max(1, Math.min(15, Number(settings.rollNoBoxes) || 13));
    const qpCount = Math.max(1, Math.min(7, Number(settings.qpCodeBoxes) || 5));

    if (loading) {
        return (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '24px' }}>
                <PageHeader title="Exam Header" description="Loading header configuration..." />
                <div className="card" style={{ padding: '28px' }}><SkeletonList rows={5} rowHeight="48px" /></div>
            </div>
        );
    }

    return (
        <div style={{ width: '100%' }}>
            <PageHeader
                title="Exam Header"
                description="Configure institutional identity, emblem, and roll/QP code box counts with live A4 preview."
            />

            <div className="nx-hc-desk-grid" style={{
                display: 'grid',
                gridTemplateColumns: 'minmax(290px, 340px) minmax(0, 1fr)',
                gap: '24px',
                alignItems: 'start',
            }}>
                {/* ── LEFT: SLIM SETTINGS PANEL ── */}
                <aside className="card" style={{ padding: '24px', display: 'flex', flexDirection: 'column', gap: '18px' }}>
                    <div>
                        <label className="form-label" htmlFor="hc-inst-name">Institution Name</label>
                        <input
                            id="hc-inst-name"
                            type="text"
                            name="institutionName"
                            value={settings.institutionName}
                            onChange={handleChange}
                            className="form-input"
                            style={{ fontSize: '14px' }}
                        />
                    </div>

                    <div>
                        <label className="form-label" htmlFor="hc-affiliation">Affiliation Tagline</label>
                        <input
                            id="hc-affiliation"
                            type="text"
                            name="affiliationText"
                            value={settings.affiliationText}
                            onChange={handleChange}
                            className="form-input"
                            style={{ fontSize: '14px' }}
                        />
                    </div>

                    <div>
                        <label className="form-label">Emblem</label>
                        <input
                            type="file"
                            ref={fileInputRef}
                            accept="image/*"
                            style={{ display: 'none' }}
                            onChange={(e) => { if (e.target.files?.[0]) handleFileChange(e.target.files[0]); }}
                        />
                        <div
                            onDragOver={e => { e.preventDefault(); setIsDragging(true); }}
                            onDragLeave={e => { e.preventDefault(); setIsDragging(false); }}
                            onDrop={e => { e.preventDefault(); setIsDragging(false); if (e.dataTransfer.files?.[0]) handleFileChange(e.dataTransfer.files[0]); }}
                            onClick={() => fileInputRef.current?.click()}
                            style={{
                                border: isDragging ? '2px dashed var(--primary)' : '1.5px dashed var(--border-strong)',
                                borderRadius: '14px',
                                padding: '14px',
                                textAlign: 'center',
                                cursor: 'pointer',
                                background: isDragging ? 'var(--tint)' : 'var(--canvas)',
                                display: 'flex',
                                flexDirection: 'column',
                                alignItems: 'center',
                                gap: '10px',
                            }}
                        >
                            {previewUrl ? (
                                <>
                                    <img src={previewUrl} alt="Emblem" style={{ width: '60px', height: '60px', objectFit: 'contain' }} />
                                    <div style={{ display: 'flex', gap: '8px' }}>
                                        <button type="button" onClick={e => { e.stopPropagation(); fileInputRef.current?.click(); }} className="btn btn-secondary btn-sm">Replace</button>
                                        <button type="button" onClick={handleRemoveLogo} className="btn btn-danger btn-sm">Remove</button>
                                    </div>
                                </>
                            ) : (
                                <span style={{ fontSize: '13px', color: 'var(--text-muted)' }}>Click or drop logo image (max 5MB, min 300px)</span>
                            )}
                        </div>
                        {logoWarning && (
                            <div role="alert" style={{
                                marginTop: '8px',
                                padding: '8px 10px',
                                borderRadius: '10px',
                                background: 'var(--warning-bg, #FFF0C2)',
                                color: 'var(--warning-text, #6A4600)',
                                fontSize: '12px',
                                fontWeight: 600,
                                lineHeight: 1.35,
                            }}>
                                {logoWarning}
                            </div>
                        )}
                    </div>

                    <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
                        <div>
                            <label htmlFor="hc-roll-boxes" className="form-label">Roll Boxes (1–15)</label>
                            <input
                                id="hc-roll-boxes"
                                type="number"
                                min="1"
                                max="15"
                                value={settings.rollNoBoxes ?? 13}
                                onChange={e => {
                                    const raw = e.target.value;
                                    if (raw === '') { setSettings(prev => ({ ...prev, rollNoBoxes: '' })); return; }
                                    const num = parseInt(raw, 10);
                                    setSettings(prev => ({ ...prev, rollNoBoxes: Math.max(1, Math.min(15, isNaN(num) ? 13 : num)) }));
                                }}
                                onBlur={() => { if (!settings.rollNoBoxes || settings.rollNoBoxes < 1) setSettings(prev => ({ ...prev, rollNoBoxes: 13 })); }}
                                className="form-input"
                                style={{ fontFamily: 'var(--font-mono)', fontWeight: 600 }}
                            />
                        </div>
                        <div>
                            <label htmlFor="hc-qp-boxes" className="form-label">QP Boxes (1–7)</label>
                            <input
                                id="hc-qp-boxes"
                                type="number"
                                min="1"
                                max="7"
                                value={settings.qpCodeBoxes ?? 5}
                                onChange={e => {
                                    const raw = e.target.value;
                                    if (raw === '') { setSettings(prev => ({ ...prev, qpCodeBoxes: '' })); return; }
                                    const num = parseInt(raw, 10);
                                    setSettings(prev => ({ ...prev, qpCodeBoxes: Math.max(1, Math.min(7, isNaN(num) ? 5 : num)) }));
                                }}
                                onBlur={() => { if (!settings.qpCodeBoxes || settings.qpCodeBoxes < 1) setSettings(prev => ({ ...prev, qpCodeBoxes: 5 })); }}
                                className="form-input"
                                style={{ fontFamily: 'var(--font-mono)', fontWeight: 600 }}
                            />
                        </div>
                    </div>

                    <div style={{ display: 'flex', flexDirection: 'column', gap: '8px', paddingTop: '4px' }}>
                        <button type="button" onClick={handleSave} disabled={isSaving} className="btn btn-primary" style={{ width: '100%' }}>
                            {isSaving ? 'Saving...' : 'Save Settings'}
                        </button>
                        {saveStatus && (
                            <span style={{ fontSize: '12px', fontWeight: 600, color: saveStatus.includes('Error') || saveStatus.includes('Network') ? 'var(--danger-edge)' : 'var(--success)' }}>
                                {saveStatus}
                            </span>
                        )}
                    </div>
                </aside>

                {/* ── RIGHT: TINTED DESK WITH ZOOM CONTROLS & A4 SHEET ── */}
                <section style={{
                    background: 'var(--tint)',
                    border: '1px solid var(--border)',
                    borderRadius: '24px',
                    padding: '20px 24px 28px',
                    minWidth: 0,
                    position: 'sticky',
                    top: '96px',
                }}>
                    {/* Desk toolbar with zoom controls */}
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '12px', marginBottom: '16px', flexWrap: 'wrap' }}>
                        <div style={{ fontSize: '13px', fontWeight: 600, color: 'var(--text)' }}>
                            A4 Examination Sheet <span style={{ fontFamily: 'var(--font-mono)', fontSize: '12px', color: 'var(--text-muted)', fontWeight: 500 }}>· {rollCount} register, {qpCount} QP</span>
                        </div>
                        <div style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', background: '#FFFFFF', border: '1px solid var(--border)', borderRadius: '9999px', padding: '4px 8px' }}>
                            <button type="button" className="btn btn-secondary btn-sm" onClick={() => stepZoom(-0.1)} aria-label="Zoom out" style={{ padding: '4px 10px' }}>−</button>
                            <span style={{ fontFamily: 'var(--font-mono)', fontSize: '12px', fontWeight: 600, color: 'var(--text)', minWidth: '46px', textAlign: 'center' }}>
                                {Math.round(activeScale * 100)}%
                            </span>
                            <button type="button" className="btn btn-secondary btn-sm" onClick={() => stepZoom(0.1)} aria-label="Zoom in" style={{ padding: '4px 10px' }}>+</button>
                            <button type="button" className="btn btn-secondary btn-sm" onClick={() => setZoomMode('fit')} style={{ padding: '4px 10px' }}>Fit</button>
                        </div>
                    </div>

                    <div style={{ overflowX: 'auto', paddingBottom: '4px' }}>
                        <div
                            ref={viewportRef}
                            className="nx-a4-viewport"
                            style={{
                                height: `${Math.ceil(sheetHeight * activeScale) + 6}px`,
                                minWidth: zoomMode !== 'fit' ? `${Math.ceil(A4_WIDTH * activeScale)}px` : undefined,
                            }}
                        >
                            <div
                                ref={sheetRef}
                                className="nx-a4-sheet"
                                style={{
                                    transform: `scale(${activeScale})`,
                                    border: '1.5px solid #000000',
                                    padding: '26px 30px',
                                    background: '#FFFFFF',
                                    color: '#000000',
                                    fontFamily: "'Times New Roman', Times, serif",
                                    boxShadow: '0 8px 28px rgba(11, 19, 36, 0.12)',
                                }}
                            >
                                <div style={{
                                    position: 'relative',
                                    display: 'flex',
                                    alignItems: 'center',
                                    justifyContent: 'center',
                                    minHeight: '82px',
                                    marginBottom: '14px',
                                    borderBottom: '1.5px solid #000000',
                                    paddingBottom: '12px',
                                }}>
                                    {previewUrl && (
                                        <div style={{ position: 'absolute', left: 0, top: '50%', transform: 'translateY(-50%)', width: '76px', height: '76px', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                                            <img src={previewUrl} alt="Emblem" style={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain' }} />
                                        </div>
                                    )}
                                    <div style={{ textAlign: 'center', width: '100%', paddingLeft: previewUrl ? '88px' : 0, paddingRight: previewUrl ? '88px' : 0, boxSizing: 'border-box' }}>
                                        <div style={{ fontSize: '16px', fontWeight: 'bold', textTransform: 'uppercase', letterSpacing: '0.02em', lineHeight: 1.25 }}>
                                            {settings.institutionName || 'NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)'}
                                        </div>
                                        <div style={{ fontSize: '11.5px', marginTop: '3px', fontStyle: 'italic', color: '#222222' }}>
                                            {settings.affiliationText || '(Approved by AICTE, New Delhi | Affiliated to Anna University)'}
                                        </div>
                                    </div>
                                </div>

                                <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1.08fr) minmax(0, 0.92fr)', gap: '18px', fontSize: '11.5px', fontWeight: 'bold', color: '#000000' }}>
                                    <div style={{ display: 'flex', flexDirection: 'column', gap: '9px', minWidth: 0 }}>
                                        <div style={{ display: 'flex', alignItems: 'center', gap: '6px', minWidth: 0, height: '24px' }}>
                                            <span style={{ whiteSpace: 'nowrap', flexShrink: 0, width: '108px' }}>REGISTER No. :</span>
                                            <div style={{ display: 'flex', gap: '2px', flex: 1, minWidth: 0, justifyContent: 'flex-end', overflow: 'hidden' }}>
                                                {[...Array(rollCount)].map((_, i) => (
                                                    <div key={i} style={{ flex: '0 1 16px', minWidth: '10px', maxWidth: '16px', height: '22px', border: '1px solid #000000', boxSizing: 'border-box' }} />
                                                ))}
                                            </div>
                                        </div>
                                        {['ACADEMIC YEAR :', 'EXAM TYPE :', 'DEPARTMENT :', 'DATE :'].map(label => (
                                            <div key={label} style={{ display: 'flex', alignItems: 'center', gap: '6px', minWidth: 0, height: '24px' }}>
                                                <span style={{ whiteSpace: 'nowrap', flexShrink: 0, width: '108px' }}>{label}</span>
                                                <div style={{ flex: 1, minWidth: 0, height: '22px', border: '1px solid #000000', boxSizing: 'border-box' }} />
                                            </div>
                                        ))}
                                    </div>

                                    <div style={{ display: 'flex', flexDirection: 'column', gap: '9px', minWidth: 0 }}>
                                        <div style={{ display: 'flex', alignItems: 'center', gap: '6px', minWidth: 0, height: '24px' }}>
                                            <span style={{ whiteSpace: 'nowrap', flexShrink: 0 }}>QUESTION PAPER CODE :</span>
                                            <div style={{ display: 'flex', gap: '2px', flex: 1, minWidth: 0, justifyContent: 'flex-end', overflow: 'hidden' }}>
                                                {[...Array(qpCount)].map((_, i) => (
                                                    <div key={i} style={{ flex: '0 1 18px', minWidth: '12px', maxWidth: '18px', height: '22px', border: '1px solid #000000', boxSizing: 'border-box' }} />
                                                ))}
                                            </div>
                                        </div>
                                        {['YEAR / SEM :', 'MAX MARKS :', 'DURATION :'].map(label => (
                                            <div key={label} style={{ display: 'flex', alignItems: 'center', gap: '6px', minWidth: 0, height: '24px' }}>
                                                <span style={{ whiteSpace: 'nowrap', flexShrink: 0, width: '102px' }}>{label}</span>
                                                <div style={{ flex: 1, minWidth: 0, height: '22px', border: '1px solid #000000', boxSizing: 'border-box' }} />
                                            </div>
                                        ))}
                                    </div>
                                </div>

                                <div style={{ marginTop: '12px', borderTop: '1px solid #000000', paddingTop: '9px', display: 'flex', alignItems: 'center', gap: '8px', fontSize: '11.5px', fontWeight: 'bold', minWidth: 0 }}>
                                    <span style={{ whiteSpace: 'nowrap', flexShrink: 0 }}>SUBJECT CODE &amp; NAME :</span>
                                    <div style={{ flex: 1, minWidth: 0, height: '22px', border: '1px solid #000000', boxSizing: 'border-box' }} />
                                </div>
                            </div>
                        </div>
                    </div>
                </section>
            </div>

            <StickySaveBar
                visible={isDirty}
                message="Unsaved exam header changes"
                saving={isSaving}
                onSave={handleSave}
                onDiscard={handleDiscard}
            />

            <style>{`
                @media (max-width: 1024px) {
                    .nx-hc-desk-grid { grid-template-columns: 1fr !important; }
                }
            `}</style>
        </div>
    );
};

export default HeaderConfig;
