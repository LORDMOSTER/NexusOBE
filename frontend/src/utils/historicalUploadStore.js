/**
 * Module-level global store for Historical Archive Background Queue Jobs & Draft Selections.
 * Polls GET /api/historical-exams/jobs every 2 seconds ONLY while any job is active
 * (QUEUED, ANALYZING, PROCESSING) — no WebSockets or extra dependencies.
 */

const API_JOBS_BASE = 'http://localhost:8080/api/historical-exams/jobs';
const POLL_INTERVAL_MS = 2000;
const ACTIVE_STATUSES = new Set(['QUEUED', 'ANALYZING', 'PROCESSING']);
const LIVE_QUEUE_STATUSES = new Set(['QUEUED', 'ANALYZING', 'AWAITING_CONFIRMATION', 'PROCESSING']);

const drafts = new Map(); // courseId -> { selectedFiles: File[], examYear, examMonth, qpCode }
const listeners = new Set();

let jobsList = [];
let dismissedJobIds = new Set();
let sessionTrackedJobIds = new Set();
let autoOpenedConfirmIds = new Set();
let activeConfirmJobId = null;
let transferState = null; // { courseId, percent, fileCount } while XHR multipart bytes transfer
let activeUploadXhr = null;
let lastPaperRefreshAt = new Map(); // courseId -> timestamp when a job reached DONE/NEEDS_REVIEW
let pollTimer = null;
let cachedUser = null;
let activeUserKey = null;
let uploadAreaCourseId = null;

function userKeyOf(user) {
  if (!user || typeof user !== 'object') return null;
  return user.facultyId || user.email || user.role || null;
}

export const resetUploadStoreSession = () => {
  if (pollTimer) {
    clearTimeout(pollTimer);
    pollTimer = null;
  }
  if (activeUploadXhr) {
    try { activeUploadXhr.abort(); } catch { /* ignore */ }
    activeUploadXhr = null;
  }
  jobsList = [];
  dismissedJobIds = new Set();
  sessionTrackedJobIds = new Set();
  autoOpenedConfirmIds = new Set();
  activeConfirmJobId = null;
  transferState = null;
  cachedUser = null;
  activeUserKey = null;
  uploadAreaCourseId = null;
  emit();
};

export const setUploadAreaCourseId = (courseId) => {
  const normalized = courseId || null;
  if (uploadAreaCourseId !== normalized) {
    uploadAreaCourseId = normalized;
    emit();
  }
};

export const getUploadAreaCourseId = () => uploadAreaCourseId;

export const setUploadStoreUser = (currentUser) => {
  if (currentUser && typeof currentUser === 'object') {
    const nextKey = userKeyOf(currentUser);
    if (activeUserKey && nextKey && activeUserKey !== nextKey) {
      resetUploadStoreSession();
    }
    activeUserKey = nextKey;
    cachedUser = currentUser;
  }
};

function resolveUser(currentUser = null) {
  if (currentUser && typeof currentUser === 'object') {
    cachedUser = currentUser;
    return currentUser;
  }
  if (cachedUser) return cachedUser;
  try {
    return JSON.parse(localStorage.getItem('user') || 'null');
  } catch {
    return null;
  }
}

function getAuthHeaders(currentUser = null) {
  const u = resolveUser(currentUser);
  const headers = {};
  if (u?.facultyId) headers['X-Faculty-Id'] = u.facultyId;
  if (u?.role) headers['X-User-Role'] = u.role;
  return headers;
}

function getCreatedBy(currentUser = null) {
  const u = resolveUser(currentUser);
  return u?.facultyId || 'admin';
}

const emit = () => {
  listeners.forEach(fn => {
    try { fn(); } catch { /* ignore */ }
  });
};

export const subscribeUploadStore = (listener) => {
  listeners.add(listener);
  return () => listeners.delete(listener);
};

export const getDraftState = (courseId) => {
  if (!courseId) return { selectedFiles: [], examYear: '', examMonth: '', qpCode: '' };
  return drafts.get(courseId) || { selectedFiles: [], examYear: '', examMonth: '', qpCode: '' };
};

export const setDraftState = (courseId, patch) => {
  if (!courseId) return;
  const prev = getDraftState(courseId);
  drafts.set(courseId, { ...prev, ...patch });
  emit();
};

const isOrphanFinished = (job) => (
  (job.status === 'DONE' || job.status === 'NEEDS_REVIEW') && !job.examId
);

export const getAllJobs = () => jobsList.filter(j => (
  !dismissedJobIds.has(j.id)
  && !isOrphanFinished(j)
  && (LIVE_QUEUE_STATUSES.has(j.status) || sessionTrackedJobIds.has(j.id))
));

