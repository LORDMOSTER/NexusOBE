package com.nandhatech.nexusobe.service;

import net.sourceforge.tess4j.ITessAPI;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.Word;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class QuestionCropperService {

    private static final Logger logger = LoggerFactory.getLogger(QuestionCropperService.class);

    private static final int INK_THRESHOLD = 180;
    private static final int MAX_DARK_PIXELS_BLANK_ROW = 3;
    private static final int MIN_CROP_HEIGHT_PX = 24;
    private static final double MAX_CROP_HEIGHT_RATIO = 0.55;
    private static final int MIN_CROP_INK_PIXELS = 40;
    private static final int CROP_PAD_Y = 8;
    private static final int CROP_PAD_X = 16;

    private static final double MAIN_NUM_MAX_X_RATIO = 0.17;
    private static final double SUB_B_MAX_X_RATIO = 0.21;

    private static final Pattern PART_HEADING_PATTERN = Pattern.compile(
            "PART\\s*([ABC])\\b(?:[^\\n]*?\\(\\s*(\\d+)\\s*[xX×*]\\s*(\\d+)\\s*=\\s*(\\d+)\\s*marks?\\s*\\))?",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PART_MARKS_ONLY_PATTERN = Pattern.compile(
            "\\(\\s*(\\d+)\\s*[xX×*]\\s*(\\d+)\\s*=\\s*(\\d+)\\s*marks?\\s*\\)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern MAIN_NUMBER_PATTERN = Pattern.compile("^\\s*(\\d{1,2})\\s*[.)]\\s*(.*)$");
    private static final Pattern SUB_A_INLINE_PATTERN = Pattern.compile("^\\s*\\(\\s*a\\s*\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUB_B_PATTERN = Pattern.compile("^\\s*(?:\\(\\s*b\\s*\\)?|b\\))", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUB_B_AFTER_OR_PATTERN = Pattern.compile("^\\s*\\([^)]{1,3}\\)?\\s*$");
    private static final Pattern OR_PATTERN = Pattern.compile("^\\s*(?:OR|Or|or)\\s*$");
    private static final Pattern FOOTER_DIGIT_PATTERN = Pattern.compile("^\\s*\\d{1,6}(?:\\s+\\d{1,6})?\\s*$");

    public static class CropBox {
        public String file;
        public int page; // 1-based page number
        public int x;
        public int y;
        public int w;
        public int h;

        public CropBox() {}

        public CropBox(String file, int page, int x, int y, int w, int h) {
            this.file = file;
            this.page = page;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
    }

    public static class CroppedQuestion {
        public String questionNumber;
        public Integer ocrDigit;
        public String part;
        public String subChoice; // "a", "b", or null
        public Integer marks;    // Parsed from PART heading, or null if unknown
        public List<CropBox> crops = new ArrayList<>();
        public boolean needsReview;
        public List<String> reviewReasons = new ArrayList<>();
    }

    public static class CropResult {
        public List<CroppedQuestion> questions = new ArrayList<>();
        public String headerText = "";
        public int pageCount;
        public boolean needsReview;
        public List<String> reviewReasons = new ArrayList<>();
    }

    private enum AnchorType {
        PART_HEADING,
        MAIN_NUMBER,
        SUB_B,
        OR_DIVIDER,
        FOOTER
    }

    private static class Anchor {
        AnchorType type;
        int pageIndex; // 0-based
        int topY;
        int bottomY;
        int leftX;
        int rightX;
        String text;
        String partLetter;
        Integer marksPerQ;
        Integer expectedCount;
        Integer digit;
        boolean hasInlineA;
    }

    /**
     * Creates a Tess4J instance configured with PSM 4 (single column of text of variable sizes)
     * for text-line anchor extraction.
     */
    public Tesseract createLineTesseract(String tessdataPath) {
        Tesseract tesseract = new Tesseract();
        tesseract.setDatapath(tessdataPath);
        tesseract.setLanguage("eng");
        tesseract.setPageSegMode(4); // Single column of text of variable sizes
        return tesseract;
    }

    /**
     * Runs line-level anchor detection across all cleaned grayscale pages,
     * slices crop boxes cleanly from whitespace gaps above anchors,
     * handles multi-page continuations, validates numbering, and flags review reasons.
     */
    public CropResult detectAndCrop(List<BufferedImage> pages, String tessdataPath) {
        CropResult result = new CropResult();
        result.pageCount = pages.size();
        if (pages.isEmpty()) {
            result.needsReview = true;
            result.reviewReasons.add("No pages found in document.");
            return result;
        }

        Tesseract tesseract = createLineTesseract(tessdataPath);
        List<List<Anchor>> pageAnchors = new ArrayList<>();
        StringBuilder headerBuilder = new StringBuilder();

        boolean foundPartA = false;
        String currentPart = null;
        Integer currentMarks = null;
        Integer currentExpectedCount = null;

        // 1. Extract text-line anchors on each page
        for (int p = 0; p < pages.size(); p++) {
            BufferedImage pageImg = pages.get(p);
            int w = pageImg.getWidth();
            int h = pageImg.getHeight();
            int[] rowInk = computeRowInkCounts(pageImg);

            List<Word> lines = new ArrayList<>();
            try {
                List<Word> rawLines = tesseract.getWords(pageImg, ITessAPI.TessPageIteratorLevel.RIL_TEXTLINE);
                if (rawLines != null) {
                    lines.addAll(rawLines);
                }
            } catch (Exception e) {
                logger.warn("Tess4J getWords failed on page {}: {}", p + 1, e.getMessage());
                result.needsReview = true;
                result.reviewReasons.add("OCR line detection failed on page " + (p + 1) + ": " + e.getMessage());
            }

            lines.sort(Comparator.comparingInt(l -> l.getBoundingBox().y));

            List<Anchor> anchors = new ArrayList<>();
            boolean seenContentOnPage1 = false;

            for (Word line : lines) {
                String txt = line.getText() == null ? "" : line.getText().trim();
                if (txt.isEmpty()) continue;
                Rectangle box = line.getBoundingBox();
                if (logger.isDebugEnabled() || Boolean.getBoolean("cropper.debug")) {
                    System.out.printf("  [P%d x=%d y=%d w=%d h=%d] %s%n", p + 1, box.x, box.y, box.width, box.height, txt);
                }

                // Check footer (bottom 12% of page)
                if (box.y > h * 0.88 && FOOTER_DIGIT_PATTERN.matcher(txt).matches()) {
                    Anchor a = makeAnchor(AnchorType.FOOTER, p, box, txt);
                    anchors.add(a);
                    continue;
                }

                // Check PART A / B / C heading
                Matcher partM = PART_HEADING_PATTERN.matcher(txt);
                if (partM.find()) {
                    Anchor a = makeAnchor(AnchorType.PART_HEADING, p, box, txt);
                    a.partLetter = partM.group(1).toUpperCase();
                    if ("A".equals(a.partLetter)) {
                        foundPartA = true;
                        seenContentOnPage1 = true;
                    }
                    if (partM.group(3) != null) {
                        a.expectedCount = safeParseInt(partM.group(2));
                        a.marksPerQ = safeParseInt(partM.group(3));
                    } else {
                        Matcher mm = PART_MARKS_ONLY_PATTERN.matcher(txt);
                        if (mm.find()) {
                            a.expectedCount = safeParseInt(mm.group(1));
                            a.marksPerQ = safeParseInt(mm.group(2));
                        }
                    }
                    anchors.add(a);
                    continue;
                }

                // Collect header OCR from page 1 before PART A
                if (p == 0 && !seenContentOnPage1 && !foundPartA) {
                    headerBuilder.append(txt).append("\n");
                }

                // Check centred "Or"
                if (OR_PATTERN.matcher(txt).matches()) {
                    double cx = box.x + box.width / 2.0;
                    if (cx > w * 0.30 && cx < w * 0.70) {
                        anchors.add(makeAnchor(AnchorType.OR_DIVIDER, p, box, txt));
                        continue;
                    }
                }

                // Check main question number in left margin (x < 0.17 * width)
                if (box.x < w * MAIN_NUM_MAX_X_RATIO) {
                    Matcher numM = MAIN_NUMBER_PATTERN.matcher(txt);
                    if (numM.matches()) {
                        int d = safeParseInt(numM.group(1));
                        if (d >= 1 && d <= 25) {
                            Anchor a = makeAnchor(AnchorType.MAIN_NUMBER, p, box, txt);
                            a.digit = d;
                            String rest = numM.group(2) != null ? numM.group(2) : "";
                            a.hasInlineA = SUB_A_INLINE_PATTERN.matcher(rest).find();
                            anchors.add(a);
                            seenContentOnPage1 = true;
                            continue;
                        }
                    }
                }

                // Check "(b)" sub-choice in left margin (x < 0.21 * width)
                if (box.x < w * SUB_B_MAX_X_RATIO) {
                    boolean matchesB = SUB_B_PATTERN.matcher(txt).find();
                    // Fallback: right after a centred "Or", Tesseract sometimes misreads "(b)" as "(®)", "(6)", "(D)", etc.
                    if (!matchesB && SUB_B_AFTER_OR_PATTERN.matcher(txt).matches()) {
                        boolean hasRecentOr = anchors.stream().anyMatch(
                                a -> a.type == AnchorType.OR_DIVIDER && box.y > a.topY && (box.y - a.bottomY) < 120
                        );
                        if (hasRecentOr) {
                            matchesB = true;
                        }
                    }
                    if (matchesB) {
                        anchors.add(makeAnchor(AnchorType.SUB_B, p, box, txt));
                        continue;
                    }
                }
            }

            // Detect horizontal footer rule line near bottom if no digit footer found above it
            int footerRuleY = detectBottomRuleY(pageImg, rowInk, w, h);
            if (footerRuleY > 0) {
                boolean hasEarlierFooter = anchors.stream().anyMatch(a -> a.type == AnchorType.FOOTER && a.topY <= footerRuleY);
                if (!hasEarlierFooter) {
                    logger.debug("P{} detected footer rule at y={}", p + 1, footerRuleY);
                    Rectangle r = new Rectangle(0, footerRuleY, w, 4);
                    anchors.add(makeAnchor(AnchorType.FOOTER, p, r, "[FOOTER_RULE]"));
                }
            }

            anchors.sort(Comparator.comparingInt(a -> a.topY));
            pageAnchors.add(anchors);
        }

        result.headerText = headerBuilder.toString().trim();

        if (!foundPartA) {
            result.needsReview = true;
            result.reviewReasons.add("PART A heading was not found.");
        }

        // 2. Build question crops across pages
        int lastMainNum = 0;
        CroppedQuestion lastQuestion = null;

        for (int p = 0; p < pages.size(); p++) {
            BufferedImage pageImg = pages.get(p);
            int w = pageImg.getWidth();
            int h = pageImg.getHeight();
            int[] rowInk = computeRowInkCounts(pageImg);
            List<Anchor> anchors = pageAnchors.get(p);

            // Determine footer boundary on this page
            int footerY = h;
            for (Anchor a : anchors) {
                if (a.type == AnchorType.FOOTER && a.topY < footerY) {
                    footerY = findGapAbove(rowInk, a.topY, Math.max(0, a.topY - 40));
                }
            }

            // Filter out footer anchors for question slicing
            List<Anchor> contentAnchors = new ArrayList<>();
            for (Anchor a : anchors) {
                if (a.type != AnchorType.FOOTER && a.topY < footerY) {
                    contentAnchors.add(a);
                }
            }

            // Check multi-page continuation BEFORE first anchor on page p > 0
            if (p > 0 && lastQuestion != null) {
                int contEndY = contentAnchors.isEmpty()
                        ? footerY
                        : findGapAbove(rowInk, contentAnchors.get(0).topY, 0);
                int topStart = Math.max(0, findFirstInkRow(rowInk, 0, contEndY));
                if (topStart < contEndY && hasSubstantialInk(pageImg, 0, topStart, w, contEndY - topStart, 120)) {
                    CropBox contBox = buildTrimmedCropBox(pageImg, p + 1, topStart, contEndY);
                    if (contBox != null) {
                        lastQuestion.crops.add(contBox);
                        logger.info("Attached continuation crop on page {} to question {}", p + 1, lastQuestion.questionNumber);
                    }
                }
            }

            // Slice each question anchor on this page
            for (int i = 0; i < contentAnchors.size(); i++) {
                Anchor a = contentAnchors.get(i);

                if (a.type == AnchorType.PART_HEADING) {
                    currentPart = a.partLetter;
                    currentMarks = a.marksPerQ;
                    currentExpectedCount = a.expectedCount;
                    continue;
                }

                if (a.type == AnchorType.OR_DIVIDER) {
                    continue;
                }

                // Compute start row (whitespace gap just above this anchor)
                int prevBottom = (i > 0) ? contentAnchors.get(i - 1).bottomY : 0;
                int startY = findGapAbove(rowInk, a.topY, prevBottom);

                // Compute end row (whitespace gap just above the next anchor — including OR_DIVIDER / PART_HEADING / FOOTER)
                int endY = footerY;
                if (i + 1 < contentAnchors.size()) {
                    Anchor next = contentAnchors.get(i + 1);
                    endY = findGapAbove(rowInk, next.topY, a.bottomY);
                }

                // Guard against inverted bounds
                if (endY <= startY) {
                    endY = Math.min(footerY, a.bottomY + 12);
                }

                CropBox crop = buildTrimmedCropBox(pageImg, p + 1, startY, endY);

                CroppedQuestion q = new CroppedQuestion();
                q.part = currentPart != null ? currentPart : "A";
                q.marks = currentMarks;

                if (a.type == AnchorType.MAIN_NUMBER) {
                    lastMainNum = a.digit != null ? a.digit : (lastMainNum + 1);
                    q.ocrDigit = a.digit;
                    if (!"A".equalsIgnoreCase(q.part) || a.hasInlineA) {
                        q.subChoice = "a";
                        q.questionNumber = lastMainNum + "(a)";
                    } else {
                        q.subChoice = null;
                        q.questionNumber = String.valueOf(lastMainNum);
                    }
                } else if (a.type == AnchorType.SUB_B) {
                    q.subChoice = "b";
                    q.ocrDigit = null;
                    q.questionNumber = (lastMainNum > 0 ? lastMainNum : 1) + "(b)";
                }

                if (crop != null) {
                    q.crops.add(crop);
                    validateCropSize(q, crop, pageImg, h);
                } else {
                    q.needsReview = true;
                    q.reviewReasons.add("Empty crop detected for question " + q.questionNumber);
                }

                result.questions.add(q);
                lastQuestion = q;
            }
        }

        // 3. Validate numbering sequence & structural completeness
        validateNumberingAndStructure(result);

        // Roll up per-question review flags to exam level
        for (CroppedQuestion q : result.questions) {
            if (q.needsReview) {
                result.needsReview = true;
                for (String r : q.reviewReasons) {
                    String msg = "Q" + q.questionNumber + ": " + r;
                    if (!result.reviewReasons.contains(msg)) {
                        result.reviewReasons.add(msg);
                    }
                }
            }
        }

        return result;
    }

    /**
     * Validates sequential numbering vs OCR digits, Part A count == 10, and that every (a) has a (b).
     * A single isolated digit misread is auto-corrected silently.
     * Later digits showing a skipped/extra anchor set needsReview without silently renumbering.
     */
    private void validateNumberingAndStructure(CropResult result) {
        List<CroppedQuestion> partA = new ArrayList<>();
        List<Integer> mainSeqIndices = new ArrayList<>();
        List<Integer> mainOcrDigits = new ArrayList<>();

        for (int i = 0; i < result.questions.size(); i++) {
            CroppedQuestion q = result.questions.get(i);
            if ("A".equalsIgnoreCase(q.part)) {
                partA.add(q);
            }
            if (q.ocrDigit != null) {
                mainSeqIndices.add(i);
                mainOcrDigits.add(q.ocrDigit);
            }
        }

        if (partA.size() != 10) {
            result.needsReview = true;
            result.reviewReasons.add("Part A has " + partA.size() + " questions (expected 10).");
        }

        // Check main question numbering sequence (1, 2, 3, ...)
        int expected = 1;
        for (int k = 0; k < mainSeqIndices.size(); k++) {
            int qIdx = mainSeqIndices.get(k);
            int ocrDigit = mainOcrDigits.get(k);
            CroppedQuestion q = result.questions.get(qIdx);

            if (ocrDigit != expected) {
                // Check if this is a single isolated misread (next anchor matches expected + 1)
                boolean nextMatchesSeq = (k + 1 < mainOcrDigits.size()) && (mainOcrDigits.get(k + 1) == expected + 1);
                boolean isLastAndSmall = (k + 1 == mainOcrDigits.size());
                if (nextMatchesSeq || isLastAndSmall) {
                    // Single misread: auto-correct by sequence
                    String corrected = q.subChoice != null ? (expected + "(" + q.subChoice + ")") : String.valueOf(expected);
                    logger.info("Auto-corrected single OCR digit misread: {} -> {}", ocrDigit, corrected);
                    q.questionNumber = corrected;
                    // Also fix immediately following (b) if any
                    if (qIdx + 1 < result.questions.size() && "b".equals(result.questions.get(qIdx + 1).subChoice)) {
                        result.questions.get(qIdx + 1).questionNumber = expected + "(b)";
                    }
                    expected++;
                } else {
                    // Later digits shifted => skipped or extra anchor; do NOT silently renumber
                    q.needsReview = true;
                    q.reviewReasons.add("Numbering mismatch: OCR read " + ocrDigit + " but expected " + expected
                            + " (possible skipped or extra anchor).");
                    // Continue tracking from OCR digit to avoid cascading false positives
                    expected = ocrDigit + 1;
                }
            } else {
                q.questionNumber = q.subChoice != null ? (expected + "(" + q.subChoice + ")") : String.valueOf(expected);
                if (qIdx + 1 < result.questions.size() && "b".equals(result.questions.get(qIdx + 1).subChoice)) {
                    result.questions.get(qIdx + 1).questionNumber = expected + "(b)";
                }
                expected++;
            }
        }

        // Check every (a) has a matching (b)
        for (int i = 0; i < result.questions.size(); i++) {
            CroppedQuestion q = result.questions.get(i);
            if ("a".equals(q.subChoice)) {
                boolean hasB = (i + 1 < result.questions.size()) && "b".equals(result.questions.get(i + 1).subChoice)
                        && q.part.equals(result.questions.get(i + 1).part);
                if (!hasB) {
                    q.needsReview = true;
                    q.reviewReasons.add("Question " + q.questionNumber + " has no matching (b) sub-choice.");
                }
            }
        }
    }

    private void validateCropSize(CroppedQuestion q, CropBox crop, BufferedImage pageImg, int pageHeight) {
        if (crop.h < MIN_CROP_HEIGHT_PX) {
            q.needsReview = true;
            q.reviewReasons.add("Crop height unusually small (" + crop.h + "px).");
        }
        if (crop.h > pageHeight * MAX_CROP_HEIGHT_RATIO) {
            q.needsReview = true;
            q.reviewReasons.add("Crop height unusually large (" + crop.h + "px).");
        }
        if (!hasSubstantialInk(pageImg, crop.x, crop.y, crop.w, crop.h, MIN_CROP_INK_PIXELS)) {
            q.needsReview = true;
            q.reviewReasons.add("Crop contains very little ink.");
        }
    }

    private CropBox buildTrimmedCropBox(BufferedImage pageImg, int oneBasedPage, int rawStartY, int rawEndY) {
        int imgW = pageImg.getWidth();
        int imgH = pageImg.getHeight();
        int y1 = Math.max(0, Math.min(imgH - 1, rawStartY));
        int y2 = Math.max(y1 + 1, Math.min(imgH, rawEndY));
        // Ignore outermost 1.5% left/right scanner edge strips to avoid vertical scan lines
        int xMargin = (int) (imgW * 0.015);
        int xMinScan = xMargin;
        int xMaxScan = imgW - xMargin;

        int minX = imgW, maxX = -1, minY = y2, maxY = -1;
        for (int y = y1; y < y2; y++) {
            for (int x = xMinScan; x < xMaxScan; x++) {
                int gray = pageImg.getRaster().getSample(x, y, 0);
                if (gray < INK_THRESHOLD) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }

        if (maxX < minX || maxY < minY) {
            return null;
        }

        int cx = Math.max(0, minX - CROP_PAD_X);
        int cy = Math.max(0, minY - CROP_PAD_Y);
        int cw = Math.min(imgW - cx, (maxX - minX + 1) + CROP_PAD_X * 2);
        int ch = Math.min(imgH - cy, (maxY - minY + 1) + CROP_PAD_Y * 2);

        return new CropBox(null, oneBasedPage, cx, cy, cw, ch);
    }

    /**
     * Scans upward from anchorTopY toward lowerBoundY to find the whitespace gap row
     * (lowest-ink row just above the anchor).
     */
    private int findGapAbove(int[] rowInk, int anchorTopY, int lowerBoundY) {
        int start = Math.max(0, Math.min(rowInk.length - 1, anchorTopY - 1));
        int limit = Math.max(0, Math.min(start, lowerBoundY));
        int bestY = start;
        int minInk = Integer.MAX_VALUE;

        for (int y = start; y >= limit; y--) {
            if (rowInk[y] <= MAX_DARK_PIXELS_BLANK_ROW) {
                return y;
            }
            if (rowInk[y] < minInk) {
                minInk = rowInk[y];
                bestY = y;
            }
        }
        return bestY;
    }

    private int findFirstInkRow(int[] rowInk, int fromY, int toY) {
        int end = Math.min(rowInk.length, toY);
        for (int y = Math.max(0, fromY); y < end; y++) {
            if (rowInk[y] > MAX_DARK_PIXELS_BLANK_ROW) {
                return y;
            }
        }
        return toY;
    }

    /**
     * Detects a wide continuous horizontal separator rule in the bottom 45% of the page
     * (e.g., end-of-paper line above footer) — ignores normal text lines by requiring
     * a single contiguous dark run spanning at least 22% of the page width with almost
     * no dark ink anywhere else on that row, and white space immediately above & below.
     */
    private int detectBottomRuleY(BufferedImage gray, int[] rowInk, int pageW, int pageH) {
        int start = (int) (pageH * 0.40);
        int end = (int) (pageH * 0.90);
        int minRun = (int) (pageW * 0.22);
        for (int y = start; y < end; y++) {
            if (rowInk[y] < minRun) continue;
            // Must have a contiguous horizontal black segment
            int run = 0, maxRun = 0;
            for (int x = 0; x < pageW; x++) {
                if (gray.getRaster().getSample(x, y, 0) < INK_THRESHOLD) {
                    run++;
                    if (run > maxRun) maxRun = run;
                } else {
                    run = 0;
                }
            }
            if (maxRun >= minRun) {
                // Verify it's an isolated rule (not a table border): check white space 12-25px above AND below
                boolean clearAbove = isBlankBand(rowInk, Math.max(0, y - 28), Math.max(0, y - 8));
                boolean clearBelow = isBlankBand(rowInk, Math.min(pageH, y + 8), Math.min(pageH, y + 28));
                if (clearAbove && clearBelow) {
                    return y;
                }
            }
        }
        return -1;
    }

    private boolean isBlankBand(int[] rowInk, int fromY, int toY) {
        for (int y = fromY; y < toY; y++) {
            if (rowInk[y] > 12) return false;
        }
        return true;
    }

    private int[] computeRowInkCounts(BufferedImage gray) {
        int w = gray.getWidth();
        int h = gray.getHeight();
        int[] counts = new int[h];
        for (int y = 0; y < h; y++) {
            int c = 0;
            for (int x = 0; x < w; x++) {
                if (gray.getRaster().getSample(x, y, 0) < INK_THRESHOLD) {
                    c++;
                }
            }
            counts[y] = c;
        }
        return counts;
    }

    private boolean hasSubstantialInk(BufferedImage gray, int x, int y, int w, int h, int minPixels) {
        int x1 = Math.max(0, x);
        int y1 = Math.max(0, y);
        int x2 = Math.min(gray.getWidth(), x + w);
        int y2 = Math.min(gray.getHeight(), y + h);
        int count = 0;
        for (int py = y1; py < y2; py++) {
            for (int px = x1; px < x2; px++) {
                if (gray.getRaster().getSample(px, py, 0) < INK_THRESHOLD) {
                    count++;
                    if (count >= minPixels) return true;
                }
            }
        }
        return false;
    }

    /**
     * Crops a subimage from a cleaned page safely clamped to image bounds.
     */
    public BufferedImage cropImage(BufferedImage pageImg, CropBox box) {
        int x = Math.max(0, Math.min(pageImg.getWidth() - 1, box.x));
        int y = Math.max(0, Math.min(pageImg.getHeight() - 1, box.y));
        int w = Math.max(1, Math.min(pageImg.getWidth() - x, box.w));
        int h = Math.max(1, Math.min(pageImg.getHeight() - y, box.h));
        return pageImg.getSubimage(x, y, w, h);
    }

    private Anchor makeAnchor(AnchorType type, int pageIndex, Rectangle box, String text) {
        Anchor a = new Anchor();
        a.type = type;
        a.pageIndex = pageIndex;
        a.topY = box.y;
        a.bottomY = box.y + box.height;
        a.leftX = box.x;
        a.rightX = box.x + box.width;
        a.text = text;
        return a;
    }

    private Integer safeParseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    public Path resolveCropPath(Path examDir, String fileName) {
        Path normalized = examDir.resolve(fileName).normalize();
        if (!normalized.startsWith(examDir.normalize())) {
            throw new SecurityException("Invalid file path traversal attempt: " + fileName);
        }
        return normalized;
    }
}
