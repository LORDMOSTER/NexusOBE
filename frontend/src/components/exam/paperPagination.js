import { Plugin, PluginKey } from '@tiptap/pm/state';
import { Decoration, DecorationSet } from '@tiptap/pm/view';

export const PAGE_WIDTH_MM = 210;
export const PAGE_HEIGHT_MM = 297;
export const MARGIN_MM = 18;
export const USABLE_HEIGHT_MM = PAGE_HEIGHT_MM - MARGIN_MM * 2; // 261mm
export const PAGE_GAP_PX = 24;

// Shared layout thresholds (mirrors nexus.layout.* backend config)
export const DEFAULT_MIN_FRAGMENT_PERCENT = 15;
export const DEFAULT_MAX_FIGURE_HEIGHT_PERCENT = 30;
export const DEFAULT_LOW_FILL_WARN_PERCENT = 60;

const WIDTH_PCT_BY_SIZE = { S: 40, M: 65, L: 90 };

let cachedMetrics = null;

/**
 * Measures CSS millimeter-to-pixel conversion in the active browser document
 * so A4 (210x297mm) and 18mm margins match CSS rules without drift.
 */
export function measureMmGeometry(force = false) {
  if (typeof window === 'undefined' || typeof document === 'undefined') {
    const pxPerMm = 96 / 25.4;
    return {
      pxPerMm,
      pageWidthPx: PAGE_WIDTH_MM * pxPerMm,
      pageHeightPx: PAGE_HEIGHT_MM * pxPerMm,
      marginPx: MARGIN_MM * pxPerMm,
      usableHeightPx: USABLE_HEIGHT_MM * pxPerMm,
      pageGapPx: PAGE_GAP_PX,
    };
  }
  if (cachedMetrics && !force) return cachedMetrics;

  const probe = document.createElement('div');
  probe.style.cssText =
    'position:fixed;left:-99999px;top:-99999px;visibility:hidden;pointer-events:none;' +
    `width:${PAGE_WIDTH_MM}mm;height:${PAGE_HEIGHT_MM}mm;padding:${MARGIN_MM}mm;box-sizing:border-box;`;
  document.body.appendChild(probe);
  const rect = probe.getBoundingClientRect();
  const cs = window.getComputedStyle(probe);
  const padTop = parseFloat(cs.paddingTop) || (MARGIN_MM * 96) / 25.4;
  document.body.removeChild(probe);

  const pageWidthPx = rect.width || (PAGE_WIDTH_MM * 96) / 25.4;
  const pageHeightPx = rect.height || (PAGE_HEIGHT_MM * 96) / 25.4;
  const marginPx = padTop;
  const usableHeightPx = Math.max(200, pageHeightPx - marginPx * 2);

  cachedMetrics = {
    pxPerMm: pageHeightPx / PAGE_HEIGHT_MM,
    pageWidthPx,
    pageHeightPx,
    marginPx,
    usableHeightPx,
    pageGapPx: PAGE_GAP_PX,
  };
  return cachedMetrics;
}

/**
 * Resolves a canonical slot group ID ("Q1".."Q16") from row attributes or column 0 text.
 */
export function resolveDomRowGroup(tr) {
  if (!tr) return null;
  const explicitGroup = tr.getAttribute('data-slot-group');
  if (explicitGroup) return explicitGroup;
  const slotId = tr.getAttribute('data-slot') || '';
  const mSlot = slotId.match(/^[ABCQM](\d+)/i);
  if (mSlot) return `Q${mSlot[1]}`;
  const firstCell = tr.querySelector(':scope > td, :scope > th');
  if (firstCell && !firstCell.hasAttribute('colspan')) {
    const mTxt = (firstCell.textContent || '').trim().match(/^(\d{1,2})\b/);
    if (mTxt) return `Q${mTxt[1]}`;
  }
  return null;
}

function estimateLineCount(el, lineHeightPx) {
  if (!el) return 0;
  const h = el.getBoundingClientRect().height || 0;
  const lh = Math.max(12, lineHeightPx || 21);
  return Math.max(1, Math.round(h / lh));
}

/**
 * Breaks a single question row's Question cell (`td:nth-child(2)`) into atomic vertical chunks:
 *  - Stem paragraphs (including bilingual Tamil translation line attached)
 *  - Figure block (image + figcaption ALWAYS paired atomically)
 *  - Individual sub-part rows `(i)`, `(ii)`... (NEVER split inside a single sub-part)
 *  - Nested data tables (splitting between body <tr> rows only when taller than a full page)
 */
function measureCellStructure(tr, cellPadPx = 10, lineHeightPx = 21) {
  const fallback = {
    height: tr.getBoundingClientRect().height || 36,
    padY: cellPadPx,
    chunks: [],
    subpartCount: 0,
    figures: [],
    lineHeightPx,
  };
  const cells = Array.from(tr.children).filter((c) => c.tagName === 'TD' || c.tagName === 'TH');
  const qCell = cells[1] || cells[0];
  if (!qCell) return fallback;

  const cs = typeof window !== 'undefined' ? window.getComputedStyle(qCell) : null;
  const padTop = cs ? parseFloat(cs.paddingTop) || 5 : 5;
  const padBottom = cs ? parseFloat(cs.paddingBottom) || 5 : 5;
  const lh = cs ? parseFloat(cs.lineHeight) || lineHeightPx : lineHeightPx;
  const padY = padTop + padBottom + 2;

  const children = Array.from(qCell.children).filter(
    (el) => !el.classList?.contains('nx-editor-only') && !el.hasAttribute?.('data-editor-only')
  );
  const chunks = [];
  const figures = [];
  let subpartCount = 0;

  for (let idx = 0; idx < children.length; idx++) {
    const el = children[idx];
    const tag = el.tagName?.toUpperCase() || '';
    const isSubpart = el.getAttribute?.('data-subpart') === 'true' || el.classList?.contains('nx-subpart-row');
    const isFigure = el.getAttribute?.('data-type') === 'figure-block' || tag === 'FIGURE';
    const isDataTableWrap = el.getAttribute?.('data-type') === 'slot-data-table' || el.classList?.contains('nx-slot-subtable');

    if (isSubpart) subpartCount += 1;

    const r = el.getBoundingClientRect();
    let h = r.height || 0;
    const style = typeof window !== 'undefined' ? window.getComputedStyle(el) : null;
    const mt = style ? parseFloat(style.marginTop) || 0 : 0;
    const mb = style ? parseFloat(style.marginBottom) || 0 : 0;
    h += mt + mb;

    // Attach trailing bilingual `.nx-ta-line` directly to its preceding subpart/paragraph
    const attachedEls = [el];
    if (idx + 1 < children.length && children[idx + 1].classList?.contains('nx-ta-line')) {
      const taEl = children[idx + 1];
      const taR = taEl.getBoundingClientRect();
      h += taR.height || 0;
      attachedEls.push(taEl);
      idx += 1;
    }

    if (isFigure) {
      const sizeAttr = (el.getAttribute('data-width-size') || 'M').toUpperCase();
      const widthPct = parseInt(el.getAttribute('data-width-percent') || String(WIDTH_PCT_BY_SIZE[sizeAttr] || 65), 10);
      const figId = el.getAttribute('data-figure-id') || '';
      const imgEl = el.querySelector('img');
      const imgH = imgEl ? imgEl.getBoundingClientRect().height || 0 : Math.max(0, h - 18);
      figures.push({
        chunkIndex: chunks.length,
        figureId: figId,
        widthSize: ['S', 'M', 'L'].includes(sizeAttr) ? sizeAttr : 'M',
        widthPercent: widthPct,
        imgHeightPx: imgH,
        slotId: tr.getAttribute('data-slot') || '',
      });
    }

    let tableInfo = null;
    if (isDataTableWrap) {
      const tbl = tag === 'TABLE' ? el : el.querySelector('table');
      if (tbl) {
        const tRows = Array.from(tbl.querySelectorAll('tr'));
        const hasHeader = tRows.length > 1 && (tRows[0].querySelector('th') || (tRows[0].children[0]?.style?.fontWeight === 'bold'));
        const headerH = hasHeader ? (tRows[0].getBoundingClientRect().height || 22) : 0;
        const bodyRowHeights = (hasHeader ? tRows.slice(1) : tRows).map((rEl) => rEl.getBoundingClientRect().height || 22);
        tableInfo = { hasHeader, headerH, bodyRowHeights };
      }
    }

    chunks.push({
      domIndex: chunks.length,
      kind: isSubpart ? 'subpart' : (isFigure ? 'figure' : (isDataTableWrap ? 'table' : 'text')),
      elements: attachedEls,
      height: Math.max(18, h),
      lines: estimateLineCount(el, lh),
      tableInfo,
    });
  }

  return {
    height: Math.max(tr.getBoundingClientRect().height || 36, chunks.reduce((s, c) => s + c.height, padY)),
    padY,
    chunks,
    subpartCount,
    figures,
    lineHeightPx: lh,
  };
}

