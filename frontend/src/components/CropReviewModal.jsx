import React, { useState, useEffect, useRef } from 'react';
import { useToast, useConfirm } from './Notifications';

const API_BASE = 'http://localhost:8080/api/historical-exams';

const CO_OPTIONS = ['', 'CO1', 'CO2', 'CO3', 'CO4', 'CO5', 'CO6'];
const BLOOM_OPTIONS = ['', 'K1', 'K2', 'K3', 'K4', 'K5', 'K6'];
const EG_PROBLEM_TYPES = [
  '',
  'ellipse',
  'parabola',
  'hyperbola',
  'cycloid',
  'involute',
  'point',
  'line',
  'plane',
  'solid',
  'section',
  'development',
  'isometric',
  'perspective',
  'orthographic',
];

const parseCrops = (cropsJson) => {
  if (!cropsJson) return [];
  try {
    const arr = JSON.parse(cropsJson);
    return Array.isArray(arr) ? arr : [];
  } catch {
    return [];
  }
};

const partRank = (p) => {
  const u = (p || '').trim().toUpperCase();
  if (u === 'MAIN') return 0;
  if (u === 'A') return 1;
  if (u === 'B') return 2;
  if (u === 'C') return 3;
  return 4;
};

const sortQuestions = (list) => {
  return [...list].sort((a, b) => {
    const pa = partRank(a.part);
    const pb = partRank(b.part);
    if (pa !== pb) return pa - pb;

    const naStr = String(a.questionNumber || '').trim();
    const nbStr = String(b.questionNumber || '').trim();
    const na = parseInt(naStr, 10);
    const nb = parseInt(nbStr, 10);
    const aNum = Number.isNaN(na) ? Number.MAX_SAFE_INTEGER : na;
    const bNum = Number.isNaN(nb) ? Number.MAX_SAFE_INTEGER : nb;
    if (aNum !== bNum) return aNum - bNum;

    const cmpNumStr = naStr.localeCompare(nbStr, undefined, { numeric: true, sensitivity: 'base' });
    if (cmpNumStr !== 0) return cmpNumStr;

    const sa = (a.subChoice || '').trim().toLowerCase();
    const sb = (b.subChoice || '').trim().toLowerCase();
    if (sa !== sb) return sa.localeCompare(sb);

    return (a.id || 0) - (b.id || 0);
  });
};

const BOX_COLORS = [
  '#1D4ED8', '#2F6B35', '#92600A', '#0F766E', '#B42318', '#1D4ED8', '#0F766E',
];

