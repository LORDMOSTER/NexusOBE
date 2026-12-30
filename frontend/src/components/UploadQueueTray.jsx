import React, { useState, useEffect, useRef } from 'react';
import { useToast } from './Notifications';
import StructureCheckModal from './StructureCheckModal';
import CropReviewModal from './CropReviewModal';
import {
  subscribeUploadStore,
  setUploadStoreUser,
  getAllJobs,
  getActiveConfirmJob,
  getUploadAreaCourseId,
  refreshArchiveJobs,
  openStructureCheckModal,
  closeStructureCheckModal,
  cancelArchiveJob,
  retryArchiveJob,
  dismissArchiveJob,
  clearFinishedArchiveJobs,
} from '../utils/historicalUploadStore';

const API_BASE = 'http://localhost:8080/api/historical-exams';

const STATUS_STYLE = {
  QUEUED:                { bg: '#E8EDF7', color: '#142766', label: 'Queued' },
  ANALYZING:             { bg: '#E3ECFD', color: '#1D4ED8', label: 'Analyzing' },
  AWAITING_CONFIRMATION: { bg: '#FFF0C2', color: '#6A4600', label: 'Confirm' },
  PROCESSING:            { bg: '#E3ECFD', color: '#1D4ED8', label: 'Processing' },
  NEEDS_REVIEW:          { bg: '#FFF0C2', color: '#6A4600', label: 'Ready' },
  DONE:                  { bg: '#EDF5EE', color: '#2F6B35', label: 'Done' },
  FAILED:                { bg: '#FDECEB', color: '#B42318', label: 'Failed' },
  CANCELLED:             { bg: '#F1F5F9', color: '#526079', label: 'Stopped' },
};

