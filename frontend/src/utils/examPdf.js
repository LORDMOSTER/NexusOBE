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
export function buildPaginatedCardsFromRawHtml(fullHtml, { qpCode = '', includeGapPill = false, layoutDensity = 'NORMAL' } = {}) {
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
  stage.setAttribute('data-layout-density', layoutDensity || 'NORMAL');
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
        } else if (slotId && /^[BCM]\d+[ab]$/i.test(slotId)) {
          const ch = slotId.slice(-1).toLowerCase();
          lastPairId = slotId.slice(0, -1);
          tr.setAttribute('data-slot-role', ch);
        }
        if (!tr.getAttribute('data-slot-group') && slotId) {
          const m = slotId.match(/^[ABCQM](\d+)/i);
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
    const res = extractPaginatedPageCardsHtml(stage, { qpCode, includeGapPill, layoutDensity });
    return {
      pagesHtml: res.pagesHtml,
      pageCount: res.pageCount,
    };
  } finally {
    document.body.removeChild(host);
  }
}

/**
 * Waits for every <img> inside a DOM root to finish loading (with a 4s safety timeout)
 * so pagination & PDF preview measurements reflect exact rendered figure dimensions.
 */
export function waitForImagesInContainer(container, timeoutMs = 4000) {
  if (!container || typeof window === 'undefined') return Promise.resolve();
  const imgs = Array.from(container.querySelectorAll('img')).filter((img) => !img.complete);
  if (imgs.length === 0) return Promise.resolve();
  return Promise.race([
    Promise.all(
      imgs.map(
        (img) =>
          new Promise((resolve) => {
            img.addEventListener('load', resolve, { once: true });
            img.addEventListener('error', resolve, { once: true });
          })
      )
    ),
    new Promise((resolve) => setTimeout(resolve, timeoutMs)),
  ]);
}

/**
 * Extracts read-only `.nx-paper-page` cards directly from the live Step 3 editor stage,
 * cloning exactly what the faculty sees (with LaTeX rendered and editor controls stripped).
 */
