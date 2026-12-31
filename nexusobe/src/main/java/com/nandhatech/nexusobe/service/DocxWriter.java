package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.service.DocxMathConverter.ConversionResult;
import com.nandhatech.nexusobe.service.DocxMathConverter.FormattedRun;
import com.nandhatech.nexusobe.service.DocxMathConverter.ScriptMode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Dependency-free in-house WordprocessingML (.docx) writer built on java.util.zip.
 * Matches Nexus OBE's A4 18mm margin Times New Roman 12pt paper geometry.
 */
public class DocxWriter {

    // A4 = 210mm x 297mm = 11906 x 16838 dxa; 18mm margins = 1020 dxa
    public static final int A4_WIDTH_DXA = 11906;
    public static final int A4_HEIGHT_DXA = 16838;
    public static final int MARGIN_DXA = 1020;
    public static final int PRINTABLE_WIDTH_DXA = A4_WIDTH_DXA - (2 * MARGIN_DXA); // 9866 dxa

    // Exam table fixed column widths: Q.No 9%, Question 64%, CO 9%, K 9%, Marks 9%
    public static final int[] EXAM_COL_WIDTHS = {888, 6314, 888, 888, 888};

    public enum Align {
        LEFT("left"),
        CENTER("center"),
        RIGHT("right");

        final String wml;
        Align(String wml) { this.wml = wml; }
    }

    public static class RunSpec {
        public String text = "";
        public boolean bold;
        public boolean italic;
        public boolean tamilFont;
        public int sizePt = 12;
        public boolean superscript;
        public boolean subscript;
        public boolean tabAfter;
    }

    public static class InlineImageSpec {
        public String rId;
        public String name;
        public int docPrId;
        public int cxEmu;
        public int cyEmu;
    }

    public static class CellParagraph {
        public Align align = Align.LEFT;
        public int spaceAfterDxa = 40;
        public Integer rightTabStopDxa;
        public boolean keepNext;
        public InlineImageSpec inlineImage;
        public List<RunSpec> runs = new ArrayList<>();
    }

    private static class MediaAsset {
        String rId;
        String fileName;
        String extension;
        byte[] bytes;
    }

    public static class BorderedSubTable {
        public List<String> headers = new ArrayList<>();
        public List<List<String>> rows = new ArrayList<>();
    }

    public static class TableCellSpec {
        public int gridSpan = 1;
        public String vMerge; // null | "restart" | "continue"
        public String vAlign = "center";
        public Integer widthDxa;
        public boolean topBorder = true;
        public boolean bottomBorder = true;
        public boolean leftBorder = true;
        public boolean rightBorder = true;
        public String shadingFill;
        public List<CellParagraph> paragraphs = new ArrayList<>();
        public List<BorderedSubTable> subTables = new ArrayList<>();
    }

    public static class TableRowSpec {
        public boolean isHeader;
        public boolean cantSplit = true;
        public boolean keepNext;
        public List<TableCellSpec> cells = new ArrayList<>();
    }

    private final StringBuilder bodyXml = new StringBuilder();
    private final List<String> mathWarnings = new ArrayList<>();
    private final List<String> figureWarnings = new ArrayList<>();
    private final List<MediaAsset> mediaAssets = new ArrayList<>();
    private int nextMediaSeq = 1;
    private byte[] logoBytes;
    private String logoExtension = "png";
    private int logoWidthEmu = 685800;  // ~19mm width default, scaled dynamically if known
    private int logoHeightEmu = 820000; // ~23mm height (crisp corner emblem)

    public void setLogo(byte[] bytes, String ext, int pxWidth, int pxHeight) {
        if (bytes == null || bytes.length == 0) return;
        this.logoBytes = bytes;
        this.logoExtension = (ext != null && (ext.equalsIgnoreCase("jpg") || ext.equalsIgnoreCase("jpeg")))
                ? "jpeg" : "png";
        // Scale height to ~24mm (864000 EMU), preserving aspect ratio when dimensions available
        int targetH = 864000;
        if (pxWidth > 0 && pxHeight > 0) {
            double ratio = (double) pxWidth / (double) pxHeight;
            this.logoHeightEmu = targetH;
            this.logoWidthEmu = Math.max(250000, Math.min(1100000, (int) Math.round(targetH * ratio)));
        }
    }

