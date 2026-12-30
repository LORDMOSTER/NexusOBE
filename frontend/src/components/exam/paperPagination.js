import { Plugin, PluginKey } from '@tiptap/pm/state';
import { Decoration, DecorationSet } from '@tiptap/pm/view';

export const PAGE_WIDTH_MM = 210;
export const PAGE_HEIGHT_MM = 297;
export const MARGIN_MM = 18;
export const USABLE_HEIGHT_MM = PAGE_HEIGHT_MM - MARGIN_MM * 2; // 261mm
export const PAGE_GAP_PX = 24;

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

/**
 * Classifies top-level exam table rows into unsplittable logical blocks:
 *  - col-header (`Q.No | Question | CO | K | Marks`)
 *  - part-heading (`PART A ...`, keepWithNext = true)
 *  - question-group (single Part A row, OR entire `(a) + Or + (b)` group as one block)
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
        subAHeight: rRect.height || 30,
        subBHeight: 0,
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
        subAHeight: rRect.height || 28,
        subBHeight: 0,
        firstRow: tr,
      });
      i += 1;
      continue;
    }

    // Question group: check if current row is (a) followed by Or + (b)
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

    if ((roleA || grp) && next1IsOr && next2) {
      const rARect = tr.getBoundingClientRect();
      const rOrRect = next1.getBoundingClientRect();
      const rBRect = next2.getBoundingClientRect();
      const totalH = Math.max(rBRect.bottom - rARect.top, rARect.height + rOrRect.height + rBRect.height);
      const aPlusOrH = Math.max(rOrRect.bottom - rARect.top, rARect.height + rOrRect.height);

      blocks.push({
        type: 'question-group',
        slotGroup: grp || `Q_row_${i}`,
        keepWithNext: false,
        rows: [tr, next1, next2],
        rowIndices: [i, i + 1, i + 2],
        rowA: tr,
        rowOr: next1,
        rowB: next2,
        height: totalH,
        subAHeight: aPlusOrH,
        subBHeight: rBRect.height,
        firstRow: tr,
      });
      i += 3;
      continue;
    }

    const rRect = tr.getBoundingClientRect();
    blocks.push({
      type: 'question-group',
      slotGroup: grp || `Q_row_${i}`,
      keepWithNext: false,
      rows: [tr],
      rowIndices: [i],
      rowA: tr,
      rowOr: null,
      rowB: null,
      height: rRect.height || 36,
      subAHeight: rRect.height || 36,
      subBHeight: 0,
      firstRow: tr,
    });
    i += 1;
  }

  return blocks;
}

/**
 * Greedily packs blocks into fixed-height A4 printable pages (usableHeightPx).
 * Rules enforced:
 *  - Header always sits on Page 1.
 *  - Column header row stays with first PART heading / question where possible.
 *  - PART heading is keep-with-next (never orphaned at bottom of a page).
 *  - Question group (a + Or + b) moves whole to next page if it does not fit.
 *  - Only if a single question group exceeds usableHeightPx does it split between (a)+Or and (b).
 */
