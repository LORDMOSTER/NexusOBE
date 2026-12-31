import { DOMParser as PMDOMParser, DOMSerializer as PMDOMSerializer } from '@tiptap/pm/model';
import { inferSlotIdFromQNo, prepareExamHtmlForEditor } from './tiptapSlotExtensions';

/**
 * Formats a slotId like "B12b" or "A3" into a human label like "Q12(b)" or "Q3".
 */
export function formatSlotChipLabel(slotId) {
  if (!slotId) return '';
  const mBC = String(slotId).match(/^[BCM](\d+)([ab])$/i);
  if (mBC) return `Q${mBC[1]}(${mBC[2].toLowerCase()})`;
  if (/^[ABQ](\d+)$/i.test(slotId)) {
    const num = slotId.replace(/[^0-9]/g, '');
    return `Q${num}`;
  }
  return slotId;
}

/**
 * Resolves the slotId of a ProseMirror tableRow node (either from `data-slot` or column 0 Q.No).
 */
export function resolveRowSlotId(rowNode) {
  if (!rowNode || rowNode.type.name !== 'tableRow') return null;
  if (rowNode.attrs?.slot) return rowNode.attrs.slot;
  if (rowNode.childCount >= 2) {
    const firstCell = rowNode.child(0);
    if ((firstCell.attrs?.colspan || 1) === 1) {
      return inferSlotIdFromQNo(firstCell.textContent);
    }
  }
  return null;
}

/**
 * Serializes a single TipTap TableCell's inner content to clean text/JSON for `/api/exam/slot/edit`.
 */
function parseQuestionsCellToSlotContent(qCellNode, schema) {
  const serializer = PMDOMSerializer.fromSchema(schema);
  const domWrap = document.createElement('div');
  qCellNode.content.forEach((child) => {
    domWrap.appendChild(serializer.serializeNode(child));
  });
  domWrap.querySelectorAll('.nx-editor-only, [data-editor-only="true"], .nx-eg-choice-marks').forEach((el) => el.remove());

  // Check for atomic McqBlock inside question cell
  const mcqHolder = domWrap.querySelector('div[data-type="mcq-block"]');
  if (mcqHolder) {
    let options = [];
    try {
      options = JSON.parse(mcqHolder.getAttribute('data-options-json') || '[]');
    } catch {
      options = [];
    }
    if (!Array.isArray(options) || options.length === 0) {
      options = Array.from(mcqHolder.querySelectorAll('.nx-mcq-option')).map((el, idx) => ({
        label: el.getAttribute('data-label') || ['A', 'B', 'C', 'D'][idx] || String(idx + 1),
        text: (el.querySelector('.nx-mcq-opt-text')?.textContent || el.textContent || '')
          .replace(/^\([A-D]\)\s*/i, '')
          .trim(),
      }));
    }
    const stem = mcqHolder.getAttribute('data-stem')
      || (mcqHolder.querySelector('.nx-mcq-stem')?.textContent || '').trim();
    return {
      stem,
      subparts: [],
      table: null,
      options,
      correctLabel: mcqHolder.getAttribute('data-correct-label') || 'A',
      explanation: mcqHolder.getAttribute('data-explanation') || '',
    };
  }

  // Extract embedded SlotDataTable if present
  let table = null;
  const subTableHolder = domWrap.querySelector('div[data-type="slot-data-table"]');
  if (subTableHolder) {
    try {
      const parsed = JSON.parse(subTableHolder.getAttribute('data-table-json') || '{}');
      if (Array.isArray(parsed.headers) || Array.isArray(parsed.rows)) {
        table = { headers: parsed.headers || [], rows: parsed.rows || [] };
      }
    } catch {
      table = null;
    }
  }

  // Extract sub-part blocks (SubPart nodes) and plain <p> stems
  const subparts = [];
  const stemLines = [];

  Array.from(domWrap.querySelectorAll('div[data-subpart="true"], p')).forEach((el) => {
    if (el.tagName === 'P' && el.closest('div[data-subpart="true"]')) return;
    const clone = el.cloneNode(true);
    clone.querySelectorAll('span[data-type="inline-math"]').forEach((mEl) => {
      const latex = mEl.getAttribute('data-latex') || mEl.textContent || '';
      mEl.replaceWith(document.createTextNode(latex.startsWith('$') ? latex : `$${latex}$`));
    });

    if (el.getAttribute('data-subpart') === 'true') {
      const textEl = clone.querySelector('span[data-subpart-text]') || clone;
      const spText = (textEl.textContent || '').replace(/\s+/g, ' ').trim();
      const spMarks = parseInt(el.getAttribute('data-marks') || '0', 10) || 0;
      if (spText || spMarks > 0) {
        subparts.push({ text: spText, marks: spMarks });
      }
      return;
    }

    const line = (clone.textContent || '').replace(/\s+/g, ' ').trim();
    if (!line) return;
    const spMatch = line.match(/^(\([ivx]+\)|\([a-z0-9]+\))\s+(.+?)\s*\((\d+)\)\s*$/i);
    if (spMatch) {
      subparts.push({
        text: spMatch[2].trim(),
        marks: parseInt(spMatch[3], 10),
      });
    } else {
      stemLines.push(line);
    }
  });

  // Extract embedded FigureBlock if present
  let figure = null;
  const figHolder = domWrap.querySelector('figure[data-type="figure-block"], div[data-type="figure-block"]');
  if (figHolder) {
    const rawFid = figHolder.getAttribute('data-figure-id');
    const fidNum = rawFid ? Number(rawFid) : null;
    figure = {
      figureId: rawFid && !Number.isNaN(fidNum) ? fidNum : rawFid,
      caption: figHolder.getAttribute('data-caption') || '',
      widthSize: figHolder.getAttribute('data-width-size') || 'M',
      widthPercent: parseInt(figHolder.getAttribute('data-width-percent') || '65', 10) || 65,
      alignment: figHolder.getAttribute('data-alignment') || 'center',
      factsConfirmed: figHolder.getAttribute('data-facts-confirmed') === 'true',
      src: figHolder.getAttribute('data-src') || '',
      title: figHolder.getAttribute('data-title') || '',
    };
  }

  return {
    stem: stemLines.join(' ').trim(),
    subparts,
    table,
    figure,
  };
}