export const getCourseQueueJobs = (courseId) => {
  if (!courseId) return [];
  const list = getAllJobs().filter(j => j.courseId === courseId);
  // Show FIFO queue order (oldest id first) so #1, #2, #3 stay in upload order
  return [...list].sort((a, b) => (a.id || 0) - (b.id || 0));
};

export const getActiveConfirmJob = () => {
  if (!activeConfirmJobId) return null;
  return jobsList.find(j => j.id === activeConfirmJobId && j.status === 'AWAITING_CONFIRMATION') || null;
};

export const openStructureCheckModal = (jobId) => {
  activeConfirmJobId = jobId;
  emit();
};

export const closeStructureCheckModal = () => {
  if (activeConfirmJobId != null) {
    autoOpenedConfirmIds.add(activeConfirmJobId);
  }
  activeConfirmJobId = null;
  emit();
};

export const dismissArchiveJob = async (jobId, currentUser = null) => {
  dismissedJobIds.add(jobId);
  sessionTrackedJobIds.delete(jobId);
  jobsList = jobsList.filter(j => j.id !== jobId);
  emit();
  try {
    await fetch(`${API_JOBS_BASE}/${jobId}`, {
      method: 'DELETE',
      headers: getAuthHeaders(currentUser),
    });
  } catch { /* ignore network cleanup failures */ }
};

export const clearFinishedArchiveJobs = async (currentUser = null, toast = null) => {
  const user = resolveUser(currentUser);
  const finishedIds = new Set(
    jobsList.filter(j => !LIVE_QUEUE_STATUSES.has(j.status)).map(j => j.id)
  );
  for (const id of finishedIds) {
    dismissedJobIds.add(id);
    sessionTrackedJobIds.delete(id);
  }
  jobsList = jobsList.filter(j => LIVE_QUEUE_STATUSES.has(j.status));
  emit();
  try {
    const owner = encodeURIComponent(getCreatedBy(user));
    await fetch(`${API_JOBS_BASE}/finished?createdBy=${owner}`, {
      method: 'DELETE',
      headers: getAuthHeaders(user),
    });
  } catch {
    toast?.('Cleared from queue view.', 'info');
  }
};

export const notifyExamDeletedFromStore = (examId) => {
  if (!examId) return;
  const removed = jobsList.filter(j => j.examId === examId).map(j => j.id);
  removed.forEach(id => {
    dismissedJobIds.add(id);
    sessionTrackedJobIds.delete(id);
  });
  jobsList = jobsList.filter(j => j.examId !== examId);
  emit();
};

export const getActiveUploadCourseIds = () => {
  const active = new Set();
  if (transferState?.courseId) active.add(transferState.courseId);
  for (const j of jobsList) {
    if (ACTIVE_STATUSES.has(j.status) || j.status === 'AWAITING_CONFIRMATION') {
      if (j.courseId) active.add(j.courseId);
    }
  }
  return active;
};

export const getUploadState = (courseId) => {
  if (!courseId) {
    return {
      isProcessing: false,
      transferring: null,
      percent: 0,
      stage: '',
      processStep: '',
      activeJobs: [],
      awaitingJobs: [],
      lastCompletedAt: 0,
    };
  }
  const courseJobs = getCourseQueueJobs(courseId);
  const activeJobs = courseJobs.filter(j => ACTIVE_STATUSES.has(j.status));
  const awaitingJobs = courseJobs.filter(j => j.status === 'AWAITING_CONFIRMATION');
  const primaryActive = activeJobs.find(j => j.status === 'PROCESSING' || j.status === 'ANALYZING') || activeJobs[0];
  const awaitingJob = awaitingJobs[0] || null;
  const failedJob = courseJobs.find(j => j.status === 'FAILED') || null;

  if (transferState && transferState.courseId === courseId) {
    return {
      isProcessing: true,
      transferring: transferState,
      percent: transferState.percent,
      stage: 'Uploading',
      processStep: `Uploading ${transferState.fileCount} file(s) (${transferState.percent}%)...`,
      activeJobs,
      awaitingJobs,
      awaitingJob,
      failedJob,
      lastCompletedAt: lastPaperRefreshAt.get(courseId) || 0,
    };
  }
  if (primaryActive) {
    return {
      isProcessing: true,
      transferring: null,
      percent: primaryActive.progressPercent ?? 0,
      stage: primaryActive.status,
      processStep: `${primaryActive.fileName}: ${primaryActive.currentStep || primaryActive.status}`,
      completedQuestions: primaryActive.pagesDone || 0,
      totalQuestions: primaryActive.pagesTotal || 0,
      activeJobs,
      awaitingJobs,
      awaitingJob,
      failedJob,
      lastCompletedAt: lastPaperRefreshAt.get(courseId) || 0,
    };
  }
  return {
    isProcessing: false,
    transferring: null,
    percent: 0,
    stage: '',
    processStep: '',
    completedQuestions: 0,
    totalQuestions: 0,
    activeJobs,
    awaitingJobs,
    awaitingJob,
    failedJob,
    lastCompletedAt: lastPaperRefreshAt.get(courseId) || 0,
  };
};

