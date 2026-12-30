/**
 * Pure-JS A4 PDF 1.4 builder (no external PDF generation libraries).
 * Produces valid selectable-text %PDF-1.4 section documents that the backend
 * merges with PDFBox (bookmarks, outlines, and unified footer pagination).
 */

const PAGE_WIDTH = 595; // A4 width in pt
const PAGE_HEIGHT = 842; // A4 height in pt
const MARGIN_X = 48;
const TOP_Y = 792;
const BOTTOM_Y = 56;
const CONTENT_WIDTH_CHARS = 88;

function toAsciiSafe(str) {
  return String(str == null ? '' : str)
    .replace(/[\u2018\u2019]/g, "'")
    .replace(/[\u201C\u201D]/g, '"')
    .replace(/[\u2013\u2014]/g, '-')
    .replace(/\u2265/g, '>=')
    .replace(/\u2264/g, '<=')
    .replace(/\u00D7/g, 'x')
    .replace(/\u2022/g, '*')
    .replace(/[^\x20-\x7E]/g, ' ');
}

function escapePdfString(str) {
  return toAsciiSafe(str)
    .replace(/\\/g, '\\\\')
    .replace(/\(/g, '\\(')
    .replace(/\)/g, '\\)');
}

function wrapLine(text, maxChars = CONTENT_WIDTH_CHARS) {
  const clean = toAsciiSafe(text).replace(/\s+/g, ' ').trim();
  if (!clean) return [''];
  const words = clean.split(' ');
  const out = [];
  let cur = '';
  for (const w of words) {
    if (!cur) {
      cur = w;
    } else if (cur.length + 1 + w.length <= maxChars) {
      cur += ` ${w}`;
    } else {
      out.push(cur);
      cur = w;
    }
  }
  if (cur) out.push(cur);
  return out;
}

/**
 * Generates a multi-page A4 %PDF-1.4 Blob from structured lines ({ text, bold?, size?, gapAfter? }).
 */
export function buildSectionPdfBlob(title, subtitle, lineEntries = []) {
  const normalizedLines = [];
  normalizedLines.push({ text: title || 'Section', bold: true, size: 15, gapAfter: 4 });
  if (subtitle) {
    wrapLine(subtitle, 92).forEach((l) => normalizedLines.push({ text: l, bold: false, size: 10, gapAfter: 2 }));
  }
  normalizedLines.push({ text: '____________________________________________________________________________________', bold: false, size: 9, gapAfter: 10 });

  for (const entry of lineEntries) {
    if (typeof entry === 'string') {
      wrapLine(entry, CONTENT_WIDTH_CHARS).forEach((l) => normalizedLines.push({ text: l, bold: false, size: 10, gapAfter: 3 }));
    } else if (entry && entry.spacer) {
      normalizedLines.push({ text: '', bold: false, size: 9, gapAfter: entry.spacer });
    } else if (entry) {
      const size = entry.size || 10;
      const chars = size >= 13 ? 74 : (entry.mono ? 96 : CONTENT_WIDTH_CHARS);
      const wrapped = entry.raw ? [toAsciiSafe(entry.text || '')] : wrapLine(entry.text || '', chars);
      wrapped.forEach((l, idx) => normalizedLines.push({
        text: l,
        bold: Boolean(entry.bold),
        mono: Boolean(entry.mono),
        size,
        gapAfter: idx === wrapped.length - 1 ? (entry.gapAfter ?? 3) : 2,
      }));
    }
  }

  // Paginate lines across A4 pages
  const pages = [];
  let current = [];
  let y = TOP_Y;
  for (const item of normalizedLines) {
    const step = (item.size || 10) + 4 + (item.gapAfter || 0);
    if (y - step < BOTTOM_Y && current.length > 0) {
      pages.push(current);
      current = [];
      y = TOP_Y;
    }
    current.push({ ...item, y });
    y -= step;
  }
  if (current.length > 0 || pages.length === 0) {
    pages.push(current);
  }

  // Build PDF object stream:
  // 1: Catalog, 2: Pages, 3: F1 Helvetica, 4: F2 Helvetica-Bold, 5: F3 Courier
  // Each page uses 2 objects: Page + Content stream
  const objects = [];
  const pageObjIds = [];
  let nextId = 6;

  pages.forEach((pg) => {
    const pageId = nextId++;
    const contentId = nextId++;
    pageObjIds.push(pageId);

    const cmds = ['BT'];
    pg.forEach((line) => {
      if (!line.text) return;
      const font = line.bold ? 'F2' : (line.mono ? 'F3' : 'F1');
      cmds.push(`/${font} ${line.size} Tf`);
      cmds.push(`1 0 0 1 ${MARGIN_X} ${line.y} Tm`);
      cmds.push(`(${escapePdfString(line.text)}) Tj`);
    });
    cmds.push('ET');
    const streamStr = cmds.join('\n');
    const encoder = new TextEncoder();
    const byteLen = encoder.encode(streamStr).length;

    objects.push({
      id: pageId,
      body: `<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${PAGE_WIDTH} ${PAGE_HEIGHT}] /Resources << /Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R >> >> /Contents ${contentId} 0 R >>`,
    });
    objects.push({
      id: contentId,
      body: `<< /Length ${byteLen} >>\nstream\n${streamStr}\nendstream`,
    });
  });

  const kidsRef = pageObjIds.map((id) => `${id} 0 R`).join(' ');
  const allObjects = [
    { id: 1, body: '<< /Type /Catalog /Pages 2 0 R >>' },
    { id: 2, body: `<< /Type /Pages /Kids [${kidsRef}] /Count ${pageObjIds.length} >>` },
    { id: 3, body: '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>' },
    { id: 4, body: '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>' },
    { id: 5, body: '<< /Type /Font /Subtype /Type1 /BaseFont /Courier >>' },
    ...objects,
  ].sort((a, b) => a.id - b.id);

  const encoder = new TextEncoder();
  const chunks = [];
  let offset = 0;
  const pushStr = (s) => {
    const bytes = encoder.encode(s);
    chunks.push(bytes);
    offset += bytes.length;
  };

  pushStr('%PDF-1.4\n');
  const offsets = new Map();
  for (const obj of allObjects) {
    offsets.set(obj.id, offset);
    pushStr(`${obj.id} 0 obj\n${obj.body}\nendobj\n`);
  }

  const xrefOffset = offset;
  pushStr(`xref\n0 ${allObjects.length + 1}\n`);
  pushStr('0000000000 65535 f \n');
  for (const obj of allObjects) {
    const pad = String(offsets.get(obj.id)).padStart(10, '0');
    pushStr(`${pad} 00000 n \n`);
  }
  pushStr(`trailer\n<< /Size ${allObjects.length + 1} /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF`);

  return new Blob(chunks, { type: 'application/pdf' });
}