    public List<String> getMathWarnings() {
        return Collections.unmodifiableList(mathWarnings);
    }

    public void addFigureWarning(String warning) {
        if (warning != null && !warning.isBlank() && !figureWarnings.contains(warning)) {
            figureWarnings.add(warning);
        }
    }

    public List<String> getFigureWarnings() {
        return Collections.unmodifiableList(figureWarnings);
    }

    public InlineImageSpec registerInlineFigure(byte[] bytes, String ext, int pxWidth, int pxHeight, int widthPercent, String label) {
        if (bytes == null || bytes.length == 0) return null;
        int seq = nextMediaSeq++;
        String normExt = (ext != null && (ext.equalsIgnoreCase("jpg") || ext.equalsIgnoreCase("jpeg"))) ? "jpeg" : "png";
        MediaAsset asset = new MediaAsset();
        asset.rId = "rIdFig" + seq;
        asset.extension = normExt;
        asset.fileName = "fig_" + seq + "." + normExt;
        asset.bytes = bytes;
        mediaAssets.add(asset);

        int pct = Math.max(20, Math.min(95, widthPercent > 0 ? widthPercent : 65));
        int maxCellEmu = 3810000; // Question column 6314 dxa minus padding
        int cx = (int) Math.round(maxCellEmu * (pct / 100.0));
        int cy = (pxWidth > 0 && pxHeight > 0)
                ? (int) Math.round(cx * ((double) pxHeight / (double) pxWidth))
                : (int) Math.round(cx * 0.6);
        int maxH = 3207600; // 30% of A4 page height (~89.1mm) matching CSS figure cap
        if (cy > maxH && cy > 0) {
            double scale = (double) maxH / (double) cy;
            cy = maxH;
            cx = Math.max(300000, (int) Math.round(cx * scale));
        }

        InlineImageSpec spec = new InlineImageSpec();
        spec.rId = asset.rId;
        spec.name = (label != null && !label.isBlank()) ? label : asset.fileName;
        spec.docPrId = 100 + seq;
        spec.cxEmu = Math.max(250000, cx);
        spec.cyEmu = Math.max(180000, cy);
        return spec;
    }

    public void addParagraph(String text, Align align, boolean bold, boolean italic, int sizePt, int spaceAfterDxa) {
        CellParagraph p = new CellParagraph();
        p.align = align;
        p.spaceAfterDxa = spaceAfterDxa;
        appendMathAwareRuns(p.runs, text, bold, italic, sizePt, isMostlyTamil(text));
        bodyXml.append(renderParagraphXml(p));
    }

    public void addParagraphRuns(List<RunSpec> runs, Align align, int spaceAfterDxa) {
        CellParagraph p = new CellParagraph();
        p.align = align;
        p.spaceAfterDxa = spaceAfterDxa;
        p.runs.addAll(runs);
        bodyXml.append(renderParagraphXml(p));
    }

    public void addPageBreak() {
        bodyXml.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>");
    }

