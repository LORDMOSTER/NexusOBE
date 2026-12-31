import { Node, Extension, mergeAttributes } from '@tiptap/core';
import { ReactNodeViewRenderer } from '@tiptap/react';
import { TableRow } from '@tiptap/extension-table-row';
import { TableCell } from '@tiptap/extension-table-cell';
import { TableHeader } from '@tiptap/extension-table-header';
import { Plugin, PluginKey } from '@tiptap/pm/state';
import { InlineMathNodeView, SlotDataTableNodeView, SubPartNodeView, McqBlockNodeView, FigureBlockNodeView } from './SlotNodeViews';
import { createPaginationPlugin } from './paperPagination';

/**
 * Infers a canonical slot ID (e.g. "A1", "B12b", "C16a") from Q.No cell text
 * for older drafts or `(b)` continuation rows.
 */
export function inferSlotIdFromQNo(qNoText, lastPairId = null) {
  if (!qNoText) return null;
  const clean = String(qNoText).replace(/\s+/g, ' ').trim();
  const partBCMatch = clean.match(/^(1[1-6])\s*[.)]?\s*\(?\s*([ab])\s*\)?$/i);
  if (partBCMatch) {
    const num = parseInt(partBCMatch[1], 10);
    const ch = partBCMatch[2].toLowerCase();
    return num === 16 ? `C16${ch}` : `B${num}${ch}`;
  }
  const egMatch = clean.match(/^([1-5])\s*[.)]?\s*\(?\s*([ab])\s*\)?$/i);
  if (egMatch) {
    return `M${egMatch[1]}${egMatch[2].toLowerCase()}`;
  }
  if (/^\(?\s*b\s*\)?$/i.test(clean) && lastPairId) {
    return `${lastPairId}b`;
  }
  const partAMatch = clean.match(/^(\d{1,2})\.?$/);
  if (partAMatch) {
    const n = parseInt(partAMatch[1], 10);
    if (n >= 1 && n <= 20) return n <= 10 ? `A${n}` : `Q${n}`;
  }
  return null;
}

function slotIdToGroupId(slotId) {
  if (!slotId) return null;
  const m = String(slotId).match(/^[ABCQM](\d+)/i);
  return m ? `Q${m[1]}` : null;
}

/**
 * Normalizes exam table HTML before loading into TipTap:
 * 1. Ensures every question row has `data-slot`, `data-slot-group` (`Q1`..`Q16`),
 *    `data-slot-role` (`a`, `or`, `b`), and tags `col-header` / `part-heading` rows.
 * 2. Wraps nested question data tables in `<div data-type="slot-data-table" ...>`
 *    so TipTap's outer exam table commands never conflict with embedded data tables.
 * 3. Converts raw `$...$` expressions into `<span data-type="inline-math" data-latex="...">`
 *    so equations render via KaTeX immediately inside TipTap.
 */