/**
 * Extracts full slot metadata, current JSON content, and other slots' plain text from TipTap.
 */
export function extractSlotFromEditor(editor, targetSlotId, examPlan = null) {
  if (!editor || !targetSlotId) return null;
  const { doc, schema } = editor.state;

  const rowsInfo = [];
  doc.descendants((node, pos) => {
    if (node.type.name === 'tableRow') {
      rowsInfo.push({ node, pos, slotId: resolveRowSlotId(node) });
      return false;
    }
    return true;
  });

  let targetIdx = rowsInfo.findIndex((r) => r.slotId === targetSlotId);
  if (targetIdx === -1) return null;

  const targetRow = rowsInfo[targetIdx].node;
  const qCell = targetRow.childCount >= 2 ? targetRow.child(1) : null;
  const qNo = targetRow.childCount >= 1 ? targetRow.child(0).textContent.trim() : targetSlotId;

  // Read CO, K-level, Marks from this row (or sibling (a) row if (b) relies on rowspan=3)
  let co = '';
  let bloomLevel = '';
  let marks = 0;

  if (targetRow.childCount >= 5) {
    co = targetRow.child(2).textContent.trim();
    bloomLevel = targetRow.child(3).textContent.trim();
    marks = parseInt(targetRow.child(4).textContent.trim(), 10) || 0;
  } else if (/^[BCM]\d+b$/i.test(targetSlotId)) {
    const pairAId = `${targetSlotId.slice(0, -1)}a`;
    const pairARow = rowsInfo.find((r) => r.slotId === pairAId);
    if (pairARow && pairARow.node.childCount >= 5) {
      co = pairARow.node.child(2).textContent.trim();
      bloomLevel = pairARow.node.child(3).textContent.trim();
      marks = parseInt(pairARow.node.child(4).textContent.trim(), 10) || 0;
    }
  }

  // Fill from examPlan fallback if cells were empty
  const planned = examPlan?.slots?.find((s) => s.id === targetSlotId);
  if (!co && planned?.co) co = planned.co;
  if (!bloomLevel && planned?.bloomLevel) bloomLevel = planned.bloomLevel;
  if (!marks && planned?.marks) marks = planned.marks;

  const currentSlot = qCell ? parseQuestionsCellToSlotContent(qCell, schema) : { stem: '', subparts: [], table: null };

  // Collect all other slots' text for duplicate guard
  const otherSlotTexts = [];
  rowsInfo.forEach((r) => {
    if (!r.slotId || r.slotId === targetSlotId || r.slotId.endsWith('-or')) return;
    if (r.node.childCount >= 2) {
      const txt = r.node.child(1).textContent.replace(/\s+/g, ' ').trim();
      if (txt) otherSlotTexts.push(txt);
    }
  });

  return {
    slotId: targetSlotId,
    qNo: qNo || planned?.qNo || targetSlotId,
    co,
    bloomLevel,
    marks,
    unit: planned?.unit || null,
    topic: planned?.topic || '',
    currentSlot,
    currentPlainText: qCell ? qCell.textContent.replace(/\s+/g, ' ').trim() : '',
    otherSlotTexts,
  };
}

