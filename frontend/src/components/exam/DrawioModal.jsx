import React, { useEffect, useRef, useState } from 'react';

const DRAWIO_CANDIDATES = [
  '/drawio/index.html',
  '/webapp/index.html',
];

/**
 * Offline draw.io modal using embed=1&proto=json protocol.
 * Probes /drawio/index.html and /webapp/index.html first so any missing static assets
 * render a clear, actionable message instead of a blank or broken Vite SPA iframe.
 */
const DrawioModal = ({
  open,
  title = 'Draw Diagram',
  initialXml = '',
  onSave,
  onClose,
}) => {
  const iframeRef = useRef(null);
  const pendingXmlRef = useRef(initialXml || '');
  const [embedUrl, setEmbedUrl] = useState('');
  const [probing, setProbing] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [ready, setReady] = useState(false);
  const [exporting, setExporting] = useState(false);

  useEffect(() => {
    pendingXmlRef.current = initialXml || '';
  }, [initialXml]);

  useEffect(() => {
    if (!open) {
      setReady(false);
      setExporting(false);
      return undefined;
    }
    let cancelled = false;
    setProbing(true);
    setLoadError('');
    setEmbedUrl('');
    setReady(false);

    (async () => {
      for (const path of DRAWIO_CANDIDATES) {
        try {
          const res = await fetch(path, { method: 'GET' });
          if (!res.ok) continue;
          const html = await res.text();
          // Verify this is the actual draw.io HTML, not Vite's React SPA fallback (<div id="root">)
          if (html.includes('geEditor') || html.includes('bootstrap.js') || html.includes('draw.io')) {
            if (!cancelled) {
              setEmbedUrl(`${path}?embed=1&proto=json&spin=1&libraries=1&noExitBtn=0`);
              setProbing(false);
            }
            return;
          }
        } catch {
          // Try next candidate
        }
      }
      if (!cancelled) {
        setProbing(false);
        setLoadError('Offline diagram editor files were not found under /drawio/index.html or /webapp/index.html.');
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [open]);

  useEffect(() => {
    if (!open) return undefined;

    const handleMessage = (event) => {
      if (event.origin !== window.location.origin) return;
      if (!event.data || typeof event.data !== 'string') return;
      let msg;
      try {
        msg = JSON.parse(event.data);
      } catch {
        return;
      }

      if (msg.event === 'init') {
        setReady(true);
        const win = iframeRef.current?.contentWindow;
        if (win) {
          win.postMessage(
            JSON.stringify({
              action: 'load',
              autosave: 0,
              xml: pendingXmlRef.current || '',
            }),
            window.location.origin
          );
        }
      } else if (msg.event === 'save') {
        if (msg.xml) pendingXmlRef.current = msg.xml;
        setExporting(true);
        const win = iframeRef.current?.contentWindow;
        if (win) {
          win.postMessage(
            JSON.stringify({
              action: 'export',
              format: 'png',
              xml: msg.xml || pendingXmlRef.current || '',
              spin: 'Exporting diagram...',
            }),
            window.location.origin
          );
        }
      } else if (msg.event === 'export') {
        setExporting(false);
        const xmlToSave = msg.xml || pendingXmlRef.current || '';
        const pngBase64 = msg.data || '';
        if (!pngBase64) {
          setLoadError('Diagram export returned an empty PNG image. Please try saving again.');
          return;
        }
        onSave?.({ xml: xmlToSave, pngBase64 });
      } else if (msg.event === 'exit') {
        onClose?.();
      }
    };

    const handleEsc = (e) => {
      if (e.key === 'Escape' && !exporting) onClose?.();
    };

    window.addEventListener('message', handleMessage);
    window.addEventListener('keydown', handleEsc);
    return () => {
      window.removeEventListener('message', handleMessage);
      window.removeEventListener('keydown', handleEsc);
    };
  }, [open, onSave, onClose, exporting]);

  if (!open) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={title}
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 620,
        background: 'rgba(11, 19, 36, 0.58)',
        backdropFilter: 'blur(4px)',
        display: 'flex',
        flexDirection: 'column',
        padding: '16px',
      }}
    >
      <div
        style={{
          flex: 1,
          minHeight: 0,
          background: '#FFFFFF',
          borderRadius: '16px',
          border: '1px solid #DCE2EC',
          boxShadow: '0 24px 64px rgba(11, 19, 36, 0.35)',
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
        }}
      >
        {/* Top Bar */}
        <div
          style={{
            padding: '10px 16px',
            background: '#F4F6FA',
            borderBottom: '1px solid #DCE2EC',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: '12px',
            flexWrap: 'wrap',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <span className="badge badge-blue" style={{ fontSize: '11px' }}>Offline Draw.io</span>
            <h3 style={{ margin: 0, fontSize: '15px', fontWeight: 700, color: '#0B1324' }}>{title}</h3>
            {exporting && (
              <span style={{ fontSize: '12px', fontWeight: 600, color: '#1D4ED8' }}>
                Saving PNG &amp; diagram XML…
              </span>
            )}
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <span style={{ fontSize: '12px', color: '#526079' }}>
              Draw your diagram, then click <strong>Save</strong> inside the editor to export &amp; attach.
            </span>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={onClose}
              disabled={exporting}
              aria-label="Close diagram editor"
            >
              Close
            </button>
          </div>
        </div>

        {/* Body */}
        <div style={{ flex: 1, minHeight: 0, position: 'relative', background: '#FFFFFF' }}>
          {probing && (
            <div style={{
              position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column',
              alignItems: 'center', justifyContent: 'center', gap: '8px', color: '#526079', fontSize: '14px',
            }}>
              <div>Loading offline diagram editor…</div>
            </div>
          )}

          {loadError && !probing && (
            <div style={{
              position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column',
              alignItems: 'center', justifyContent: 'center', gap: '12px', padding: '32px', textAlign: 'center',
            }}>
              <div style={{ fontSize: '16px', fontWeight: 700, color: '#B42318' }}>
                Could not open offline diagram editor
              </div>
              <div style={{ fontSize: '13.5px', color: '#526079', maxWidth: '480px', lineHeight: 1.5 }}>
                {loadError}
              </div>
              <button type="button" className="btn btn-primary btn-sm" onClick={onClose}>
                Return to Drawer
              </button>
            </div>
          )}

          {embedUrl && !loadError && (
            <>
              {!ready && (
                <div style={{
                  position: 'absolute', inset: 0, display: 'flex', alignItems: 'center',
                  justifyContent: 'center', background: 'rgba(255,255,255,0.86)', zIndex: 2,
                  fontSize: '13.5px', color: '#526079', fontWeight: 600,
                }}>
                  Initializing Draw.io canvas…
                </div>
              )}
              <iframe
                ref={iframeRef}
                src={embedUrl}
                title="Offline Draw.io Diagram Editor"
                style={{ width: '100%', height: '100%', border: 'none', display: 'block' }}
                onError={() => setLoadError('Failed to load the offline Draw.io iframe.')}
              />
            </>
          )}
        </div>
      </div>
    </div>
  );
};

export default DrawioModal;