export function prepareExamHtmlForEditor(html) {
  if (!html || typeof window === 'undefined') return html || '';
  try {
    const parser = new DOMParser();
    const doc = parser.parseFromString(`<div id="__prep">${html}</div>`, 'text/html');
    const root = doc.getElementById('__prep');
    if (!root) return html;

    const mainTable = root.querySelector('table');
    if (mainTable) {
      mainTable.classList.add('nx-exam-table');
      // Strip any accidental <a> tags (e.g. "Q.No" auto-linked in older drafts)
      mainTable.querySelectorAll('a').forEach((a) => {
        const txt = doc.createTextNode(a.textContent || '');
        a.replaceWith(txt);
      });

      const topRows = Array.from(mainTable.querySelectorAll(':scope > tbody > tr, :scope > tr'));
      let lastPairId = null;

      topRows.forEach((tr) => {
        const cells = Array.from(tr.children).filter((el) => el.tagName === 'TD' || el.tagName === 'TH');
        const rowText = (tr.textContent || '').replace(/\s+/g, ' ').trim();

        // Column header row (`Q.No | Question | CO | K | Marks`)
        if (cells.length >= 2 && cells.every((c) => c.tagName === 'TH')) {
          tr.setAttribute('data-row-kind', 'col-header');
          if (cells[0] && /q\.?\s*no/i.test(cells[0].textContent || '')) cells[0].textContent = 'Q.No';
          if (cells[1] && /questions?/i.test(cells[1].textContent || '')) cells[1].textContent = 'Question';
          if (cells[3] && /k1\s*-\s*k6|bloom/i.test(cells[3].textContent || '')) cells[3].textContent = 'K';
          return;
        }

        // PART / QUIZ heading row
        if (cells.length === 1 && (cells[0].colSpan || 1) >= 4 && /^(?:PART\s+[ABC]|QUIZ\b)/i.test(rowText)) {
          tr.setAttribute('data-row-kind', 'part-heading');
          cells[0].classList.add('nx-part-heading');
          lastPairId = null;
          return;
        }

        // Check for Or divider row (supports single colspan=2 cell or legacy 2-cell Or row)
        const isOrRow =
          (cells.length === 1 && (cells[0].colSpan || 1) === 2 && /^\(?\s*or\s*\)?$/i.test(rowText)) ||
          (cells.length === 2 && /^\(?\s*or\s*\)?$/i.test((cells[1]?.textContent || '').replace(/\s+/g, ' ').trim()));

        let slotId = tr.getAttribute('data-slot');
        if (!slotId) {
          if (isOrRow && lastPairId) {
            slotId = `${lastPairId}-or`;
          } else if (cells.length >= 2 && cells[0].tagName === 'TD' && !cells[0].hasAttribute('colspan')) {
            slotId = inferSlotIdFromQNo(cells[0].textContent, lastPairId);
          }
          if (slotId) {
            tr.setAttribute('data-slot', slotId);
          }
        }

        if (isOrRow) {
          tr.setAttribute('data-slot-role', 'or');
          // Normalize Or row into ONE cell spanning Q.No + Question (colspan=2)
          const orCell = doc.createElement('td');
          orCell.setAttribute('colspan', '2');
          orCell.className = 'nx-or-cell';
          orCell.textContent = 'Or';
          tr.replaceChildren(orCell);
        } else if (slotId && /^[BC]\d+[ab]$/i.test(slotId)) {
          const ch = slotId.slice(-1).toLowerCase();
          lastPairId = slotId.slice(0, -1);
          tr.setAttribute('data-slot-role', ch);
          if (ch === 'b' && cells[0]) {
            cells[0].textContent = '(b)';
          }
        } else if (rowText.startsWith('PART ')) {
          lastPairId = null;
        }

        const grp = tr.getAttribute('data-slot-group') || slotIdToGroupId(slotId);
        if (grp) {
          tr.setAttribute('data-slot-group', grp);
        }

        // Convert nested tables inside question cell into atomic SlotDataTable nodes
        const qCell = cells.length >= 2 ? cells[1] : null;
        if (qCell) {
          qCell.querySelectorAll('figure[data-type="figure-block"], div[data-type="figure-block"]').forEach((figEl) => {
            const fid = figEl.getAttribute('data-figure-id') || '';
            const rawSrc = figEl.getAttribute('data-src') || figEl.querySelector('img')?.getAttribute('src') || (fid ? `/api/figures/${fid}/image` : '');
            if (rawSrc && !figEl.getAttribute('data-src')) figEl.setAttribute('data-src', rawSrc);
          });
          qCell.querySelectorAll('table:not(.nx-slot-subtable), table.nx-slot-subtable').forEach((subTbl) => {
            const subRows = Array.from(subTbl.querySelectorAll('tr'));
            let headers = [];
            const dataRows = [];
            subRows.forEach((sr, idx) => {
              const vals = Array.from(sr.querySelectorAll('th, td')).map((c) => (c.textContent || '').trim());
              if (vals.length === 0) return;
              const isHeader = idx === 0 && (sr.querySelector('th') || /bold|#f3f4f6/i.test(sr.innerHTML));
              if (isHeader && headers.length === 0) {
                headers = vals;
              } else {
                dataRows.push(vals);
              }
            });
            const holder = doc.createElement('div');
            holder.setAttribute('data-type', 'slot-data-table');
            holder.setAttribute('data-table-json', JSON.stringify({ headers, rows: dataRows }));
            subTbl.replaceWith(holder);
          });
        }
      });
    }

    // Convert raw $...$ text into InlineMath spans
    const walker = doc.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    const nodes = [];
    let n;
    while ((n = walker.nextNode())) {
      const p = n.parentElement;
      if (!p || p.closest('[data-type="inline-math"], [data-type="slot-data-table"], .katex, script, style')) continue;
      if (n.nodeValue && /\$[^$\n]+?\$/.test(n.nodeValue)) {
        nodes.push(n);
      }
    }
    nodes.forEach((tn) => {
      const raw = tn.nodeValue;
      const frag = doc.createDocumentFragment();
      const regex = /\$([^$\n]+?)\$/g;
      let last = 0;
      let match;
      while ((match = regex.exec(raw)) !== null) {
        if (match.index > last) frag.appendChild(doc.createTextNode(raw.slice(last, match.index)));
        const expr = match[1].trim();
        if (/^\d+(?:[.,]\d+)?$/.test(expr)) {
          frag.appendChild(doc.createTextNode(match[0]));
        } else {
          const span = doc.createElement('span');
          span.setAttribute('data-type', 'inline-math');
          span.setAttribute('data-latex', expr);
          span.textContent = `$${expr}$`;
          frag.appendChild(span);
        }
        last = regex.lastIndex;
      }
      if (last < raw.length) frag.appendChild(doc.createTextNode(raw.slice(last)));
      tn.parentNode?.replaceChild(frag, tn);
    });

    return root.innerHTML;
  } catch {
    return html;
  }
}

/**
 * TipTap TableRow extension preserving `data-slot`, `data-slot-group`, `data-slot-role`,
 * and `data-row-kind`, while locking `(OR)` divider rows against manual text edits.
 */
export const SlotTableRow = TableRow.extend({
  addAttributes() {
    return {
      ...this.parent?.(),
      slot: {
        default: null,
        parseHTML: (el) => el.getAttribute('data-slot') || null,
        renderHTML: (attrs) => (attrs.slot ? { 'data-slot': attrs.slot } : {}),
      },
      slotGroup: {
        default: null,
        parseHTML: (el) => el.getAttribute('data-slot-group') || slotIdToGroupId(el.getAttribute('data-slot')) || null,
        renderHTML: (attrs) => (attrs.slotGroup ? { 'data-slot-group': attrs.slotGroup } : {}),
      },
      slotRole: {
        default: null,
        parseHTML: (el) => el.getAttribute('data-slot-role') || null,
        renderHTML: (attrs) => (attrs.slotRole ? { 'data-slot-role': attrs.slotRole } : {}),
      },
      rowKind: {
        default: null,
        parseHTML: (el) => el.getAttribute('data-row-kind') || null,
        renderHTML: (attrs) => {
          if (!attrs.rowKind) return {};
          return attrs.rowKind === 'col-header'
            ? { 'data-row-kind': attrs.rowKind, spellcheck: 'false' }
            : { 'data-row-kind': attrs.rowKind };
        },
      },
    };
  },
  addProseMirrorPlugins() {
    return [
      new Plugin({
        key: new PluginKey('lockOrRows'),
        filterTransaction(tr, state) {
          if (!tr.docChanged || tr.getMeta('allowOrEdit')) return true;
          const { from, to } = tr.selection;
          let touchesOrRow = false;
          const checkDoc = state.doc;
          checkDoc.nodesBetween(
            Math.max(0, from),
            Math.min(checkDoc.content.size, Math.max(from, to)),
            (node) => {
              if (node.type.name === 'tableRow' && typeof node.attrs.slot === 'string' && node.attrs.slot.endsWith('-or')) {
                touchesOrRow = true;
                return false;
              }
              return true;
            }
          );
          return !touchesOrRow;
        },
      }),
    ];
  },
});

export const SlotTableCell = TableCell.extend({
  addAttributes() {
    return {
      ...this.parent?.(),
      slot: {
        default: null,
        parseHTML: (el) => el.getAttribute('data-slot') || null,
        renderHTML: (attrs) => (attrs.slot ? { 'data-slot': attrs.slot } : {}),
      },
      cellClass: {
        default: null,
        parseHTML: (el) => el.getAttribute('class') || null,
        renderHTML: (attrs) => (attrs.cellClass ? { class: attrs.cellClass } : {}),
      },
    };
  },
});

export const SlotTableHeader = TableHeader.extend({
  addAttributes() {
    return {
      ...this.parent?.(),
      spellcheck: {
        default: 'false',
        parseHTML: () => 'false',
        renderHTML: () => ({ spellcheck: 'false' }),
      },
    };
  },
});

/**
 * TipTap Extension wrapping the ProseMirror decoration-only pagination plugin.
 */
export function createPaperPaginationExtension({ getStageEl, onPagesChange }) {
  return Extension.create({
    name: 'nxPaperPagination',
    addProseMirrorPlugins() {
      return [createPaginationPlugin({ getStageEl, onPagesChange })];
    },
  });
}

/**
 * Real TipTap block node for question sub-parts (`(i)  text ...  (7)`),
 * compatible with `@tiptap/extension-text-align` (`types: ['heading', 'paragraph', 'subPart']`).
 * Only the text span is editable and aligned; label and marks remain fixed in their slots.
 */
export const SubPart = Node.create({
  name: 'subPart',
  group: 'block',
  content: 'inline*',

  addAttributes() {
    return {
      label: {
        default: 'i',
        parseHTML: (el) => (el.getAttribute('data-label') || 'i').replace(/[()]/g, '').trim() || 'i',
        renderHTML: (attrs) => ({ 'data-label': String(attrs.label || 'i').replace(/[()]/g, '').trim() || 'i' }),
      },
      marks: {
        default: 0,
        parseHTML: (el) => {
          const m = el.getAttribute('data-marks');
          const parsed = m ? parseInt(m, 10) : 0;
          return Number.isNaN(parsed) ? 0 : parsed;
        },
        renderHTML: (attrs) => ({ 'data-marks': String(attrs.marks ?? 0) }),
      },
    };
  },

  parseHTML() {
    return [
      {
        tag: 'div[data-subpart="true"]',
        priority: 70,
        contentElement: 'span[data-subpart-text]',
      },
      {
        tag: 'p[data-subpart="true"]',
        priority: 65,
        contentElement: 'span[data-subpart-text]',
      },
    ];
  },

  renderHTML({ node, HTMLAttributes }) {
    const cleanLabel = String(node.attrs.label || 'i').replace(/[()]/g, '').trim() || 'i';
    const marks = node.attrs.marks ?? 0;
    const align = node.attrs.textAlign || 'left';
    const merged = mergeAttributes(HTMLAttributes, {
      class: 'nx-subpart-row',
      'data-subpart': 'true',
      'data-label': cleanLabel,
      'data-marks': String(marks),
      'data-text-align': align,
    });
    merged.style = `text-align:${align}`;
    return [
      'div',
      merged,
      ['span', { class: 'nx-subpart-label', 'data-subpart-label': 'true' }, `(${cleanLabel})`],
      ['span', { class: 'nx-subpart-text', 'data-subpart-text': 'true', style: `text-align:${align}` }, 0],
      ['span', { class: 'nx-subpart-marks', 'data-subpart-marks': 'true' }, `(${marks})`],
    ];
  },

  addNodeView() {
    return ReactNodeViewRenderer(SubPartNodeView);
  },
});

/**
 * Custom atomic inline KaTeX node supporting `$...$` equations inside TipTap.
 */
export const InlineMath = Node.create({
  name: 'inlineMath',
  group: 'inline',
  inline: true,
  atom: true,

  addAttributes() {
    return {
      latex: {
        default: '',
        parseHTML: (el) => el.getAttribute('data-latex') || el.textContent?.replace(/^\$+|\$+$/g, '') || '',
        renderHTML: (attrs) => ({ 'data-latex': attrs.latex || '' }),
      },
    };
  },

  parseHTML() {
    return [{ tag: 'span[data-type="inline-math"]' }];
  },

  renderHTML({ HTMLAttributes }) {
    const latex = HTMLAttributes['data-latex'] || '';
    return ['span', mergeAttributes(HTMLAttributes, { 'data-type': 'inline-math' }), `$${latex}$`];
  },

  addNodeView() {
    return ReactNodeViewRenderer(InlineMathNodeView);
  },
});

/**
 * Atomic block node for structured data tables inside a single question's Questions cell.
 * Serializes back to a standard bordered HTML `<table>` when saving/exporting.
 */
export const SlotDataTable = Node.create({
  name: 'slotDataTable',
  group: 'block',
  atom: true,

  addAttributes() {
    return {
      headers: {
        default: [],
        parseHTML: (el) => {
          try {
            const parsed = JSON.parse(el.getAttribute('data-table-json') || '{}');
            return Array.isArray(parsed.headers) ? parsed.headers : [];
          } catch {
            return [];
          }
        },
      },
      rows: {
        default: [],
        parseHTML: (el) => {
          try {
            const parsed = JSON.parse(el.getAttribute('data-table-json') || '{}');
            return Array.isArray(parsed.rows) ? parsed.rows : [];
          } catch {
            return [];
          }
        },
      },
    };
  },

  parseHTML() {
    return [{ tag: 'div[data-type="slot-data-table"]' }];
  },

  renderHTML({ node }) {
    const headers = Array.isArray(node.attrs.headers) ? node.attrs.headers : [];
    const rows = Array.isArray(node.attrs.rows) ? node.attrs.rows : [];
    const json = JSON.stringify({ headers, rows });

    const trChildren = [];
    if (headers.length > 0) {
      trChildren.push([
        'tr',
        {},
        ...headers.map((h) => [
          'td',
          { style: 'border:1px solid #000;padding:4px 6px;font-weight:bold;background:#f3f4f6;text-align:center;' },
          String(h ?? ''),
        ]),
      ]);
    }
    rows.forEach((row) => {
      const cells = Array.isArray(row) ? row : [];
      trChildren.push([
        'tr',
        {},
        ...cells.map((c) => [
          'td',
          { style: 'border:1px solid #000;padding:4px 6px;text-align:center;' },
          String(c ?? ''),
        ]),
      ]);
    });

    return [
      'div',
      { 'data-type': 'slot-data-table', 'data-table-json': json },
      [
        'table',
        {
          class: 'nx-slot-subtable',
          border: '1',
          cellpadding: '4',
          cellspacing: '0',
          style: 'width:96%;margin:6px 0;border-collapse:collapse;font-size:12px;',
        },
        ['tbody', {}, ...trChildren],
      ],
    ];
  },

  addNodeView() {
    return ReactNodeViewRenderer(SlotDataTableNodeView);
  },
});

/**
 * Atomic block node for 1-mark MCQ Quiz questions (stem + 4 options A-D).
 * Serializes cleanly back to HTML for backend ExamHtmlSlotParser, preview, and examPdf.js.
 */
export const McqBlock = Node.create({
  name: 'mcqBlock',
  group: 'block',
  atom: true,

  addAttributes() {
    return {
      slot: {
        default: '',
        parseHTML: (el) => el.getAttribute('data-slot') || '',
      },
      stem: {
        default: '',
        parseHTML: (el) => {
          const s = el.getAttribute('data-stem');
          if (s) return s;
          return (el.querySelector('.nx-mcq-stem')?.textContent || '').trim();
        },
      },
      correctLabel: {
        default: 'A',
        parseHTML: (el) => el.getAttribute('data-correct-label') || 'A',
      },
      explanation: {
        default: '',
        parseHTML: (el) => el.getAttribute('data-explanation') || '',
      },
      options: {
        default: [],
        parseHTML: (el) => {
          const rawJson = el.getAttribute('data-options-json');
          if (rawJson) {
            try {
              const parsed = JSON.parse(rawJson);
              if (Array.isArray(parsed) && parsed.length > 0) return parsed;
            } catch {
              // Fall back to DOM children
            }
          }
          return Array.from(el.querySelectorAll('.nx-mcq-option')).map((optEl, idx) => ({
            label: optEl.getAttribute('data-label') || ['A', 'B', 'C', 'D'][idx] || String(idx + 1),
            text: (optEl.querySelector('.nx-mcq-opt-text')?.textContent || optEl.textContent || '')
              .replace(/^\([A-D]\)\s*/i, '')
              .trim(),
          }));
        },
      },
    };
  },

  parseHTML() {
    return [{ tag: 'div[data-type="mcq-block"]' }];
  },

  renderHTML({ node }) {
    const opts = Array.isArray(node.attrs.options) ? node.attrs.options : [];
    const optElements = opts.map((o, idx) => {
      const lbl = o?.label || ['A', 'B', 'C', 'D'][idx] || String(idx + 1);
      return [
        'div',
        { class: 'nx-mcq-option', 'data-label': lbl },
        ['span', { class: 'nx-mcq-opt-label' }, `(${lbl})`],
        ' ',
        ['span', { class: 'nx-mcq-opt-text' }, String(o?.text ?? '')],
      ];
    });

    return [
      'div',
      {
        class: 'nx-mcq-block',
        'data-type': 'mcq-block',
        'data-slot': String(node.attrs.slot || ''),
        'data-stem': String(node.attrs.stem || ''),
        'data-correct-label': String(node.attrs.correctLabel || 'A'),
        'data-explanation': String(node.attrs.explanation || ''),
        'data-options-json': JSON.stringify(opts),
      },
      ['div', { class: 'nx-mcq-stem' }, String(node.attrs.stem || '')],
      ['div', { class: 'nx-mcq-options' }, ...optElements],
    ];
  },

  addNodeView() {
    return ReactNodeViewRenderer(McqBlockNodeView);
  },
});

const FIGURE_WIDTH_BY_SIZE = { S: 40, M: 65, L: 90 };

/**
 * Atomic block node for course diagrams / uploaded figures placed inside a question cell.
 * Survives TipTap serialization, autosave, Save as Copy, snapshot restore, PDF preview/export,
 * and Word (.docx) export. Automatically numbers captions ("Fig. 1", "Fig. 2", ...) in document order.
 */
export const FigureBlock = Node.create({
  name: 'figureBlock',
  group: 'block',
  atom: true,

  addAttributes() {
    return {
      figureId: {
        default: null,
        parseHTML: (el) => {
          const v = el.getAttribute('data-figure-id');
          if (!v) return null;
          const n = Number(v);
          return Number.isNaN(n) ? v : n;
        },
      },
      src: {
        default: '',
        parseHTML: (el) => el.getAttribute('data-src') || el.querySelector('img')?.getAttribute('src') || '',
      },
      title: {
        default: '',
        parseHTML: (el) => el.getAttribute('data-title') || el.querySelector('img')?.getAttribute('alt') || '',
      },
      caption: {
        default: '',
        parseHTML: (el) => {
          const attr = el.getAttribute('data-caption');
          if (attr != null) return attr;
          const capText = el.querySelector('figcaption')?.textContent || '';
          return capText.replace(/^Fig\.?\s*\d+\s*[—:\-]?\s*/i, '').trim();
        },
      },
      figureNumber: {
        default: 1,
        parseHTML: (el) => {
          const n = parseInt(el.getAttribute('data-figure-number') || '1', 10);
          return Number.isNaN(n) || n < 1 ? 1 : n;
        },
      },
      widthSize: {
        default: 'M',
        parseHTML: (el) => (el.getAttribute('data-width-size') || 'M').toUpperCase(),
      },
      widthPercent: {
        default: 65,
        parseHTML: (el) => {
          const p = parseInt(el.getAttribute('data-width-percent') || '65', 10);
          return Number.isNaN(p) ? 65 : Math.max(25, Math.min(95, p));
        },
      },
      alignment: {
        default: 'center',
        parseHTML: (el) => el.getAttribute('data-alignment') || 'center',
      },
      factsConfirmed: {
        default: false,
        parseHTML: (el) => el.getAttribute('data-facts-confirmed') === 'true',
      },
      generated: {
        default: false,
        parseHTML: (el) => el.getAttribute('data-generated') === 'true',
      },
      verifiedByFaculty: {
        default: false,
        parseHTML: (el) => el.getAttribute('data-verified-by-faculty') === 'true',
      },
    };
  },

  parseHTML() {
    return [
      { tag: 'figure[data-type="figure-block"]', priority: 80 },
      { tag: 'div[data-type="figure-block"]', priority: 75 },
    ];
  },

  renderHTML({ node }) {
    const id = node.attrs.figureId != null ? String(node.attrs.figureId) : '';
    const rawSrc = node.attrs.src || (id ? `/api/figures/${id}/image` : '');
    const fullSrc = rawSrc.startsWith('/') ? `http://localhost:8080${rawSrc}` : rawSrc;
    const size = ['S', 'M', 'L'].includes(String(node.attrs.widthSize || '').toUpperCase())
      ? String(node.attrs.widthSize).toUpperCase()
      : 'M';
    const pct = Number(node.attrs.widthPercent) || FIGURE_WIDTH_BY_SIZE[size] || 65;
    const align = ['left', 'center', 'right'].includes(node.attrs.alignment) ? node.attrs.alignment : 'center';
    const num = Number(node.attrs.figureNumber) > 0 ? Number(node.attrs.figureNumber) : 1;
    const caption = String(node.attrs.caption || '');
    const captionText = caption ? `Fig. ${num} — ${caption}` : `Fig. ${num}`;

    return [
      'figure',
      {
        class: 'nx-figure-block',
        'data-type': 'figure-block',
        'data-figure-id': id,
        'data-src': rawSrc,
        'data-title': String(node.attrs.title || ''),
        'data-caption': caption,
        'data-figure-number': String(num),
        'data-width-size': size,
        'data-width-percent': String(pct),
        'data-alignment': align,
        'data-facts-confirmed': node.attrs.factsConfirmed ? 'true' : 'false',
        'data-generated': node.attrs.generated ? 'true' : 'false',
        'data-verified-by-faculty': node.attrs.verifiedByFaculty ? 'true' : 'false',
        style: `text-align:${align};`,
      },
      [
        'img',
        {
          class: 'nx-figure-img',
          src: fullSrc,
          alt: caption || String(node.attrs.title || `Figure ${num}`),
          style: `width:auto;max-width:${pct}%;max-height:89mm;height:auto;object-fit:contain;background:transparent;`,
        },
      ],
      ['figcaption', { class: 'nx-figure-caption' }, captionText],
    ];
  },

  addProseMirrorPlugins() {
    return [
      new Plugin({
        key: new PluginKey('nxFigureAutoNumber'),
        appendTransaction(transactions, _oldState, newState) {
          const docChanged = transactions.some((tr) => tr.docChanged);
          if (!docChanged) return null;
          let seq = 0;
          let tr = newState.tr;
          let modified = false;
          newState.doc.descendants((node, pos) => {
            if (node.type.name === 'figureBlock') {
              seq += 1;
              if (node.attrs.figureNumber !== seq) {
                tr = tr.setNodeMarkup(pos, undefined, { ...node.attrs, figureNumber: seq });
                modified = true;
              }
              return false;
            }
            return true;
          });
          if (!modified) return null;
          tr.setMeta('addToHistory', false);
          return tr;
        },
      }),
    ];
  },

  addNodeView() {
    return ReactNodeViewRenderer(FigureBlockNodeView);
  },
});