/**
 * Extracts all non-OR question slots (up to maxSlots) for paper-wide Repeat Radar scan.
 */
export function extractAllSlotsForScan(editor, maxSlots = 40) {
  if (!editor) return [];
  const { doc } = editor.state;
  const list = [];
  doc.descendants((node) => {
    if (list.length >= maxSlots) return false;
    if (node.type.name === 'tableRow') {
      const sid = resolveRowSlotId(node);
      if (sid && !sid.endsWith('-or') && node.childCount >= 2) {
        const txt = node.child(1).textContent.replace(/\s+/g, ' ').trim();
        if (txt) list.push({ slotId: sid, text: txt });
      }
      return false;
    }
    return true;
  });
  return list;
}

/**
 * Replaces ONLY the targeted slot row's Questions cell (and K-level / Marks cells if changed)
 * inside a single undoable ProseMirror transaction.
 */
export function replaceSlotInEditor(editor, targetSlotId, renderedInnerHtml, nextBloom = null, nextMarks = null, nextCo = null) {
  if (!editor || !targetSlotId) return false;
  const { state, view } = editor;
  const { doc, schema } = state;

  const preparedHtml = prepareExamHtmlForEditor(`<div>${renderedInnerHtml || ''}</div>`);
  const wrapper = document.createElement('div');
  wrapper.innerHTML = preparedHtml;
  const innerRoot = wrapper.firstElementChild || wrapper;

  const rowsInfo = [];
  doc.descendants((node, pos) => {
    if (node.type.name === 'tableRow') {
      rowsInfo.push({ node, pos, slotId: resolveRowSlotId(node) });
      return false;
    }
    return true;
  });

  const targetRowInfo = rowsInfo.find((r) => r.slotId === targetSlotId);
  if (!targetRowInfo || targetRowInfo.node.childCount < 2) return false;

  const parser = PMDOMParser.fromSchema(schema);
  const parsedFragment = parser.parseSlice(innerRoot).content;
  if (!parsedFragment || parsedFragment.size === 0) return false;

  // Locate exact cell positions inside targetRow
  const rowPos = targetRowInfo.pos;
  const cellOffset = rowPos + 1;
  const cell0Size = targetRowInfo.node.child(0).nodeSize;
  const qCellStart = cellOffset + cell0Size + 1;
  const qCellEnd = cellOffset + cell0Size + targetRowInfo.node.child(1).nodeSize - 1;

  let tr = state.tr;
  tr = tr.replaceWith(qCellStart, qCellEnd, parsedFragment);

  const metaRow = targetRowInfo.node.childCount >= 5
    ? targetRowInfo
    : (/^[BCM]\d+b$/i.test(targetSlotId) ? rowsInfo.find((r) => r.slotId === `${targetSlotId.slice(0, -1)}a`) : null);

  if (metaRow && metaRow.node.childCount >= 5) {
    // Update CO cell (col 2) if explicitly overridden
    if (nextCo) {
      let cCellStart = tr.mapping.map(metaRow.pos + 1);
      for (let i = 0; i < 2; i++) {
        cCellStart += tr.doc.nodeAt(cCellStart)?.nodeSize || metaRow.node.child(i).nodeSize;
      }
      const mappedCNode = tr.doc.nodeAt(cCellStart);
      if (mappedCNode) {
        const innerFrom = cCellStart + 1;
        const innerTo = cCellStart + mappedCNode.nodeSize - 1;
        const pNode = schema.nodes.paragraph.create(null, schema.text(nextCo));
        tr = tr.replaceWith(innerFrom, innerTo, pNode);
      }
    }
    // Update K-level cell (col 3) if changed
    if (nextBloom) {
      let kCellStart = tr.mapping.map(metaRow.pos + 1);
      for (let i = 0; i < 3; i++) {
        kCellStart += tr.doc.nodeAt(kCellStart)?.nodeSize || metaRow.node.child(i).nodeSize;
      }
      const mappedKNode = tr.doc.nodeAt(kCellStart);
      if (mappedKNode) {
        const innerFrom = kCellStart + 1;
        const innerTo = kCellStart + mappedKNode.nodeSize - 1;
        const pNode = schema.nodes.paragraph.create(null, schema.text(nextBloom));
        tr = tr.replaceWith(innerFrom, innerTo, pNode);
      }
    }
    // Update Marks cell (col 4) if changed
    if (nextMarks != null) {
      let mCellStart = tr.mapping.map(metaRow.pos + 1);
      for (let i = 0; i < 4; i++) {
        mCellStart += tr.doc.nodeAt(mCellStart)?.nodeSize || metaRow.node.child(i).nodeSize;
      }
      const mappedMNode = tr.doc.nodeAt(mCellStart);
      if (mappedMNode) {
        const innerFrom = mCellStart + 1;
        const innerTo = mCellStart + mappedMNode.nodeSize - 1;
        const pNode = schema.nodes.paragraph.create(null, schema.text(String(nextMarks)));
        tr = tr.replaceWith(innerFrom, innerTo, pNode);
      }
    }
  }

  tr.setMeta('addToHistory', true);
  view.dispatch(tr);
  return true;
}