export function packBlocksIntoPages(blocks, headerHeightPx, usableHeightPx) {
  const pages = [
    {
      pageNumber: 1,
      hasHeader: true,
      items: [],
      usedHeight: Math.max(0, headerHeightPx),
    },
  ];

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

  for (let i = 0; i < blocks.length; i++) {
    const b = blocks[i];

    if (b.type === 'col-header') {
      // Keep column header together with PART heading + first question on current page
      const next1 = blocks[i + 1];
      const next2 = blocks[i + 2];
      const keepH =
        b.height +
        (next1 ? next1.height : 0) +
        (next2 ? Math.min(next2.height <= usableHeightPx ? next2.height : next2.subAHeight, usableHeightPx * 0.9) : 0);

      if (cur.items.length > 0 && cur.usedHeight + keepH > usableHeightPx - 1) {
        cur = pushPage();
      }
      cur.items.push({ block: b, splitMode: 'full' });
      cur.usedHeight += b.height;
      continue;
    }

    if (b.type === 'part-heading') {
      // keep-with-next: never leave PART heading alone at bottom of page
      const nextQ = blocks[i + 1];
      const nextRequired = nextQ
        ? (nextQ.height <= usableHeightPx ? nextQ.height : nextQ.subAHeight)
        : 0;
      const required = b.height + nextRequired;

      if ((cur.items.length > 0 || cur.usedHeight > headerHeightPx) && cur.usedHeight + required > usableHeightPx - 1) {
        // Don't start a new page right after an empty col-header; move col-header too only if col-header was first on an empty page?
        // Only push a new page if page already has content
        if (cur.usedHeight > 1) {
          cur = pushPage();
        }
      }
      cur.items.push({ block: b, splitMode: 'full' });
      cur.usedHeight += b.height;
      continue;
    }

    // Question group
    if (b.height <= usableHeightPx - 1) {
      if (cur.usedHeight > 1 && cur.usedHeight + b.height > usableHeightPx - 1) {
        cur = pushPage();
      }
      cur.items.push({ block: b, splitMode: 'full' });
      cur.usedHeight += b.height;
    } else if (b.rowB) {
      // Rare group taller than an entire page (split only between (a) and (b))
      if (cur.usedHeight > 1 && cur.usedHeight + b.subAHeight > usableHeightPx - 1) {
        cur = pushPage();
      }
      cur.items.push({ block: b, splitMode: 'part-a' });
      cur.usedHeight += b.subAHeight;

      cur = pushPage();
      cur.items.push({ block: b, splitMode: 'part-b' });
      cur.usedHeight += b.subBHeight;
    } else {
      if (cur.usedHeight > 1 && cur.usedHeight + b.height > usableHeightPx - 1) {
        cur = pushPage();
      }
      cur.items.push({ block: b, splitMode: 'full' });
      cur.usedHeight += b.height;
    }
  }

  return pages;
}

/**
 * Measures the live paper DOM stage (`.nx-paper-pages-stage`) and returns:
 *  - metrics (pxPerMm, pageHeightPx, marginPx, usableHeightPx, pageGapPx)
 *  - pages (partitioned page descriptors)
 *  - breaks (break positions & spacer heights between pages)
 */