/**
 * Classifies top-level exam table rows into structured question groups and headings.
 */
export function groupExamTableRows(rows) {
  const cleanRows = Array.from(rows || []).filter(
    (tr) => tr && tr.tagName === 'TR' && !tr.classList.contains('nx-pm-page-spacer')
  );

  const blocks = [];
  let i = 0;
  while (i < cleanRows.length) {
    const tr = cleanRows[i];
    const cells = Array.from(tr.children).filter((c) => c.tagName === 'TD' || c.tagName === 'TH');
    const rowKind = tr.getAttribute('data-row-kind') || '';
    const isHeaderRow = rowKind === 'col-header' || (cells.length > 0 && cells.every((c) => c.tagName === 'TH'));

    if (isHeaderRow) {
      const rRect = tr.getBoundingClientRect();
      blocks.push({
        type: 'col-header',
        keepWithNext: true,
        rows: [tr],
        rowIndices: [i],
        height: rRect.height || 30,
        firstRow: tr,
      });
      i += 1;
      continue;
    }

    const rowText = (tr.textContent || '').replace(/\s+/g, ' ').trim();
    const isPartHeading =
      rowKind === 'part-heading' ||
      (cells.length === 1 && (cells[0].colSpan || 1) >= 4 && /^(?:PART\s+[ABC]|QUIZ\b)/i.test(rowText));

    if (isPartHeading) {
      const rRect = tr.getBoundingClientRect();
      blocks.push({
        type: 'part-heading',
        keepWithNext: true,
        partLabel: rowText,
        rows: [tr],
        rowIndices: [i],
        height: rRect.height || 28,
        firstRow: tr,
      });
      i += 1;
      continue;
    }

    // Question group: check if (a) is followed by Or + (b)
    const grp = resolveDomRowGroup(tr);
    const hasRowSpan3 = cells.some((c) => parseInt(c.getAttribute('rowspan') || '1', 10) >= 3);
    const roleA = tr.getAttribute('data-slot-role') === 'a' || hasRowSpan3;
    const next1 = i + 1 < cleanRows.length ? cleanRows[i + 1] : null;
    const next2 = i + 2 < cleanRows.length ? cleanRows[i + 2] : null;
    const next1IsOr =
      next1 &&
      (next1.getAttribute('data-slot-role') === 'or' ||
        (next1.getAttribute('data-slot') || '').endsWith('-or') ||
        /^\(?\s*or\s*\)?$/i.test((next1.textContent || '').replace(/\s+/g, ' ').trim()));

    const metaCells = cells.length >= 5
      ? [cells[2], cells[3], cells[4]]
      : [];

    if ((roleA || grp) && next1IsOr && next2) {
      const structA = measureCellStructure(tr);
      const orH = next1.getBoundingClientRect().height || 24;
      const structB = measureCellStructure(next2);
      const rARect = tr.getBoundingClientRect();
      const rBRect = next2.getBoundingClientRect();
      const totalH = Math.max(rBRect.bottom - rARect.top, structA.height + orH + structB.height);

      blocks.push({
        type: 'question-group',
        slotGroup: grp || `Q_row_${i}`,
        keepWithNext: false,
        rows: [tr, next1, next2],
        rowIndices: [i, i + 1, i + 2],
        rowA: tr,
        rowOr: next1,
        rowB: next2,
        structA,
        structB,
        orHeight: orH,
        metaCells,
        height: totalH,
        subAHeight: structA.height,
        orPlusBHeight: orH + structB.height,
        firstRow: tr,
      });
      i += 3;
      continue;
    }

    const structA = measureCellStructure(tr);
    blocks.push({
      type: 'question-group',
      slotGroup: grp || `Q_row_${i}`,
      keepWithNext: false,
      rows: [tr],
      rowIndices: [i],
      rowA: tr,
      rowOr: null,
      rowB: null,
      structA,
      structB: null,
      orHeight: 0,
      metaCells,
      height: structA.height,
      subAHeight: structA.height,
      orPlusBHeight: 0,
      firstRow: tr,
    });
    i += 1;
  }

  return blocks;
}

/**
 * Estimates height saved in COMPACT / TIGHT density by stepping down one figure size
 * (L -> M, or M -> S) proportionally. Returns null if no eligible figure can step down.
 */
function tryOneStepFigureShrink(structs, remainingReductionNeededPx) {
  const candidates = [];
  structs.forEach((st) => {
    if (!st || !Array.isArray(st.figures)) return;
    st.figures.forEach((f) => {
      if (f.widthSize === 'L' || f.widthSize === 'M') {
        const nextSize = f.widthSize === 'L' ? 'M' : 'S';
        const nextPct = WIDTH_PCT_BY_SIZE[nextSize];
        const ratio = f.widthPercent > 0 ? nextPct / f.widthPercent : 0.72;
        const savedPx = Math.max(0, f.imgHeightPx * (1 - ratio));
        candidates.push({
          figureId: f.figureId,
          slotId: f.slotId,
          fromSize: f.widthSize,
          toSize: nextSize,
          toPercent: nextPct,
          savedPx,
        });
      }
    });
  });
  if (candidates.length === 0) return null;
  const totalSaved = candidates.reduce((s, c) => s + c.savedPx, 0);
  if (totalSaved >= remainingReductionNeededPx) {
    return { savedPx: totalSaved, shrinks: candidates };
  }
  return null;
}