/**
 * Computes real-time OBE Compliance summary from the current TipTap document +
 * the active ExamPlan + stored per-slot metadata (attempts, similarity, violations).
 */
export function computeLiveCompliance(editor, examPlan, slotMetaMap = {}, fallbackReport = null) {
  if (!editor && fallbackReport) return fallbackReport;
  if (!editor) return null;

  const { doc } = editor.state;
  const rowsInfo = [];
  doc.descendants((node, pos) => {
    if (node.type.name === 'tableRow') {
      rowsInfo.push({ node, pos, slotId: resolveRowSlotId(node) });
      return false;
    }
    return true;
  });

  const maxK1K2Rule = examPlan?.effectiveMaxK1K2Percent ?? fallbackReport?.maxK1K2PercentRule ?? 40.0;
  const minK3PlusRule = examPlan?.effectiveMinK3PlusPercent ?? fallbackReport?.minK3PlusPercentRule ?? 60.0;
  const dupThreshold = fallbackReport?.duplicateThresholdUsed ?? 0.82;

  const marksPerBloom = { K1: 0, K2: 0, K3: 0, K4: 0, K5: 0, K6: 0 };
  const percentPerBloom = { K1: 0, K2: 0, K3: 0, K4: 0, K5: 0, K6: 0 };
  const marksPerCo = {};
  const unitCoverage = {};
  const wordsByPart = {};
  const slotLogs = [];
  const countedPairs = new Set();

  let totalMarks = 0;
  let duplicateCount = 0;
  let needsReviewCount = 0;

  rowsInfo.forEach((r) => {
    const slotId = r.slotId;
    if (!slotId || slotId.endsWith('-or')) return;
    if (r.node.childCount < 2) return;

    const qNo = r.node.child(0).textContent.trim();
    const qText = r.node.child(1).textContent.replace(/\s+/g, ' ').trim();
    const rowWords = qText ? qText.split(/\s+/).filter(Boolean).length : 0;
    let co = '';
    let bloom = '';
    let marks = 0;

    if (r.node.childCount >= 5) {
      co = r.node.child(2).textContent.trim();
      bloom = r.node.child(3).textContent.trim().toUpperCase();
      marks = parseInt(r.node.child(4).textContent.trim(), 10) || 0;
    } else if (/^[BC]\d+b$/i.test(slotId)) {
      const aRow = rowsInfo.find((x) => x.slotId === `${slotId.slice(0, -1)}a`);
      if (aRow && aRow.node.childCount >= 5) {
        co = aRow.node.child(2).textContent.trim();
        bloom = aRow.node.child(3).textContent.trim().toUpperCase();
        marks = parseInt(aRow.node.child(4).textContent.trim(), 10) || 0;
      }
    }

    const planned = examPlan?.slots?.find((s) => s.id === slotId);
    const meta = slotMetaMap[slotId] || {};
    const unit = planned?.unit || meta.unit || 0;
    const part = planned?.part || (slotId.startsWith('A') ? 'A' : slotId.startsWith('C') ? 'C' : 'B');
    if (!wordsByPart[part]) wordsByPart[part] = [];
    wordsByPart[part].push(rowWords);
    const pairId = planned?.pairId || (/^[BC]\d+[ab]$/i.test(slotId) ? slotId.slice(0, -1) : null);

    // Light real-time manual edit checks merged with backend audit violations
    const liveViolations = Array.isArray(meta.violations) ? [...meta.violations] : [];
    const liveWarningCodes = Array.isArray(meta.warningCodes) ? [...meta.warningCodes] : [];
    const liveWarnings = Array.isArray(meta.warnings) ? [...meta.warnings] : [];
    if (!qText || qText.startsWith('[QUESTION_')) {
      if (!liveViolations.some((v) => v.includes('empty') || v.includes('placeholder'))) {
        liveViolations.push('Question slot has empty or placeholder text.');
      }
    } else if (part === 'A') {
      const words = qText.split(/\s+/).filter(Boolean).length;
      if (words > 25 && !liveViolations.some((v) => v.includes('25 words'))) {
        liveViolations.push(`Part A exceeds 25 words (${words} words).`);
      }
    }

    // Soft check: calculation verbs with missing numeric data and no attached figure or table
    let hasVisualMedia = false;
    r.node.child(1).descendants((child) => {
      if (child.type.name === 'figureBlock' || child.type.name === 'table') {
        hasVisualMedia = true;
        return false;
      }
      return true;
    });
    if (!hasVisualMedia && /\b(calculate|find|determine|compute)\b/i.test(qText)) {
      const valMatches = qText.match(/[-+]?\d+(?:\.\d+)?\s*(?:v|mv|kv|a|ma|ka|ohm|kohm|mohm|hz|khz|mhz|ghz|w|kw|mw|j|kj|mj|s|ms|us|ns|m|cm|mm|km|kg|g|mg|k|c|f|n|kn|pa|kpa|mpa|gpa|rad|deg|bit|bits|byte|bytes|kb|mb|gb|tb|bps|kbps|mbps|gbps|rpm|db|%|Ω)\b/gi) || [];
      if (valMatches.length < 2 && !liveWarningCodes.includes('NUMERIC_DATA_MISSING')) {
        liveWarningCodes.push('NUMERIC_DATA_MISSING');
        liveWarnings.push('Calculation verb used without enough numerical data, a table, or an attached figure.');
      }
    }

    const maxSim = typeof meta.maxSimilarity === 'number' ? meta.maxSimilarity : 0;
    const isDup = maxSim >= dupThreshold;
    const needsRev = Boolean(meta.needsReview || liveViolations.length > 0);
    if (isDup) duplicateCount++;
    if (needsRev) needsReviewCount++;

    slotLogs.push({
      slotId,
      part,
      qNo,
      unit,
      co: co || planned?.co || '',
      bloomLevel: bloom || planned?.bloomLevel || '',
      marks: marks || planned?.marks || 0,
      subMarks: planned?.subMarks || [],
      topic: planned?.topic || meta.topic || '',
      attempts: meta.attempts || 1,
      finalValid: liveViolations.length === 0 && !meta.needsReview,
      needsReview: needsRev,
      violations: liveViolations,
      warningCodes: liveWarningCodes,
      warnings: liveWarnings,
      maxSimilarity: maxSim,
      matchedDuplicate: meta.matchedDuplicate || null,
    });

    const logicalCount = !pairId || !countedPairs.has(pairId);
    if (pairId) countedPairs.add(pairId);
    if (logicalCount) {
      const effectiveMarks = marks || planned?.marks || 0;
      totalMarks += effectiveMarks;
      const kKey = /^K[1-6]$/.test(bloom) ? bloom : (planned?.bloomLevel || 'K1');
      marksPerBloom[kKey] = (marksPerBloom[kKey] || 0) + effectiveMarks;
      const cKey = co || planned?.co;
      if (cKey) marksPerCo[cKey] = (marksPerCo[cKey] || 0) + effectiveMarks;
      if (unit) unitCoverage[unit] = (unitCoverage[unit] || 0) + 1;
    }
  });

  const k12 = (marksPerBloom.K1 || 0) + (marksPerBloom.K2 || 0);
  const k3Plus = Math.max(0, totalMarks - k12);
  const actualK1K2Percent = totalMarks > 0 ? Math.round((k12 * 1000) / totalMarks) / 10 : 0;
  const actualK3PlusPercent = totalMarks > 0 ? Math.round((k3Plus * 1000) / totalMarks) / 10 : 0;

  if (totalMarks > 0) {
    Object.keys(marksPerBloom).forEach((k) => {
      percentPerBloom[k] = Math.round((marksPerBloom[k] * 1000) / totalMarks) / 10;
    });
  }

  const bloomRuleSatisfied =
    actualK1K2Percent <= maxK1K2Rule + 1e-6 &&
    actualK3PlusPercent >= minK3PlusRule - 1e-6;

  return {
    examType: examPlan?.examType || fallbackReport?.examType || '',
    pattern: examPlan?.pattern || fallbackReport?.pattern || 1,
    totalMarks,
    maxK1K2PercentRule: maxK1K2Rule,
    minK3PlusPercentRule: minK3PlusRule,
    actualK1K2Percent,
    actualK3PlusPercent,
    bloomRuleSatisfied,
    relaxations: examPlan?.ruleRelaxations || fallbackReport?.relaxations || [],
    marksPerBloom,
    percentPerBloom,
    marksPerCo,
    unitCoverage,
    duplicateCount,
    needsReviewCount,
    overallNeedsReview: needsReviewCount > 0,
    duplicateThresholdUsed: dupThreshold,
    avgWordsPerPart: Object.fromEntries(
      Object.entries(wordsByPart).map(([pk, arr]) => [
        pk,
        arr.length ? Math.round((arr.reduce((a, b) => a + b, 0) / arr.length) * 10) / 10 : 0,
      ])
    ),
    maxWordsPerPart: Object.fromEntries(
      Object.entries(wordsByPart).map(([pk, arr]) => [pk, arr.length ? Math.max(...arr) : 0])
    ),
    slotLogs,
  };
}