const UploadQueueTray = ({ currentUser }) => {
  const toast = useToast();
  const [, setTick] = useState(0);
  const [open, setOpen] = useState(false);
  const [reviewContext, setReviewContext] = useState(null); // { exam, course }
  const trayRef = useRef(null);

  useEffect(() => {
    setUploadStoreUser(currentUser);
    const unsub = subscribeUploadStore(() => setTick(t => t + 1));
    refreshArchiveJobs(currentUser);
    return unsub;
  }, [currentUser]);

  const allJobs = getAllJobs();
  const uploadAreaCourseId = getUploadAreaCourseId();
  // Only show the floating indicator when away from that upload's own Historical Papers area
  const jobs = uploadAreaCourseId
    ? allJobs.filter(j => j.courseId !== uploadAreaCourseId)
    : allJobs;
  const confirmJob = getActiveConfirmJob();

  // Keep popover closed when nothing is shown or while inside the upload area
  useEffect(() => {
    if (jobs.length === 0 && open) {
      setOpen(false);
    }
  }, [jobs.length, open]);

  // Close popover when clicking outside
  useEffect(() => {
    if (!open) return undefined;
    const onOutside = (e) => {
      if (trayRef.current && !trayRef.current.contains(e.target)) {
        setOpen(false);
      }
    };
    const onKey = (e) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('mousedown', onOutside);
    window.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onOutside);
      window.removeEventListener('keydown', onKey);
    };
  }, [open]);

  const handleOpenReview = async (job) => {
    if (!job.examId) {
      toast('Exam paper record is not ready yet.', 'warning');
      return;
    }
    try {
      const [exRes, cRes] = await Promise.all([
        fetch(`${API_BASE}/${job.examId}`),
        fetch(`http://localhost:8080/api/courses/${encodeURIComponent(job.courseId)}`),
      ]);
      if (!exRes.ok) {
        toast('Could not load parsed historical exam (it may have been deleted).', 'error');
        return;
      }
      const exam = await exRes.json();
      const course = cRes.ok ? await cRes.json() : { courseId: job.courseId, courseName: job.courseId };
      setOpen(false);
      setReviewContext({ exam, course, jobId: job.id });
    } catch {
      toast('Network error opening crop review.', 'error');
    }
  };

  if (jobs.length === 0 && !confirmJob && !reviewContext) {
    return null;
  }

  const activeJobs = jobs.filter(j => ['QUEUED', 'ANALYZING', 'PROCESSING'].includes(j.status));
  const awaitingJobs = jobs.filter(j => j.status === 'AWAITING_CONFIRMATION');
  const readyJobs = jobs.filter(j => j.status === 'DONE' || j.status === 'NEEDS_REVIEW');
  const failedJobs = jobs.filter(j => j.status === 'FAILED');
  const clearableCount = jobs.filter(j => !['QUEUED', 'ANALYZING', 'PROCESSING', 'AWAITING_CONFIRMATION'].includes(j.status)).length;

  const avgPercent = activeJobs.length > 0
    ? Math.round(activeJobs.reduce((acc, j) => acc + Math.max(0, Math.min(100, j.progressPercent ?? 0)), 0) / activeJobs.length)
    : (readyJobs.length > 0 ? 100 : 0);

  const ringRadius = 22;
  const ringCircumference = 2 * Math.PI * ringRadius;
  const ringOffset = ringCircumference * (1 - avgPercent / 100);

  const accentColor = activeJobs.length > 0
    ? '#1D4ED8'
    : (awaitingJobs.length > 0
      ? '#92600A'
      : (failedJobs.length > 0 && readyJobs.length === 0 ? '#B42318' : '#2F6B35'));

  const badgeCount = activeJobs.length + awaitingJobs.length > 0
    ? activeJobs.length + awaitingJobs.length
    : jobs.length;

  const statusTooltip = activeJobs.length > 0
    ? `Uploading ${activeJobs.length} paper(s) (${avgPercent}%) — click to view`
    : (awaitingJobs.length > 0
      ? `${awaitingJobs.length} paper(s) need structure confirmation`
      : `${jobs.length} queued paper update(s) — click to view`);

  return (
    <>
      {jobs.length > 0 && (
        <div
          ref={trayRef}
          style={{
            position: 'fixed',
            right: '24px',
            bottom: '24px',
            zIndex: 9400,
          }}
        >
          {/* Click-to-open Popover Card */}
          {open && (
            <div
              style={{
                position: 'absolute',
                right: 0,
                bottom: '64px',
                width: '340px',
                maxWidth: 'calc(100vw - 32px)',
                background: '#FFFFFF',
                borderRadius: '16px',
                border: '1px solid #DCE2EC',
                boxShadow: '0 20px 44px -10px rgba(15, 23, 42, 0.2), 0 6px 16px -4px rgba(15, 23, 42, 0.08)',
                overflow: 'hidden',
              }}
            >
              <div
                style={{
                  padding: '11px 14px',
                  background: '#F4F6FA',
                  borderBottom: '1px solid #DCE2EC',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  gap: '8px',
                }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: '7px', fontSize: '12.5px', fontWeight: 700, color: '#0B1324' }}>
                  <span style={{
                    width: '8px',
                    height: '8px',
                    borderRadius: '50%',
                    background: accentColor,
                    display: 'inline-block',
                    flexShrink: 0,
                  }} />
                  <span>Upload Queue</span>
                  {activeJobs.length + awaitingJobs.length > 0 && (
                    <span style={{ background: '#E3ECFD', color: '#1D4ED8', border: '1px solid #C2D3FA', padding: '1px 7px', borderRadius: '999px', fontSize: '10.5px', fontWeight: 700 }}>
                      {activeJobs.length + awaitingJobs.length} active
                    </span>
                  )}
                  {readyJobs.length > 0 && (
                    <span style={{ background: '#EDF5EE', color: '#2F6B35', border: '1px solid #C6E2C8', padding: '1px 7px', borderRadius: '999px', fontSize: '10.5px', fontWeight: 700 }}>
                      {readyJobs.length} ready
                    </span>
                  )}
                </div>

                <div style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
                  {clearableCount > 0 && (
                    <button
                      type="button"
                      onClick={() => clearFinishedArchiveJobs(currentUser, toast)}
                      style={{
                        height: '24px',
                        padding: '0 8px',
                        borderRadius: '999px',
                        border: '1px solid #DCE2EC',
                        background: '#FFFFFF',
                        color: '#526079',
                        fontSize: '11px',
                        fontWeight: 600,
                        cursor: 'pointer',
                      }}
                      title="Clear finished items"
                    >
                      Clear
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => setOpen(false)}
                    aria-label="Close queue popover"
                    style={{
                      width: '24px',
                      height: '24px',
                      borderRadius: '999px',
                      border: '1px solid #DCE2EC',
                      background: '#FFFFFF',
                      color: '#526079',
                      fontSize: '12px',
                      fontWeight: 700,
                      cursor: 'pointer',
                      display: 'inline-flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                    }}
                  >
                    ✕
                  </button>
                </div>
              </div>

              <div style={{ maxHeight: '300px', overflowY: 'auto', display: 'flex', flexDirection: 'column' }}>
                {jobs.slice(0, 8).map((job) => {
                  const badge = STATUS_STYLE[job.status] || STATUS_STYLE.QUEUED;
                  const pct = Math.max(0, Math.min(100, job.progressPercent ?? 0));
                  const isRunning = ['QUEUED', 'ANALYZING', 'PROCESSING'].includes(job.status);
                  const isReady = job.status === 'DONE' || job.status === 'NEEDS_REVIEW';
                  const isAwaiting = job.status === 'AWAITING_CONFIRMATION';
                  const canRetry = job.status === 'FAILED' || job.status === 'CANCELLED';

                  return (
                    <div
                      key={job.id}
                      style={{
                        padding: '10px 14px',
                        borderBottom: '1px solid #E8EDF7',
                        display: 'flex',
                        flexDirection: 'column',
                        gap: '5px',
                        fontSize: '12px',
                      }}
                    >
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px' }}>
                        <div style={{ fontWeight: 700, color: '#0B1324', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', flex: 1 }}>
                          {job.fileName}
                        </div>
                        <span style={{
                          fontSize: '10px',
                          fontWeight: 700,
                          padding: '2px 7px',
                          borderRadius: '999px',
                          background: badge.bg,
                          color: badge.color,
                          whiteSpace: 'nowrap',
                        }}>
                          {badge.label}
                        </span>
                      </div>

                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', fontSize: '11px', color: '#526079' }}>
                        <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', flex: 1 }}>
                          {job.courseId ? `${job.courseId} · ` : ''}{job.currentStep || badge.label}
                        </span>
                        <span style={{ fontFamily: "'JetBrains Mono', monospace", fontWeight: 700, color: accentColor }}>
                          {pct}%
                        </span>
                      </div>

                      <div style={{ width: '100%', height: '5px', borderRadius: '9999px', background: '#DCE2EC', overflow: 'hidden' }}>
                        <div style={{
                          width: `${pct}%`,
                          height: '100%',
                          borderRadius: '9999px',
                          background: job.status === 'FAILED' ? '#B42318' : (isReady ? '#2F6B35' : '#1D4ED8'),
                          transition: 'width 260ms ease',
                        }} />
                      </div>

                      {job.errorMessage && job.status === 'FAILED' && (
                        <div style={{ fontSize: '11px', color: '#B42318', fontWeight: 500 }}>
                          {job.errorMessage}
                        </div>
                      )}

                      <div style={{ display: 'flex', gap: '6px', justifyContent: 'flex-end', alignItems: 'center', marginTop: '2px' }}>
                        {isAwaiting && (
                          <button
                            type="button"
                            onClick={() => {
                              setOpen(false);
                              openStructureCheckModal(job.id);
                            }}
                            className="btn btn-primary btn-sm"
                            style={{ fontSize: '11px', padding: '3px 9px' }}
                          >
                            Check Structure
                          </button>
                        )}
                        {(isRunning || isAwaiting) && (
                          <button
                            type="button"
                            onClick={() => cancelArchiveJob(job.id, currentUser, toast)}
                            style={{
                              display: 'inline-flex',
                              alignItems: 'center',
                              gap: '4px',
                              fontSize: '11px',
                              fontWeight: 700,
                              padding: '3px 9px',
                              borderRadius: '9999px',
                              border: '1px solid #F5C2BE',
                              background: '#FDECEB',
                              color: '#B42318',
                              cursor: 'pointer',
                            }}
                          >
                            <span style={{ width: 6, height: 6, borderRadius: 1.5, background: '#B42318', display: 'inline-block' }} />
                            Stop
                          </button>
                        )}
                        {canRetry && (
                          <button
                            type="button"
                            onClick={() => retryArchiveJob(job.id, currentUser, toast)}
                            className="btn btn-primary btn-sm"
                            style={{ fontSize: '11px', padding: '3px 9px' }}
                          >
                            Retry
                          </button>
                        )}
                        {isReady && job.examId && (
                          <button
                            type="button"
                            onClick={() => handleOpenReview(job)}
                            className="btn btn-primary btn-sm"
                            style={{ fontSize: '11px', padding: '3px 10px' }}
                          >
                            Review
                          </button>
                        )}
                        {!isRunning && !isAwaiting && (
                          <button
                            type="button"
                            onClick={() => dismissArchiveJob(job.id, currentUser)}
                            style={{ background: 'none', border: 'none', color: '#526079', fontWeight: 700, cursor: 'pointer', padding: '2px 5px' }}
                            title="Dismiss from tray"
                          >
                            ✕
                          </button>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {/* Compact Round Floating Trigger */}
          <button
            type="button"
            onClick={() => setOpen(o => !o)}
            title={statusTooltip}
            aria-label={statusTooltip}
            aria-expanded={open}
            style={{
              position: 'relative',
              width: '52px',
              height: '52px',
              borderRadius: '50%',
              background: '#FFFFFF',
              border: '1px solid #DCE2EC',
              boxShadow: open
                ? '0 10px 28px rgba(29, 78, 216, 0.28), 0 0 0 3px rgba(29, 78, 216, 0.16)'
                : '0 10px 26px -4px rgba(15, 23, 42, 0.2), 0 4px 10px -2px rgba(15, 23, 42, 0.08)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              cursor: 'pointer',
              padding: 0,
              transition: 'transform 160ms ease, box-shadow 160ms ease',
            }}
          >
            {/* Circular Progress Ring */}
            <svg
              width="52"
              height="52"
              viewBox="0 0 52 52"
              style={{ position: 'absolute', inset: 0, transform: 'rotate(-90deg)', pointerEvents: 'none' }}
            >
              <circle
                cx="26"
                cy="26"
                r={ringRadius}
                fill="none"
                stroke="#E8EDF7"
                strokeWidth="3"
              />
              {activeJobs.length > 0 && (
                <circle
                  cx="26"
                  cy="26"
                  r={ringRadius}
                  fill="none"
                  stroke="#1D4ED8"
                  strokeWidth="3"
                  strokeLinecap="round"
                  strokeDasharray={ringCircumference}
                  strokeDashoffset={ringOffset}
                  style={{ transition: 'stroke-dashoffset 260ms ease' }}
                />
              )}
            </svg>

            {/* Inner Icon */}
            {activeJobs.length > 0 ? (
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke={accentColor} strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
                <polyline points="17 8 12 3 7 8" />
                <line x1="12" y1="3" x2="12" y2="15" />
              </svg>
            ) : awaitingJobs.length > 0 ? (
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke={accentColor} strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
                <polyline points="14 2 14 8 20 8" />
                <path d="M9 15l2 2 4-4" />
              </svg>
            ) : failedJobs.length > 0 && readyJobs.length === 0 ? (
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#B42318" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
                <circle cx="12" cy="12" r="10" />
                <line x1="12" y1="8" x2="12" y2="12" />
                <line x1="12" y1="16" x2="12.01" y2="16" />
              </svg>
            ) : (
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#2F6B35" strokeWidth="2.3" strokeLinecap="round" strokeLinejoin="round">
                <polyline points="20 6 9 17 4 12" />
              </svg>
            )}

            {/* Count Pill */}
            <span
              style={{
                position: 'absolute',
                top: '-4px',
                right: '-4px',
                minWidth: '19px',
                height: '19px',
                padding: '0 5px',
                borderRadius: '999px',
                background: accentColor,
                color: '#FFFFFF',
                fontSize: '10.5px',
                fontWeight: 700,
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
                border: '2px solid #FFFFFF',
                boxShadow: '0 2px 6px rgba(15, 23, 42, 0.18)',
              }}
            >
              {badgeCount}
            </span>
          </button>
        </div>
      )}

      {confirmJob && (
        <StructureCheckModal
          job={confirmJob}
          currentUser={currentUser}
          onClose={closeStructureCheckModal}
        />
      )}

      {reviewContext && (
        <CropReviewModal
          exam={reviewContext.exam}
          course={reviewContext.course}
          onClose={() => setReviewContext(null)}
          onSaved={async () => {
            try {
              const res = await fetch(`${API_BASE}/${reviewContext.exam.id}`);
              if (res.ok) {
                const updated = await res.json();
                setReviewContext(prev => (prev ? { ...prev, exam: updated } : null));
              }
            } catch { /* ignore */ }
            await refreshArchiveJobs(currentUser);
          }}
        />
      )}
    </>
  );
};

export default UploadQueueTray;