/**
 * Computes minimum height needed on the same page below a section heading (`part-heading`)
 * so the heading never sits stranded at the bottom of a page (Rule 1f).
 */
function estimateMinFirstRowHeight(block, usableHeightPx) {
  if (!block) return 0;
  if (block.height <= usableHeightPx) return block.height;
  if (block.rowA && block.structA) {
    const a = block.structA;
    if (a.chunks.length >= 2) {
      return Math.min(a.height, a.padY + a.chunks[0].height + a.chunks[1].height);
    }
    return Math.min(a.height, usableHeightPx * 0.45);
  }
  return Math.min(block.height, usableHeightPx * 0.45);
}

/**
 * Finds valid split points between sub-parts/chunks inside a single cell (`struct`),
 * enforcing Rule 1d (keep >= 2 lines of text on BOTH sides of a split) and 1e (atomic sub-part & figure+caption).
 */
function findBestChunkSplitIndex(struct, availablePx, minFragmentPx) {
  if (!struct || struct.chunks.length < 2 || struct.subpartCount < 2) return null;
  const chunks = struct.chunks;
  const totalLines = chunks.reduce((s, c) => s + (c.lines || 1), 0);
  if (totalLines < 4) return null; // Not enough text to guarantee >= 2 lines per side

  let accH = struct.padY;
  let accLines = 0;
  let bestIdx = null;
  let bestH = 0;

  for (let k = 0; k < chunks.length - 1; k++) {
    accH += chunks[k].height;
    accLines += chunks[k].lines || 1;
    const remLines = totalLines - accLines;
    // Never split right between stem/figure and first subpart if stem alone < 2 lines unless another subpart stays
    const nextIsSubpart = chunks[k + 1]?.kind === 'subpart';
    const curSideHasSubpart = chunks.slice(0, k + 1).some((c) => c.kind === 'subpart');
    if (accH <= availablePx + 1 && accH >= minFragmentPx && accLines >= 2 && remLines >= 2 && (curSideHasSubpart || !nextIsSubpart || accLines >= 2)) {
      bestIdx = k + 1;
      bestH = accH;
    }
  }
  if (bestIdx == null) return null;
  return { splitAtChunk: bestIdx, firstHeight: bestH };
}

/**
 * Single shared block-and-fragment pagination engine used identically by:
 *  - TipTap live page cards
 *  - Step 3 PDF preview
 *  - Exported PDF (`examPdf.js`)
 *  - Compliance "Page fill" meter
 */