/**
 * Counts all FigureBlock nodes currently placed inside the TipTap paper.
 */
export function countFiguresInEditor(editor) {
  if (!editor) return 0;
  let count = 0;
  editor.state.doc.descendants((node) => {
    if (node.type.name === 'figureBlock') count += 1;
  });
  return count;
}

/**
 * Lists selectable non-OR question slots currently inside the TipTap table.
 */
export function listEditorQuestionSlots(editor) {
  if (!editor) return [];
  const out = [];
  editor.state.doc.descendants((node) => {
    if (node.type.name === 'tableRow') {
      const sid = resolveRowSlotId(node);
      if (sid && !sid.endsWith('-or')) {
        const qNo = node.childCount >= 1 ? node.child(0).textContent.trim() : sid;
        out.push({ slotId: sid, label: formatSlotChipLabel(sid) || qNo });
      }
      return false;
    }
    return true;
  });
  return out;
}

/**
 * Inserts (or replaces) a FigureBlock inside the target slot's Question cell,
 * placed directly under the stem paragraphs and ABOVE any sub-parts or sub-tables.
 */
export function insertFigureIntoSlot(editor, targetSlotId, figAttrs) {
  if (!editor || !targetSlotId || !figAttrs) return false;
  const { state, view } = editor;
  const { doc, schema } = state;
  const figureType = schema.nodes.figureBlock;
  if (!figureType) return false;

  const rowsInfo = [];
  doc.descendants((node, pos) => {
    if (node.type.name === 'tableRow') {
      rowsInfo.push({ node, pos, slotId: resolveRowSlotId(node) });
      return false;
    }
    return true;
  });

  const targetRowInfo = rowsInfo.find((r) => r.slotId === targetSlotId);
  if (!targetRowInfo || targetRowInfo.node.childCount < 2) return false;

  const qCellNode = targetRowInfo.node.child(1);
  const qCellContentStart = targetRowInfo.pos + 1 + targetRowInfo.node.child(0).nodeSize + 1;

  // Locate existing figureBlock (replace) OR position immediately after last stem paragraph & before first subPart/table
  let existingFrom = null;
  let existingTo = null;
  let insertPos = qCellContentStart;
  let offset = 0;

  qCellNode.forEach((child) => {
    const childStart = qCellContentStart + offset;
    const childEnd = childStart + child.nodeSize;
    if (child.type.name === 'figureBlock' && existingFrom === null) {
      existingFrom = childStart;
      existingTo = childEnd;
    } else if (child.type.name === 'paragraph' && existingFrom === null) {
      // Advance insertPos past stem paragraphs (unless an existing subPart/slotDataTable was already crossed)
      insertPos = childEnd;
    }
    offset += child.nodeSize;
  });

  // If no existing figureBlock, re-scan to place strictly before the first subPart or slotDataTable
  if (existingFrom === null) {
    let off = 0;
    let firstSpecialPos = null;
    qCellNode.forEach((child) => {
      const cStart = qCellContentStart + off;
      if (firstSpecialPos === null && (child.type.name === 'subPart' || child.type.name === 'slotDataTable')) {
        firstSpecialPos = cStart;
      }
      off += child.nodeSize;
    });
    if (firstSpecialPos !== null) {
      insertPos = firstSpecialPos;
    }
  }

  const figNode = figureType.create({
    figureId: figAttrs.figureId ?? figAttrs.id ?? null,
    src: figAttrs.src || figAttrs.imageUrl || (figAttrs.figureId ? `/api/figures/${figAttrs.figureId}/image` : ''),
    title: figAttrs.title || '',
    caption: figAttrs.caption != null ? figAttrs.caption : (figAttrs.title || ''),
    figureNumber: 1,
    widthSize: figAttrs.widthSize || 'M',
    widthPercent: figAttrs.widthPercent || 65,
    alignment: figAttrs.alignment || 'center',
    factsConfirmed: Boolean(figAttrs.factsConfirmed),
    generated: Boolean(figAttrs.generated),
    verifiedByFaculty: Boolean(figAttrs.verifiedByFaculty),
  });

  let tr = state.tr;
  if (existingFrom !== null && existingTo !== null) {
    tr = tr.replaceWith(existingFrom, existingTo, figNode);
  } else {
    tr = tr.insert(insertPos, figNode);
  }
  tr.setMeta('addToHistory', true);
  view.dispatch(tr);
  return true;
}

