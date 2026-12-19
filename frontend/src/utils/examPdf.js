/**
 * Opens a clean A4 print-to-PDF window containing the exact black-on-white
 * exam header and question paper table, waiting for images (such as the
 * institution logo) to finish loading before invoking the browser PDF/Print dialog.
 */
export function downloadExamPdf(fullHtml, title = 'Question Paper') {
  if (!fullHtml) return false;

  const printWin = window.open('', '_blank', 'width=960,height=800');
  if (!printWin) {
    return false;
  }

  const safeTitle = String(title || 'Question Paper')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');

  const docHtml = `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <title>${safeTitle}</title>
  <style>
    @page {
      size: A4;
      margin: 12mm;
    }
    * {
      box-sizing: border-box;
    }
    html, body {
      margin: 0;
      padding: 0;
      background: #FFFFFF;
      color: #000000;
      font-family: 'Times New Roman', Times, serif;
      -webkit-print-color-adjust: exact;
      print-color-adjust: exact;
    }
    .exam-sheet {
      width: 100%;
      max-width: 100%;
      margin: 0 auto;
      background: #FFFFFF;
      color: #000000;
    }
    table {
      width: 100% !important;
      border-collapse: collapse !important;
      table-layout: fixed !important;
      font-family: 'Times New Roman', Times, serif;
      font-size: 13px;
      color: #000000;
    }
    th, td {
      border: 1px solid #000000 !important;
      padding: 6px 8px;
      vertical-align: top;
      word-wrap: break-word;
      overflow-wrap: break-word;
    }
    th {
      background-color: #F3F4F6 !important;
      font-weight: bold;
    }
    tr {
      break-inside: avoid;
      page-break-inside: avoid;
    }
    thead {
      display: table-header-group;
    }
    p {
      margin: 0 0 4px 0;
    }
    p:last-child {
      margin-bottom: 0;
    }
    @media print {
      body {
        margin: 0;
      }
    }
  </style>
</head>
<body>
  <div class="exam-sheet">${fullHtml}</div>
  <script>
    (function () {
      var imgs = Array.prototype.slice.call(document.images || []);
      var waitImgs = Promise.all(imgs.map(function (img) {
        if (img.complete) return Promise.resolve();
        return new Promise(function (resolve) {
          img.onload = resolve;
          img.onerror = resolve;
        });
      }));
      waitImgs.then(function () {
        setTimeout(function () {
          window.focus();
          window.print();
        }, 120);
      });
    })();
  </script>
</body>
</html>`;

  printWin.document.open();
  printWin.document.write(docHtml);
  printWin.document.close();
  return true;
}