export function packBlocksIntoPages(blocks, headerHeightPx, usableHeightPx, options = {}) {
  const minFragmentPercent = Number(options.minFragmentPercent ?? DEFAULT_MIN_FRAGMENT_PERCENT);
  const lowFillWarnPercent = Number(options.lowFillWarnPercent ?? DEFAULT_LOW_FILL_WARN_PERCENT);
  const layoutDensity = String(options.layoutDensity || 'NORMAL').toUpperCase();
  const canAutoShrinkFigure = layoutDensity === 'COMPACT' || layoutDensity === 'TIGHT';
  const minFragmentPx = usableHeightPx * (minFragmentPercent / 100);

  const pages = [
    {
      pageNumber: 1,
      hasHeader: true,
      items: [],
      usedHeight: Math.max(0, headerHeightPx),
    },
  ];
  const scaledFigures = [];

  const pushPage = () => {
    const p = {
      pageNumber: pages.length + 1,
      hasHeader: false,
      items: [],
      usedHeight: 0,
    };
    pages.push(p);
    return p;
  };

  let cur = pages[0];

  const placeSplittableCell = ({
    block,
    rowEl,
    rowIndex,
    struct,
    includeOrBefore,
    isRowB,
  }) => {
    let startChunk = 0;
    let firstPiece = true;
    const totalChunks = struct.chunks.length;

    while (startChunk < totalChunks) {
      const rem = usableHeightPx - cur.usedHeight;
      const subChunks = struct.chunks.slice(startChunk);
      const subH = (firstPiece && includeOrBefore ? block.orHeight : 0)
        + subChunks.reduce((s, c) => s + c.height, struct.padY);

      if (subH <= rem + 1) {
        cur.items.push({
          block,
          splitMode: firstPiece ? (includeOrBefore ? 'or-and-b' : (isRowB ? 'part-b' : 'full-row')) : 'cell-fragment',
          rowEl,
          rowIndex,
          chunkStart: startChunk,
          chunkEnd: totalChunks,
          includeOrBefore: firstPiece && includeOrBefore,
          isRowB,
          isContinuationFragment: !firstPiece,
          estimatedHeight: subH,
        });
        cur.usedHeight += subH;
        break;
      }

      // Check 1-step figure auto-shrink in COMPACT/TIGHT before splitting
      if (firstPiece && canAutoShrinkFigure) {
        const deficit = subH - rem;
        const shrink = tryOneStepFigureShrink([struct], deficit);
        if (shrink) {
          shrink.shrinks.forEach((s) => scaledFigures.push(s));
          const adjH = Math.max(32, subH - shrink.savedPx);
          cur.items.push({
            block,
            splitMode: includeOrBefore ? 'or-and-b' : (isRowB ? 'part-b' : 'full-row'),
            rowEl,
            rowIndex,
            chunkStart: startChunk,
            chunkEnd: totalChunks,
            includeOrBefore,
            isRowB,
            isContinuationFragment: false,
            figureShrinks: shrink.shrinks,
            estimatedHeight: adjH,
          });
          cur.usedHeight += adjH;
          break;
        }
      }

      // Rule 1c: if remaining space < minFragmentPercent on a non-empty page, move to next page first
      if (cur.usedHeight > 1 && rem < minFragmentPx) {
        cur = pushPage();
        continue;
      }

      // Rule 1d/1g: try splitting between sub-parts while preserving >= 2 lines on both sides
      const orOffset = (firstPiece && includeOrBefore) ? block.orHeight : 0;
      const partialStruct = {
        ...struct,
        chunks: subChunks,
        subpartCount: subChunks.filter((c) => c.kind === 'subpart').length,
      };
      const split = findBestChunkSplitIndex(partialStruct, rem - orOffset, minFragmentPx - orOffset);

      if (split && split.splitAtChunk > 0) {
        const absEnd = startChunk + split.splitAtChunk;
        const pieceH = orOffset + split.firstHeight;
        cur.items.push({
          block,
          splitMode: 'cell-fragment',
          rowEl,
          rowIndex,
          chunkStart: startChunk,
          chunkEnd: absEnd,
          includeOrBefore: firstPiece && includeOrBefore,
          isRowB,
          isContinuationFragment: !firstPiece,
          estimatedHeight: pieceH,
        });
        cur.usedHeight += pieceH;
        startChunk = absEnd;
        firstPiece = false;
        cur = pushPage();
        continue;
      }

      // Rule 1e: check single large nested data table exceeding whole page
      if (subChunks.length === 1 && subChunks[0].kind === 'table' && subChunks[0].tableInfo && subChunks[0].height > usableHeightPx) {
        const tInfo = subChunks[0].tableInfo;
        const rowHs = tInfo.bodyRowHeights;
        if (rowHs.length > 1) {
          let rStart = 0;
          while (rStart < rowHs.length) {
            const rRem = usableHeightPx - cur.usedHeight;
            let tUsed = struct.padY + (tInfo.hasHeader ? tInfo.headerH : 0) + (rStart === 0 && includeOrBefore ? block.orHeight : 0);
            let rEnd = rStart;
            while (rEnd < rowHs.length && tUsed + rowHs[rEnd] <= rRem + 1) {
              tUsed += rowHs[rEnd];
              rEnd += 1;
            }
            if (rEnd === rStart) {
              if (cur.usedHeight > 1) {
                cur = pushPage();
                continue;
              }
              rEnd = rStart + 1;
              tUsed += rowHs[rStart];
            }
            cur.items.push({
              block,
              splitMode: 'cell-fragment',
              rowEl,
              rowIndex,
              chunkStart: startChunk,
              chunkEnd: startChunk + 1,
              tableRowStart: rStart,
              tableRowEnd: rEnd,
              includeOrBefore: rStart === 0 && firstPiece && includeOrBefore,
              isRowB,
              isContinuationFragment: rStart > 0 || !firstPiece,
              estimatedHeight: tUsed,
            });
            cur.usedHeight += tUsed;
            rStart = rEnd;
            if (rStart < rowHs.length) {
              cur = pushPage();
            }
          }
          break;
        }
      }

      // Cannot split safely here: move to next page if current page has content; otherwise force place whole
      if (cur.usedHeight > 1) {
        cur = pushPage();
      } else {
        cur.items.push({
          block,
          splitMode: firstPiece ? (includeOrBefore ? 'or-and-b' : (isRowB ? 'part-b' : 'full-row')) : 'cell-fragment',
          rowEl,
          rowIndex,
          chunkStart: startChunk,
          chunkEnd: totalChunks,
          includeOrBefore: firstPiece && includeOrBefore,
          isRowB,
          isContinuationFragment: !firstPiece,
          estimatedHeight: subH,
        });
        cur.usedHeight += subH;
        break;
      }
    }
  };

  for (let i = 0; i < blocks.length; i++) {
    const b = blocks[i];

    if (b.type === 'col-header') {
      const next1 = blocks[i + 1];
      const next2 = blocks[i + 2];
      const keepH = b.height
        + (next1 ? next1.height : 0)
        + (next2 ? estimateMinFirstRowHeight(next2, usableHeightPx) : 0);

      if (cur.items.length > 0 && cur.usedHeight + keepH > usableHeightPx - 1) {
        cur = pushPage();
      }
      cur.items.push({ block: b, splitMode: 'full', estimatedHeight: b.height });
      cur.usedHeight += b.height;
      continue;
    }

    if (b.type === 'part-heading') {
      // Rule 1f: must be followed by at least the first row/fragment of its first question on same page
      const nextQ = blocks[i + 1];
      const minNextH = estimateMinFirstRowHeight(nextQ, usableHeightPx);
      const required = b.height + minNextH;
      if (cur.usedHeight > 1 && cur.usedHeight + required > usableHeightPx - 1) {
        cur = pushPage();
      }
      cur.items.push({ block: b, splitMode: 'full', estimatedHeight: b.height });
      cur.usedHeight += b.height;
      continue;
    }

    // Question group rules 1a -> 1b -> 1c -> 1d/1e/1g
    const rem = usableHeightPx - cur.usedHeight;

    // 1a. Whole group fits
    if (b.height <= rem + 1) {
      cur.items.push({ block: b, splitMode: 'full', estimatedHeight: b.height });
      cur.usedHeight += b.height;
      continue;
    }

    // Check 4b auto-shrink for whole group in COMPACT / TIGHT
    if (canAutoShrinkFigure) {
      const shrinkWhole = tryOneStepFigureShrink([b.structA, b.structB], b.height - rem);
      if (shrinkWhole) {
        shrinkWhole.shrinks.forEach((s) => scaledFigures.push(s));
        const adjH = Math.max(40, b.height - shrinkWhole.savedPx);
        cur.items.push({
          block: b,
          splitMode: 'full',
          figureShrinks: shrinkWhole.shrinks,
          estimatedHeight: adjH,
        });
        cur.usedHeight += adjH;
        continue;
      }
    }

    // 1b. Paired (a) + Or + (b): if (a) alone fits in remaining space, keep (a) here & attach Or to (b) on next page
    if (b.rowB && b.rowOr) {
      if (b.subAHeight <= rem + 1) {
        cur.items.push({ block: b, splitMode: 'part-a', estimatedHeight: b.subAHeight });
        cur.usedHeight += b.subAHeight;

        cur = pushPage();
        if (b.orPlusBHeight <= usableHeightPx + 1) {
          cur.items.push({ block: b, splitMode: 'or-and-b', estimatedHeight: b.orPlusBHeight });
          cur.usedHeight += b.orPlusBHeight;
        } else {
          // Rare Or + (b) taller than full page -> split (b) by 1d/1e keeping Or at top of (b)
          placeSplittableCell({
            block: b,
            rowEl: b.rowB,
            rowIndex: b.rowIndices[2] ?? b.rowIndices[0],
            struct: b.structB,
            includeOrBefore: true,
            isRowB: true,
          });
        }
        continue;
      }

      if (canAutoShrinkFigure && b.structA) {
        const shrinkA = tryOneStepFigureShrink([b.structA], b.subAHeight - rem);
        if (shrinkA) {
          shrinkA.shrinks.forEach((s) => scaledFigures.push(s));
          const adjAH = Math.max(32, b.subAHeight - shrinkA.savedPx);
          cur.items.push({
            block: b,
            splitMode: 'part-a',
            figureShrinks: shrinkA.shrinks,
            estimatedHeight: adjAH,
          });
          cur.usedHeight += adjAH;

          cur = pushPage();
          if (b.orPlusBHeight <= usableHeightPx + 1) {
            cur.items.push({ block: b, splitMode: 'or-and-b', estimatedHeight: b.orPlusBHeight });
            cur.usedHeight += b.orPlusBHeight;
          } else {
            placeSplittableCell({
              block: b,
              rowEl: b.rowB,
              rowIndex: b.rowIndices[2] ?? b.rowIndices[0],
              struct: b.structB,
              includeOrBefore: true,
              isRowB: true,
            });
          }
          continue;
        }
      }
    }

    // 1c. Remaining space < minFragmentPercent -> move group to next page before considering splits
    if (cur.usedHeight > 1 && rem < minFragmentPx) {
      cur = pushPage();
      if (b.height <= usableHeightPx + 1) {
        cur.items.push({ block: b, splitMode: 'full', estimatedHeight: b.height });
        cur.usedHeight += b.height;
        continue;
      }
    }

    // 1d / 1e / 1g: either paired or single group exceeds remaining space (with >= 15% remaining or taller than full page)
    if (b.rowB && b.rowOr) {
      // Split within (a) first, then continue with Or + (b)
      placeSplittableCell({
        block: b,
        rowEl: b.rowA,
        rowIndex: b.rowIndices[0],
        struct: b.structA,
        includeOrBefore: false,
        isRowB: false,
      });
      // Or + (b) always stay attached to each other
      const remAfterA = usableHeightPx - cur.usedHeight;
      if (b.orPlusBHeight <= remAfterA + 1) {
        cur.items.push({ block: b, splitMode: 'or-and-b', estimatedHeight: b.orPlusBHeight });
        cur.usedHeight += b.orPlusBHeight;
      } else {
        if (cur.usedHeight > 1 && remAfterA < minFragmentPx) {
          cur = pushPage();
        }
        placeSplittableCell({
          block: b,
          rowEl: b.rowB,
          rowIndex: b.rowIndices[2] ?? b.rowIndices[0],
          struct: b.structB,
          includeOrBefore: true,
          isRowB: true,
        });
      }
    } else {
      placeSplittableCell({
        block: b,
        rowEl: b.rowA,
        rowIndex: b.rowIndices[0],
        struct: b.structA,
        includeOrBefore: false,
        isRowB: false,
      });
    }
  }

  const pageCount = Math.max(1, pages.length);
  const pageFill = pages.map((p) => {
    const pct = Math.min(100, Math.round((p.usedHeight / Math.max(1, usableHeightPx)) * 100));
    return {
      pageNumber: p.pageNumber,
      usedHeightPx: Math.round(p.usedHeight),
      usableHeightPx: Math.round(usableHeightPx),
      fillPercent: pct,
      lowFill: p.pageNumber < pageCount && pct < lowFillWarnPercent,
    };
  });

  // Deduplicate scaledFigures note by figureId
  const uniqueScaled = [];
  const seenFigIds = new Set();
  scaledFigures.forEach((sf) => {
    const k = `${sf.slotId}_${sf.figureId}`;
    if (!seenFigIds.has(k)) {
      seenFigIds.add(k);
      uniqueScaled.push(sf);
    }
  });

  return { pages, pageFill, scaledFigures: uniqueScaled };
}