/**
 * Removes any FigureBlock attached to the target slot row.
 */
export function removeFigureFromSlot(editor, targetSlotId) {
  if (!editor || !targetSlotId) return false;
  const { state, view } = editor;
  const { doc } = state;

  let targetRowInfo = null;
  doc.descendants((node, pos) => {
    if (node.type.name === 'tableRow') {
      if (resolveRowSlotId(node) === targetSlotId) {
        targetRowInfo = { node, pos };
        return false;
      }
      return false;
    }
    return true;
  });

  if (!targetRowInfo || targetRowInfo.node.childCount < 2) return false;
  const qCellNode = targetRowInfo.node.child(1);
  const qCellContentStart = targetRowInfo.pos + 1 + targetRowInfo.node.child(0).nodeSize + 1;

  const ranges = [];
  let off = 0;
  qCellNode.forEach((child) => {
    if (child.type.name === 'figureBlock') {
      ranges.push([qCellContentStart + off, qCellContentStart + off + child.nodeSize]);
    }
    off += child.nodeSize;
  });

  if (ranges.length === 0) return false;
  let tr = state.tr;
  for (let i = ranges.length - 1; i >= 0; i--) {
    tr = tr.delete(ranges[i][0], ranges[i][1]);
  }
  tr.setMeta('addToHistory', true);
  view.dispatch(tr);
  return true;
}
