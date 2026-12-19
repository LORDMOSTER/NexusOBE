import React, { useRef } from 'react';
import './SpotlightCard.css';

/**
 * React Bits-style SpotlightCard with a faint warm blush glow.
 * Respects prefers-reduced-motion via SpotlightCard.css.
 */
const SpotlightCard = ({ children, className = 'card', style = {}, ...rest }) => {
  const ref = useRef(null);

  const handleMove = (e) => {
    const el = ref.current;
    if (!el) return;
    const rect = el.getBoundingClientRect();
    el.style.setProperty('--spot-x', `${e.clientX - rect.left}px`);
    el.style.setProperty('--spot-y', `${e.clientY - rect.top}px`);
    el.style.setProperty('--spot-opacity', '1');
  };

  const handleLeave = () => {
    const el = ref.current;
    if (!el) return;
    el.style.setProperty('--spot-opacity', '0');
  };

  return (
    <div
      ref={ref}
      className={`nx-spotlight-card ${className}`}
      style={style}
      onMouseMove={handleMove}
      onMouseLeave={handleLeave}
      {...rest}
    >
      {children}
    </div>
  );
};

export default SpotlightCard;