/**
 * Measures the live paper DOM stage (`.nx-paper-pages-stage`) and returns:
 *  - metrics (pxPerMm, pageHeightPx, marginPx, usableHeightPx, pageGapPx)
 *  - pages, breaks, pageCount, pageFill, scaledFigures
 */
export function computeLivePagination(stageEl, options = {}) {
  const metrics = measureMmGeometry();
  if (!stageEl) {
    return { metrics, pages: [], breaks: [], pageCount: 1, pageFill: [], scaledFigures: [] };
  }

  const layoutDensity = options.layoutDensity || stageEl.getAttribute('data-layout-density') || 'NORMAL';
  const flowEl = stageEl.querySelector('.nx-paper-flow-layer') || stageEl;
  const headerEl = flowEl.querySelector('.nx-paper-header');
  const tableEl = flowEl.querySelector('table.nx-exam-table, table');

  const flowRect = flowEl.getBoundingClientRect();
  let headerHeightPx = 0;
  if (tableEl) {
    const tblRect = tableEl.getBoundingClientRect();
    const contentTop = flowRect.top + metrics.marginPx;
    headerHeightPx = Math.max(0, tblRect.top - contentTop);
  } else if (headerEl) {
    headerHeightPx = headerEl.getBoundingClientRect().height || 0;
  }

  if (!tableEl) {
    const fillPct = Math.min(100, Math.round((headerHeightPx / Math.max(1, metrics.usableHeightPx)) * 100));
    return {
      metrics,
      pages: [{ pageNumber: 1, hasHeader: true, items: [], usedHeight: headerHeightPx }],
      breaks: [],
      pageCount: 1,
      pageFill: [{ pageNumber: 1, usedHeightPx: Math.round(headerHeightPx), usableHeightPx: Math.round(metrics.usableHeightPx), fillPercent: fillPct, lowFill: false }],
      scaledFigures: [],
    };
  }

  const tbody = tableEl.querySelector('tbody') || tableEl;
  const topRows = Array.from(tbody.children).filter(
    (el) => el.tagName === 'TR' && !el.classList.contains('nx-pm-page-spacer')
  );

  const blocks = groupExamTableRows(topRows);
  const { pages, pageFill, scaledFigures } = packBlocksIntoPages(
    blocks,
    headerHeightPx,
    metrics.usableHeightPx,
    { ...options, layoutDensity }
  );

  const breaks = [];
  for (let p = 1; p < pages.length; p++) {
    const prevPage = pages[p - 1];
    const nextPage = pages[p];
    const firstItem = nextPage.items[0];
    if (!firstItem) continue;

    let firstRowEl = firstItem.block.firstRow;
    let firstRowIdx = firstItem.block.rowIndices[0];
    let splitChunkIndex = null;

    if (firstItem.splitMode === 'or-and-b' || (firstItem.includeOrBefore && firstItem.block.rowOr)) {
      firstRowEl = firstItem.block.rowOr || firstItem.block.rowB || firstItem.block.firstRow;
      firstRowIdx = firstItem.block.rowIndices[1] ?? firstItem.block.rowIndices[0];
    } else if (firstItem.splitMode === 'part-b' && firstItem.block.rowB) {
      firstRowEl = firstItem.block.rowB;
      firstRowIdx = firstItem.block.rowIndices[2] ?? firstItem.block.rowIndices[0];
    } else if (firstItem.splitMode === 'cell-fragment') {
      firstRowEl = firstItem.rowEl || firstItem.block.firstRow;
      firstRowIdx = firstItem.rowIndex ?? firstItem.block.rowIndices[0];
      if (firstItem.isContinuationFragment) {
        splitChunkIndex = firstItem.chunkStart;
      }
    }

    const remainingPx = Math.max(0, metrics.usableHeightPx - prevPage.usedHeight);
    const spacerHeightPx = remainingPx + metrics.marginPx + metrics.pageGapPx + metrics.marginPx;
    const gapOffsetTopPx = remainingPx + metrics.marginPx;

    breaks.push({
      nextPageNumber: nextPage.pageNumber,
      totalPages: pages.length,
      rowIndex: firstRowIdx,
      rowEl: firstRowEl,
      splitChunkIndex,
      remainingPx,
      spacerHeightPx,
      gapOffsetTopPx,
    });
  }

  return {
    metrics,
    pages,
    breaks,
    pageCount: Math.max(1, pages.length),
    pageFill,
    scaledFigures,
  };
}