function stripHtmlToPlainLines(html) {
  if (!html) return [];
  try {
    const parser = new DOMParser();
    const doc = parser.parseFromString(html, 'text/html');
    const lines = [];
    const header = doc.querySelector('.nx-paper-header');
    if (header) {
      const text = (header.textContent || '').replace(/\s+/g, ' ').trim();
      if (text) lines.push({ text, bold: true, size: 10, gapAfter: 6 });
    }
    const rows = Array.from(doc.querySelectorAll('table.nx-exam-table tr'));
    rows.forEach((tr) => {
      const cells = Array.from(tr.querySelectorAll('th, td'));
      if (cells.length === 1) {
        lines.push({ text: (cells[0].textContent || '').replace(/\s+/g, ' ').trim(), bold: true, size: 10, gapAfter: 4 });
      } else if (cells.length >= 2) {
        const joined = cells.map((c) => (c.textContent || '').replace(/\s+/g, ' ').trim()).filter(Boolean).join(' | ');
        if (joined) lines.push({ text: joined, size: 9.5, gapAfter: 3 });
      }
    });
    if (lines.length === 0) {
      const fallback = (doc.body?.textContent || '').replace(/\s+/g, ' ').trim();
      if (fallback) lines.push({ text: fallback, size: 10 });
    }
    return lines;
  } catch {
    return [{ text: html.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim(), size: 9.5 }];
  }
}

/**
 * Generates ordered File[] and sectionTitles[] matching the manifest sections.
 */
