import katex from 'katex';
import paperCssRaw from '../components/exam/paper.css?raw';
import { extractPaginatedPageCardsHtml } from '../components/exam/paperPagination';

/**
 * Renders `$...$` inline LaTeX and `<span data-type="inline-math" data-latex="...">`
 * nodes into static KaTeX HTML so equations display accurately in both the Step 3
 * PDF Preview and downloaded/printed PDFs.
 */
export function renderLatexInHtml(html) {
  if (!html || typeof window === 'undefined') return html || '';

  try {
    const parser = new DOMParser();
    const doc = parser.parseFromString(`<div id="__root">${html}</div>`, 'text/html');
    const root = doc.getElementById('__root');
    if (!root) return html;

    // 1. Render explicit TipTap InlineMath spans first (if not already rendered as .katex)
    root.querySelectorAll('span[data-type="inline-math"]').forEach((el) => {
      if (el.querySelector('.katex')) return;
      const latex = el.getAttribute('data-latex') || el.textContent.replace(/^\$+|\$+$/g, '');
      try {
        el.outerHTML = katex.renderToString(latex, { throwOnError: false, displayMode: false });
      } catch {
        // leave text untouched on parse failure
      }
    });

    // 2. Render raw $...$ inside text nodes (skip existing .katex or script/style nodes)
    const walker = doc.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    const textNodes = [];
    let node;
    while ((node = walker.nextNode())) {
      const p = node.parentElement;
      if (!p) continue;
      if (p.closest('.katex, script, style, code, pre')) continue;
      if (node.nodeValue && /\$[^$\n]+?\$/.test(node.nodeValue)) {
        textNodes.push(node);
      }
    }

    textNodes.forEach((tn) => {
      const raw = tn.nodeValue;
      const frag = doc.createDocumentFragment();
      const regex = /\$([^$\n]+?)\$/g;
      let lastIdx = 0;
      let match;
      while ((match = regex.exec(raw)) !== null) {
        if (match.index > lastIdx) {
          frag.appendChild(doc.createTextNode(raw.slice(lastIdx, match.index)));
        }
        const expr = match[1].trim();
        if (/^\d+(?:[.,]\d+)?$/.test(expr)) {
          frag.appendChild(doc.createTextNode(match[0]));
        } else {
          const span = doc.createElement('span');
          try {
            span.innerHTML = katex.renderToString(expr, { throwOnError: false, displayMode: false });
          } catch {
            span.textContent = match[0];
          }
          frag.appendChild(span);
        }
        lastIdx = regex.lastIndex;
      }
      if (lastIdx < raw.length) {
        frag.appendChild(doc.createTextNode(raw.slice(lastIdx)));
      }
      tn.parentNode?.replaceChild(frag, tn);
    });

    return root.innerHTML;
  } catch {
    return html;
  }
}

/**
 * Normalizes raw saved HTML (e.g., from Dashboard / earlier drafts) inside an
 * offscreen 210mm `.nx-paper-pages-stage` container using `paper.css` so the exact
 * same DOM block packer splits it into A4 `.nx-paper-page` cards.
 */