/**
 * Tries NORMAL -> COMPACT -> TIGHT offscreen on the current stage and picks the first density
 * reaching `<= targetPages`, or returns TIGHT with its minimum achievable pageCount.
 */
export function findLayoutDensityForTargetPages(stageEl, targetPages) {
  if (!stageEl || typeof document === 'undefined') {
    return { density: 'NORMAL', pageCount: 1, reached: true };
  }
  const levels = ['NORMAL', 'COMPACT', 'TIGHT'];
  const origAttr = stageEl.getAttribute('data-layout-density') || 'NORMAL';

  // Read live stage temporarily without visible jump (restored before return in same synchronous frame)
  try {
    let bestDensity = 'TIGHT';
    let bestCount = 999;

    for (const lvl of levels) {
      stageEl.setAttribute('data-layout-density', lvl);
      // Force synchronous reflow for accurate density measurement
      void stageEl.offsetHeight;
      const res = computeLivePagination(stageEl, { layoutDensity: lvl });
      bestDensity = lvl;
      bestCount = res.pageCount;
      if (res.pageCount <= targetPages) {
        return { density: lvl, pageCount: res.pageCount, reached: true };
      }
    }
    return { density: bestDensity, pageCount: bestCount, reached: false };
  } finally {
    stageEl.setAttribute('data-layout-density', origAttr);
    void stageEl.offsetHeight;
  }
}

export const paginationPluginKey = new PluginKey('nxPaperPagination');

/**
 * ProseMirror plugin (decorations only — never mutates document content or history)
 * that measures rendered blocks after fonts load, resizes, density changes, and doc edits,
 * inserting exact page-break spacer widgets cleanly.
 */
export function createPaginationPlugin({ getStageEl, onPagesChange }) {
  return new Plugin({
    key: paginationPluginKey,
    state: {
      init() {
        return { decos: DecorationSet.empty, breakKey: '' };
      },
      apply(tr, value, _oldState, newState) {
        const meta = tr.getMeta(paginationPluginKey);
        if (meta && meta.decos) {
          return {
            decos: meta.decos,
            breakKey: meta.breakKey || '',
          };
        }
        if (tr.docChanged && value.decos !== DecorationSet.empty) {
          return {
            decos: value.decos.map(tr.mapping, newState.doc),
            breakKey: value.breakKey,
          };
        }
        return value;
      },
    },
    props: {
      decorations(state) {
        return paginationPluginKey.getState(state)?.decos || DecorationSet.empty;
      },
    },
    view(editorView) {
      let timer = null;
      let destroyed = false;
      let lastReportedKey = '';

      const measureAndApply = () => {
        if (destroyed || !editorView || editorView.isDestroyed) return;
        const stageEl = typeof getStageEl === 'function' ? getStageEl() : null;
        if (!stageEl) return;

        const result = computeLivePagination(stageEl);

        const pmRowPositions = [];
        const pmRowNodes = [];
        editorView.state.doc.descendants((node, pos) => {
          if (node.type.name === 'tableRow') {
            pmRowPositions.push(pos);
            pmRowNodes.push(node);
            return false;
          }
          return true;
        });

        const widgets = [];
        const sigParts = [`N=${result.pageCount}`, `D=${stageEl.getAttribute('data-layout-density') || 'NORMAL'}`];

        result.breaks.forEach((brk) => {
          const rowPos = pmRowPositions[brk.rowIndex];
          const rowNode = pmRowNodes[brk.rowIndex];
          if (typeof rowPos !== 'number' || !rowNode) return;

          if (brk.splitChunkIndex != null && brk.splitChunkIndex > 0 && rowNode.childCount >= 2) {
            // Sub-part continuation break inside a single tall cell: place clean editor indicator right before child block
            const cell0Size = rowNode.child(0).nodeSize;
            const qCellNode = rowNode.child(1);
            const qCellContentStart = rowPos + 1 + cell0Size + 1;
            let offset = 0;
            let targetPos = null;
            let seenNonTa = 0;
            qCellNode.forEach((child) => {
              if (targetPos === null && seenNonTa === brk.splitChunkIndex) {
                targetPos = qCellContentStart + offset;
              }
              offset += child.nodeSize;
              seenNonTa += 1;
            });
            if (targetPos !== null) {
              sigParts.push(`${brk.rowIndex}.c${brk.splitChunkIndex}`);
              const deco = Decoration.widget(
                targetPos,
                () => {
                  const div = document.createElement('div');
                  div.className = 'nx-editor-only nx-pm-cell-break-line';
                  div.setAttribute('data-editor-only', 'true');
                  div.setAttribute('contenteditable', 'false');
                  div.textContent = `Page ${brk.nextPageNumber} of ${brk.totalPages} · (continued on next page)`;
                  return div;
                },
                {
                  side: -1,
                  ignoreSelection: true,
                  key: `cell_brk_${brk.rowIndex}_${brk.splitChunkIndex}_${brk.totalPages}`,
                }
              );
              widgets.push(deco);
            }
            return;
          }

          const hRounded = Math.round(brk.spacerHeightPx * 10) / 10;
          const gapTopRounded = Math.round(brk.gapOffsetTopPx * 10) / 10;
          sigParts.push(`${brk.rowIndex}:${hRounded}`);

          const deco = Decoration.widget(
            rowPos,
            () => {
              const tr = document.createElement('tr');
              tr.className = 'nx-pm-page-spacer';
              tr.setAttribute('aria-hidden', 'true');
              tr.setAttribute('contenteditable', 'false');

              const td = document.createElement('td');
              td.setAttribute('colspan', '5');

              const inner = document.createElement('div');
              inner.className = 'nx-pm-spacer-inner';
              inner.style.height = `${hRounded}px`;

              const gap = document.createElement('div');
              gap.className = 'nx-pm-spacer-gap';
              gap.style.top = `${gapTopRounded}px`;

              const badge = document.createElement('span');
              badge.className = 'nx-pm-spacer-gap-badge';
              badge.textContent = `Page ${brk.nextPageNumber} of ${brk.totalPages}`;

              gap.appendChild(badge);
              inner.appendChild(gap);
              td.appendChild(inner);
              tr.appendChild(td);
              return tr;
            },
            {
              side: -1,
              ignoreSelection: true,
              key: `brk_${brk.rowIndex}_${hRounded}_${brk.totalPages}`,
            }
          );
          widgets.push(deco);
        });

        const fillSig = result.pageFill.map((pf) => pf.fillPercent).join(',');
        const nextKey = `${sigParts.join('|')}|F=${fillSig}`;
        const currentPluginState = paginationPluginKey.getState(editorView.state);

        if (nextKey !== (currentPluginState?.breakKey || '')) {
          const decoSet = DecorationSet.create(editorView.state.doc, widgets);
          const tr = editorView.state.tr.setMeta(paginationPluginKey, {
            decos: decoSet,
            breakKey: nextKey,
          });
          tr.setMeta('addToHistory', false);
          editorView.dispatch(tr);
        }

        if (nextKey !== lastReportedKey && typeof onPagesChange === 'function') {
          lastReportedKey = nextKey;
          onPagesChange(result);
        }
      };

      const scheduleMeasure = (delay = 60) => {
        if (destroyed) return;
        if (timer) clearTimeout(timer);
        timer = setTimeout(() => {
          timer = null;
          if (!destroyed) measureAndApply();
        }, delay);
      };

      scheduleMeasure(40);
      if (document.fonts && document.fonts.ready) {
        document.fonts.ready.then(() => scheduleMeasure(40)).catch(() => {});
      }

      let ro = null;
      let mo = null;
      const stageEl = typeof getStageEl === 'function' ? getStageEl() : null;
      const onMediaLoad = (ev) => {
        if (ev?.target?.tagName === 'IMG') {
          scheduleMeasure(30);
        }
      };
      if (stageEl) {
        if (typeof ResizeObserver !== 'undefined') {
          ro = new ResizeObserver(() => scheduleMeasure(70));
          ro.observe(stageEl);
        }
        if (typeof MutationObserver !== 'undefined') {
          mo = new MutationObserver(() => scheduleMeasure(40));
          mo.observe(stageEl, { attributes: true, attributeFilter: ['data-layout-density'] });
        }
        stageEl.addEventListener('load', onMediaLoad, true);
      }

      return {
        update(view, prevState) {
          if (!view.state.doc.eq(prevState.doc)) {
            scheduleMeasure(70);
          }
        },
        destroy() {
          destroyed = true;
          if (timer) clearTimeout(timer);
          if (ro) ro.disconnect();
          if (mo) mo.disconnect();
          if (stageEl) stageEl.removeEventListener('load', onMediaLoad, true);
        },
      };
    },
  });
}

