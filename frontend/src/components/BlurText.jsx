import React from 'react';
import './BlurText.css';

/**
 * React Bits-style BlurText heading (JS + CSS, plays once on mount).
 * Respects prefers-reduced-motion via BlurText.css.
 */
const BlurText = ({ text = '', delay = 55, className = '', style = {} }) => {
  const words = String(text).split(/\s+/).filter(Boolean);
  return (
    <span className={`nx-blur-text ${className}`} style={style}>
      {words.map((word, idx) => (
        <span
          key={`${word}-${idx}`}
          className="nx-blur-word"
          style={{ animationDelay: `${idx * delay}ms` }}
        >
          {word}
        </span>
      ))}
    </span>
  );
};

export default BlurText;