export function computeLivePagination(stageEl) {
  const metrics = measureMmGeometry();
  if (!stageEl) {
    return { metrics, pages: [], breaks: [], pageCount: 1 };
  }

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
    return {
      metrics,
      pages: [{ pageNumber: 1, hasHeader: true, items: [], usedHeight: headerHeightPx }],
      breaks: [],
      pageCount: 1,
    };
  }

  const tbody = tableEl.querySelector('tbody') || tableEl;
  const topRows = Array.from(tbody.children).filter(
    (el) => el.tagName === 'TR' && !el.classList.contains('nx-pm-page-spacer')
  );

  const blocks = groupExamTableRows(topRows);
  const pages = packBlocksIntoPages(blocks, headerHeightPx, metrics.usableHeightPx);

  const breaks = [];
  for (let p = 1; p < pages.length; p++) {
    const prevPage = pages[p - 1];
    const nextPage = pages[p];
    const firstItem = nextPage.items[0];
    if (!firstItem) continue;

    let firstRowEl = firstItem.block.firstRow;
    let firstRowIdx = firstItem.block.rowIndices[0];
    if (firstItem.splitMode === 'part-b' && firstItem.block.rowB) {
      firstRowEl = firstItem.block.rowB;
      firstRowIdx = firstItem.block.rowIndices[2] ?? firstItem.block.rowIndices[0];
    }

    const remainingPx = Math.max(0, metrics.usableHeightPx - prevPage.usedHeight);
    const spacerHeightPx = remainingPx + metrics.marginPx + metrics.pageGapPx + metrics.marginPx;
    const gapOffsetTopPx = remainingPx + metrics.marginPx;

    breaks.push({
      nextPageNumber: nextPage.pageNumber,
      totalPages: pages.length,
      rowIndex: firstRowIdx,
      rowEl: firstRowEl,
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
  };
}

export const paginationPluginKey = new PluginKey('nxPaperPagination');

/**
 * ProseMirror plugin (decorations only — never mutates document content or history)
 * that measures rendered blocks after fonts load, resizes, and doc edits, inserting
 * exact page-break spacer widgets before the first block of each continuation page.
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

        // Clear decorations briefly? No — measure table rows ignoring `.nx-pm-page-spacer`!
        const result = computeLivePagination(stageEl);

        // Map top-level tableRow positions in current ProseMirror doc
        const pmRowPositions = [];
        editorView.state.doc.descendants((node, pos) => {
          if (node.type.name === 'tableRow') {
            pmRowPositions.push(pos);
            return false;
          }
          return true;
        });

        const widgets = [];
        const sigParts = [`N=${result.pageCount}`];

        result.breaks.forEach((brk) => {
          const pos = pmRowPositions[brk.rowIndex];
          if (typeof pos !== 'number') return;
          const hRounded = Math.round(brk.spacerHeightPx * 10) / 10;
          const gapTopRounded = Math.round(brk.gapOffsetTopPx * 10) / 10;
          sigParts.push(`${brk.rowIndex}:${hRounded}`);

          const deco = Decoration.widget(
            pos,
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

        const nextKey = sigParts.join('|');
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

      // Initial measurement + font load re-run + ResizeObserver on stage
      scheduleMeasure(40);
      if (document.fonts && document.fonts.ready) {
        document.fonts.ready.then(() => scheduleMeasure(40)).catch(() => {});
      }

      let ro = null;
      const stageEl = typeof getStageEl === 'function' ? getStageEl() : null;
      if (stageEl && typeof ResizeObserver !== 'undefined') {
        ro = new ResizeObserver(() => scheduleMeasure(80));
        ro.observe(stageEl);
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
  node.querySelectorAll('[style]').forEach((el) => {
    // Strip TipTap runtime outline/selection highlights if any leaked inline
    if (el.classList?.contains('katex')) return;
  });
  return node;
}

/**
 * Extracts standalone `<div class="nx-paper-page">...</div>` cards from a live
 * `.nx-paper-pages-stage` DOM element (or measurement stage), ensuring:
 *  - Identical pagination breaks, header, column widths, fonts and line breaks
 *  - Clean read-only cloning (no editor handles/selection/spacers)
 *  - Footer with centered "Page n of N" and right-aligned QP code on every page
 */
export function extractPaginatedPageCardsHtml(stageEl, { qpCode = '', includeGapPill = false } = {}) {
  if (!stageEl) return { pagesHtml: [], pageCount: 1, pagination: null };
  const pagination = computeLivePagination(stageEl);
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

      page.items.forEach(({ block, splitMode }) => {
        if (splitMode === 'part-a' && block.rowA) {
          const aClone = sanitizeClonedNodeForReadOnly(block.rowA.cloneNode(true));
          aClone.querySelectorAll('td[rowspan]').forEach((td) => {
            td.setAttribute('rowspan', block.rowOr ? '2' : '1');
          });
          tbody.appendChild(aClone);
          if (block.rowOr) {
            tbody.appendChild(sanitizeClonedNodeForReadOnly(block.rowOr.cloneNode(true)));
          }
          return;
        }

        if (splitMode === 'part-b' && block.rowB) {
          const bClone = sanitizeClonedNodeForReadOnly(block.rowB.cloneNode(true));
          bClone.removeAttribute('data-slot-role');
          if (block.rowA) {
            const aSpanCells = Array.from(block.rowA.children).filter((c) =>
              parseInt(c.getAttribute('rowspan') || '1', 10) > 1
            );
            aSpanCells.forEach((sc) => {
              const tdCopy = sc.cloneNode(true);
              tdCopy.removeAttribute('rowspan');
              bClone.appendChild(sanitizeClonedNodeForReadOnly(tdCopy));
            });
          }
          tbody.appendChild(bClone);
          return;
        }

        block.rows.forEach((tr) => {
          tbody.appendChild(sanitizeClonedNodeForReadOnly(tr.cloneNode(true)));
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

  return { pagesHtml, pageCount: totalPages, pagination };
}
