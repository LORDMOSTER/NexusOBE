import React from 'react';

/**
 * Geometric folded "N" logo mark: two solid uprights and a diagonal ribbon.
 * No dots, no background tile. Coloured with var(--primary) by default.
 */
const NexusLogo = ({ size = 32, color = 'var(--primary)', className = '', style = {} }) => (
  <svg
    width={size}
    height={size}
    viewBox="0 0 40 40"
    fill="none"
    xmlns="http://www.w3.org/2000/svg"
    className={className}
    style={{ display: 'block', flexShrink: 0, ...style }}
    aria-label="Nexus OBE"
  >
    {/* Left upright */}
    <rect x="6" y="6" width="7.5" height="28" rx="1.5" fill={color} />
    {/* Right upright (slightly shaded via opacity for folded depth) */}
    <rect x="26.5" y="6" width="7.5" height="28" rx="1.5" fill={color} fillOpacity="0.82" />
    {/* Diagonal fold connecting top-left to bottom-right */}
    <polygon points="6,6 13.5,6 34,34 26.5,34" fill={color} />
  </svg>
);

export default NexusLogo;