function sanitizeClonedNodeForReadOnly(node) {
  node.removeAttribute('contenteditable');
  node.querySelectorAll('[contenteditable]').forEach((el) => el.removeAttribute('contenteditable'));
  node.querySelectorAll('.column-resize-handle, [data-editor-only], .nx-editor-only').forEach((el) => el.remove());
  node.querySelectorAll('.selectedCell, .ProseMirror-selectednode').forEach((el) => {
    el.classList.remove('selectedCell', 'ProseMirror-selectednode');
  });
  return node;
}

function applyFigureShrinkOverridesToRow(rowEl, figureShrinks) {
  if (!rowEl || !Array.isArray(figureShrinks) || figureShrinks.length === 0) return;
  figureShrinks.forEach((sh) => {
    const figs = Array.from(rowEl.querySelectorAll('figure[data-type="figure-block"]'));
    figs.forEach((fig) => {
      const fid = fig.getAttribute('data-figure-id') || '';
      if (!sh.figureId || String(sh.figureId) === fid) {
        fig.setAttribute('data-width-size', sh.toSize);
        fig.setAttribute('data-width-percent', String(sh.toPercent));
        const img = fig.querySelector('img.nx-figure-img');
        if (img) {
          img.style.maxWidth = `${sh.toPercent}%`;
        }
      }
    });
  });
}

function buildFragmentRowClone(srcRow, chunkStart, chunkEnd, metaCells, isContinuation, options = {}) {
  const rowClone = sanitizeClonedNodeForReadOnly(srcRow.cloneNode(true));
  rowClone.removeAttribute('data-slot-role');
  const cells = Array.from(rowClone.children).filter((c) => c.tagName === 'TD' || c.tagName === 'TH');

  // Ensure Col 0 has question number label even on (b) continuation, and Q cell only contains the sliced chunks
  const qCell = cells[1];
  if (qCell) {
    const liveCells = Array.from(srcRow.children).filter((c) => c.tagName === 'TD' || c.tagName === 'TH');
    const liveQCell = liveCells[1];
    const liveChildren = liveQCell
      ? Array.from(liveQCell.children).filter((el) => !el.classList?.contains('nx-editor-only') && !el.hasAttribute?.('data-editor-only'))
      : [];

    const rebuiltNodes = [];
    if (isContinuation) {
      const contDiv = document.createElement('div');
      contDiv.className = 'nx-continued-marker';
      contDiv.textContent = '(continued)';
      rebuiltNodes.push(contDiv);
    }

    // Group leading elements matching chunk indices from measureCellStructure
    const chunkGroups = [];
    for (let i = 0; i < liveChildren.length; i++) {
      const grp = [liveChildren[i]];
      if (i + 1 < liveChildren.length && liveChildren[i + 1].classList?.contains('nx-ta-line')) {
        grp.push(liveChildren[i + 1]);
        i += 1;
      }
      chunkGroups.push(grp);
    }

    for (let ci = chunkStart; ci < Math.min(chunkEnd, chunkGroups.length); ci++) {
      chunkGroups[ci].forEach((el) => {
        const clonedEl = sanitizeClonedNodeForReadOnly(el.cloneNode(true));
        if (options.tableRowStart != null && options.tableRowEnd != null && chunkEnd - chunkStart === 1) {
          const tbl = clonedEl.tagName === 'TABLE' ? clonedEl : clonedEl.querySelector('table');
          if (tbl) {
            const trs = Array.from(tbl.querySelectorAll('tr'));
            const hasHdr = trs.length > 1 && (trs[0].querySelector('th') || trs[0].children[0]?.style?.fontWeight === 'bold');
            const bodyTrs = hasHdr ? trs.slice(1) : trs;
            const kept = [];
            if (hasHdr) kept.push(trs[0]);
            for (let ri = options.tableRowStart; ri < Math.min(options.tableRowEnd, bodyTrs.length); ri++) {
              kept.push(bodyTrs[ri]);
            }
            const tb = tbl.querySelector('tbody') || tbl;
            tb.replaceChildren(...kept);
          }
        }
        rebuiltNodes.push(clonedEl);
      });
    }
    qCell.replaceChildren(...rebuiltNodes);
  }

  // Always repeat CO, K, Marks cells (Rule 2)
  rowClone.querySelectorAll('td[rowspan]').forEach((td) => td.removeAttribute('rowspan'));
  while (rowClone.children.length < 5 && metaCells && metaCells.length === 3) {
    const idx = rowClone.children.length - 2;
    if (metaCells[idx]) {
      const mClone = sanitizeClonedNodeForReadOnly(metaCells[idx].cloneNode(true));
      mClone.removeAttribute('rowspan');
      rowClone.appendChild(mClone);
    } else break;
  }

  if (options.figureShrinks) {
    applyFigureShrinkOverridesToRow(rowClone, options.figureShrinks);
  }
  return rowClone;
}

/**
 * Extracts standalone `<div class="nx-paper-page" data-layout-density="...">...</div>` cards
 * from a live `.nx-paper-pages-stage` DOM element, applying the exact same break/fragment/caption rules.
 */