function mergeJobsAndDetectTransitions(incoming) {
  const prevById = new Map(jobsList.map(j => [j.id, j]));
  jobsList = incoming;

  let shouldAutoOpenId = null;
  for (const job of incoming) {
    if (LIVE_QUEUE_STATUSES.has(job.status) && !dismissedJobIds.has(job.id)) {
      sessionTrackedJobIds.add(job.id);
    }
    const prev = prevById.get(job.id);
    if (job.status === 'AWAITING_CONFIRMATION' && !autoOpenedConfirmIds.has(job.id) && activeConfirmJobId == null) {
      shouldAutoOpenId = job.id;
      autoOpenedConfirmIds.add(job.id);
    }
    const wasActiveOrWaiting = prev && (ACTIVE_STATUSES.has(prev.status) || prev.status === 'AWAITING_CONFIRMATION');
    if (wasActiveOrWaiting && (job.status === 'DONE' || job.status === 'NEEDS_REVIEW')) {
      if (job.courseId) lastPaperRefreshAt.set(job.courseId, Date.now());
    }
  }
  if (shouldAutoOpenId != null) {
    activeConfirmJobId = shouldAutoOpenId;
  }
}

function scheduleNextPollIfNeeded(currentUser = null) {
  const userForPoll = resolveUser(currentUser);
  if (pollTimer) {
    clearTimeout(pollTimer);
    pollTimer = null;
  }
  const hasActive = jobsList.some(j => ACTIVE_STATUSES.has(j.status));
  if (hasActive) {
    pollTimer = setTimeout(() => {
      refreshArchiveJobs(userForPoll);
    }, POLL_INTERVAL_MS);
  }
}

export const refreshArchiveJobs = async (currentUser = null) => {
  const user = resolveUser(currentUser);
  try {
    const owner = encodeURIComponent(getCreatedBy(user));
    const activeOnly = sessionTrackedJobIds.size === 0 ? 'true' : 'false';
    const res = await fetch(`${API_JOBS_BASE}?createdBy=${owner}&activeOnly=${activeOnly}&page=0&size=20`, {
      headers: getAuthHeaders(user),
    });
    if (res.ok) {
      const pageData = await res.json();
      const items = Array.isArray(pageData?.content) ? pageData.content : [];
      mergeJobsAndDetectTransitions(items);
      emit();
      scheduleNextPollIfNeeded(user);
      return items;
    }
  } catch {
    // Retry on next cycle only if still active
    scheduleNextPollIfNeeded(user);
  }
  return jobsList;
};

export const queueHistoricalUploads = async ({
  courseId,
  selectedFiles,
  examYear,
  examMonth,
  qpCode,
  currentUser,
  toast,
}) => {
  const files = Array.isArray(selectedFiles) ? selectedFiles.filter(Boolean) : [];
  if (!courseId || files.length === 0) return null;

  const owner = getCreatedBy(currentUser);
  const fd = new FormData();
  files.forEach(f => fd.append('files', f));
  fd.append('courseId', courseId);
  fd.append('createdBy', owner);
  if (examYear) fd.append('examYear', examYear);
  if (examMonth) fd.append('examMonth', examMonth);
  if (qpCode) fd.append('qpCode', qpCode);

  transferState = { courseId, percent: 1, fileCount: files.length };
  emit();

  return new Promise((resolve) => {
    const xhr = new XMLHttpRequest();
    activeUploadXhr = xhr;
    xhr.open('POST', API_JOBS_BASE, true);
    const headers = getAuthHeaders(currentUser);
    Object.entries(headers).forEach(([k, v]) => xhr.setRequestHeader(k, v));

    xhr.upload.onprogress = (ev) => {
      if (ev.lengthComputable && ev.total > 0) {
        const pct = Math.max(1, Math.min(99, Math.round((ev.loaded / ev.total) * 100)));
        transferState = { courseId, percent: pct, fileCount: files.length };
        emit();
      }
    };

    xhr.onload = async () => {
      activeUploadXhr = null;
      transferState = null;
      let payload = null;
      try {
        payload = xhr.responseText ? JSON.parse(xhr.responseText) : null;
      } catch {
        payload = null;
      }
      if (xhr.status >= 200 && xhr.status < 300) {
        const ids = Array.isArray(payload?.jobIds) ? payload.jobIds : [];
        ids.forEach(id => {
          dismissedJobIds.delete(id);
          sessionTrackedJobIds.add(id);
        });
        const count = ids.length || files.length;
        toast?.(`Queued ${count} PDF${count > 1 ? 's' : ''} for sequential queue processing.`, 'success');
        drafts.delete(courseId);
        await refreshArchiveJobs(currentUser);
        resolve(payload);
      } else {
        const msg = payload?.error || 'Failed to queue PDF upload(s).';
        toast?.(msg, 'error');
        emit();
        resolve(null);
      }
    };

    xhr.onerror = () => {
      activeUploadXhr = null;
      transferState = null;
      toast?.('Network error connecting to backend archive queue.', 'error');
      emit();
      resolve(null);
    };

    xhr.onabort = () => {
      activeUploadXhr = null;
      transferState = null;
      toast?.('Upload transfer stopped.', 'info');
      emit();
      resolve(null);
    };

    xhr.send(fd);
  });
};

