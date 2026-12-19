import React, { useEffect, useState } from 'react';

/**
 * React Bits-style CountUp for dashboard figures (zero dependencies).
 * Respects prefers-reduced-motion.
 */
const CountUp = ({ to = 0, duration = 650, className = '', style = {} }) => {
  const target = Number(to) || 0;
  const [value, setValue] = useState(() => {
    if (typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) {
      return target;
    }
    return 0;
  });

  useEffect(() => {
    const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
    if (reduced || target === 0) {
      setValue(target);
      return;
    }
    let rafId = null;
    const startTime = performance.now();

    const tick = (now) => {
      const progress = Math.min(1, (now - startTime) / duration);
      const eased = 1 - Math.pow(1 - progress, 3);
      setValue(Math.round(eased * target));
      if (progress < 1) {
        rafId = requestAnimationFrame(tick);
      }
    };

    rafId = requestAnimationFrame(tick);
    return () => {
      if (rafId) cancelAnimationFrame(rafId);
    };
  }, [target, duration]);

  return (
    <span className={className} style={style}>
      {value}
    </span>
  );
};

export default CountUp;