export function extractPaginatedPageCardsHtml(stageEl, { qpCode = '', includeGapPill = false, layoutDensity = null } = {}) {
  if (!stageEl) return { pagesHtml: [], pageCount: 1, pagination: null };
  const activeDensity = layoutDensity || stageEl.getAttribute('data-layout-density') || 'NORMAL';
  const pagination = computeLivePagination(stageEl, { layoutDensity: activeDensity });
  const flowEl = stageEl.querySelector('.nx-paper-flow-layer') || stageEl;
  const headerEl = flowEl.querySelector('.nx-paper-header');
  const tableEl = flowEl.querySelector('table.nx-exam-table, table');

  const safeQp = String(qpCode || '').trim();
  const totalPages = pagination.pageCount;
  const pagesHtml = [];

  const colgroupHtml =
    '<colgroup><col style="width:9%" /><col style="width:64%" /><col style="width:9%" /><col style="width:9%" /><col style="width:9%" /></colgroup>';

  pagination.pages.forEach((page, idx) => {
    const pageNum = idx + 1;
    const pageDiv = document.createElement('div');
    pageDiv.className = 'nx-paper-page';
    pageDiv.setAttribute('data-page-number', String(pageNum));
    pageDiv.setAttribute('data-layout-density', activeDensity);

    const innerDiv = document.createElement('div');
    innerDiv.className = 'nx-paper-page-inner';

    if (page.hasHeader && headerEl) {
      innerDiv.appendChild(sanitizeClonedNodeForReadOnly(headerEl.cloneNode(true)));
    }

    if (tableEl && page.items.length > 0) {
      const tblClone = document.createElement('table');
      tblClone.className = 'nx-exam-table';
      tblClone.setAttribute('border', '1');
      tblClone.setAttribute('cellpadding', '5');
      tblClone.setAttribute('cellspacing', '0');
      tblClone.innerHTML = colgroupHtml;
      const tbody = document.createElement('tbody');

      page.items.forEach((item) => {
        const { block, splitMode, figureShrinks } = item;

        if (splitMode === 'part-a' && block.rowA) {
          // Only (a) sits on this page; remove rowspan="3" so CO/K/Marks appear cleanly without Or trailing below it
          const aClone = sanitizeClonedNodeForReadOnly(block.rowA.cloneNode(true));
          aClone.querySelectorAll('td[rowspan]').forEach((td) => td.removeAttribute('rowspan'));
          applyFigureShrinkOverridesToRow(aClone, figureShrinks);
          tbody.appendChild(aClone);
          return;
        }

        if (splitMode === 'or-and-b' && block.rowB) {
          // "Or" sits attached to top of (b), with CO/K/Marks repeated across Or+(b) (rowspan="2")
          const meta = block.metaCells || [];
          if (block.rowOr) {
            const orClone = sanitizeClonedNodeForReadOnly(block.rowOr.cloneNode(true));
            if (meta.length === 3) {
              meta.forEach((mc) => {
                const mcCopy = sanitizeClonedNodeForReadOnly(mc.cloneNode(true));
                mcCopy.setAttribute('rowspan', '2');
                orClone.appendChild(mcCopy);
              });
            }
            tbody.appendChild(orClone);
          }
          const bClone = sanitizeClonedNodeForReadOnly(block.rowB.cloneNode(true));
          bClone.removeAttribute('data-slot-role');
          if (!block.rowOr && meta.length === 3) {
            meta.forEach((mc) => {
              const mcCopy = sanitizeClonedNodeForReadOnly(mc.cloneNode(true));
              mcCopy.removeAttribute('rowspan');
              bClone.appendChild(mcCopy);
            });
          }
          applyFigureShrinkOverridesToRow(bClone, figureShrinks);
          tbody.appendChild(bClone);
          return;
        }

        if (splitMode === 'cell-fragment' && item.rowEl) {
          const meta = block.metaCells || [];
          if (item.includeOrBefore && block.rowOr) {
            const orClone = sanitizeClonedNodeForReadOnly(block.rowOr.cloneNode(true));
            if (meta.length === 3) {
              meta.forEach((mc) => {
                const mcCopy = sanitizeClonedNodeForReadOnly(mc.cloneNode(true));
                mcCopy.setAttribute('rowspan', '2');
                orClone.appendChild(mcCopy);
              });
            }
            tbody.appendChild(orClone);

            const fragClone = buildFragmentRowClone(
              item.rowEl,
              item.chunkStart,
              item.chunkEnd,
              null,
              item.isContinuationFragment,
              item
            );
            // Since CO/K/Marks sit with rowspan="2" on the preceding Or row, drop trailing 3 cells if copied
            while (fragClone.children.length > 2) fragClone.removeChild(fragClone.lastElementChild);
            tbody.appendChild(fragClone);
          } else {
            const fragClone = buildFragmentRowClone(
              item.rowEl,
              item.chunkStart,
              item.chunkEnd,
              meta,
              item.isContinuationFragment,
              item
            );
            tbody.appendChild(fragClone);
          }
          return;
        }

        block.rows.forEach((tr) => {
          const c = sanitizeClonedNodeForReadOnly(tr.cloneNode(true));
          applyFigureShrinkOverridesToRow(c, figureShrinks);
          tbody.appendChild(c);
        });
      });

      tblClone.appendChild(tbody);
      innerDiv.appendChild(tblClone);
    }

    pageDiv.appendChild(innerDiv);

    const footer = document.createElement('div');
    footer.className = 'nx-page-footer';
    const numSpan = document.createElement('span');
    numSpan.className = 'nx-page-footer-num';
    numSpan.textContent = `Page ${pageNum} of ${totalPages}`;
    footer.appendChild(numSpan);
    if (safeQp) {
      const codeSpan = document.createElement('span');
      codeSpan.className = 'nx-page-footer-code';
      codeSpan.textContent = safeQp;
      footer.appendChild(codeSpan);
    }
    pageDiv.appendChild(footer);

    if (includeGapPill && pageNum < totalPages) {
      const pill = document.createElement('div');
      pill.className = 'nx-page-gap-pill';
      pill.textContent = `Page ${pageNum + 1} of ${totalPages}`;
      pageDiv.appendChild(pill);
    }

    pagesHtml.push(pageDiv.outerHTML);
  });

  // Renumber any figure captions sequentially ("Fig. 1", "Fig. 2", ...) across all extracted pages
  let globalFigSeq = 0;
  const renumberedPages = pagesHtml.map((htmlStr) => {
    const tmp = document.createElement('div');
    tmp.innerHTML = htmlStr;
    tmp.querySelectorAll('figure[data-type="figure-block"]').forEach((figEl) => {
      globalFigSeq += 1;
      figEl.setAttribute('data-figure-number', String(globalFigSeq));
      const capEl = figEl.querySelector('figcaption.nx-figure-caption');
      if (capEl) {
        const rawCap = figEl.getAttribute('data-caption')
          || (capEl.textContent || '').replace(/^Fig\.?\s*\d+\s*[—:\-]?\s*/i, '').trim();
        capEl.textContent = rawCap ? `Fig. ${globalFigSeq} — ${rawCap}` : `Fig. ${globalFigSeq}`;
      }
    });
    return tmp.innerHTML;
  });

  return { pagesHtml: renumberedPages, pageCount: totalPages, pagination };
}