export function buildPaginatedCardsFromRawHtml(fullHtml, { qpCode = '', includeGapPill = false } = {}) {
  if (!fullHtml || typeof window === 'undefined') {
    return { pagesHtml: [], pageCount: 1 };
  }

  const processed = renderLatexInHtml(fullHtml);
  const host = document.createElement('div');
  host.style.cssText =
    'position:fixed;left:-99999px;top:0;width:210mm;visibility:hidden;pointer-events:none;z-index:-1;';

  const styleTag = document.createElement('style');
  styleTag.textContent = paperCssRaw;
  host.appendChild(styleTag);

  const stage = document.createElement('div');
  stage.className = 'nx-paper-pages-stage';
  const flow = document.createElement('div');
  flow.className = 'nx-paper-flow-layer';

  const parser = new DOMParser();
  const doc = parser.parseFromString(`<div id="__raw">${processed}</div>`, 'text/html');
  const root = doc.getElementById('__raw');

  if (root) {
    // Normalize table classes and group metadata on raw/legacy HTML
    const mainTable = root.querySelector('table:not(.nx-slot-subtable)');
    if (mainTable) {
      mainTable.classList.add('nx-exam-table');
      mainTable.querySelectorAll('a').forEach((a) => {
        a.replaceWith(doc.createTextNode(a.textContent || ''));
      });
      const rows = Array.from(mainTable.querySelectorAll(':scope > tbody > tr, :scope > tr'));
      let lastPairId = null;
      rows.forEach((tr) => {
        const cells = Array.from(tr.children).filter((el) => el.tagName === 'TD' || el.tagName === 'TH');
        const txt = (tr.textContent || '').replace(/\s+/g, ' ').trim();
        if (cells.length >= 2 && cells.every((c) => c.tagName === 'TH')) {
          tr.setAttribute('data-row-kind', 'col-header');
          return;
        }
        if (cells.length === 1 && (cells[0].colSpan || 1) >= 4 && /^PART\s+[ABC]/i.test(txt)) {
          tr.setAttribute('data-row-kind', 'part-heading');
          cells[0].classList.add('nx-part-heading');
          lastPairId = null;
          return;
        }
        const isOr =
          (cells.length === 1 && (cells[0].colSpan || 1) === 2 && /^\(?\s*or\s*\)?$/i.test(txt)) ||
          (cells.length === 2 && /^\(?\s*or\s*\)?$/i.test((cells[1]?.textContent || '').replace(/\s+/g, ' ').trim()));
        let slotId = tr.getAttribute('data-slot') || '';
        if (isOr) {
          tr.setAttribute('data-slot-role', 'or');
          const orCell = doc.createElement('td');
          orCell.setAttribute('colspan', '2');
          orCell.className = 'nx-or-cell';
          orCell.textContent = 'Or';
          tr.replaceChildren(orCell);
          if (!slotId && lastPairId) {
            slotId = `${lastPairId}-or`;
            tr.setAttribute('data-slot', slotId);
          }
        } else if (slotId && /^[BC]\d+[ab]$/i.test(slotId)) {
          const ch = slotId.slice(-1).toLowerCase();
          lastPairId = slotId.slice(0, -1);
          tr.setAttribute('data-slot-role', ch);
        }
        if (!tr.getAttribute('data-slot-group') && slotId) {
          const m = slotId.match(/^[ABC](\d+)/i);
          if (m) tr.setAttribute('data-slot-group', `Q${m[1]}`);
        }
      });
    }
    flow.innerHTML = root.innerHTML;
  }

  stage.appendChild(flow);
  host.appendChild(stage);
  document.body.appendChild(host);

  try {
    const res = extractPaginatedPageCardsHtml(stage, { qpCode, includeGapPill });
    return {
      pagesHtml: res.pagesHtml,
      pageCount: res.pageCount,
    };
  } finally {
    document.body.removeChild(host);
  }
}

/**
 * Extracts read-only `.nx-paper-page` cards directly from the live Step 3 editor stage,
 * cloning exactly what the faculty sees (with LaTeX rendered and editor controls stripped).
 */
export function getPaginatedPageCardsFromEditorStage(stageEl, { qpCode = '', includeGapPill = true } = {}) {
  if (!stageEl) return { pagesHtml: [], pageCount: 1, pagination: null };
  const { pagesHtml, pageCount, pagination } = extractPaginatedPageCardsHtml(stageEl, { qpCode, includeGapPill });
  return {
    pagesHtml: pagesHtml.map((pHtml) => renderLatexInHtml(pHtml)),
    pageCount,
    pagination,
  };
}

/**
 * Builds the standalone A4 HTML document from pre-paginated `.nx-paper-page` cards
 * using the single `paper.css` stylesheet. Every card prints on its own A4 page
 * with selectable text.
 */