    public void addCollegeHeaderBlock(String institution,
                                      String affiliation,
                                      String examHeading,
                                      String deptSem,
                                      String subjectTitle,
                                      String regulations,
                                      int regNoBoxCount,
                                      String paperCode,
                                      String dateLine,
                                      String timeLine,
                                      String maxMarksLine) {
        // Row 1 of borderless header table: Logo Corner | Centered Institution Details | RegNo + Paper Code Boxes
        int[] hdrCols = {1500, 5666, 2700};
        bodyXml.append("<w:tbl>");
        bodyXml.append("<w:tblPr>");
        bodyXml.append("<w:tblW w:w=\"").append(PRINTABLE_WIDTH_DXA).append("\" w:type=\"dxa\"/>");
        bodyXml.append("<w:tblLayout w:type=\"fixed\"/>");
        bodyXml.append(noBordersTblXml());
        bodyXml.append("</w:tblPr>");
        bodyXml.append("<w:tblGrid>");
        for (int w : hdrCols) bodyXml.append("<w:gridCol w:w=\"").append(w).append("\"/>");
        bodyXml.append("</w:tblGrid>");

        bodyXml.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>");

        // Cell 1: Logo image (when available)
        bodyXml.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(hdrCols[0]).append("\" w:type=\"dxa\"/>")
                .append(noBordersCellXml()).append("<w:vAlign w:val=\"center\"/></w:tcPr>");
        if (logoBytes != null) {
            bodyXml.append(renderLogoDrawingParagraphXml());
        } else {
            bodyXml.append("<w:p><w:pPr><w:spacing w:after=\"0\"/></w:pPr></w:p>");
        }
        bodyXml.append("</w:tc>");

        // Cell 2: Centered College Block
        bodyXml.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(hdrCols[1]).append("\" w:type=\"dxa\"/>")
                .append(noBordersCellXml()).append("<w:vAlign w:val=\"top\"/></w:tcPr>");
        bodyXml.append(simpleParaXml(institution, Align.CENTER, true, false, 12, 20));
        if (affiliation != null && !affiliation.isBlank()) {
            bodyXml.append(simpleParaXml(affiliation, Align.CENTER, false, true, 9, 30));
        }
        bodyXml.append(simpleParaXml(examHeading, Align.CENTER, true, false, 11, 20));
        if (deptSem != null && !deptSem.isBlank()) {
            bodyXml.append(simpleParaXml(deptSem, Align.CENTER, false, false, 11, 20));
        }
        if (subjectTitle != null && !subjectTitle.isBlank()) {
            bodyXml.append(simpleParaXml(subjectTitle, Align.CENTER, true, false, 11, 20));
        }
        if (regulations != null && !regulations.isBlank()) {
            bodyXml.append(simpleParaXml("(" + regulations + ")", Align.CENTER, false, false, 10, 40));
        }
        bodyXml.append("</w:tc>");

        // Cell 3: Reg No boxes & Question Paper Code box
        bodyXml.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(hdrCols[2]).append("\" w:type=\"dxa\"/>")
                .append(noBordersCellXml()).append("<w:vAlign w:val=\"top\"/></w:tcPr>");
        int boxCount = Math.max(4, Math.min(13, regNoBoxCount));
        StringBuilder boxes = new StringBuilder("Reg. No. : ");
        for (int i = 0; i < boxCount; i++) boxes.append("□");
        bodyXml.append(simpleParaXml(boxes.toString(), Align.RIGHT, true, false, 9, 40));
        if (paperCode != null && !paperCode.isBlank()) {
            bodyXml.append(simpleParaXml("QP Code: [" + paperCode + "]", Align.RIGHT, true, false, 10, 30));
        }
        bodyXml.append("</w:tc>");
        bodyXml.append("</w:tr>");
        bodyXml.append("</w:tbl>");

        // Date | Time | Maximum Marks single borderless 3-col strip
        bodyXml.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(PRINTABLE_WIDTH_DXA).append("\" w:type=\"dxa\"/>")
                .append("<w:tblLayout w:type=\"fixed\"/>").append(noBordersTblXml()).append("</w:tblPr>");
        bodyXml.append("<w:tblGrid><w:gridCol w:w=\"3288\"/><w:gridCol w:w=\"3289\"/><w:gridCol w:w=\"3289\"/></w:tblGrid>");
        bodyXml.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>");
        bodyXml.append("<w:tc><w:tcPr><w:tcW w:w=\"3288\" w:type=\"dxa\"/>").append(noBordersCellXml()).append("</w:tcPr>")
                .append(simpleParaXml(dateLine, Align.LEFT, false, false, 11, 20)).append("</w:tc>");
        bodyXml.append("<w:tc><w:tcPr><w:tcW w:w=\"3289\" w:type=\"dxa\"/>").append(noBordersCellXml()).append("</w:tcPr>")
                .append(simpleParaXml(timeLine, Align.CENTER, false, false, 11, 20)).append("</w:tc>");
        bodyXml.append("<w:tc><w:tcPr><w:tcW w:w=\"3289\" w:type=\"dxa\"/>").append(noBordersCellXml()).append("</w:tcPr>")
                .append(simpleParaXml(maxMarksLine, Align.RIGHT, false, false, 11, 20)).append("</w:tc>");
        bodyXml.append("</w:tr></w:tbl>");

        bodyXml.append(simpleParaXml("Answer ALL questions.", Align.CENTER, true, false, 11, 80));
    }

    public void addExamTable(List<TableRowSpec> rows) {
        addExamTable(rows, "NORMAL");
    }

