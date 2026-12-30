import React, { useState, useEffect } from 'react';
import { useToast } from './Notifications';
import {
  confirmJobStructure,
  skipJobConfirmation,
  cancelArchiveJob,
} from '../utils/historicalUploadStore';

const parseProposal = (raw) => {
  if (!raw) return { courseCodeGuess: '', examTypeGuess: '', summaryHeadline: '', sections: [] };
  if (typeof raw === 'object') return raw;
  try {
    const p = JSON.parse(raw);
    return {
      courseCodeGuess: p.courseCodeGuess || '',
      examTypeGuess: p.examTypeGuess || '',
      summaryHeadline: p.summaryHeadline || '',
      sections: Array.isArray(p.sections) ? p.sections : [],
    };
  } catch {
    return { courseCodeGuess: '', examTypeGuess: '', summaryHeadline: '', sections: [] };
  }
};

const StructureCheckModal = ({ job, currentUser, onClose }) => {
  const toast = useToast();
  const [courseCodeGuess, setCourseCodeGuess] = useState('');
  const [examTypeGuess, setExamTypeGuess] = useState('');
  const [headline, setHeadline] = useState('');
  const [sections, setSections] = useState([]);
  const [validationError, setValidationError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    const p = parseProposal(job?.structureProposal);
    setCourseCodeGuess(p.courseCodeGuess || job?.courseId || '');
    setExamTypeGuess(p.examTypeGuess || 'END_SEM');
    setHeadline(p.summaryHeadline || '');
    setSections(
      p.sections.length > 0
        ? p.sections.map(s => ({
            name: s.name || 'A',
            expectedCount: s.expectedCount ?? '',
            marksEach: s.marksEach ?? '',
            hasAlternatives: Boolean(s.hasAlternatives),
          }))
        : [{ name: 'MAIN', expectedCount: '', marksEach: '', hasAlternatives: false }]
    );
    setValidationError('');
  }, [job]);

  useEffect(() => {
    const onKey = (e) => {
      if (e.key === 'Escape') onClose?.();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  if (!job) return null;

  const updateRow = (idx, field, val) => {
    setValidationError('');
    setSections(prev => prev.map((row, i) => (i === idx ? { ...row, [field]: val } : row)));
  };

  const addSection = () => {
    const nextLetter = sections.some(s => s.name === 'A')
      ? (sections.some(s => s.name === 'B') ? 'C' : 'B')
      : 'A';
    setSections(prev => [
      ...prev,
      { name: nextLetter, expectedCount: '', marksEach: '', hasAlternatives: nextLetter !== 'A' },
    ]);
  };

  const removeRow = (idx) => {
    if (sections.length <= 1) return;
    setSections(prev => prev.filter((_, i) => i !== idx));
  };

  const handleConfirm = async () => {
    if (sections.length === 0) {
      setValidationError('Add at least one section before cropping.');
      return;
    }
    const cleanSections = [];
    for (const s of sections) {
      const name = (s.name || '').trim().toUpperCase();
      const count = Number(s.expectedCount);
      const marks = Number(s.marksEach);
      if (!name) {
        setValidationError('Each section needs a name (e.g. A, B, C, or MAIN).');
        return;
      }
      if (!Number.isInteger(count) || count <= 0) {
        setValidationError(`Number of questions in "${name}" must be a positive integer.`);
        return;
      }
      if (!Number.isInteger(marks) || marks <= 0) {
        setValidationError(`Marks each in "${name}" must be a positive integer.`);
        return;
      }
      cleanSections.push({
        name,
        expectedCount: count,
        marksEach: marks,
        totalMarks: count * marks,
        hasAlternatives: Boolean(s.hasAlternatives),
      });
    }

    setSubmitting(true);
    await confirmJobStructure(
      job.id,
      {
        courseCodeGuess: courseCodeGuess.trim() || job.courseId,
        examTypeGuess: examTypeGuess.trim() || 'END_SEM',
        summaryHeadline: headline,
        sections: cleanSections,
      },
      currentUser,
      toast
    );
    setSubmitting(false);
  };

  const handleSkip = async () => {
    setSubmitting(true);
    await skipJobConfirmation(job.id, currentUser, toast);
    setSubmitting(false);
  };

  // Compute live headline summary from current row 1 when not edited
  const firstSec = sections[0];
  const liveHeadline = firstSec && Number(firstSec.expectedCount) > 0 && Number(firstSec.marksEach) > 0
    ? `I found ${firstSec.expectedCount} questions in ${firstSec.name === 'MAIN' ? 'this paper' : `Part ${firstSec.name}`} (${firstSec.marksEach} marks each). Is that right?`
    : (headline || 'Check the paper structure below before high-DPI cropping starts.');

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 9997,
        background: 'rgba(11, 19, 36, 0.55)',
        backdropFilter: 'blur(4px)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: '20px',
      }}
    >
      <div
        style={{
          background: '#FFFFFF',
          borderRadius: '18px',
          width: '100%',
          maxWidth: '720px',
          border: '1px solid #DCE2EC',
          boxShadow: '0 24px 48px rgba(11, 19, 36, 0.24)',
          overflow: 'hidden',
          display: 'flex',
          flexDirection: 'column',
        }}
      >
        {/* Header */}
        <div style={{
          padding: '16px 22px',
          background: '#F4F6FA',
          borderBottom: '1px solid #DCE2EC',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          gap: '12px',
        }}>
          <div>
            <div style={{ fontSize: '11px', fontWeight: 700, color: '#1D4ED8', textTransform: 'uppercase', letterSpacing: '0.06em' }}>
              Pre-Crop Structure Verification
            </div>
            <h2 style={{ margin: '2px 0 0 0', fontSize: '17px', fontWeight: 700, color: '#0B1324' }}>
              Check the paper structure — {job.fileName}
            </h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="btn btn-secondary btn-sm"
            style={{ fontSize: '14px', padding: '5px 11px', fontWeight: 700 }}
            aria-label="Close structure check"
          >
            ✕
          </button>
        </div>

        {/* Body */}
        <div style={{ padding: '20px 22px', display: 'flex', flexDirection: 'column', gap: '14px' }}>
          <div style={{
            padding: '10px 14px',
            borderRadius: '10px',
            background: '#E8EDF7',
            border: '1px solid #C2D3FA',
            color: '#142766',
            fontSize: '13.5px',
            fontWeight: 600,
          }}>
            {liveHeadline}
          </div>

          <div style={{ display: 'flex', gap: '12px', flexWrap: 'wrap', fontSize: '12px', color: '#526079' }}>
            <span>Detected Course: <strong style={{ color: '#0B1324' }}>{courseCodeGuess || job.courseId}</strong></span>
            <span>•</span>
            <span>Exam Type: <strong style={{ color: '#0B1324' }}>{examTypeGuess}</strong></span>
            <span>•</span>
            <span>Pages: <strong style={{ color: '#0B1324' }}>{job.pagesTotal || 1}</strong></span>
          </div>

          <div style={{ overflowX: 'auto' }}>
            <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '13px' }}>
              <thead>
                <tr style={{ background: '#F4F6FA', borderBottom: '1px solid #DCE2EC', textAlign: 'left' }}>
                  <th style={{ padding: '8px 10px' }}>Section name</th>
                  <th style={{ padding: '8px 10px' }}>No. of questions</th>
                  <th style={{ padding: '8px 10px' }}>Marks each</th>
                  <th style={{ padding: '8px 10px', textAlign: 'center' }}>Total</th>
                  <th style={{ padding: '8px 10px', textAlign: 'center' }}>Has Or-choices</th>
                  <th style={{ padding: '8px 10px' }}></th>
                </tr>
              </thead>
              <tbody>
                {sections.map((row, idx) => {
                  const cnt = Number(row.expectedCount);
                  const mk = Number(row.marksEach);
                  const tot = (Number.isInteger(cnt) && cnt > 0 && Number.isInteger(mk) && mk > 0) ? cnt * mk : '—';
                  return (
                    <tr key={idx} style={{ borderBottom: '1px solid #E8EDF7' }}>
                      <td style={{ padding: '8px 10px' }}>
                        <input
                          type="text"
                          value={row.name}
                          onChange={e => updateRow(idx, 'name', e.target.value)}
                          style={{ width: '90px', padding: '6px 8px', borderRadius: '6px', border: '1px solid #C9D2E4', fontSize: '13px', fontWeight: 600 }}
                        />
                      </td>
                      <td style={{ padding: '8px 10px' }}>
                        <input
                          type="number"
                          min="1"
                          step="1"
                          value={row.expectedCount}
                          onChange={e => updateRow(idx, 'expectedCount', e.target.value === '' ? '' : parseInt(e.target.value, 10))}
                          style={{ width: '85px', padding: '6px 8px', borderRadius: '6px', border: '1px solid #C9D2E4', fontSize: '13px' }}
                        />
                      </td>
                      <td style={{ padding: '8px 10px' }}>
                        <input
                          type="number"
                          min="1"
                          step="1"
                          value={row.marksEach}
                          onChange={e => updateRow(idx, 'marksEach', e.target.value === '' ? '' : parseInt(e.target.value, 10))}
                          style={{ width: '85px', padding: '6px 8px', borderRadius: '6px', border: '1px solid #C9D2E4', fontSize: '13px' }}
                        />
                      </td>
                      <td style={{ padding: '8px 10px', textAlign: 'center', fontWeight: 700, fontFamily: "'JetBrains Mono', monospace", color: '#1D4ED8' }}>
                        {tot}
                      </td>
                      <td style={{ padding: '8px 10px', textAlign: 'center' }}>
                        <input
                          type="checkbox"
                          checked={Boolean(row.hasAlternatives)}
                          onChange={e => updateRow(idx, 'hasAlternatives', e.target.checked)}
                          style={{ width: '16px', height: '16px', cursor: 'pointer' }}
                        />
                      </td>
                      <td style={{ padding: '8px 10px', textAlign: 'right' }}>
                        {sections.length > 1 && (
                          <button
                            type="button"
                            onClick={() => removeRow(idx)}
                            style={{ background: 'none', border: 'none', color: '#B42318', fontWeight: 700, cursor: 'pointer' }}
                            title="Remove section"
                          >
                            ✕
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <button
              type="button"
              onClick={addSection}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '12px', padding: '5px 10px' }}
            >
              + Add Section
            </button>
            <div style={{ fontSize: '12px', fontWeight: 700, color: '#0B1324' }}>
              Paper Total:{' '}
              {sections.reduce((sum, s) => {
                const c = Number(s.expectedCount);
                const m = Number(s.marksEach);
                return sum + ((Number.isInteger(c) && c > 0 && Number.isInteger(m) && m > 0) ? c * m : 0);
              }, 0)} Marks
            </div>
          </div>

          {validationError && (
            <div style={{ padding: '8px 12px', borderRadius: '8px', background: '#FDECEB', border: '1px solid #F5C2BE', color: '#B42318', fontSize: '12.5px', fontWeight: 600 }}>
              {validationError}
            </div>
          )}
        </div>

        {/* Footer */}
        <div style={{
          padding: '14px 22px',
          background: '#F4F6FA',
          borderTop: '1px solid #DCE2EC',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          gap: '10px',
          flexWrap: 'wrap',
        }}>
          <button
            type="button"
            disabled={submitting}
            onClick={async () => {
              setSubmitting(true);
              await cancelArchiveJob(job.id, currentUser, toast);
              setSubmitting(false);
              onClose?.();
            }}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: '5px',
              padding: '7px 13px',
              borderRadius: '9999px',
              border: '1px solid #F5C2BE',
              background: '#FDECEB',
              color: '#B42318',
              fontSize: '12.5px',
              fontWeight: 700,
              cursor: 'pointer',
            }}
          >
            <span style={{ width: 8, height: 8, borderRadius: 2, background: '#B42318', display: 'inline-block' }} />
            Stop Upload
          </button>

          <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
            <button
              type="button"
              disabled={submitting}
              onClick={handleSkip}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '13px', padding: '8px 14px' }}
            >
              Use automatic detection
            </button>
            <button
              type="button"
              disabled={submitting}
              onClick={handleConfirm}
              className="btn btn-primary btn-sm"
              style={{ fontSize: '13px', padding: '8px 16px' }}
            >
              {submitting ? 'Starting…' : 'Looks right - start cropping'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

export default StructureCheckModal;