export function buildExamPdfDocumentHtmlFromPages(pagesHtml, title = 'Question Paper', { autoPrint = false } = {}) {
  const origin = typeof window !== 'undefined' ? window.location.origin : '';
  const safeTitle = String(title || 'Question Paper')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
  const joinedCards = (Array.isArray(pagesHtml) ? pagesHtml : [pagesHtml]).filter(Boolean).join('\n');

  const printScript = autoPrint
    ? `<script>
    (function () {
      var imgs = Array.prototype.slice.call(document.images || []);
      var waitImgs = Promise.all(imgs.map(function (img) {
        if (img.complete) return Promise.resolve();
        return new Promise(function (resolve) {
          img.onload = resolve;
          img.onerror = resolve;
        });
      }));
      var waitFonts = (document.fonts && document.fonts.ready) ? document.fonts.ready : Promise.resolve();
      Promise.all([waitImgs, waitFonts]).then(function () {
        setTimeout(function () {
          window.focus();
          window.print();
        }, 180);
      });
    })();
  </script>`
    : '';

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <title>${safeTitle}</title>
  <link rel="stylesheet" href="${origin}/katex/katex.min.css" />
  <style>
    ${paperCssRaw}
    html, body {
      margin: 0;
      padding: ${autoPrint ? '0' : '18px 0'};
      background: ${autoPrint ? '#FFFFFF' : '#D8DEE9'};
      color: #000000;
      -webkit-print-color-adjust: exact;
      print-color-adjust: exact;
    }
  </style>
</head>
<body>
  <div class="nx-paper-workspace-desk">${joinedCards}</div>
  ${printScript}
</body>
</html>`;
}

/**
 * Shared single-pipeline export helper: takes paginated `.nx-paper-page` cards
 * (cloned from Editor/Preview or paginated offscreen from saved HTML) and opens
 * the A4 print-to-PDF window with selectable text and exact 1:1 pagination.
 */
export function exportPaginatedPagesToPdf(pagesHtml, title = 'Question Paper') {
  if (!pagesHtml || (Array.isArray(pagesHtml) && pagesHtml.length === 0)) return false;
  const printWin = window.open('', '_blank', 'width=960,height=840');
  if (!printWin) return false;

  const docHtml = buildExamPdfDocumentHtmlFromPages(pagesHtml, title, { autoPrint: true });
  printWin.document.open();
  printWin.document.write(docHtml);
  printWin.document.close();
  return true;
}

/**
 * Unified export from a live Step 3 Editor DOM stage (used by Download PDF & Complete & Save).
 */
export function downloadExamPdfFromStage(stageEl, title = 'Question Paper', { qpCode = '' } = {}) {
  if (!stageEl) return false;
  const { pagesHtml } = getPaginatedPageCardsFromEditorStage(stageEl, { qpCode, includeGapPill: false });
  return exportPaginatedPagesToPdf(pagesHtml, title);
}

/**
 * Unified export from saved HTML (e.g., FacultyDashboard timeline cards).
 */
export function downloadExamPdf(fullHtml, title = 'Question Paper', { qpCode = '' } = {}) {
  if (!fullHtml) return false;
  const { pagesHtml } = buildPaginatedCardsFromRawHtml(fullHtml, { qpCode, includeGapPill: false });
  if (pagesHtml.length > 0) {
    return exportPaginatedPagesToPdf(pagesHtml, title);
  }
  return exportPaginatedPagesToPdf(
    [`<div class="nx-paper-page"><div class="nx-paper-page-inner">${renderLatexInHtml(fullHtml)}</div></div>`],
    title
  );
}

export function buildExamPdfDocumentHtml(fullHtml, title = 'Question Paper', { autoPrint = false, qpCode = '' } = {}) {
  const { pagesHtml } = buildPaginatedCardsFromRawHtml(fullHtml, { qpCode, includeGapPill: !autoPrint });
  return buildExamPdfDocumentHtmlFromPages(pagesHtml, title, { autoPrint });
}
