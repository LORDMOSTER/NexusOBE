/**
 * Module-level store for historical question paper uploads.
 * Keeps in-flight uploads, step progress, and draft file selections
 * alive across subject switches and component unmount/remounts.
 */

const uploads = new Map(); // courseId -> { isProcessing, processStep, fileName, lastCompletedAt }
const drafts = new Map();  // courseId -> { selectedFile, examYear, examMonth, qpCode }
const listeners = new Set();

const emit = () => {
  listeners.forEach(fn => {
    try { fn(); } catch { /* ignore */ }
  });
};

export const subscribeUploadStore = (listener) => {
  listeners.add(listener);
  return () => listeners.delete(listener);
};

export const getUploadState = (courseId) => {
  if (!courseId) return { isProcessing: false, processStep: '', fileName: '', lastCompletedAt: 0 };
  return uploads.get(courseId) || { isProcessing: false, processStep: '', fileName: '', lastCompletedAt: 0 };
};

export const getActiveUploadCourseIds = () => {
  const active = new Set();
  for (const [id, st] of uploads.entries()) {
    if (st.isProcessing) active.add(id);
  }
  return active;
};

export const getDraftState = (courseId) => {
  if (!courseId) return { selectedFile: null, examYear: '', examMonth: '', qpCode: '' };
  return drafts.get(courseId) || { selectedFile: null, examYear: '', examMonth: '', qpCode: '' };
};

export const setDraftState = (courseId, patch) => {
  if (!courseId) return;
  const prev = getDraftState(courseId);
  drafts.set(courseId, { ...prev, ...patch });
  emit();
};

export const startHistoricalUpload = async ({ courseId, selectedFile, examYear, examMonth, qpCode, toast }) => {
  if (!courseId || !selectedFile) return;

  const setProgress = (patch) => {
    const prev = getUploadState(courseId);
    uploads.set(courseId, { ...prev, ...patch });
    emit();
  };

  setProgress({
    isProcessing: true,
    processStep: '1/4: Preprocessing & Eradicating Watermarks...',
    fileName: selectedFile.name,
  });

  const formData = new FormData();
  formData.append('file', selectedFile);
  formData.append('courseId', courseId);
  if (examYear) formData.append('examYear', examYear);
  if (examMonth) formData.append('examMonth', examMonth);
  if (qpCode) formData.append('qpCode', qpCode);

  const timer1 = setTimeout(() => {
    if (getUploadState(courseId).isProcessing) {
      setProgress({ processStep: '2/4: Running Tess4J OCR Engine on cleaned pages...' });
    }
  }, 3000);
  const timer2 = setTimeout(() => {
    if (getUploadState(courseId).isProcessing) {
      setProgress({ processStep: '3/4: Ollama Local LLM synthesizing OBE JSON structure...' });
    }
  }, 7000);
  const timer3 = setTimeout(() => {
    if (getUploadState(courseId).isProcessing) {
      setProgress({ processStep: '4/4: Persisting to PostgreSQL & ChromaDB vector index...' });
    }
  }, 15000);

  try {
    const res = await fetch('http://localhost:8080/api/historical-exams/upload', {
      method: 'POST',
      body: formData,
    });

    clearTimeout(timer1);
    clearTimeout(timer2);
    clearTimeout(timer3);

    if (res.ok) {
      const saved = await res.json();
      toast?.(`Successfully ingested historical paper (${courseId}): ${saved.title || saved.qpCode || selectedFile.name}`, 'success');
      drafts.delete(courseId);
      uploads.set(courseId, {
        isProcessing: false,
        processStep: '',
        fileName: '',
        lastCompletedAt: Date.now(),
      });
      emit();
    } else {
      let msg = `Failed to ingest historical paper (${courseId}).`;
      try {
        const errJson = await res.json();
        msg = errJson.error || msg;
      } catch {
        const raw = await res.text();
        if (raw) msg = raw;
      }
      toast?.(msg, 'error');
      setProgress({ isProcessing: false, processStep: '' });
    }
  } catch (err) {
    clearTimeout(timer1);
    clearTimeout(timer2);
    clearTimeout(timer3);
    console.error(err);
    toast?.('Network error connecting to backend ingestion service. Please ensure the backend server is running on http://localhost:8080.', 'error');
    setProgress({ isProcessing: false, processStep: '' });
  }
};