export const confirmJobStructure = async (jobId, editedProposal, currentUser = null, toast = null) => {
  try {
    const res = await fetch(`${API_JOBS_BASE}/${jobId}/confirm-structure`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...getAuthHeaders(currentUser),
      },
      body: JSON.stringify(editedProposal),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      toast?.(data.error || 'Could not confirm paper structure.', 'error');
      return false;
    }
    sessionTrackedJobIds.add(jobId);
    autoOpenedConfirmIds.add(jobId);
    if (activeConfirmJobId === jobId) activeConfirmJobId = null;
    toast?.('Confirmed structure. High-DPI cropping & batch tagging started.', 'success');
    await refreshArchiveJobs(currentUser);
    return true;
  } catch {
    toast?.('Network error starting processing.', 'error');
    return false;
  }
};

export const skipJobConfirmation = async (jobId, currentUser = null, toast = null) => {
  try {
    const res = await fetch(`${API_JOBS_BASE}/${jobId}/skip-confirmation`, {
      method: 'POST',
      headers: getAuthHeaders(currentUser),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      toast?.(data.error || 'Could not skip structure check.', 'error');
      return false;
    }
    sessionTrackedJobIds.add(jobId);
    autoOpenedConfirmIds.add(jobId);
    if (activeConfirmJobId === jobId) activeConfirmJobId = null;
    toast?.('Using automatic structure detection.', 'info');
    await refreshArchiveJobs(currentUser);
    return true;
  } catch {
    toast?.('Network error skipping confirmation.', 'error');
    return false;
  }
};

export const abortActiveUploadTransfer = () => {
  if (activeUploadXhr) {
    try { activeUploadXhr.abort(); } catch { /* ignore */ }
    activeUploadXhr = null;
    transferState = null;
    emit();
  }
};

export const cancelArchiveJob = async (jobId, currentUser = null, toast = null) => {
  try {
    const res = await fetch(`${API_JOBS_BASE}/${jobId}/cancel`, {
      method: 'POST',
      headers: getAuthHeaders(currentUser),
    });
    if (res.ok) {
      if (activeConfirmJobId === jobId) {
        activeConfirmJobId = null;
      }
      toast?.(`Stopped job #${jobId}.`, 'info');
      await refreshArchiveJobs(currentUser);
    } else {
      const d = await res.json().catch(() => ({}));
      toast?.(d.error || 'Could not stop job.', 'error');
    }
  } catch {
    toast?.('Network error stopping job.', 'error');
  }
};

export const cancelCourseJobs = async (courseId, currentUser = null, toast = null) => {
  if (transferState && transferState.courseId === courseId) {
    abortActiveUploadTransfer();
  }
  const live = getCourseQueueJobs(courseId).filter(j => LIVE_QUEUE_STATUSES.has(j.status));
  if (live.length === 0) return;
  try {
    await Promise.all(live.map(j => fetch(`${API_JOBS_BASE}/${j.id}/cancel`, {
      method: 'POST',
      headers: getAuthHeaders(currentUser),
    })));
    if (live.some(j => j.id === activeConfirmJobId)) {
      activeConfirmJobId = null;
    }
    toast?.(`Stopped ${live.length} queued paper${live.length > 1 ? 's' : ''}.`, 'info');
    await refreshArchiveJobs(currentUser);
  } catch {
    toast?.('Network error stopping queue.', 'error');
  }
};

export const retryArchiveJob = async (jobId, currentUser = null, toast = null) => {
  try {
    const res = await fetch(`${API_JOBS_BASE}/${jobId}/retry`, {
      method: 'POST',
      headers: getAuthHeaders(currentUser),
    });
    const d = await res.json().catch(() => ({}));
    if (res.ok) {
      dismissedJobIds.delete(jobId);
      sessionTrackedJobIds.add(jobId);
      autoOpenedConfirmIds.delete(jobId);
      toast?.(`Retrying ${d.fileName || `job #${jobId}`}.`, 'info');
      await refreshArchiveJobs(currentUser);
    } else {
      toast?.(d.error || 'Could not retry job.', 'error');
    }
  } catch {
    toast?.('Network error retrying job.', 'error');
  }
};
