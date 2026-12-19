import React, { useEffect, useRef } from 'react';
import './DotGrid.css';

/**
 * Subtle React Bits-style DotGrid background (JS + CSS, zero dependencies).
 * - Uses warm blush theme colours.
 * - Respects prefers-reduced-motion (draws one static frame).
 * - Pauses requestAnimationFrame when the tab is hidden.
 */
const DotGrid = ({
  dotSize = 2.2,
  gap = 28,
  baseColor,
  activeColor,
  className = '',
}) => {
  const containerRef = useRef(null);
  const canvasRef = useRef(null);

  useEffect(() => {
    const container = containerRef.current;
    const canvas = canvasRef.current;
    if (!container || !canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const reducedMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
    let rafId = null;
    let running = true;
    let width = 0;
    let height = 0;

    const resize = () => {
      const rect = container.getBoundingClientRect();
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      width = Math.max(1, Math.floor(rect.width));
      height = Math.max(1, Math.floor(rect.height));
      canvas.width = width * dpr;
      canvas.height = height * dpr;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    };

    const cs = getComputedStyle(document.documentElement);
    const resolvedBase = baseColor || cs.getPropertyValue('--border').trim() || '#DCE2EC';
    const resolvedActive = activeColor || cs.getPropertyValue('--primary').trim() || '#1D4ED8';

    const draw = (time) => {
      ctx.clearRect(0, 0, width, height);
      const t = time * 0.0006;
      const cols = Math.ceil(width / gap) + 1;
      const rows = Math.ceil(height / gap) + 1;

      for (let r = 0; r < rows; r++) {
        for (let c = 0; c < cols; c++) {
          const x = c * gap + gap * 0.5;
          const y = r * gap + gap * 0.5;
          const wave = reducedMotion ? 0 : (Math.sin(t + c * 0.45 + r * 0.35) + 1) * 0.5;
          ctx.beginPath();
          ctx.arc(x, y, dotSize + wave * 0.7, 0, Math.PI * 2);
          if (wave > 0.72) {
            ctx.fillStyle = resolvedActive;
            ctx.globalAlpha = 0.14 + (wave - 0.72) * 0.36;
          } else {
            ctx.fillStyle = resolvedBase;
            ctx.globalAlpha = 0.75;
          }
          ctx.fill();
        }
      }
      ctx.globalAlpha = 1;
    };

    const loop = (now) => {
      if (!running || document.hidden) {
        rafId = null;
        return;
      }
      draw(now);
      rafId = requestAnimationFrame(loop);
    };

    const start = () => {
      if (reducedMotion) {
        draw(0);
        return;
      }
      if (!rafId && running && !document.hidden) {
        rafId = requestAnimationFrame(loop);
      }
    };

    const stop = () => {
      if (rafId) {
        cancelAnimationFrame(rafId);
        rafId = null;
      }
    };

    const onVisibility = () => {
      if (document.hidden) stop();
      else start();
    };

    resize();
    start();

    const ro = new ResizeObserver(() => {
      resize();
      if (reducedMotion || document.hidden) draw(0);
    });
    ro.observe(container);
    document.addEventListener('visibilitychange', onVisibility);

    return () => {
      running = false;
      stop();
      ro.disconnect();
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [dotSize, gap, baseColor, activeColor]);

  return (
    <div ref={containerRef} className={`nx-dot-grid ${className}`} aria-hidden="true">
      <canvas ref={canvasRef} />
    </div>
  );
};

export default DotGrid;
