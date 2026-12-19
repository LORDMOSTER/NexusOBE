import React, { useState, useEffect } from 'react';
import NexusLogo from './NexusLogo';
import TechText from './TechText';
import StrokeText from './StrokeText';

const WORDS = ['Intelligent', 'Effortless', 'Measurable'];
const TECH_INTRO_MS = 1950; // TechText introDelay (0.15s) + introDuration (1.8s)
const WORD_CYCLE_MS = 4000;
const FADE_OUT_MS = 260;

/**
 * Shared left brand panel for Login and Register (/signup).
 * Uses layered cobalt gradient, static 4% noise texture, white N logo,
 * TechText "Nexus OBE", tagline, and cycling StrokeText word.
 */
const AuthBrandPanel = () => {
  const [strokeReady, setStrokeReady] = useState(() =>
    typeof window !== 'undefined' && Boolean(window.matchMedia?.('(prefers-reduced-motion: reduce)').matches)
  );
  const [wordIndex, setWordIndex] = useState(0);
  const [fadingOut, setFadingOut] = useState(false);

  useEffect(() => {
    const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
    if (reduced) return undefined;

    let ready = false;
    let startTimer = null;
    let cycleTimer = null;
    let swapTimer = null;

    const clearCycle = () => {
      if (cycleTimer) { clearInterval(cycleTimer); cycleTimer = null; }
      if (swapTimer) { clearTimeout(swapTimer); swapTimer = null; }
    };

    const startCycle = () => {
      if (cycleTimer || document.hidden || !ready) return;
      cycleTimer = setInterval(() => {
        if (document.hidden) return;
        setFadingOut(true);
        swapTimer = setTimeout(() => {
          setWordIndex(prev => (prev + 1) % WORDS.length);
          setFadingOut(false);
        }, FADE_OUT_MS);
      }, WORD_CYCLE_MS);
    };

    const onVisibility = () => {
      if (document.hidden) clearCycle();
      else startCycle();
    };

    startTimer = setTimeout(() => {
      ready = true;
      setStrokeReady(true);
      startCycle();
    }, TECH_INTRO_MS);

    document.addEventListener('visibilitychange', onVisibility);

    return () => {
      if (startTimer) clearTimeout(startTimer);
      clearCycle();
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, []);

  const currentWord = WORDS[wordIndex];

  return (
    <section className="lg-left">
      <div className="lg-top-logo">
        <NexusLogo size={30} color="#FFFFFF" />
      </div>

      <div className="lg-center-stack">
        <div className="lg-tech-wrap">
          <TechText
            text="Nexus OBE"
            color="#FFFFFF"
            accentColor="#A9C5FF"
            fontWeight={700}
            fontSize={120}
            fontFamily="Inter, system-ui, sans-serif"
            reveal="letter"
            intro="assemble"
            introDuration={1.8}
            specks={8}
            labels={false}
            guides={false}
            lineStyle="dashed"
            draggable
            sweep
            clickKick
          />
        </div>

        <p className="lg-made-line">Outcome-Based Education made</p>

        <div className={`lg-stroke-slot ${fadingOut ? 'is-fading' : 'is-visible'}`}>
          {strokeReady && (
            <StrokeText
              key={currentWord}
              text={currentWord}
              strokeColor="#A9C5FF"
              fillColor="#FFFFFF"
              strokeWidth={1.4}
              fontSize={72}
              fontWeight={800}
              letterSpacing={-2}
              drawDuration={1.2}
              fillDelay={0.1}
              fillMode="wipe"
              wipeFrom="left"
              trigger="mount"
              hoverRedraw
            />
          )}
        </div>
      </div>
    </section>
  );
};

export default AuthBrandPanel;