export function getPaginatedPageCardsFromEditorStage(stageEl, { qpCode = '', includeGapPill = true, layoutDensity = null } = {}) {
  if (!stageEl) return { pagesHtml: [], pageCount: 1, pagination: null };
  const { pagesHtml, pageCount, pagination } = extractPaginatedPageCardsHtml(stageEl, { qpCode, includeGapPill, layoutDensity });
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
export function buildExamPdfDocumentHtmlFromPages(pagesHtml, title = 'Question Paper', { autoPrint = false, approvalFooter = '', confidentialHeader = '' } = {}) {
  const origin = typeof window !== 'undefined' ? window.location.origin : '';
  const safeTitle = String(title || 'Question Paper')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
  const rawCards = (Array.isArray(pagesHtml) ? pagesHtml : [pagesHtml]).filter(Boolean);
  const cardsWithHeaderAndFooter = rawCards.map((card, idx) => {
    let updated = card;
    if (confidentialHeader) {
      const safeConf = String(confidentialHeader)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;');
      const bannerHtml = `<div class="nx-sealed-watermark">${safeConf}</div>`;
      if (updated.includes('<div class="nx-paper-page-inner">')) {
        updated = updated.replace('<div class="nx-paper-page-inner">', `<div class="nx-paper-page-inner">${bannerHtml}`);
      } else {
        updated = bannerHtml + updated;
      }
    }
    if (approvalFooter && idx === rawCards.length - 1) {
      const safeFoot = String(approvalFooter)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;');
      const stampHtml = `<div style="margin-top:14px;padding-top:6px;border-top:1px solid #333;font-size:10.5pt;font-style:italic;text-align:right;color:#000;">${safeFoot}</div>`;
      if (updated.includes('</div></div>')) {
        updated = updated.replace(/<\/div><\/div>\s*$/, `${stampHtml}</div></div>`);
      } else {
        updated = updated + stampHtml;
      }
    }
    return updated;
  });
  const joinedCards = cardsWithHeaderAndFooter.join('\n');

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
export function exportPaginatedPagesToPdf(pagesHtml, title = 'Question Paper', opts = {}) {
  if (!pagesHtml || (Array.isArray(pagesHtml) && pagesHtml.length === 0)) return false;
  const printWin = window.open('', '_blank', 'width=960,height=840');
  if (!printWin) return false;

  const docHtml = buildExamPdfDocumentHtmlFromPages(pagesHtml, title, {
    autoPrint: true,
    approvalFooter: opts.approvalFooter || '',
    confidentialHeader: opts.confidentialHeader || '',
  });
  printWin.document.open();
  printWin.document.write(docHtml);
  printWin.document.close();
  return true;
}

/**
 * Unified export from a live Step 3 Editor DOM stage (used by Download PDF & Complete & Save).
 */
export function downloadExamPdfFromStage(stageEl, title = 'Question Paper', { qpCode = '', approvalFooter = '', confidentialHeader = '', layoutDensity = null } = {}) {
  if (!stageEl) return false;
  const { pagesHtml } = getPaginatedPageCardsFromEditorStage(stageEl, { qpCode, includeGapPill: false, layoutDensity });
  return exportPaginatedPagesToPdf(pagesHtml, title, { approvalFooter, confidentialHeader });
}

/**
 * Unified export from saved HTML (e.g., FacultyDashboard timeline cards).
 */
export function downloadExamPdf(fullHtml, title = 'Question Paper', { qpCode = '', approvalFooter = '', confidentialHeader = '', layoutDensity = 'NORMAL' } = {}) {
  if (!fullHtml) return false;
  const { pagesHtml } = buildPaginatedCardsFromRawHtml(fullHtml, { qpCode, includeGapPill: false, layoutDensity });
  if (pagesHtml.length > 0) {
    return exportPaginatedPagesToPdf(pagesHtml, title, { approvalFooter, confidentialHeader });
  }
  return exportPaginatedPagesToPdf(
    [`<div class="nx-paper-page" data-layout-density="${layoutDensity || 'NORMAL'}"><div class="nx-paper-page-inner">${renderLatexInHtml(fullHtml)}</div></div>`],
    title,
    { approvalFooter, confidentialHeader }
  );
}

export function buildExamPdfDocumentHtml(fullHtml, title = 'Question Paper', { autoPrint = false, qpCode = '', approvalFooter = '', layoutDensity = 'NORMAL' } = {}) {
  const { pagesHtml } = buildPaginatedCardsFromRawHtml(fullHtml, { qpCode, includeGapPill: !autoPrint, layoutDensity });
  return buildExamPdfDocumentHtmlFromPages(pagesHtml, title, { autoPrint, approvalFooter });
}

/**
 * Standalone printable Answer Key & Marking Scheme PDF — completely separate from the Question Paper PDF.
 */
export function downloadAnswerKeyPdf(exportData) {
  if (!exportData || typeof window === 'undefined') return false;
  const win = window.open('', '_blank', 'width=960,height=840');
  if (!win) return false;

  const esc = (v) => String(v == null ? '' : v)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');

  const itemsHtml = (Array.isArray(exportData.items) ? exportData.items : []).map((item) => {
    const schemeRows = (Array.isArray(item.scheme) ? item.scheme : []).map((sp) => `
      <tr>
        <td>${esc(sp.point)}</td>
        <td style="width:72px;text-align:center;font-weight:700;">${esc(sp.marks)}</td>
      </tr>
    `).join('');

    return `
      <div style="margin-bottom:14px;border:1px solid #000;padding:10px 12px;break-inside:avoid;page-break-inside:avoid;">
        <div style="display:flex;justify-content:space-between;align-items:center;border-bottom:1px solid #000;padding-bottom:4px;margin-bottom:8px;font-weight:700;">
          <span>Slot ${esc(item.slotId)} (${esc(item.part ? `Part ${item.part}` : '')})</span>
          <span>Max Marks: ${esc(item.marks)} ${item.verified ? '· Verified' : '· Unverified Draft'}</span>
        </div>
        ${item.questionText ? `<div style="font-size:10.5pt;color:#333;margin-bottom:6px;"><strong>Q:</strong> ${esc(item.questionText)}</div>` : ''}
        <div style="font-size:11pt;margin-bottom:8px;white-space:pre-wrap;"><strong>Answer:</strong> ${renderLatexInHtml(esc(item.answerText || 'Manual entry required'))}</div>
        ${schemeRows ? `
          <table style="width:100%;border-collapse:collapse;font-size:10.5pt;">
            <thead>
              <tr style="background:#F3F4F6;">
                <th style="border:1px solid #000;padding:4px 8px;text-align:left;">Marking Scheme Point</th>
                <th style="border:1px solid #000;padding:4px 8px;text-align:center;width:72px;">Marks</th>
              </tr>
            </thead>
            <tbody>${schemeRows}</tbody>
          </table>
        ` : ''}
      </div>
    `;
  }).join('\n');

  const isQuiz = Boolean(exportData.isQuiz || exportData.compactKeySummary);
  const compactPairs = (exportData.compactKeySummary || '')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);

  const compactGridHtml = isQuiz && compactPairs.length > 0 ? `
    <div style="border:1.5px solid #000;padding:12px 14px;margin-bottom:16px;">
      <div style="font-weight:700;font-size:11.5pt;margin-bottom:10px;text-transform:uppercase;letter-spacing:0.04em;">
        Quick MCQ Answer Key
      </div>
      <div style="display:grid;grid-template-columns:repeat(5, minmax(0, 1fr));gap:8px;font-family:'JetBrains Mono',monospace;font-size:11pt;font-weight:700;">
        ${compactPairs.map((pair) => `<div style="border:1px solid #000;padding:5px 8px;text-align:center;">${esc(pair)}</div>`).join('')}
      </div>
    </div>
  ` : '';

  const explanationsWrapperStart = isQuiz
    ? '<div style="page-break-before:always;break-before:page;"><h2 style="font-size:12.5pt;border-bottom:1px solid #000;padding-bottom:6px;margin-bottom:12px;">Detailed Explanations &amp; Rationales</h2>'
    : '';
  const explanationsWrapperEnd = isQuiz ? '</div>' : '';

  const docTitle = `${exportData.paperCode || exportData.courseId || 'Exam'}-ANSWER-KEY`;
  win.document.open();
  win.document.write(`<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <title>${esc(docTitle)}</title>
  <style>
    @page { size: A4 portrait; margin: 16mm; }
    body { font-family: 'Times New Roman', serif; color: #000; background: #fff; font-size: 11.5pt; line-height: 1.4; margin: 0; padding: 16px; }
    td { border: 1px solid #000; padding: 4px 8px; }
  </style>
</head>
<body>
  <div style="border:2px solid #000;padding:8px 12px;text-align:center;font-weight:700;letter-spacing:0.08em;font-size:12pt;margin-bottom:12px;">
    ${esc(exportData.headerLine || 'CONFIDENTIAL - FOR EVALUATORS ONLY')}
  </div>
  <div style="display:flex;justify-content:space-between;flex-wrap:wrap;gap:8px;margin-bottom:14px;border-bottom:1px solid #000;padding-bottom:8px;">
    <div><strong>${esc(exportData.title || 'Answer Key & Marking Scheme')}</strong></div>
    <div><strong>Code:</strong> ${esc(exportData.paperCode || '—')} | <strong>Course:</strong> ${esc(exportData.courseId || '—')} | <strong>Date:</strong> ${esc(exportData.examDate || '—')}</div>
  </div>
  ${compactGridHtml}
  ${explanationsWrapperStart}${itemsHtml}${explanationsWrapperEnd}
  ${exportData.approvalFooter ? `<div style="margin-top:16px;text-align:right;font-style:italic;border-top:1px solid #000;padding-top:6px;">${esc(exportData.approvalFooter)}</div>` : ''}
  <script>setTimeout(function(){ window.focus(); window.print(); }, 200);</script>
</body>
</html>`);
  win.document.close();
  return true;
}