const CropReviewModal = ({ exam, course, onClose, onSaved }) => {
  const toast = useToast();
  const confirm = useConfirm();

  const [questions, setQuestions] = useState([]);
  const [pageNum, setPageNum] = useState(1);
  const [pageCount, setPageCount] = useState(exam?.pageCount || 1);
  const [naturalSize, setNaturalSize] = useState({ w: 1654, h: 2339 });
  const [displaySize, setDisplaySize] = useState({ w: 700, h: 990 });
  const [selectedKey, setSelectedKey] = useState(null); // `${qId}:${cropIdx}`
  const [selectedQId, setSelectedQId] = useState(null);
  const [mergeTargetId, setMergeTargetId] = useState('');
  const [saving, setSaving] = useState(false);
  const [confirmingAll, setConfirmingAll] = useState(false);
  const [dirtyQIds, setDirtyQIds] = useState(new Set());
  const [imgBust, setImgBust] = useState(() => Date.now());
  const [drawMode, setDrawMode] = useState(false);
  const [draftRect, setDraftRect] = useState(null); // { x, y, w, h } in natural px while drawing
  const [localNeedsReview, setLocalNeedsReview] = useState(Boolean(exam?.needsReview));
  const [localReviewReason, setLocalReviewReason] = useState(exam?.reviewReason || '');

  const imgRef = useRef(null);
  const dragRef = useRef(null);
  const initExamIdRef = useRef(null);

  useEffect(() => {
    const loaded = sortQuestions((exam?.questions || []).map(q => ({
      ...q,
      _crops: parseCrops(q.cropsJson),
    })));
    setQuestions(loaded);
    setLocalNeedsReview(Boolean(exam?.needsReview));
    setLocalReviewReason(exam?.reviewReason || '');
    const maxPage = Math.max(
      exam?.pageCount || 1,
      ...loaded.flatMap(q => q._crops.map(c => c.page || 1))
    );
    setPageCount(maxPage);

    const isFirstLoadForExam = exam?.id !== initExamIdRef.current;
    if (isFirstLoadForExam) {
      initExamIdRef.current = exam?.id ?? null;
      if (loaded.length > 0) {
        setSelectedQId(loaded[0].id);
        if (loaded[0]._crops.length > 0) {
          setSelectedKey(`${loaded[0].id}:0`);
          setPageNum(loaded[0]._crops[0].page || 1);
        }
      }
    } else if (loaded.length > 0) {
      setSelectedQId(prevId => (loaded.some(q => q.id === prevId) ? prevId : loaded[0].id));
    }
  }, [exam]);

  useEffect(() => {
    const onKey = (e) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  useEffect(() => {
    const updateDisplay = () => {
      if (imgRef.current) {
        const rect = imgRef.current.getBoundingClientRect();
        if (rect.width > 0 && rect.height > 0) {
          setDisplaySize({ w: rect.width, h: rect.height });
        }
      }
    };
    window.addEventListener('resize', updateDisplay);
    return () => window.removeEventListener('resize', updateDisplay);
  }, []);

  const scaleX = displaySize.w / (naturalSize.w || 1);
  const scaleY = displaySize.h / (naturalSize.h || 1);

  const selectedQ = questions.find(q => q.id === selectedQId) || null;
  const suggestedQuestions = questions.filter((q) => (q.tagStatus || 'SUGGESTED').toUpperCase() !== 'CONFIRMED');

  const handleConfirmSingleQuestion = async (targetQ) => {
    if (!targetQ) return;
    if (targetQ.marks == null || targetQ.marks <= 0) {
      toast(`Q${targetQ.questionNumber}: enter marks before confirming.`, 'warning');
      return;
    }
    if (!targetQ.co || !targetQ.bloomLevel) {
      toast(`Q${targetQ.questionNumber}: CO and Bloom level are required to confirm.`, 'warning');
      return;
    }
    try {
      const res = await fetch(`${API_BASE}/questions/${targetQ.id}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          marks: Number(targetQ.marks),
          co: targetQ.co,
          bloomLevel: targetQ.bloomLevel,
          tagStatus: 'CONFIRMED',
          needsReview: false,
          reviewReason: '',
        }),
      });
      if (!res.ok) throw new Error('Could not confirm question.');
      const updated = await res.json();
      setQuestions((prev) => prev.map((q) => (q.id === updated.id ? { ...updated, _crops: q._crops } : q)));
      toast(`Confirmed Q${updated.questionNumber}.`, 'success');
      if (onSaved) await onSaved();
    } catch (err) {
      toast(err.message || 'Confirm failed.', 'error');
    }
  };

  const handleConfirmAllInModal = async () => {
    if (suggestedQuestions.length === 0) return;
    const eligible = [];
    const completeAll = [];
    const skipped = [];
    const incomplete = [];
    suggestedQuestions.forEach((q) => {
      if (q.marks == null || q.marks <= 0) {
        skipped.push(`Q${q.questionNumber}: missing marks`);
        incomplete.push(q);
      } else if (!q.co) {
        skipped.push(`Q${q.questionNumber}: missing CO`);
        incomplete.push(q);
      } else if (!q.bloomLevel) {
        skipped.push(`Q${q.questionNumber}: missing Bloom level`);
        incomplete.push(q);
      } else {
        completeAll.push(q);
        const lowConf = q.confidence != null
          ? q.confidence < 0.7
          : (Array.isArray(q.reviewReasons) && q.reviewReasons.includes('LOW_CONFIDENCE'));
        if (lowConf) skipped.push(`Q${q.questionNumber}: confidence < 0.70`);
        else eligible.push(q);
      }
    });

    if (eligible.length === 0 && completeAll.length === 0) {
      toast('Assign CO, Bloom level, and Marks to pending questions before confirming.', 'warning');
      return;
    }

    const useManualAll = eligible.length === 0 && completeAll.length > 0;
    const msg = useManualAll
      ? `Confirm ${completeAll.length} reviewed question(s) that have CO, Bloom, and Marks${incomplete.length > 0 ? ` (${incomplete.length} missing CO/Bloom/Marks will remain unconfirmed)` : ''}?`
      : (skipped.length > 0
        ? `Will confirm ${eligible.length} question(s) and skip ${skipped.length}: ${skipped.slice(0, 5).join('; ')}${skipped.length > 5 ? '; …' : ''}.`
        : `Confirm all ${eligible.length} suggested question(s)?`);

    const ok = await confirm({
      title: useManualAll
        ? `Confirm ${completeAll.length} reviewed question(s)`
        : `Confirm all suggested (${suggestedQuestions.length})`,
      message: msg,
    });
    if (!ok) return;

    setConfirmingAll(true);
    try {
      const res = await fetch(`${API_BASE}/${exam.id}/confirm-all`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ onlyHighConfidence: !useManualAll }),
      });
      if (!res.ok) throw new Error('Confirm all failed.');
      const data = await res.json();
      const updatedExam = data.exam || data;
      const loaded = sortQuestions((updatedExam.questions || []).map((q) => ({
        ...q,
        _crops: parseCrops(q.cropsJson),
      })));
      setQuestions(loaded);
      setLocalNeedsReview(Boolean(updatedExam?.needsReview));
      setLocalReviewReason(updatedExam?.reviewReason || '');
      const confCount = data.confirmed ?? (useManualAll ? completeAll.length : eligible.length);
      const skipCount = Array.isArray(data.skipped) ? data.skipped.length : skipped.length;
      toast(`Confirmed ${confCount} question(s)${skipCount > 0 ? `, skipped ${skipCount}` : ''}.`, confCount > 0 ? 'success' : 'info');
      if (onSaved) await onSaved();
    } catch (err) {
      toast(err.message || 'Confirm all failed.', 'error');
    } finally {
      setConfirmingAll(false);
    }
  };

  // Keyboard shortcuts: Enter confirms selected question; Arrow keys navigate questions
  useEffect(() => {
    const onNavKey = (e) => {
      const tag = (e.target?.tagName || '').toLowerCase();
      if (tag === 'input' || tag === 'textarea' || tag === 'select') return;
      if (questions.length === 0) return;

      const curIdx = questions.findIndex((q) => q.id === selectedQId);
      if (e.key === 'ArrowDown' || e.key === 'ArrowRight') {
        e.preventDefault();
        const nextIdx = curIdx < 0 ? 0 : Math.min(questions.length - 1, curIdx + 1);
        const target = questions[nextIdx];
        setSelectedQId(target.id);
        if (target._crops?.length > 0) {
          setPageNum(target._crops[0].page || 1);
          setSelectedKey(`${target.id}:0`);
        }
      } else if (e.key === 'ArrowUp' || e.key === 'ArrowLeft') {
        e.preventDefault();
        const prevIdx = curIdx <= 0 ? 0 : curIdx - 1;
        const target = questions[prevIdx];
        setSelectedQId(target.id);
        if (target._crops?.length > 0) {
          setPageNum(target._crops[0].page || 1);
          setSelectedKey(`${target.id}:0`);
        }
      } else if (e.key === 'Enter' && tag !== 'button') {
        e.preventDefault();
        if (selectedQ) handleConfirmSingleQuestion(selectedQ);
      }
    };
    window.addEventListener('keydown', onNavKey);
    return () => window.removeEventListener('keydown', onNavKey);
  }, [questions, selectedQId, selectedQ]);

  const markDirty = (qId) => {
    setDirtyQIds(prev => {
      const next = new Set(prev);
      next.add(qId);
      return next;
    });
  };

  /* ─ Drag & Resize Handlers ─ */
  const startDrag = (e, mode, qId, cropIdx, crop) => {
    e.stopPropagation();
    e.preventDefault();
    setSelectedQId(qId);
    setSelectedKey(`${qId}:${cropIdx}`);
    dragRef.current = {
      mode, // 'move' | 'nw' | 'ne' | 'sw' | 'se' | 'n' | 's' | 'e' | 'w'
      qId,
      cropIdx,
      startX: e.clientX,
      startY: e.clientY,
      orig: { x: crop.x, y: crop.y, w: crop.w, h: crop.h },
    };

    const onMove = (ev) => {
      if (!dragRef.current) return;
      const d = dragRef.current;
      const dx = (ev.clientX - d.startX) / (scaleX || 1);
      const dy = (ev.clientY - d.startY) / (scaleY || 1);
      let { x, y, w, h } = d.orig;

      if (d.mode === 'move') {
        x = Math.round(x + dx);
        y = Math.round(y + dy);
      } else {
        if (d.mode.includes('w')) {
          const nx = Math.round(x + dx);
          w = Math.max(20, Math.round(w - (nx - x)));
          x = nx;
        }
        if (d.mode.includes('e')) {
          w = Math.max(20, Math.round(w + dx));
        }
        if (d.mode.includes('n')) {
          const ny = Math.round(y + dy);
          h = Math.max(16, Math.round(h - (ny - y)));
          y = ny;
        }
        if (d.mode.includes('s')) {
          h = Math.max(16, Math.round(h + dy));
        }
      }

      x = Math.max(0, Math.min(naturalSize.w - 10, x));
      y = Math.max(0, Math.min(naturalSize.h - 10, y));
      w = Math.max(20, Math.min(naturalSize.w - x, w));
      h = Math.max(16, Math.min(naturalSize.h - y, h));

      setQuestions(prev => prev.map(q => {
        if (q.id !== d.qId) return q;
        const nextCrops = q._crops.map((c, idx) =>
          idx === d.cropIdx ? { ...c, x, y, w, h } : c
        );
        return { ...q, _crops: nextCrops };
      }));
      markDirty(d.qId);
    };

    const onUp = () => {
      dragRef.current = null;
      window.removeEventListener('mousemove', onMove);
      window.removeEventListener('mouseup', onUp);
    };

    window.addEventListener('mousemove', onMove);
    window.addEventListener('mouseup', onUp);
  };

  /* ─ Draw a New Box Directly on Page Image Canvas ─ */
  const startDrawBox = (e) => {
    if (!drawMode || !selectedQ || !imgRef.current) return;
    if (e.button !== 0) return;
    e.preventDefault();
    const imgRect = imgRef.current.getBoundingClientRect();
    const startNatX = Math.max(0, Math.min(naturalSize.w, Math.round((e.clientX - imgRect.left) / (scaleX || 1))));
    const startNatY = Math.max(0, Math.min(naturalSize.h, Math.round((e.clientY - imgRect.top) / (scaleY || 1))));
    let currentRect = { x: startNatX, y: startNatY, w: 0, h: 0 };
    setDraftRect(currentRect);

    const onMove = (ev) => {
      const curX = Math.max(0, Math.min(naturalSize.w, Math.round((ev.clientX - imgRect.left) / (scaleX || 1))));
      const curY = Math.max(0, Math.min(naturalSize.h, Math.round((ev.clientY - imgRect.top) / (scaleY || 1))));
      currentRect = {
        x: Math.min(startNatX, curX),
        y: Math.min(startNatY, curY),
        w: Math.abs(curX - startNatX),
        h: Math.abs(curY - startNatY),
      };
      setDraftRect(currentRect);
    };

    const onUp = () => {
      window.removeEventListener('mousemove', onMove);
      window.removeEventListener('mouseup', onUp);
      setDraftRect(null);
      if (currentRect.w >= 16 && currentRect.h >= 12) {
        const newBox = { file: null, page: pageNum, ...currentRect };
        setQuestions(prev => prev.map(q => {
          if (q.id !== selectedQ.id) return q;
          const nextCrops = [...q._crops, newBox];
          setSelectedKey(`${q.id}:${nextCrops.length - 1}`);
          return { ...q, _crops: nextCrops };
        }));
        markDirty(selectedQ.id);
        setDrawMode(false);
        toast(`Drew box on page ${pageNum} for Q${selectedQ.questionNumber}. Click Save Changes to apply & OCR.`, 'info');
      }
    };

    window.addEventListener('mousemove', onMove);
    window.addEventListener('mouseup', onUp);
  };

  /* ─ Metadata Field Update ─ */
  const updateSelectedField = (field, value) => {
    if (!selectedQ) return;
    setQuestions(prev => {
      const updated = prev.map(q => (q.id === selectedQ.id ? { ...q, [field]: value } : q));
      if (field === 'part' || field === 'questionNumber' || field === 'subChoice') {
        return sortQuestions(updated);
      }
      return updated;
    });
    markDirty(selectedQ.id);
  };

  /* ─ Save All Dirty Questions ─ */
  const handleSaveAll = async () => {
    setSaving(true);
    try {
      const targets = questions.filter(q => dirtyQIds.has(q.id));
      for (const q of targets) {
        // 1. Update crops (regenerates PNGs + re-runs OCR)
        const cropsPayload = q._crops.map(c => ({
          file: c.file || null,
          page: c.page,
          x: Math.round(c.x),
          y: Math.round(c.y),
          w: Math.round(c.w),
          h: Math.round(c.h),
        }));
        const cropRes = await fetch(`${API_BASE}/questions/${q.id}/crops`, {
          method: 'PUT',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(cropsPayload),
        });
        if (!cropRes.ok) {
          throw new Error(`Failed to save crops for Q${q.questionNumber}`);
        }

        // 2. Update metadata (number, part, subChoice, marks, CO, Bloom)
        const isComplete = Boolean(q.marks && Number(q.marks) > 0 && q.co && q.bloomLevel);
        const metaRes = await fetch(`${API_BASE}/questions/${q.id}`, {
          method: 'PUT',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            questionNumber: q.questionNumber || '',
            part: q.part || 'MAIN',
            subChoice: q.subChoice || '',
            marks: q.marks ? Number(q.marks) : 0,
            co: q.co ?? '',
            bloomLevel: q.bloomLevel ?? '',
            unitNumber: q.unitNumber ? Number(q.unitNumber) : null,
            problemType: q.problemType ?? '',
            tagStatus: isComplete ? 'CONFIRMED' : 'SUGGESTED',
            needsReview: !isComplete,
            reviewReason: isComplete ? '' : (q.reviewReason || ''),
          }),
        });
        if (!metaRes.ok) {
          const errJson = await metaRes.json().catch(() => ({}));
          throw new Error(errJson.error || `Failed to save metadata for Q${q.questionNumber}`);
        }
      }

      setDirtyQIds(new Set());
      setImgBust(Date.now());
      toast(targets.length > 0 ? `Saved ${targets.length} updated question(s).` : 'No unsaved changes.', 'success');
      if (onSaved) await onSaved();
    } catch (err) {
      toast(err.message || 'Error saving changes.', 'error');
    } finally {
      setSaving(false);
    }
  };

  /* ─ Add New Question + Crop Box on Current Page ─ */
  const handleAddQuestion = async () => {
    const newBox = {
      page: pageNum,
      x: Math.round(naturalSize.w * 0.08),
      y: Math.round(naturalSize.h * 0.15),
      w: Math.round(naturalSize.w * 0.84),
      h: Math.round(naturalSize.h * 0.08),
    };
    try {
      const res = await fetch(`${API_BASE}/${exam.id}/questions`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          questionNumber: `${questions.length + 1}`,
          part: 'A',
          marks: 2,
          crops: [newBox],
        }),
      });
      if (!res.ok) throw new Error('Failed to add question.');
      const created = await res.json();
      const parsed = { ...created, _crops: parseCrops(created.cropsJson) };
      setQuestions(prev => sortQuestions([...prev, parsed]));
      setSelectedQId(parsed.id);
      setSelectedKey(`${parsed.id}:0`);
      setPageNum(newBox.page);
      toast(`Added new question & crop box on page ${newBox.page}.`, 'success');
      if (onSaved) await onSaved();
    } catch (err) {
      toast(err.message, 'error');
    }
  };

  /* ─ Add Crop Box to Selected Question ─ */
  const handleAddCropToSelected = () => {
    if (!selectedQ) return;
    const newBox = {
      file: null,
      page: pageNum,
      x: Math.round(naturalSize.w * 0.08),
      y: Math.round(naturalSize.h * 0.25),
      w: Math.round(naturalSize.w * 0.84),
      h: Math.round(naturalSize.h * 0.08),
    };
    setQuestions(prev => prev.map(q => {
      if (q.id !== selectedQ.id) return q;
      const nextCrops = [...q._crops, newBox];
      setSelectedKey(`${q.id}:${nextCrops.length - 1}`);
      return { ...q, _crops: nextCrops };
    }));
    markDirty(selectedQ.id);
    toast(`Added crop box on page ${pageNum} to Q${selectedQ.questionNumber}. Click Save to apply.`, 'info');
  };

  /* ─ Delete Crop Box ─ */
  const handleDeleteCrop = async (qId, cropIdx) => {
    const ok = await confirm({
      title: 'Delete Crop Box',
      message: 'Remove this crop box from the question? Click Save Changes to persist.',
    });
    if (!ok) return;
    setQuestions(prev => prev.map(q => {
      if (q.id !== qId) return q;
      return { ...q, _crops: q._crops.filter((_, idx) => idx !== cropIdx) };
    }));
    markDirty(qId);
    setSelectedKey(null);
  };

  /* ─ Delete Entire Question ─ */
  const handleDeleteQuestion = async (q) => {
    const ok = await confirm({
      title: 'Delete Question',
      message: `Delete question ${q.questionNumber} and all of its crop images?`,
    });
    if (!ok) return;
    try {
      const res = await fetch(`${API_BASE}/questions/${q.id}`, { method: 'DELETE' });
      if (!res.ok) throw new Error('Failed to delete question.');
      setQuestions(prev => prev.filter(item => item.id !== q.id));
      if (selectedQId === q.id) {
        setSelectedQId(null);
        setSelectedKey(null);
      }
      toast(`Deleted Q${q.questionNumber}.`, 'success');
      if (onSaved) await onSaved();
    } catch (err) {
      toast(err.message, 'error');
    }
  };

  /* ─ Merge Source Question into Selected Question ─ */
  const handleMerge = async () => {
    if (!selectedQ || !mergeTargetId) return;
    const targetId = Number(mergeTargetId);
    const targetQ = questions.find(q => q.id === targetId);
    if (!targetQ) return;
    const ok = await confirm({
      title: 'Merge Questions',
      message: `Merge Q${selectedQ.questionNumber}'s crops & text into Q${targetQ.questionNumber}? Q${selectedQ.questionNumber} will be removed.`,
    });
    if (!ok) return;
    try {
      const res = await fetch(`${API_BASE}/questions/${targetId}/merge/${selectedQ.id}`, { method: 'POST' });
      if (!res.ok) throw new Error('Merge failed.');
      const merged = await res.json();
      setQuestions(prev => prev
        .filter(q => q.id !== selectedQ.id)
        .map(q => q.id === targetId ? { ...merged, _crops: parseCrops(merged.cropsJson) } : q)
      );
      setSelectedQId(targetId);
      setMergeTargetId('');
      toast(`Merged into Q${merged.questionNumber}.`, 'success');
      if (onSaved) await onSaved();
    } catch (err) {
      toast(err.message, 'error');
    }
  };

  /* ─ Clear Needs Review Flag ─ */
  const handleMarkReviewed = async () => {
    try {
      const res = await fetch(`${API_BASE}/${exam.id}/review`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ needsReview: false, reviewReason: '' }),
      });
      if (!res.ok) throw new Error('Failed to update review status.');
      const updated = await res.json();
      if (Array.isArray(updated?.questions)) {
        setQuestions(sortQuestions(updated.questions.map(q => ({
          ...q,
          _crops: parseCrops(q.cropsJson),
        }))));
      }
      setLocalNeedsReview(false);
      setLocalReviewReason('');
      toast('Paper marked as reviewed.', 'success');
      if (onSaved) await onSaved();
    } catch (err) {
      toast(err.message, 'error');
    }
  };

  // Boxes visible on the current page
  const pageBoxes = [];
  questions.forEach((q, qi) => {
    q._crops.forEach((crop, ci) => {
      if ((crop.page || 1) === pageNum) {
        pageBoxes.push({ q, qi, crop, ci, key: `${q.id}:${ci}`, color: BOX_COLORS[qi % BOX_COLORS.length] });
      }
    });
  });

  const handleSize = 10;

  return (
    <div
      className="nx-modal-overlay"
      style={{ zIndex: 9998, padding: '16px' }}
    >
      <div
        style={{
          background: '#E8EDF7',
          borderRadius: '18px',
          width: '100%',
          maxWidth: '1320px',
          height: '92vh',
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          border: '1px solid #DCE2EC',
          boxShadow: '0 25px 50px -12px rgba(0,0,0,0.3)',
        }}
      >
        {/* Top Bar */}
        <div style={{
          padding: '12px 20px',
          background: '#FFFFFF',
          borderBottom: '1px solid #DCE2EC',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          gap: '12px',
          flexWrap: 'wrap',
        }}>
          <div>
            <div style={{ fontSize: '11px', fontWeight: 700, color: '#1D4ED8', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
              Admin Crop & Tag Review
            </div>
            <div style={{ fontSize: '15px', fontWeight: 700, color: '#0B1324' }}>
              {exam.examMonth} {exam.examYear} — QP: {exam.qpCode} ({course?.courseId})
            </div>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
            {Array.from({ length: pageCount }, (_, i) => i + 1).map(n => (
              <button
                key={n}
                type="button"
                onClick={() => setPageNum(n)}
                className={pageNum === n ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
                style={{ padding: '5px 12px', fontSize: '12px' }}
              >
                Page {n}
              </button>
            ))}

            <button
              type="button"
              onClick={() => setDrawMode(m => !m)}
              disabled={!selectedQ}
              className={drawMode ? 'btn btn-primary btn-sm' : 'btn btn-secondary btn-sm'}
              style={{ fontSize: '12px', padding: '6px 12px', opacity: selectedQ ? 1 : 0.6 }}
              title="Drag a rectangle on the page image to set/add a crop box for the selected question"
            >
              {drawMode ? 'Cancel Draw' : '✎ Draw Box'}
            </button>

            <button
              type="button"
              onClick={handleAddQuestion}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '12px', padding: '6px 12px' }}
            >
              + New Q
            </button>

            {localNeedsReview && (
              <button
                type="button"
                onClick={handleMarkReviewed}
                className="btn btn-secondary btn-sm"
                style={{ fontSize: '12px', padding: '6px 12px', color: '#2F6B35', borderColor: '#B8D9BC' }}
              >
                Mark Reviewed
              </button>
            )}

            <button
              type="button"
              onClick={handleConfirmAllInModal}
              disabled={confirmingAll || suggestedQuestions.length === 0}
              className="btn btn-secondary btn-sm"
              style={{
                fontSize: '12px',
                padding: '6px 12px',
                color: '#2F6B35',
                borderColor: '#B8D9BC',
                opacity: (confirmingAll || suggestedQuestions.length === 0) ? 0.55 : 1,
              }}
              title="Shortcuts: Arrow keys navigate · Enter confirms current question"
            >
              {confirmingAll ? 'Confirming…' : `Confirm all suggested (${suggestedQuestions.length})`}
            </button>

            <button
              type="button"
              onClick={handleSaveAll}
              disabled={saving || dirtyQIds.size === 0}
              className="btn btn-primary btn-sm"
              style={{
                fontSize: '12px',
                padding: '6px 16px',
                opacity: (saving || dirtyQIds.size === 0) ? 0.6 : 1,
              }}
            >
              {saving ? 'Saving…' : `Save Changes${dirtyQIds.size > 0 ? ` (${dirtyQIds.size})` : ''}`}
            </button>

            <button
              type="button"
              onClick={onClose}
              className="btn btn-secondary btn-sm"
              style={{ fontSize: '14px', padding: '5px 11px', fontWeight: 700 }}
            >
              ✕
            </button>
          </div>
        </div>

        {/* Review Warning Banner */}
        {localNeedsReview && localReviewReason && (
          <div style={{
            padding: '8px 20px',
            background: '#FFF0C2',
            borderBottom: '1px solid #E5CE85',
            color: '#6A4600',
            fontSize: '12px',
            fontWeight: 500,
          }}>
            <strong>Needs Review:</strong> {localReviewReason}
          </div>
        )}

        {/* Body: Full-screen Left Question List + Right Page Canvas */}
        <div style={{ flex: 1, display: 'grid', gridTemplateColumns: '350px minmax(0, 1fr)', overflow: 'hidden' }}>
          {/* Page Canvas (Right) */}
          <div style={{ order: 2, overflow: 'auto', padding: '24px', display: 'flex', justifyContent: 'center', alignItems: 'flex-start', background: 'var(--tint)' }}>
            <div
              onMouseDown={startDrawBox}
              style={{
                position: 'relative',
                display: 'inline-block',
                background: '#FFF',
                boxShadow: '0 8px 24px rgba(0,0,0,0.18)',
                userSelect: 'none',
                cursor: drawMode ? 'crosshair' : 'default',
              }}
            >
              <img
                ref={imgRef}
                src={`${API_BASE}/${exam.id}/pages/${pageNum}?t=${imgBust}`}
                alt={`Page ${pageNum}`}
                draggable={false}
                style={{ display: 'block', maxWidth: '100%', width: '760px', height: 'auto' }}
                onLoad={(e) => {
                  setNaturalSize({ w: e.currentTarget.naturalWidth, h: e.currentTarget.naturalHeight });
                  const rect = e.currentTarget.getBoundingClientRect();
                  setDisplaySize({ w: rect.width, h: rect.height });
                }}
              />

              {/* Live Drawing Rectangle Preview */}
              {draftRect && (
                <div
                  style={{
                    position: 'absolute',
                    left: draftRect.x * scaleX,
                    top: draftRect.y * scaleY,
                    width: draftRect.w * scaleX,
                    height: draftRect.h * scaleY,
                    border: '2px dashed #1D4ED8',
                    background: 'rgba(29, 78, 216, 0.14)',
                    pointerEvents: 'none',
                    zIndex: 30,
                  }}
                />
              )}

              {/* Overlay Boxes */}
              {pageBoxes.map(({ q, crop, ci, key, color }) => {
                const isSelected = selectedKey === key || selectedQId === q.id;
                const left = crop.x * scaleX;
                const top = crop.y * scaleY;
                const width = crop.w * scaleX;
                const height = crop.h * scaleY;

                return (
                  <div
                    key={key}
                    onMouseDown={(e) => startDrag(e, 'move', q.id, ci, crop)}
                    style={{
                      position: 'absolute',
                      left,
                      top,
                      width,
                      height,
                      border: `${isSelected ? 2.5 : 1.5}px solid ${color}`,
                      background: isSelected ? `${color}22` : `${color}10`,
                      boxSizing: 'border-box',
                      cursor: 'move',
                      zIndex: isSelected ? 20 : 10,
                    }}
                  >
                    {/* Label Pill */}
                    <div style={{
                      position: 'absolute',
                      top: -18,
                      left: -1,
                      background: color,
                      color: '#FFF',
                      fontSize: '10px',
                      fontWeight: 700,
                      padding: '1px 6px',
                      borderRadius: '4px 4px 0 0',
                      whiteSpace: 'nowrap',
                      pointerEvents: 'none',
                    }}>
                      Q{q.questionNumber}{q._crops.length > 1 ? ` [${ci + 1}/${q._crops.length}]` : ''}
                    </div>

                    {/* Resize Handles (when selected) */}
                    {isSelected && ['nw', 'ne', 'sw', 'se'].map(corner => (
                      <div
                        key={corner}
                        onMouseDown={(e) => startDrag(e, corner, q.id, ci, crop)}
                        style={{
                          position: 'absolute',
                          width: handleSize,
                          height: handleSize,
                          background: '#FFF',
                          border: `2px solid ${color}`,
                          borderRadius: '2px',
                          top: corner.includes('n') ? -handleSize / 2 : undefined,
                          bottom: corner.includes('s') ? -handleSize / 2 : undefined,
                          left: corner.includes('w') ? -handleSize / 2 : undefined,
                          right: corner.includes('e') ? -handleSize / 2 : undefined,
                          cursor: `${corner}-resize`,
                        }}
                      />
                    ))}
                  </div>
                );
              })}
            </div>
          </div>

          {/* Right Inspector Panel */}
          <div style={{
            background: '#FFFFFF',
            order: 1,
            borderRight: '1px solid var(--border)',
            display: 'flex',
            flexDirection: 'column',
            overflow: 'hidden',
          }}>
            {/* Selected Question Editor */}
            <div style={{ padding: '14px 16px', borderBottom: '1px solid #DCE2EC', overflowY: 'auto', maxHeight: '56%' }}>
              <div style={{ fontSize: '12px', fontWeight: 700, color: '#0B1324', marginBottom: '10px' }}>
                {selectedQ ? `Editing Q${selectedQ.questionNumber}` : 'Select a question box'}
              </div>

              {selectedQ && (
                <div style={{ display: 'flex', flexDirection: 'column', gap: '10px', fontSize: '12px' }}>
                  {(selectedQ._crops.length === 0 || (selectedQ.reviewReasons || []).includes('NUMBER_GAP')) && (
                    <div style={{
                      background: '#FFF0C2',
                      border: '1px solid #92600A',
                      borderRadius: '8px',
                      padding: '8px 10px',
                      color: '#6A4600',
                      fontSize: '11.5px',
                      display: 'flex',
                      flexDirection: 'column',
                      gap: '6px',
                    }}>
                      <div style={{ fontWeight: 700 }}>
                        Question {selectedQ.questionNumber} not found - draw a box
                      </div>
                      <button
                        type="button"
                        onClick={() => setDrawMode(true)}
                        className="btn btn-secondary btn-sm"
                        style={{ fontSize: '11px', padding: '4px 8px', alignSelf: 'flex-start' }}
                      >
                        {drawMode ? `Drag rectangle on Page ${pageNum}…` : `Draw Box on Page ${pageNum}`}
                      </button>
                    </div>
                  )}

                  {Array.isArray(selectedQ.reviewReasons) && selectedQ.reviewReasons.length > 0 && (
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px' }}>
                      {selectedQ.reviewReasons.map((code) => (
                        <span key={code} style={{
                          fontSize: '10px',
                          fontWeight: 700,
                          padding: '2px 6px',
                          borderRadius: '999px',
                          background: '#FFF0C2',
                          color: '#6A4600',
                          border: '1px solid #E5CE85',
                        }}>
                          {code}
                        </span>
                      ))}
                    </div>
                  )}

                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
                    <label>
                      <span style={{ fontWeight: 600, color: '#526079', display: 'block', marginBottom: 3 }}>Q.No</span>
                      <input
                        className="form-input"
                        style={{ padding: '6px 8px', fontSize: '12px' }}
                        value={selectedQ.questionNumber || ''}
                        onChange={e => updateSelectedField('questionNumber', e.target.value)}
                      />
                    </label>
                    <label>
                      <span style={{ fontWeight: 600, color: '#526079', display: 'block', marginBottom: 3 }}>Part / Section</span>
                      <select
                        className="form-input"
                        style={{ padding: '6px 8px', fontSize: '12px' }}
                        value={selectedQ.part || 'MAIN'}
                        onChange={e => updateSelectedField('part', e.target.value)}
                      >
                        <option value="MAIN">MAIN</option>
                        <option value="A">A</option>
                        <option value="B">B</option>
                        <option value="C">C</option>
                      </select>
                    </label>
                  </div>

                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
                    <label>
                      <span style={{ fontWeight: 600, color: '#526079', display: 'block', marginBottom: 3 }}>Sub-choice</span>
                      <select
                        className="form-input"
                        style={{ padding: '6px 8px', fontSize: '12px' }}
                        value={selectedQ.subChoice || ''}
                        onChange={e => updateSelectedField('subChoice', e.target.value)}
                      >
                        <option value="">None</option>
                        <option value="a">(a)</option>
                        <option value="b">(b)</option>
                      </select>
                    </label>
                    <label>
                      <span style={{ fontWeight: 600, color: selectedQ.marks == null ? '#92600A' : '#526079', display: 'flex', justifyContent: 'space-between', marginBottom: 3 }}>
                        <span>{selectedQ.marks == null ? 'Marks missing' : 'Marks'}</span>
                        {selectedQ.marksSource && selectedQ.marks != null && (
                          <span style={{ fontSize: '9.5px', fontWeight: 500, color: '#526079' }}>
                            {selectedQ.marksSource}
                          </span>
                        )}
                      </span>
                      <input
                        type="number"
                        min="1"
                        max="100"
                        placeholder={selectedQ.marks == null ? 'Marks missing' : ''}
                        className="form-input"
                        style={{
                          padding: '6px 8px',
                          fontSize: '12px',
                          ...(selectedQ.marks == null ? {
                            border: '1.5px solid #92600A',
                            background: '#FFFBEB',
                            color: '#6A4600',
                          } : {}),
                        }}
                        value={selectedQ.marks ?? ''}
                        onChange={e => updateSelectedField('marks', e.target.value ? parseInt(e.target.value, 10) : null)}
                      />
                    </label>
                  </div>

                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
                    <label>
                      <span style={{ fontWeight: 600, color: '#526079', display: 'block', marginBottom: 3 }}>CO</span>
                      <select
                        className="form-input"
                        style={{ padding: '6px 8px', fontSize: '12px' }}
                        value={selectedQ.co || ''}
                        onChange={e => updateSelectedField('co', e.target.value)}
                      >
                        {CO_OPTIONS.map(opt => (
                          <option key={opt || 'none'} value={opt}>{opt || 'Unassigned'}</option>
                        ))}
                      </select>
                    </label>
                    <label>
                      <span style={{ fontWeight: 600, color: '#526079', display: 'block', marginBottom: 3 }}>Bloom</span>
                      <select
                        className="form-input"
                        style={{ padding: '6px 8px', fontSize: '12px' }}
                        value={selectedQ.bloomLevel || ''}
                        onChange={e => updateSelectedField('bloomLevel', e.target.value)}
                      >
                        {BLOOM_OPTIONS.map(opt => (
                          <option key={opt || 'none'} value={opt}>{opt || 'Unassigned'}</option>
                        ))}
                      </select>
                    </label>
                  </div>

                  {/* Unit & EG Problem Type */}
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
                    <label>
                      <span style={{ fontWeight: 600, color: '#526079', display: 'block', marginBottom: 3 }}>Unit</span>
                      <select
                        className="form-input"
                        style={{ padding: '6px 8px', fontSize: '12px' }}
                        value={selectedQ.unitNumber || ''}
                        onChange={e => updateSelectedField('unitNumber', e.target.value ? parseInt(e.target.value, 10) : null)}
                      >
                        <option value="">Unassigned</option>
                        {(Array.isArray(course?.syllabusUnits) && course.syllabusUnits.length > 0
                          ? [...course.syllabusUnits].sort((a, b) => (a.unitNumber || 0) - (b.unitNumber || 0))
                          : [1, 2, 3, 4, 5].map(n => ({ unitNumber: n, unitTitle: `Unit ${n}` }))
                        ).map(u => (
                          <option key={u.unitNumber} value={u.unitNumber}>
                            Unit {u.unitNumber}
                          </option>
                        ))}
                      </select>
                    </label>
                    <label>
                      <span style={{ fontWeight: 600, color: '#526079', display: 'block', marginBottom: 3 }}>Problem Type</span>
                      <select
                        className="form-input"
                        style={{ padding: '6px 8px', fontSize: '12px' }}
                        value={selectedQ.problemType || ''}
                        onChange={e => updateSelectedField('problemType', e.target.value)}
                      >
                        {EG_PROBLEM_TYPES.map(pt => (
                          <option key={pt || 'none'} value={pt}>{pt ? pt : 'None / Auto'}</option>
                        ))}
                      </select>
                    </label>
                  </div>

                  {/* Original Crop Previews (choice + group if EG MAIN) */}
                  {(selectedQ._crops.length > 0 || parseCrops(selectedQ.groupCropsJson).length > 0) && (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '6px' }}>
                      {selectedQ._crops.length > 0 && (
                        <div>
                          <span style={{ fontWeight: 600, color: '#526079', fontSize: '11px', display: 'block', marginBottom: 3 }}>
                            Choice Crop Preview
                          </span>
                          <img
                            src={`${API_BASE}/questions/${selectedQ.id}/images/0?t=${imgBust}`}
                            alt={`Q${selectedQ.questionNumber}`}
                            style={{ width: '100%', maxHeight: 110, objectFit: 'contain', borderRadius: '6px', border: '1px solid #DCE2EC', background: '#FFFFFF' }}
                          />
                        </div>
                      )}
                      {parseCrops(selectedQ.groupCropsJson).length > 0 && (
                        <div>
                          <span style={{ fontWeight: 600, color: '#526079', fontSize: '11px', display: 'block', marginBottom: 3 }}>
                            Group Crop ((a) / Or / (b))
                          </span>
                          <img
                            src={`${API_BASE}/questions/${selectedQ.id}/group-images/0?t=${imgBust}`}
                            alt={`Q${selectedQ.questionNumber} group`}
                            style={{ width: '100%', maxHeight: 130, objectFit: 'contain', borderRadius: '6px', border: '1px solid #DCE2EC', background: '#FFFFFF' }}
                          />
                        </div>
                      )}
                    </div>
                  )}

                  {/* Crops list */}
                  <div>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 4 }}>
                      <span style={{ fontWeight: 600, color: '#526079' }}>Crops ({selectedQ._crops.length})</span>
                      <button
                        type="button"
                        onClick={handleAddCropToSelected}
                        style={{ background: 'none', border: 'none', color: '#1D4ED8', fontSize: '11px', fontWeight: 600, cursor: 'pointer' }}
                      >
                        + Add Box on Page {pageNum}
                      </button>
                    </div>
                    {selectedQ._crops.map((c, idx) => (
                      <div key={idx} style={{
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                        padding: '4px 8px',
                        background: selectedKey === `${selectedQ.id}:${idx}` ? '#E3ECFD' : '#F4F6FA',
                        border: '1px solid #DCE2EC',
                        borderRadius: '6px',
                        marginBottom: '4px',
                        fontSize: '11px',
                      }}>
                        <span
                          style={{ cursor: 'pointer', flex: 1 }}
                          onClick={() => { setPageNum(c.page || 1); setSelectedKey(`${selectedQ.id}:${idx}`); }}
                        >
                          p{c.page}: {c.w}×{c.h} @ ({c.x},{c.y})
                        </span>
                        <button
                          type="button"
                          onClick={() => handleDeleteCrop(selectedQ.id, idx)}
                          style={{ background: 'none', border: 'none', color: '#B42318', cursor: 'pointer', fontWeight: 700 }}
                        >
                          ✕
                        </button>
                      </div>
                    ))}
                  </div>

                  {/* Merge into another question */}
                  <div style={{ display: 'flex', gap: '6px', alignItems: 'center' }}>
                    <select
                      className="form-input"
                      style={{ padding: '5px 8px', fontSize: '11px', flex: 1 }}
                      value={mergeTargetId}
                      onChange={e => setMergeTargetId(e.target.value)}
                    >
                      <option value="">Merge into…</option>
                      {questions.filter(q => q.id !== selectedQ.id).map(q => (
                        <option key={q.id} value={q.id}>Q{q.questionNumber} (Part {q.part})</option>
                      ))}
                    </select>
                    <button
                      type="button"
                      disabled={!mergeTargetId}
                      onClick={handleMerge}
                      className="btn btn-secondary btn-sm"
                      style={{ fontSize: '11px', padding: '5px 10px' }}
                    >
                      Merge
                    </button>
                  </div>

                  <button
                    type="button"
                    onClick={() => handleDeleteQuestion(selectedQ)}
                    className="btn btn-danger btn-sm"
                    style={{ fontSize: '11px', padding: '6px 10px', width: '100%' }}
                  >
                    Delete Question Q{selectedQ.questionNumber}
                  </button>
                </div>
              )}
            </div>

            {/* Question List */}
            <div style={{ flex: 1, overflowY: 'auto', padding: '10px 12px' }}>
              <div style={{ fontSize: '11px', fontWeight: 700, color: '#526079', textTransform: 'uppercase', marginBottom: '8px' }}>
                All Questions ({questions.length})
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                {questions.map((q, qi) => {
                  const color = BOX_COLORS[qi % BOX_COLORS.length];
                  const active = q.id === selectedQId;
                  const prevQ = qi > 0 ? questions[qi - 1] : null;
                  const leadNum = parseInt(String(q.questionNumber || ''), 10);
                  const prevLead = prevQ ? parseInt(String(prevQ.questionNumber || ''), 10) : NaN;
                  const isEgPairFirst = q.part === 'MAIN' && (q.subChoice === 'a' || q.subChoice === 'b')
                    && (!prevQ || prevQ.part !== 'MAIN' || leadNum !== prevLead);
                  const showOrDivider = q.part === 'MAIN' && q.subChoice === 'b'
                    && prevQ && prevQ.part === 'MAIN' && leadNum === prevLead;
                  return (
                    <React.Fragment key={q.id}>
                      {isEgPairFirst && !Number.isNaN(leadNum) && (
                        <div style={{
                          fontSize: '10.5px',
                          fontWeight: 700,
                          color: '#526079',
                          padding: '6px 4px 2px',
                          display: 'flex',
                          justifyContent: 'space-between',
                          alignItems: 'center',
                        }}>
                          <span>Group Q{leadNum} ((a) Or (b))</span>
                          {q.unitNumber && <span>Unit {q.unitNumber}</span>}
                        </div>
                      )}
                      {showOrDivider && (
                        <div style={{
                          textAlign: 'center',
                          fontSize: '10px',
                          fontWeight: 700,
                          color: '#526079',
                          letterSpacing: '0.08em',
                          padding: '1px 0',
                        }}>
                          — OR —
                        </div>
                      )}
                      <button
                        type="button"
                        onClick={() => {
                          setSelectedQId(q.id);
                          if (q._crops.length > 0) {
                            setPageNum(q._crops[0].page || 1);
                            setSelectedKey(`${q.id}:0`);
                          } else {
                            setSelectedKey(null);
                          }
                        }}
                        style={{
                          display: 'flex',
                          justifyContent: 'space-between',
                          alignItems: 'center',
                          padding: '6px 10px',
                          borderRadius: '8px',
                          border: active ? `1.5px solid ${color}` : '1px solid #DCE2EC',
                          background: active ? `${color}14` : '#FFFFFF',
                          cursor: 'pointer',
                          textAlign: 'left',
                          fontSize: '12px',
                        }}
                      >
                        <span style={{ fontWeight: 700, color: '#0B1324' }}>
                          <span style={{ display: 'inline-block', width: 8, height: 8, borderRadius: '50%', background: color, marginRight: 6 }} />
                          Q{q.questionNumber} <span style={{ fontWeight: 400, color: '#526079' }}>({q.part})</span>
                          {dirtyQIds.has(q.id) && <span style={{ color: '#92600A', marginLeft: 4 }}>*</span>}
                        </span>
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: '4px', flexWrap: 'wrap', justifyContent: 'flex-end' }}>
                          {q.marks == null && (
                            <span style={{ fontSize: '9.5px', fontWeight: 700, padding: '1px 5px', borderRadius: '4px', background: '#FFF0C2', color: '#6A4600' }}>
                              Marks missing
                            </span>
                          )}
                          {q.unitNumber && (
                            <span style={{ fontSize: '9.5px', fontWeight: 600, padding: '1px 5px', borderRadius: '4px', background: '#E8EDF7', color: '#1D4ED8' }}>
                              U{q.unitNumber}
                            </span>
                          )}
                          {q.problemType && (
                            <span style={{ fontSize: '9.5px', fontWeight: 600, padding: '1px 5px', borderRadius: '4px', background: '#F4F6FA', color: '#526079', border: '1px solid #DCE2EC' }}>
                              {q.problemType}
                            </span>
                          )}
                          <span style={{ fontSize: '10px', color: 'var(--text-muted)' }}>
                            {q._crops.length} img
                          </span>
                          <span
                            className={q.co ? `co-chip co-chip-${q.co.replace(/\D/g, '') || '5'}` : 'chip chip-neutral'}
                            style={{ fontSize: '10px', padding: '1px 6px' }}
                          >
                            {q.co || 'No CO'}
                          </span>
                          <span
                            className={q.bloomLevel ? `bloom-chip bloom-${q.bloomLevel.toLowerCase()}` : 'chip chip-neutral'}
                            style={{ fontSize: '10px', padding: '1px 6px' }}
                          >
                            {q.bloomLevel || 'No Bloom'}
                          </span>
                        </span>
                      </button>
                    </React.Fragment>
                  );
                })}
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

export default CropReviewModal;