export function buildCourseFileSectionFiles(manifest) {
  if (!manifest) return { files: [], sectionTitles: [] };
  const files = [];
  const sectionTitles = [];

  const pushPdf = (title, subtitle, lines, filename) => {
    const blob = buildSectionPdfBlob(title, subtitle, lines);
    files.push(new File([blob], filename, { type: 'application/pdf' }));
    sectionTitles.push(title);
  };

  // 1. Index & Course Cover
  const coverLines = [
    { text: `Institution: ${manifest.collegeName || 'Nexus OBE Institution'}`, bold: true, size: 11, gapAfter: 4 },
    { text: `Course: ${manifest.courseId} - ${manifest.courseName}`, bold: true, size: 11, gapAfter: 4 },
    { text: `Academic Term / Semester: ${manifest.semester || 'ALL'}`, size: 10, gapAfter: 10 },
    { text: 'Course File Table of Contents', bold: true, size: 12, gapAfter: 6 },
    ...(manifest.sections || []).map((s, idx) => ({
      text: `${idx + 1}. ${s.title}  [${s.complete ? 'INCLUDED' : (s.required ? 'INCOMPLETE' : 'OPTIONAL / N/A')}] - ${s.summary || ''}`,
      size: 10,
      gapAfter: 4,
    })),
  ];
  pushPdf(
    'Cover & Course File Index',
    `${manifest.courseId} · ${manifest.courseName}`,
    coverLines,
    '01-cover-index.pdf'
  );

  // 2. Syllabus & COs
  const units = Array.isArray(manifest.units) ? manifest.units : [];
  const syllabusLines = units.length > 0
    ? units.flatMap((u) => [
        { text: `Unit ${u.unitNumber}: ${u.unitTitle || ''}`, bold: true, size: 11, gapAfter: 3 },
        { text: u.content || 'Syllabus topics not recorded.', size: 10, gapAfter: 8 },
      ])
    : [{ text: 'No syllabus units found for this course.', size: 10 }];
  pushPdf(
    'Syllabus & Course Outcomes',
    `${manifest.courseId} · Units I-V`,
    syllabusLines,
    '02-syllabus.pdf'
  );

  // 3. CO-PO Mapping Matrix
  const matrixData = manifest.coPoMatrix || {};
  const cos = matrixData.cos || ['CO1', 'CO2', 'CO3', 'CO4', 'CO5'];
  const pos = matrixData.pos || ['PO1', 'PO2', 'PO3', 'PO4', 'PO5', 'PO6', 'PO7', 'PO8', 'PO9', 'PO10', 'PO11', 'PO12', 'PSO1', 'PSO2', 'PSO3'];
  const mapObj = matrixData.matrix || {};
  const matrixLines = [
    { text: 'Scale: 0 = No correlation, 1 = Low, 2 = Medium, 3 = High', size: 9.5, gapAfter: 6 },
    { text: `CO   | ${pos.map((p) => p.padEnd(4, ' ')).join(' ')}`, bold: true, mono: true, raw: true, size: 7.5, gapAfter: 3 },
    ...cos.map((co) => ({
      text: `${co.padEnd(4, ' ')} | ${pos.map((po) => String(mapObj[`${co}_${po}`] ?? 0).padEnd(4, ' ')).join(' ')}`,
      mono: true,
      raw: true,
      size: 7.5,
      gapAfter: 3,
    })),
  ];
  pushPdf(
    'CO-PO & PSO Mapping Matrix',
    `${manifest.courseId} · Course-Program Articulation`,
    matrixLines,
    '03-co-po-matrix.pdf'
  );

  // 4. Question Papers
  const papers = Array.isArray(manifest.papers) ? manifest.papers : [];
  if (papers.length > 0) {
    const qpLines = [];
    papers.forEach((p, idx) => {
      qpLines.push({
        text: `Paper ${idx + 1}: ${p.paperCode || p.title} (${p.status} · Approval: ${p.approvalStatus || 'N/A'})`,
        bold: true,
        size: 11,
        gapAfter: 3,
      });
      if (p.examDate) {
        qpLines.push({ text: `Exam Date: ${p.examDate} (${p.session || ''})`, size: 9.5, gapAfter: 4 });
      }
      if (p.htmlContent) {
        qpLines.push(...stripHtmlToPlainLines(p.htmlContent));
      }
      if (p.approvalFooter) {
        qpLines.push({ text: p.approvalFooter, bold: true, size: 9.5, gapAfter: 8 });
      } else {
        qpLines.push({ spacer: 10 });
      }
    });
    pushPdf(
      'Question Papers',
      `${papers.length} completed/approved paper(s)`,
      qpLines,
      '04-question-papers.pdf'
    );
  }

  // 5. Answer Keys (if present)
  const papersWithKeys = papers.filter((p) => p.hasAnswerKey);
  if (papersWithKeys.length > 0) {
    const akLines = papersWithKeys.map((p) => ({
      text: `${p.paperCode || p.title}: Evaluated Answer Key & Marking Scheme on file (${p.examDate || 'date N/A'}).`,
      size: 10,
      gapAfter: 4,
    }));
    pushPdf(
      'Answer Keys & Marking Schemes',
      `${papersWithKeys.length} paper(s) with recorded answer keys`,
      akLines,
      '05-answer-keys.pdf'
    );
  }

  // 6. Attainment Report
  const rep = manifest.attainmentReport;
  if (rep && Array.isArray(rep.coTable)) {
    const s = rep.settings || {};
    const attLines = [
      {
        text: `Settings: Target ${s.targetPercent ?? 60}%, L3 >= ${s.level3Threshold ?? 70}%, L2 >= ${s.level2Threshold ?? 60}%, L1 >= ${s.level1Threshold ?? 50}%, Internal ${s.internalWeight ?? 40}% / External ${s.externalWeight ?? 60}%`,
        size: 9.5,
        gapAfter: 8,
      },
      { text: 'CO Attainment Summary', bold: true, size: 11, gapAfter: 4 },
      ...(rep.coTable || []).map((row) => ({
        text: `${row.coCode}: Internal = ${row.internalLevel ?? '-'} (${row.percentAttainingInternal ?? 0}%), External = ${row.externalLevel ?? '-'} (${row.percentAttainingExternal ?? 0}%), Final CO Level = ${row.finalLevel}`,
        size: 9.5,
        gapAfter: 3,
      })),
      { spacer: 8 },
      { text: 'PO & PSO Attainment Summary', bold: true, size: 11, gapAfter: 4 },
      ...(rep.poTable || []).map((row) => ({
        text: `${row.poCode}: Attainment = ${row.attainment} (Weighted Sum ${row.weightedNumerator} / Mapping Sum ${row.mappingSum})`,
        size: 9.5,
        gapAfter: 3,
      })),
    ];
    pushPdf(
      'CO-PO Attainment Report',
      `${manifest.courseId} · Direct Assessment Outcomes`,
      attLines,
      '06-attainment-report.pdf'
    );
  }

  return { files, sectionTitles };
}