    public void addExamTable(List<TableRowSpec> rows, String layoutDensity) {
        if (rows == null || rows.isEmpty()) return;
        String density = (layoutDensity != null) ? layoutDensity.trim().toUpperCase(Locale.ROOT) : "NORMAL";
        int padY = "TIGHT".equals(density) ? 55 : ("COMPACT".equals(density) ? 70 : 85);
        int padX = "TIGHT".equals(density) ? 85 : 105;

        bodyXml.append("<w:tbl>");
        bodyXml.append("<w:tblPr>");
        bodyXml.append("<w:tblW w:w=\"").append(PRINTABLE_WIDTH_DXA).append("\" w:type=\"dxa\"/>");
        bodyXml.append("<w:tblLayout w:type=\"fixed\"/>");
        bodyXml.append("<w:tblBorders>")
                .append("<w:top w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:left w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:right w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:insideH w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:insideV w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"000000\"/>")
                .append("</w:tblBorders>");
        bodyXml.append("<w:tblCellMar>")
                .append("<w:top w:w=\"").append(padY).append("\" w:type=\"dxa\"/>")
                .append("<w:left w:w=\"").append(padX).append("\" w:type=\"dxa\"/>")
                .append("<w:bottom w:w=\"").append(padY).append("\" w:type=\"dxa\"/>")
                .append("<w:right w:w=\"").append(padX).append("\" w:type=\"dxa\"/>")
                .append("</w:tblCellMar>");
        bodyXml.append("</w:tblPr>");

        bodyXml.append("<w:tblGrid>");
        for (int w : EXAM_COL_WIDTHS) {
            bodyXml.append("<w:gridCol w:w=\"").append(w).append("\"/>");
        }
        bodyXml.append("</w:tblGrid>");

        for (TableRowSpec row : rows) {
            bodyXml.append("<w:tr>");
            bodyXml.append("<w:trPr>");
            if (row.cantSplit) bodyXml.append("<w:cantSplit/>");
            if (row.isHeader) bodyXml.append("<w:tblHeader/>");
            bodyXml.append("</w:trPr>");

            int colCursor = 0;
            for (TableCellSpec cell : row.cells) {
                int span = Math.max(1, cell.gridSpan);
                int widthDxa = cell.widthDxa != null ? cell.widthDxa : sumCols(colCursor, span);
                colCursor += span;

                bodyXml.append("<w:tc><w:tcPr>");
                bodyXml.append("<w:tcW w:w=\"").append(widthDxa).append("\" w:type=\"dxa\"/>");
                if (span > 1) {
                    bodyXml.append("<w:gridSpan w:val=\"").append(span).append("\"/>");
                }
                if (cell.vMerge != null) {
                    if ("restart".equals(cell.vMerge)) {
                        bodyXml.append("<w:vMerge w:val=\"restart\"/>");
                    } else {
                        bodyXml.append("<w:vMerge/>");
                    }
                }
                if (cell.shadingFill != null && !cell.shadingFill.isBlank()) {
                    bodyXml.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"")
                            .append(escXml(cell.shadingFill)).append("\"/>");
                }
                bodyXml.append("<w:vAlign w:val=\"").append(cell.vAlign != null ? cell.vAlign : "center").append("\"/>");
                bodyXml.append("</w:tcPr>");

                if (cell.paragraphs.isEmpty() && cell.subTables.isEmpty()) {
                    bodyXml.append("<w:p><w:pPr>")
                            .append(row.keepNext ? "<w:keepNext/>" : "")
                            .append("<w:spacing w:after=\"0\"/></w:pPr></w:p>");
                } else {
                    for (int pi = 0; pi < cell.paragraphs.size(); pi++) {
                        CellParagraph cp = cell.paragraphs.get(pi);
                        if (row.keepNext) cp.keepNext = true;
                        bodyXml.append(renderParagraphXml(cp));
                    }
                    for (BorderedSubTable st : cell.subTables) {
                        bodyXml.append(renderSubTableXml(st, Math.max(2400, widthDxa - 240)));
                    }
                }
                bodyXml.append("</w:tc>");
            }
            bodyXml.append("</w:tr>");
        }
        bodyXml.append("</w:tbl>");
    }

    public void appendMathAwareRuns(List<RunSpec> target,
                                    String text,
                                    boolean bold,
                                    boolean italic,
                                    int sizePt,
                                    boolean tamilFont) {
        if (text == null || text.isEmpty()) return;
        ConversionResult cr = DocxMathConverter.convertTextWithMath(text);
        for (String w : cr.unconvertedFormulas) {
            if (!mathWarnings.contains(w)) {
                mathWarnings.add(w);
            }
        }
        for (FormattedRun fr : cr.runs) {
            RunSpec rs = new RunSpec();
            rs.text = fr.text;
            rs.bold = bold;
            rs.italic = italic;
            rs.sizePt = sizePt;
            rs.tamilFont = tamilFont || isMostlyTamil(fr.text);
            rs.superscript = fr.script == ScriptMode.SUPERSCRIPT;
            rs.subscript = fr.script == ScriptMode.SUBSCRIPT;
            target.add(rs);
        }
    }

    public byte[] toByteArray() throws IOException {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(baos)) {

            writeEntry(zip, "[Content_Types].xml", buildContentTypesXml().getBytes(StandardCharsets.UTF_8));
            writeEntry(zip, "_rels/.rels", buildRootRelsXml().getBytes(StandardCharsets.UTF_8));
            writeEntry(zip, "word/_rels/document.xml.rels", buildDocumentRelsXml().getBytes(StandardCharsets.UTF_8));
            writeEntry(zip, "word/styles.xml", buildStylesXml().getBytes(StandardCharsets.UTF_8));
            if (logoBytes != null) {
                writeEntry(zip, "word/media/logo." + logoExtension, logoBytes);
            }
            for (MediaAsset asset : mediaAssets) {
                writeEntry(zip, "word/media/" + asset.fileName, asset.bytes);
            }
            writeEntry(zip, "word/document.xml", buildDocumentXml().getBytes(StandardCharsets.UTF_8));

            zip.finish();
            return baos.toByteArray();
        }
    }

    private String buildDocumentXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" "
                + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" "
                + "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" "
                + "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
                + "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
                + "<w:body>"
                + bodyXml
                + "<w:sectPr>"
                + "<w:pgSz w:w=\"" + A4_WIDTH_DXA + "\" w:h=\"" + A4_HEIGHT_DXA + "\"/>"
                + "<w:pgMar w:top=\"" + MARGIN_DXA + "\" w:right=\"" + MARGIN_DXA
                + "\" w:bottom=\"" + MARGIN_DXA + "\" w:left=\"" + MARGIN_DXA
                + "\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/>"
                + "</w:sectPr>"
                + "</w:body></w:document>";
    }

    private String buildContentTypesXml() {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n");
        sb.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">");
        sb.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>");
        sb.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>");
        Set<String> imageExts = new LinkedHashSet<>();
        if (logoBytes != null) {
            imageExts.add("jpeg".equalsIgnoreCase(logoExtension) ? "jpeg" : "png");
        }
        for (MediaAsset asset : mediaAssets) {
            imageExts.add("jpeg".equalsIgnoreCase(asset.extension) ? "jpeg" : "png");
        }
        for (String ext : imageExts) {
            sb.append("<Default Extension=\"").append(ext)
                    .append("\" ContentType=\"image/").append(ext).append("\"/>");
        }
        sb.append("<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>");
        sb.append("<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>");
        sb.append("</Types>");
        return sb.toString();
    }

    private String buildRootRelsXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                + "</Relationships>";
    }

    private String buildDocumentRelsXml() {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n");
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        sb.append("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
        if (logoBytes != null) {
            sb.append("<Relationship Id=\"rIdImg1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/logo.")
                    .append(logoExtension).append("\"/>");
        }
        for (MediaAsset asset : mediaAssets) {
            sb.append("<Relationship Id=\"").append(asset.rId)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/")
                    .append(asset.fileName).append("\"/>");
        }
        sb.append("</Relationships>");
        return sb.toString();
    }

    private String buildStylesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                + "<w:docDefaults><w:rPrDefault><w:rPr>"
                + "<w:rFonts w:ascii=\"Times New Roman\" w:hAnsi=\"Times New Roman\" w:cs=\"Nirmala UI\"/>"
                + "<w:sz w:val=\"24\"/><w:szCs w:val=\"24\"/><w:color w:val=\"000000\"/>"
                + "</w:rPr></w:rPrDefault><w:pPrDefault><w:pPr>"
                + "<w:spacing w:after=\"60\" w:line=\"324\" w:lineRule=\"auto\"/>"
                + "</w:pPr></w:pPrDefault></w:docDefaults>"
                + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>"
                + "</w:styles>";
    }

    private String renderLogoDrawingParagraphXml() {
        return "<w:p><w:pPr><w:jc w:val=\"center\"/><w:spacing w:after=\"0\"/></w:pPr><w:r><w:drawing>"
                + "<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">"
                + "<wp:extent cx=\"" + logoWidthEmu + "\" cy=\"" + logoHeightEmu + "\"/>"
                + "<wp:docPr id=\"1\" name=\"CollegeLogo\"/>"
                + "<wp:cNvGraphicFramePr><a:graphicFrameLocks xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>"
                + "<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">"
                + "<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
                + "<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
                + "<pic:nvPicPr><pic:cNvPr id=\"0\" name=\"logo\"/><pic:cNvPicPr/></pic:nvPicPr>"
                + "<pic:blipFill><a:blip r:embed=\"rIdImg1\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>"
                + "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"" + logoWidthEmu + "\" cy=\"" + logoHeightEmu + "\"/></a:xfrm>"
                + "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>"
                + "</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>";
    }

    private String simpleParaXml(String text, Align align, boolean bold, boolean italic, int sizePt, int spaceAfter) {
        CellParagraph cp = new CellParagraph();
        cp.align = align;
        cp.spaceAfterDxa = spaceAfter;
        appendMathAwareRuns(cp.runs, text, bold, italic, sizePt, isMostlyTamil(text));
        return renderParagraphXml(cp);
    }

    private String renderParagraphXml(CellParagraph cp) {
        StringBuilder sb = new StringBuilder();
        sb.append("<w:p><w:pPr>");
        if (cp.keepNext) {
            sb.append("<w:keepNext/>");
        }
        sb.append("<w:jc w:val=\"").append(cp.align != null ? cp.align.wml : "left").append("\"/>");
        sb.append("<w:spacing w:after=\"").append(cp.spaceAfterDxa).append("\" w:line=\"324\" w:lineRule=\"auto\"/>");
        if (cp.rightTabStopDxa != null && cp.rightTabStopDxa > 0) {
            sb.append("<w:tabs><w:tab w:val=\"right\" w:pos=\"").append(cp.rightTabStopDxa).append("\"/></w:tabs>");
        }
        sb.append("</w:pPr>");
        if (cp.inlineImage != null) {
            InlineImageSpec img = cp.inlineImage;
            sb.append("<w:r><w:drawing>")
                    .append("<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
                    .append("<wp:extent cx=\"").append(img.cxEmu).append("\" cy=\"").append(img.cyEmu).append("\"/>")
                    .append("<wp:docPr id=\"").append(img.docPrId).append("\" name=\"").append(escXml(img.name)).append("\"/>")
                    .append("<wp:cNvGraphicFramePr><a:graphicFrameLocks xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
                    .append("<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">")
                    .append("<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                    .append("<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                    .append("<pic:nvPicPr><pic:cNvPr id=\"").append(img.docPrId).append("\" name=\"").append(escXml(img.name)).append("\"/><pic:cNvPicPr/></pic:nvPicPr>")
                    .append("<pic:blipFill><a:blip r:embed=\"").append(img.rId).append("\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                    .append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(img.cxEmu).append("\" cy=\"").append(img.cyEmu).append("\"/></a:xfrm>")
                    .append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>")
                    .append("</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r>");
        }
        for (RunSpec r : cp.runs) {
            sb.append("<w:r><w:rPr>");
            if (r.tamilFont) {
                sb.append("<w:rFonts w:ascii=\"Nirmala UI\" w:hAnsi=\"Nirmala UI\" w:cs=\"Latha\"/>");
            } else {
                sb.append("<w:rFonts w:ascii=\"Times New Roman\" w:hAnsi=\"Times New Roman\" w:cs=\"Nirmala UI\"/>");
            }
            if (r.bold) sb.append("<w:b/>");
            if (r.italic) sb.append("<w:i/>");
            int halfPt = Math.max(14, r.sizePt * 2);
            sb.append("<w:sz w:val=\"").append(halfPt).append("\"/><w:szCs w:val=\"").append(halfPt).append("\"/>");
            sb.append("<w:color w:val=\"000000\"/>");
            if (r.superscript) {
                sb.append("<w:vertAlign w:val=\"superscript\"/>");
            } else if (r.subscript) {
                sb.append("<w:vertAlign w:val=\"subscript\"/>");
            }
            sb.append("</w:rPr>");
            if (r.tabAfter) {
                sb.append("<w:t xml:space=\"preserve\">").append(escXml(r.text)).append("</w:t><w:tab/>");
            } else {
                sb.append("<w:t xml:space=\"preserve\">").append(escXml(r.text)).append("</w:t>");
            }
            sb.append("</w:r>");
        }
        sb.append("</w:p>");
        return sb.toString();
    }

    private String renderSubTableXml(BorderedSubTable st, int totalWidthDxa) {
        int cols = 0;
        if (st.headers != null) cols = Math.max(cols, st.headers.size());
        if (st.rows != null) {
            for (List<String> r : st.rows) cols = Math.max(cols, r.size());
        }
        if (cols <= 0) return "";
        int colW = Math.max(500, totalWidthDxa / cols);

        StringBuilder sb = new StringBuilder();
        sb.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(totalWidthDxa).append("\" w:type=\"dxa\"/>")
                .append("<w:tblLayout w:type=\"fixed\"/>")
                .append("<w:tblBorders>")
                .append("<w:top w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:left w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:right w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"000000\"/>")
                .append("<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"000000\"/>")
                .append("</w:tblBorders></w:tblPr>");
        sb.append("<w:tblGrid>");
        for (int c = 0; c < cols; c++) sb.append("<w:gridCol w:w=\"").append(colW).append("\"/>");
        sb.append("</w:tblGrid>");

        if (st.headers != null && !st.headers.isEmpty()) {
            sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>");
            for (int c = 0; c < cols; c++) {
                String txt = c < st.headers.size() ? st.headers.get(c) : "";
                sb.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(colW).append("\" w:type=\"dxa\"/>")
                        .append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F3F4F6\"/></w:tcPr>")
                        .append(simpleParaXml(txt, Align.CENTER, true, false, 10, 20)).append("</w:tc>");
            }
            sb.append("</w:tr>");
        }
        if (st.rows != null) {
            for (List<String> row : st.rows) {
                sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>");
                for (int c = 0; c < cols; c++) {
                    String txt = c < row.size() ? row.get(c) : "";
                    sb.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(colW).append("\" w:type=\"dxa\"/></w:tcPr>")
                            .append(simpleParaXml(txt, Align.CENTER, false, false, 10, 20)).append("</w:tc>");
                }
                sb.append("</w:tr>");
            }
        }
        sb.append("</w:tbl><w:p><w:pPr><w:spacing w:after=\"20\"/></w:pPr></w:p>");
        return sb.toString();
    }

    private int sumCols(int start, int span) {
        int s = 0;
        for (int i = 0; i < span; i++) {
            int idx = start + i;
            s += (idx < EXAM_COL_WIDTHS.length) ? EXAM_COL_WIDTHS[idx] : 888;
        }
        return s;
    }

    private static String noBordersTblXml() {
        return "<w:tblBorders>"
                + "<w:top w:val=\"none\"/><w:left w:val=\"none\"/><w:bottom w:val=\"none\"/>"
                + "<w:right w:val=\"none\"/><w:insideH w:val=\"none\"/><w:insideV w:val=\"none\"/>"
                + "</w:tblBorders>";
    }

    private static String noBordersCellXml() {
        return "<w:tcBorders>"
                + "<w:top w:val=\"none\"/><w:left w:val=\"none\"/><w:bottom w:val=\"none\"/><w:right w:val=\"none\"/>"
                + "</w:tcBorders>";
    }

    public static boolean isMostlyTamil(String s) {
        if (s == null || s.isEmpty()) return false;
        int ta = 0;
        int letters = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetter(cp)) {
                letters++;
                if (cp >= 0x0B80 && cp <= 0x0BFF) ta++;
            }
        }
        return letters > 0 && ta > 0;
    }

    private static void writeEntry(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private static String escXml(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 && c != '\t' && c != '\n' && c != '\r') continue;
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&apos;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
