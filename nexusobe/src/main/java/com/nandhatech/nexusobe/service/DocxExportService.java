package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.ActivityAction;
import com.nandhatech.nexusobe.model.ApprovalStatus;
import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.model.Figure;
import com.nandhatech.nexusobe.model.VaultAction;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FigureRepository;
import com.nandhatech.nexusobe.service.DocxWriter.*;
import com.nandhatech.nexusobe.service.VaultService.VaultAccessResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Exports any Nexus OBE exam paper to an A4 Word (.docx) document matching the PDF layout order,
 * respecting Vault seal checks, logging access, and exposing LaTeX math fallback warnings.
 */
@Service
public class DocxExportService {

    private static final Logger logger = LoggerFactory.getLogger(DocxExportService.class);
    private static final Pattern LOGO_IMG_PATTERN = Pattern.compile("(?is)<img\\b[^>]*src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>");
    private static final Pattern TR_PATTERN = Pattern.compile("(?is)<tr\\b([^>]*)>(.*?)</tr>");
    private static final Pattern CELL_PATTERN = Pattern.compile("(?is)<(td|th)\\b([^>]*)>(.*?)</\\1>");
    private static final Pattern SUBPART_PATTERN = Pattern.compile("(?is)<div\\b[^>]*data-subpart\\s*=\\s*[\"']true[\"'][^>]*>(.*?)</div>");
    private static final Pattern TA_LINE_P_PATTERN = Pattern.compile("(?is)<p\\b[^>]*class\\s*=\\s*[\"'][^\"']*nx-ta-line[^\"']*[\"'][^>]*>(.*?)</p>");
    private static final Pattern P_OR_DIV_STEM_PATTERN = Pattern.compile("(?is)<p\\b([^>]*)>(.*?)</p>");
    private static final Pattern INLINE_MATH_SPAN = Pattern.compile("(?is)<span\\b[^>]*data-type\\s*=\\s*[\"']inline-math[\"'][^>]*data-latex\\s*=\\s*[\"']([^\"']*)[\"'][^>]*>.*?</span>");
    private static final Pattern DATA_TABLE_JSON = Pattern.compile("(?is)data-table-json\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern MCQ_BLOCK = Pattern.compile("(?is)data-type\\s*=\\s*[\"']mcq-block[\"']");
    private static final Pattern FORMAT_TOKEN_PATTERN = Pattern.compile("(?is)(<strong\\b[^>]*>.*?</strong>|<b\\b[^>]*>.*?</b>|<em\\b[^>]*>.*?</em>|<i\\b[^>]*>.*?</i>|<span\\b[^>]*class\\s*=\\s*[\"'][^\"']*nx-ta-(?:text|line)[^\"']*[\"'][^>]*>.*?</span>)");

    public static class DocxExportPayload {
        public byte[] bytes;
        public String filename;
        public List<String> mathWarnings = new ArrayList<>();
        public List<String> figureWarnings = new ArrayList<>();
    }

    private final ExamRepository examRepository;
    private final VaultService vaultService;
    private final CallerIdentityService callerIdentityService;
    private final ActivityLogger activityLogger;
    private final FigureRepository figureRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    private DiagramGenerationService diagramGenerationService;

    @Autowired
    public DocxExportService(ExamRepository examRepository,
                             VaultService vaultService,
                             CallerIdentityService callerIdentityService,
                             @Autowired(required = false) ActivityLogger activityLogger,
                             @Autowired(required = false) FigureRepository figureRepository) {
        this.examRepository = examRepository;
        this.vaultService = vaultService;
        this.callerIdentityService = callerIdentityService;
        this.activityLogger = activityLogger;
        this.figureRepository = figureRepository;
    }

    public DocxExportPayload exportExamDocx(Long examId,
                                            String vaultReason,
                                            String vaultReasonText,
                                            Long callerUserId,
                                            String callerFacultyId,
                                            String ip,
                                            String userAgent) throws IOException {
        Exam exam = examRepository.findById(examId)
                .orElseThrow(() -> new ResourceNotFoundException("Exam not found: " + examId));

        VaultAccessResult access = vaultService.resolveContentForAccess(
                examId,
                VaultAction.EXPORT_DOCX,
                vaultReason,
                vaultReasonText,
                callerUserId,
                callerFacultyId,
                ip,
                userAgent
        );

        String html = access.htmlContent != null ? access.htmlContent : "";
        DocxWriter writer = buildDocxFromExamHtml(exam, html, access.sealedConfidentialHeader);

        DocxExportPayload out = new DocxExportPayload();
        out.bytes = writer.toByteArray();
        String code = exam.getPaperCode() != null && !exam.getPaperCode().isBlank()
                ? exam.getPaperCode().trim()
                : ("exam-" + exam.getId());
        out.filename = code + ".docx";
        out.mathWarnings = new ArrayList<>(writer.getMathWarnings());
        out.figureWarnings = new ArrayList<>(writer.getFigureWarnings());

        if (activityLogger != null) {
            Faculty actor = callerIdentityService.resolveOptionalCaller(callerUserId, callerFacultyId);
            if (actor == null) actor = exam.getFaculty();
            activityLogger.log(
                    actor,
                    ActivityAction.EXAM_EXPORTED_DOCX,
                    "EXAM",
                    String.valueOf(exam.getId()),
                    exam.getCourseId(),
                    "Exported Word (.docx) for " + code,
                    Map.of("examId", exam.getId(), "paperCode", code)
            );
        }
        return out;
    }

    /**
     * Converts exam HTML into an A4 DocxWriter document matching PDF structure & ordering.
     */
    public DocxWriter buildDocxFromExamHtml(Exam exam, String fullHtml, String sealedConfidentialHeader) {
        DocxWriter writer = new DocxWriter();

        if (sealedConfidentialHeader != null && !sealedConfidentialHeader.isBlank()) {
            writer.addParagraph(sealedConfidentialHeader, Align.CENTER, true, false, 11, 80);
        }

        // 1. Parse college header block if present
        int tblStart = indexOfMainExamTable(fullHtml);
        String headerHtml = tblStart >= 0 ? fullHtml.substring(0, tblStart) : "";
        String tableHtml = tblStart >= 0 ? fullHtml.substring(tblStart) : fullHtml;

        if (!headerHtml.isBlank()) {
            attachLogoIfPresent(writer, headerHtml);
            String inst = firstClassText(headerHtml, "nx-hdr-inst");
            String aff = firstClassText(headerHtml, "nx-hdr-aff");
            String examTitle = firstClassText(headerHtml, "nx-hdr-exam");
            String deptSem = firstClassText(headerHtml, "nx-hdr-dept");
            String subj = firstClassText(headerHtml, "nx-hdr-subj");
            String reg = firstClassText(headerHtml, "nx-hdr-reg").replaceAll("^\\(|\\)$", "");
            int boxCount = Math.max(4, countCharBoxes(headerHtml));
            String qpCode = firstClassText(headerHtml, "nx-hdr-qp-box");
            if (qpCode.isBlank() && exam != null && exam.getPaperCode() != null) {
                qpCode = exam.getPaperCode();
            }
            String dateLine = firstClassText(headerHtml, "nx-hdr-meta-left");
            String timeLine = firstClassText(headerHtml, "nx-hdr-meta-center");
            String maxMarksLine = firstClassText(headerHtml, "nx-hdr-meta-right");

            writer.addCollegeHeaderBlock(
                    !inst.isBlank() ? inst : "UNIVERSITY EXAMINATION",
                    aff,
                    !examTitle.isBlank() ? examTitle : (exam != null ? exam.getTitle() : "Question Paper"),
                    deptSem,
                    subj,
                    reg,
                    boxCount,
                    qpCode,
                    dateLine,
                    timeLine,
                    maxMarksLine
            );
        } else if (exam != null) {
            writer.addCollegeHeaderBlock(
                    "NEXUS OBE EXAMINATION",
                    "",
                    exam.getTitle(),
                    "",
                    exam.getCourseId(),
                    "Regulations 2021",
                    13,
                    exam.getPaperCode(),
                    "Date : " + (exam.getExamDate() != null ? exam.getExamDate() : ""),
                    "Time : 3 Hours",
                    "Maximum : 100 Marks"
            );
        }

        // 2. Parse main nx-exam-table rows cleanly
        List<TableRowSpec> docRows = parseExamTableRows(tableHtml, writer);
        if (!docRows.isEmpty()) {
            String density = exam != null ? exam.getLayoutDensity() : "NORMAL";
            writer.addExamTable(docRows, density);
        }

        // 3. Append Approval Stamp Footer if paper is HOD-approved
        if (exam != null && exam.getApprovalStatus() == ApprovalStatus.APPROVED && exam.getApprovedByName() != null) {
            String footer = ApprovalService.formatApprovalFooter(exam);
            if (!footer.isBlank()) {
                writer.addParagraph(footer, Align.RIGHT, false, true, 10, 60);
            }
        }
        return writer;
    }

    private List<TableRowSpec> parseExamTableRows(String tableHtml, DocxWriter writer) {
        List<TableRowSpec> rows = new ArrayList<>();
        if (tableHtml == null || tableHtml.isBlank()) return rows;

        // Avoid matching nested nx-slot-subtable rows directly as outer rows: temporarily mask sub-tables
        List<String> maskedTables = new ArrayList<>();
        String maskedHtml = maskNestedSlotSubtables(tableHtml, maskedTables);

        Matcher trMatcher = TR_PATTERN.matcher(maskedHtml);
        List<String> repeatedMetaTexts = Collections.emptyList();

        while (trMatcher.find()) {
            String trAttrs = trMatcher.group(1);
            String trBody = trMatcher.group(2);
            List<CellMatch> cells = parseCells(trBody);
            if (cells.isEmpty()) continue;

            TableRowSpec rowSpec = new TableRowSpec();
            rowSpec.cantSplit = true;

            String rowKind = extractAttr(trAttrs, "data-row-kind");
            String slotRole = extractAttr(trAttrs, "data-slot-role");
            boolean isHeader = "col-header".equalsIgnoreCase(rowKind)
                    || (cells.size() >= 2 && cells.stream().allMatch(c -> "th".equalsIgnoreCase(c.tag)));

            if (isHeader) {
                rowSpec.isHeader = true;
                rowSpec.keepNext = true;
                for (int i = 0; i < Math.min(5, cells.size()); i++) {
                    TableCellSpec cSpec = new TableCellSpec();
                    cSpec.shadingFill = "F3F4F6";
                    CellParagraph p = new CellParagraph();
                    p.align = Align.CENTER;
                    p.spaceAfterDxa = 20;
                    writer.appendMathAwareRuns(p.runs, cleanTags(cells.get(i).body), true, false, 11, false);
                    cSpec.paragraphs.add(p);
                    rowSpec.cells.add(cSpec);
                }
                rows.add(rowSpec);
                continue;
            }

            // Part heading row (colspan >= 4) - keep with first question row on same page
            if (cells.size() == 1 && cells.get(0).colspan >= 4) {
                rowSpec.keepNext = true;
                TableCellSpec cSpec = new TableCellSpec();
                cSpec.gridSpan = 5;
                CellParagraph p = new CellParagraph();
                p.align = Align.CENTER;
                p.spaceAfterDxa = 30;
                writer.appendMathAwareRuns(p.runs, cleanTags(cells.get(0).body), true, false, 11, false);
                cSpec.paragraphs.add(p);
                rowSpec.cells.add(cSpec);
                rows.add(rowSpec);
                repeatedMetaTexts = Collections.emptyList();
                continue;
            }

            // "Or" divider row between (a) and (b) - always keep attached to (b), repeat CO/K/Marks cleanly if group splits
            boolean isOrRow = "or".equalsIgnoreCase(slotRole)
                    || (cells.size() == 1 && cells.get(0).colspan == 2
                    && cleanTags(cells.get(0).body).equalsIgnoreCase("or"));

            if (isOrRow) {
                rowSpec.keepNext = true;
                TableCellSpec orCell = new TableCellSpec();
                orCell.gridSpan = 2;
                CellParagraph p = new CellParagraph();
                p.align = Align.CENTER;
                p.spaceAfterDxa = 20;
                writer.appendMathAwareRuns(p.runs, "Or", false, false, 11, false);
                orCell.paragraphs.add(p);
                rowSpec.cells.add(orCell);

                if (repeatedMetaTexts.size() == 3) {
                    for (int mi = 0; mi < 3; mi++) {
                        TableCellSpec metaOrCell = new TableCellSpec();
                        metaOrCell.vMerge = "restart";
                        CellParagraph mp = new CellParagraph();
                        mp.align = Align.CENTER;
                        mp.spaceAfterDxa = 20;
                        writer.appendMathAwareRuns(mp.runs, repeatedMetaTexts.get(mi), false, false, 11, false);
                        metaOrCell.paragraphs.add(mp);
                        rowSpec.cells.add(metaOrCell);
                    }
                }
                rows.add(rowSpec);
                continue;
            }

            // Question row: repeat CO, K, Marks on both (a) and Or+(b) so any break leaves complete metadata on both pages
            boolean startsRowSpan3 = cells.size() >= 5 && cells.get(2).rowspan >= 3;

            // Col 0: Q.No
            TableCellSpec qNoCell = new TableCellSpec();
            CellParagraph qNoPara = new CellParagraph();
            qNoPara.align = Align.CENTER;
            qNoPara.spaceAfterDxa = 20;
            writer.appendMathAwareRuns(qNoPara.runs, cleanTags(cells.get(0).body), false, false, 12, false);
            qNoCell.paragraphs.add(qNoPara);
            rowSpec.cells.add(qNoCell);

            // Col 1: Question body (rich formatting + subparts + MCQ + bilingual/Tamil + masked subtables)
            TableCellSpec qBodyCell = new TableCellSpec();
            qBodyCell.vAlign = "top";
            if (cells.size() >= 2) {
                populateQuestionCell(qBodyCell, cells.get(1).body, maskedTables, writer);
            }
            // Allow row split ONLY when a question contains multiple subparts; single-part, figures, and Or stay cantSplit=true
            long subpartCount = qBodyCell.paragraphs.stream()
                    .filter(cp -> cp.rightTabStopDxa != null)
                    .count();
            if (subpartCount >= 2 && qBodyCell.paragraphs.stream().noneMatch(cp -> cp.inlineImage != null)) {
                rowSpec.cantSplit = false;
            }
            rowSpec.cells.add(qBodyCell);

            // Cols 2,3,4: CO, K, Marks (do not lock (a) to (b) via vMerge so group can break cleanly after (a))
            if (cells.size() >= 5) {
                List<String> captured = new ArrayList<>(3);
                for (int ci = 2; ci <= 4; ci++) {
                    String mText = cleanTags(cells.get(ci).body);
                    captured.add(mText);
                    TableCellSpec metaCell = new TableCellSpec();
                    CellParagraph mp = new CellParagraph();
                    mp.align = Align.CENTER;
                    mp.spaceAfterDxa = 20;
                    writer.appendMathAwareRuns(mp.runs, mText, false, false, 11, false);
                    metaCell.paragraphs.add(mp);
                    rowSpec.cells.add(metaCell);
                }
                repeatedMetaTexts = startsRowSpan3 ? captured : Collections.emptyList();
            } else if (repeatedMetaTexts.size() == 3) {
                // Close vMerge cleanly on (b) row paired with preceding Or row (with keepNext on Or)
                appendMergedContinuationCells(rowSpec);
                repeatedMetaTexts = Collections.emptyList();
            }
            rows.add(rowSpec);
        }
        return rows;
    }

    private void appendMergedContinuationCells(TableRowSpec rowSpec) {
        for (int i = 0; i < 3; i++) {
            TableCellSpec cont = new TableCellSpec();
            cont.vMerge = "continue";
            rowSpec.cells.add(cont);
        }
    }

    private void populateQuestionCell(TableCellSpec cell,
                                      String rawCellHtml,
                                      List<String> maskedTables,
                                      DocxWriter writer) {
        String cellHtml = replaceInlineMathSpans(rawCellHtml != null ? rawCellHtml : "");

        // 1. Check MCQ Block
        if (MCQ_BLOCK.matcher(cellHtml).find()) {
            String stem = firstClassText(cellHtml, "nx-mcq-stem");
            if (stem.isBlank()) stem = unescapeHtml(extractAttr(cellHtml, "data-stem"));
            if (!stem.isBlank()) {
                CellParagraph p = new CellParagraph();
                p.spaceAfterDxa = 40;
                writer.appendMathAwareRuns(p.runs, stem, false, false, 12, DocxWriter.isMostlyTamil(stem));
                cell.paragraphs.add(p);
            }
            Matcher taLine = TA_LINE_P_PATTERN.matcher(cellHtml);
            // Bilingual MCQ stem translation if present before options
            Matcher mcqTaDiv = Pattern.compile("(?is)<div\\b[^>]*class\\s*=\\s*[\"'][^\"']*nx-ta-line[^\"']*[\"'][^>]*>(.*?)</div>").matcher(cellHtml);
            List<String> mcqOpts = parseMcqOptionsFromHtml(cellHtml);
            if (mcqTaDiv.find() && !cellHtml.substring(0, mcqTaDiv.start()).contains("nx-mcq-options")) {
                CellParagraph pTa = new CellParagraph();
                pTa.spaceAfterDxa = 40;
                writer.appendMathAwareRuns(pTa.runs, cleanTags(mcqTaDiv.group(1)), false, false, 11, true);
                cell.paragraphs.add(pTa);
            }
            for (String optLine : mcqOpts) {
                CellParagraph op = new CellParagraph();
                op.spaceAfterDxa = 20;
                writer.appendMathAwareRuns(op.runs, optLine, false, false, 11, DocxWriter.isMostlyTamil(optLine));
                cell.paragraphs.add(op);
            }
            return;
        }

        // 2. Extract subparts, figure blocks, subtables and plain <p> paragraphs in natural order
        int[] figureSeq = new int[]{0};
        Matcher partMatcher = Pattern.compile(
                "(?is)(<div\\b[^>]*data-subpart\\s*=\\s*[\"']true[\"'][^>]*>.*?</div>|<figure\\b[^>]*data-type\\s*=\\s*[\"']figure-block[\"'][^>]*>.*?</figure>|<p\\b[^>]*>.*?</p>|<!--NX_SUBTABLE_(\\d+)-->)")
                .matcher(cellHtml);
        boolean matchedAny = false;
        while (partMatcher.find()) {
            String block = partMatcher.group(1);
            if (partMatcher.group(2) != null) {
                int idx = Integer.parseInt(partMatcher.group(2));
                if (idx >= 0 && idx < maskedTables.size()) {
                    BorderedSubTable st = parseSubTableHtml(maskedTables.get(idx));
                    if (st != null) cell.subTables.add(st);
                }
                matchedAny = true;
                continue;
            }
            if (block.toLowerCase(Locale.ROOT).startsWith("<figure")) {
                matchedAny = true;
                figureSeq[0] += 1;
                appendFigureBlockToCell(cell, block, figureSeq[0], writer);
                continue;
            }
            if (block.toLowerCase(Locale.ROOT).startsWith("<div")) {
                matchedAny = true;
                String lbl = firstClassText(block, "nx-subpart-label");
                String txt = firstClassText(block, "nx-subpart-text");
                String mrk = firstClassText(block, "nx-subpart-marks");
                if (mrk.isBlank()) {
                    String attrM = extractAttr(block, "data-marks");
                    if (!attrM.isBlank()) mrk = "(" + attrM + ")";
                }
                CellParagraph spPara = new CellParagraph();
                spPara.align = resolveAlignFromHtml(block);
                spPara.spaceAfterDxa = 40;
                spPara.rightTabStopDxa = DocxWriter.EXAM_COL_WIDTHS[1] - 240;

                String prefix = !lbl.isBlank() ? (lbl + " ") : "";
                appendInlineFormattedHtml(spPara.runs, prefix + txt, 12, writer);
                if (!spPara.runs.isEmpty()) {
                    spPara.runs.get(spPara.runs.size() - 1).tabAfter = true;
                }
                if (!mrk.isBlank()) {
                    RunSpec mr = new RunSpec();
                    mr.text = mrk;
                    mr.bold = true;
                    mr.sizePt = 11;
                    spPara.runs.add(mr);
                }
                cell.paragraphs.add(spPara);
            } else {
                matchedAny = true;
                boolean isTaLine = block.toLowerCase(Locale.ROOT).contains("nx-ta-line");
                int sz = isTaLine ? 11 : 12;
                CellParagraph pp = new CellParagraph();
                pp.align = resolveAlignFromHtml(block);
                pp.spaceAfterDxa = 40;
                String inner = block.replaceAll("(?is)^<p\\b[^>]*>|</p>$", "");
                appendInlineFormattedHtml(pp.runs, inner, sz, writer);
                if (!pp.runs.isEmpty()) {
                    cell.paragraphs.add(pp);
                }
            }
        }

        // Check for JSON-stored SlotDataTable outside <p> matches
        Matcher jsonTbl = DATA_TABLE_JSON.matcher(cellHtml);
        if (cell.subTables.isEmpty() && jsonTbl.find()) {
            try {
                Map<String, Object> tblMap = objectMapper.readValue(
                        unescapeHtml(jsonTbl.group(1)), new TypeReference<Map<String, Object>>() {});
                BorderedSubTable st = new BorderedSubTable();
                Object hObj = tblMap.get("headers");
                if (hObj instanceof List<?> hl) {
                    for (Object h : hl) st.headers.add(String.valueOf(h));
                }
                Object rObj = tblMap.get("rows");
                if (rObj instanceof List<?> rl) {
                    for (Object r : rl) {
                        if (r instanceof List<?> cl) {
                            List<String> row = new ArrayList<>();
                            for (Object c : cl) row.add(String.valueOf(c));
                            st.rows.add(row);
                        }
                    }
                }
                if (!st.headers.isEmpty() || !st.rows.isEmpty()) {
                    cell.subTables.add(st);
                }
            } catch (Exception ignored) {}
        }

        if (!matchedAny) {
            String plain = cleanTags(cellHtml);
            if (!plain.isBlank()) {
                CellParagraph p = new CellParagraph();
                writer.appendMathAwareRuns(p.runs, plain, false, false, 12, DocxWriter.isMostlyTamil(plain));
                cell.paragraphs.add(p);
            }
        }
    }

    private void appendFigureBlockToCell(TableCellSpec cell, String figureHtml, int figOrdinal, DocxWriter writer) {
        String idAttr = extractAttr(figureHtml, "data-figure-id");
        String captionText = cleanTags(firstClassText(figureHtml, "nx-figure-caption"));
        if (captionText.isBlank()) {
            String capAttr = unescapeHtml(extractAttr(figureHtml, "data-caption"));
            captionText = "Fig. " + figOrdinal + (!capAttr.isBlank() ? (" — " + capAttr) : "");
        }
        int widthPercent = parseIntSafe(extractAttr(figureHtml, "data-width-percent"), 65);
        Align align = resolveAlignFromHtml(figureHtml);
        if (align == Align.LEFT && figureHtml.toLowerCase(Locale.ROOT).contains("data-alignment=\"center\"")) {
            align = Align.CENTER;
        } else {
            String alignAttr = extractAttr(figureHtml, "data-alignment");
            if ("center".equalsIgnoreCase(alignAttr)) align = Align.CENTER;
            else if ("right".equalsIgnoreCase(alignAttr)) align = Align.RIGHT;
        }

        byte[] imgBytes = null;
        String ext = "png";
        int pxW = 0;
        int pxH = 0;

        try {
            if (figureRepository != null && !idAttr.isBlank()) {
                long figId = Long.parseLong(idAttr);
                Optional<Figure> opt = figureRepository.findById(figId);
                if (opt.isPresent() && opt.get().getFileRef() != null) {
                    Figure figEntity = opt.get();
                    Path p = Paths.get(figEntity.getFileRef()).toAbsolutePath().normalize();
                    if (Files.isRegularFile(p)) {
                        String mime = figEntity.getMimeType() != null ? figEntity.getMimeType().toLowerCase(Locale.ROOT) : "";
                        byte[] raw = mime.contains("svg")
                                ? (diagramGenerationService != null ? diagramGenerationService.renderPngForFigure(figEntity) : null)
                                : Files.readAllBytes(p);
                        if (raw != null && raw.length > 0) {
                            BufferedImage bi = ImageIO.read(new ByteArrayInputStream(raw));
                            if (bi != null) {
                                pxW = bi.getWidth();
                                pxH = bi.getHeight();
                                if (mime.contains("jpeg") || mime.contains("jpg")) {
                                    ext = "jpeg";
                                    imgBytes = raw;
                                } else {
                                    ext = "png";
                                    if (mime.contains("png") || mime.contains("svg")) {
                                        imgBytes = raw;
                                    } else {
                                        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                                        ImageIO.write(bi, "png", baos);
                                        imgBytes = baos.toByteArray();
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ex) {
            logger.debug("Could not resolve figure #{} for DOCX embed: {}", figOrdinal, ex.getMessage());
        }

        if (imgBytes == null || imgBytes.length == 0) {
            CellParagraph omitted = new CellParagraph();
            omitted.align = align;
            omitted.spaceAfterDxa = 40;
            writer.appendMathAwareRuns(omitted.runs, "[Figure " + figOrdinal + " omitted]", false, true, 11, false);
            cell.paragraphs.add(omitted);
            writer.addFigureWarning("Figure " + figOrdinal + " (" + (!idAttr.isBlank() ? "#" + idAttr : "diagram") + ") could not be embedded in Word and was replaced with [Figure " + figOrdinal + " omitted].");
            return;
        }

        InlineImageSpec spec = writer.registerInlineFigure(imgBytes, ext, pxW, pxH, widthPercent, captionText);
        if (spec == null) {
            CellParagraph omitted = new CellParagraph();
            omitted.align = align;
            omitted.spaceAfterDxa = 40;
            writer.appendMathAwareRuns(omitted.runs, "[Figure " + figOrdinal + " omitted]", false, true, 11, false);
            cell.paragraphs.add(omitted);
            writer.addFigureWarning("Figure " + figOrdinal + " could not be embedded.");
            return;
        }

        CellParagraph imgPara = new CellParagraph();
        imgPara.align = align;
        imgPara.spaceAfterDxa = 20;
        imgPara.inlineImage = spec;
        cell.paragraphs.add(imgPara);

        CellParagraph capPara = new CellParagraph();
        capPara.align = align;
        capPara.spaceAfterDxa = 50;
        writer.appendMathAwareRuns(capPara.runs, captionText, false, true, 10, false);
        cell.paragraphs.add(capPara);
    }

    private void appendInlineFormattedHtml(List<RunSpec> runs, String fragment, int sizePt, DocxWriter writer) {
        if (fragment == null || fragment.isBlank()) return;
        Matcher m = FORMAT_TOKEN_PATTERN.matcher(fragment);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) {
                String plain = cleanTags(fragment.substring(last, m.start()));
                if (!plain.isEmpty()) {
                    writer.appendMathAwareRuns(runs, plain, false, false, sizePt, DocxWriter.isMostlyTamil(plain));
                }
            }
            String token = m.group(1);
            String lower = token.toLowerCase(Locale.ROOT);
            boolean bold = lower.startsWith("<strong") || lower.startsWith("<b");
            boolean italic = lower.startsWith("<em") || lower.startsWith("<i");
            boolean tamil = lower.contains("nx-ta-");
            int sz = lower.contains("nx-ta-line") ? Math.max(10, sizePt - 1) : sizePt;
            String inner = cleanTags(token);
            if (!inner.isEmpty()) {
                writer.appendMathAwareRuns(runs, inner, bold, italic, sz, tamil || DocxWriter.isMostlyTamil(inner));
            }
            last = m.end();
        }
        if (last < fragment.length()) {
            String plain = cleanTags(fragment.substring(last));
            if (!plain.isEmpty()) {
                writer.appendMathAwareRuns(runs, plain, false, false, sizePt, DocxWriter.isMostlyTamil(plain));
            }
        }
    }

    private void attachLogoIfPresent(DocxWriter writer, String headerHtml) {
        Matcher m = LOGO_IMG_PATTERN.matcher(headerHtml);
        if (!m.find()) return;
        String src = unescapeHtml(m.group(1)).trim();
        try {
            byte[] imgBytes = null;
            String ext = "png";
            if (src.startsWith("data:image/")) {
                int comma = src.indexOf(',');
                if (comma > 0) {
                    String meta = src.substring(5, comma).toLowerCase(Locale.ROOT);
                    if (meta.contains("jpeg") || meta.contains("jpg")) ext = "jpeg";
                    if (meta.contains("base64")) {
                        imgBytes = Base64.getDecoder().decode(src.substring(comma + 1).trim());
                    }
                }
            } else if (src.contains("/uploads/")) {
                String rel = src.substring(src.indexOf("/uploads/") + 1);
                Path uploadsRoot = Paths.get("uploads").toAbsolutePath().normalize();
                Path resolved = Paths.get(rel).toAbsolutePath().normalize();
                if (resolved.startsWith(uploadsRoot) && Files.isRegularFile(resolved)) {
                    imgBytes = Files.readAllBytes(resolved);
                    if (rel.toLowerCase(Locale.ROOT).endsWith(".jpg") || rel.toLowerCase(Locale.ROOT).endsWith(".jpeg")) {
                        ext = "jpeg";
                    }
                }
            }
            if (imgBytes != null && imgBytes.length > 0) {
                int w = 0, h = 0;
                try {
                    BufferedImage bi = ImageIO.read(new ByteArrayInputStream(imgBytes));
                    if (bi != null) {
                        w = bi.getWidth();
                        h = bi.getHeight();
                    }
                } catch (Exception ignored) {}
                writer.setLogo(imgBytes, ext, w, h);
            }
        } catch (Exception ex) {
            logger.debug("Skipping DOCX logo embed: {}", ex.getMessage());
        }
    }

    private static String maskNestedSlotSubtables(String html, List<String> bucket) {
        Pattern p = Pattern.compile("(?is)<table\\b[^>]*class\\s*=\\s*[\"'][^\"']*nx-slot-subtable[^\"']*[\"'][^>]*>.*?</table>");
        Matcher m = p.matcher(html);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            int idx = bucket.size();
            bucket.add(m.group(0));
            m.appendReplacement(sb, "<!--NX_SUBTABLE_" + idx + "-->");
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static BorderedSubTable parseSubTableHtml(String html) {
        BorderedSubTable st = new BorderedSubTable();
        Matcher trM = TR_PATTERN.matcher(html);
        boolean first = true;
        while (trM.find()) {
            List<CellMatch> cells = parseCells(trM.group(2));
            if (cells.isEmpty()) continue;
            boolean hasTh = cells.stream().anyMatch(c -> "th".equalsIgnoreCase(c.tag));
            List<String> rowVals = cells.stream().map(c -> cleanTags(c.body)).toList();
            if ((hasTh || first) && st.headers.isEmpty()) {
                st.headers.addAll(rowVals);
            } else {
                st.rows.add(rowVals);
            }
            first = false;
        }
        return (!st.headers.isEmpty() || !st.rows.isEmpty()) ? st : null;
    }

    private List<String> parseMcqOptionsFromHtml(String cellHtml) {
        List<String> out = new ArrayList<>();
        Matcher optM = Pattern.compile("(?is)<div\\b[^>]*class\\s*=\\s*[\"'][^\"']*nx-mcq-option[^\"']*[\"'][^>]*>(.*?)</div>").matcher(cellHtml);
        while (optM.find()) {
            String line = cleanTags(optM.group(1));
            if (!line.isBlank()) out.add(line);
        }
        return out;
    }

    private static int indexOfMainExamTable(String html) {
        if (html == null) return -1;
        Matcher m = Pattern.compile("(?is)<table\\b[^>]*class\\s*=\\s*[\"'][^\"']*nx-exam-table").matcher(html);
        if (m.find()) return m.start();
        Matcher m2 = Pattern.compile("(?is)<table\\b").matcher(html);
        return m2.find() ? m2.start() : -1;
    }

    private static String firstClassText(String html, String cssClass) {
        Pattern p = Pattern.compile("(?is)<(?:div|span|p)\\b[^>]*class\\s*=\\s*[\"'][^\"']*" + Pattern.quote(cssClass) + "[^\"']*[\"'][^>]*>(.*?)</(?:div|span|p)>");
        Matcher m = p.matcher(html);
        return m.find() ? cleanTags(m.group(1)) : "";
    }

    private static int countCharBoxes(String html) {
        Matcher m = Pattern.compile("(?is)class\\s*=\\s*[\"'][^\"']*nx-char-box").matcher(html);
        int c = 0;
        while (m.find()) c++;
        return c;
    }

    private static class CellMatch {
        String tag;
        int colspan = 1;
        int rowspan = 1;
        String body;
    }

    private static List<CellMatch> parseCells(String trBody) {
        List<CellMatch> list = new ArrayList<>();
        Matcher m = CELL_PATTERN.matcher(trBody);
        while (m.find()) {
            CellMatch cm = new CellMatch();
            cm.tag = m.group(1);
            String attrs = m.group(2);
            cm.colspan = Math.max(1, parseIntSafe(extractAttr(attrs, "colspan"), 1));
            cm.rowspan = Math.max(1, parseIntSafe(extractAttr(attrs, "rowspan"), 1));
            cm.body = m.group(3);
            list.add(cm);
        }
        return list;
    }

    private static String replaceInlineMathSpans(String raw) {
        return INLINE_MATH_SPAN.matcher(raw).replaceAll(mr -> {
            String latex = unescapeHtml(mr.group(1)).trim();
            String withDollars = latex.startsWith("$") ? latex : ("$" + latex + "$");
            return Matcher.quoteReplacement(withDollars);
        });
    }

    private static Align resolveAlignFromHtml(String attrsAndHtml) {
        String alignAttr = extractAttr(attrsAndHtml, "data-text-align");
        if (alignAttr.isBlank()) {
            Matcher css = Pattern.compile("(?is)text-align\\s*:\\s*(left|center|right)").matcher(attrsAndHtml);
            if (css.find()) alignAttr = css.group(1);
        }
        if ("center".equalsIgnoreCase(alignAttr)) return Align.CENTER;
        if ("right".equalsIgnoreCase(alignAttr)) return Align.RIGHT;
        return Align.LEFT;
    }

    private static String extractAttr(String attrs, String name) {
        if (attrs == null || attrs.isBlank()) return "";
        Matcher m = Pattern.compile("(?is)" + Pattern.quote(name) + "\\s*=\\s*[\"']([^\"']*)[\"']").matcher(attrs);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String cleanTags(String html) {
        if (html == null) return "";
        // Strip editor-only metadata pills (e.g. template/seed tags) before exporting DOCX
        String withoutEditorOnly = html.replaceAll("(?is)<div\\b[^>]*nx-editor-only[^>]*>.*?</div>", " ")
                .replaceAll("(?is)<span\\b[^>]*nx-editor-only[^>]*>.*?</span>", " ");
        String withMath = replaceInlineMathSpans(withoutEditorOnly);
        String noTags = withMath.replaceAll("(?is)<br\\s*/?>", "\n").replaceAll("(?is)<[^>]+>", " ");
        return unescapeHtml(noTags).replace('\u00A0', ' ').replaceAll("[ \\t\\x0B\\f\\r]+", " ").trim();
    }

    private static String unescapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }

    private static int parseIntSafe(String s, int fallback) {
        if (s == null || s.isBlank()) return fallback;
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return fallback; }
    }
}
