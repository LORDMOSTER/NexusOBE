package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.HistoricalQuestion.MarksSource;
import com.nandhatech.nexusobe.service.PaperStructureParser.PaperStructure;
import com.nandhatech.nexusobe.service.PaperStructureParser.SectionSpec;
import net.sourceforge.tess4j.ITessAPI;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.Word;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.*;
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
    private static final double MAX_CROP_HEIGHT_RATIO_EG = 0.94;
    private static final int MIN_CROP_INK_PIXELS = 40;
    private static final int CROP_PAD_Y = 8;
    private static final int CROP_PAD_X = 16;

    private static final double MAIN_NUM_MAX_X_RATIO = 0.17;
    private static final double SUB_B_MAX_X_RATIO = 0.35;
    private static final double OR_FALLBACK_MAX_X_RATIO = 0.45;
    private static final double RECOVERY_NUM_MAX_X_RATIO = 0.25;

    private static final Pattern PART_HEADING_PATTERN = Pattern.compile(
            "\\bPART\\s*[-:]?\\s*([ABC])\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern MAIN_NUMBER_PATTERN = Pattern.compile("^\\s*(\\d{1,2})\\s*[.)]\\s*(.*)$");
    private static final Pattern SUB_A_INLINE_PATTERN = Pattern.compile("^\\s*(?:\\(\\s*a\\s*\\)|\\[\\s*a\\s*\\]|a\\s*[.)])", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUB_B_PATTERN = Pattern.compile("^\\s*(?:\\(\\s*b\\s*\\)|\\[\\s*b\\s*\\]|b\\s*[.)])", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUB_B_AFTER_OR_PATTERN = Pattern.compile("^\\s*(?:\\(\\s*[bBh6D)\\]]?\\s*\\)?|\\[[^\\]]{1,3}\\]|[bB6h]\\s*[.)])(?:\\s|$).*$");
    private static final Pattern OR_PATTERN = Pattern.compile("^\\s*(?:\\(?\\s*(?:OR|Or|or)\\s*\\)?|[-—–]+\\s*(?:OR|Or|or)\\s*[-—–]+)\\s*$");
    private static final Pattern FOOTER_DIGIT_PATTERN = Pattern.compile("^\\s*\\d{1,6}(?:\\s+\\d{1,6})?\\s*$");

    private final PaperStructureParser paperStructureParser;

    @Autowired
    public QuestionCropperService(PaperStructureParser paperStructureParser) {
        this.paperStructureParser = paperStructureParser != null ? paperStructureParser : new PaperStructureParser();
    }

    public QuestionCropperService() {
        this(new PaperStructureParser());
    }

    public static class LineToken {
        public String text;
        public Rectangle box;

        public LineToken() {}

        public LineToken(String text, Rectangle box) {
            this.text = text;
            this.box = box;
        }
    }

    @FunctionalInterface
    public interface RecoveryOcrRunner {
        /**
         * Re-OCRs a cropped gap region with PSM 6 and returns text-line tokens
         * in coordinates relative to the cropped region image.
         */
        List<LineToken> ocrGapRegion(BufferedImage regionImg);
    }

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
        public Integer groupNumber;
        public String part;
        public String subChoice; // "a", "b", or null
        public Integer marks;    // Resolved from heading or global total line, null for inline/missing lookup
        public MarksSource marksSource = MarksSource.MISSING;
        public List<CropBox> crops = new ArrayList<>();
        public List<CropBox> groupCrops = new ArrayList<>();
        public boolean needsReview;
        public List<String> reviewReasonCodes = new ArrayList<>();
        public List<String> reviewReasons = new ArrayList<>();
    }

    public static class CropResult {
        public List<CroppedQuestion> questions = new ArrayList<>();
        public PaperStructure structure = new PaperStructure();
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
        String sectionName;
        Integer digit;
        boolean hasChoiceA;
        boolean matchesAlternativeB;
        boolean extraSequenceBreak;
        boolean recoveredFromGap;
    }

    /**
     * Thread-safe factory: creates a dedicated Tess4J PSM 4 instance for page-level line boxes.
     */
    public Tesseract createLineTesseract(String tessdataPath) {
        Tesseract tesseract = new Tesseract();
        tesseract.setDatapath(tessdataPath);
        tesseract.setLanguage("eng");
        tesseract.setPageSegMode(4);
        return tesseract;
    }

    /**
     * Thread-safe factory: creates a dedicated Tess4J PSM 6 instance for gap-region recovery OCR.
     */
    public Tesseract createRecoveryTesseract(String tessdataPath) {
        Tesseract tesseract = new Tesseract();
        tesseract.setDatapath(tessdataPath);
        tesseract.setLanguage("eng");
        tesseract.setPageSegMode(6);
        return tesseract;
    }

    /**
     * Thread-safe helper: runs PSM 4 text-line OCR on a single page using a fresh Tesseract instance.
     */
    public List<LineToken> extractLinesOnPage(BufferedImage pageImg, String tessdataPath) {
        List<LineToken> tokens = new ArrayList<>();
        Tesseract lineTesseract = createLineTesseract(tessdataPath);
        try {
            List<Word> rawLines = lineTesseract.getWords(pageImg, ITessAPI.TessPageIteratorLevel.RIL_TEXTLINE);
            if (rawLines != null) {
                for (Word wLine : rawLines) {
                    String txt = wLine.getText() == null ? "" : wLine.getText().trim();
                    if (!txt.isEmpty()) {
                        tokens.add(new LineToken(txt, new Rectangle(wLine.getBoundingBox())));
                    }
                }
            }
        } catch (Exception e) {
            logger.warn("Tess4J line scan failed on page: {}", e.getMessage());
        }
        tokens.sort(Comparator.comparingInt(t -> t.box.y));
        return tokens;
    }

    /**
     * Thread-safe helper: creates a RecoveryOcrRunner backed by fresh PSM-6 Tesseract instances.
     */
    public RecoveryOcrRunner buildRecoveryRunner(String tessdataPath) {
        return regionImg -> {
            List<LineToken> out = new ArrayList<>();
            try {
                Tesseract gapTesseract = createRecoveryTesseract(tessdataPath);
                List<Word> words = gapTesseract.getWords(regionImg, ITessAPI.TessPageIteratorLevel.RIL_TEXTLINE);
                if (words != null) {
                    for (Word w : words) {
                        String t = w.getText() == null ? "" : w.getText().trim();
                        if (!t.isEmpty()) {
                            out.add(new LineToken(t, new Rectangle(w.getBoundingBox())));
                        }
                    }
                }
            } catch (Exception e) {
                logger.warn("Recovery PSM 6 OCR failed: {}", e.getMessage());
            }
            return out;
        };
    }

    /**
     * Runs line-level OCR + structure parsing + anchor detection + gap recovery + cropping.
     */
    public CropResult detectAndCrop(List<BufferedImage> pages, String tessdataPath) {
        CropResult result = new CropResult();
        result.pageCount = pages != null ? pages.size() : 0;
        if (pages == null || pages.isEmpty()) {
            result.needsReview = true;
            result.reviewReasons.add("No pages found in document.");
            return result;
        }

        List<List<LineToken>> pagesLines = new ArrayList<>(pages.size());
        for (BufferedImage pageImg : pages) {
            pagesLines.add(extractLinesOnPage(pageImg, tessdataPath));
        }

        return detectAndCropFromLines(pages, pagesLines, buildRecoveryRunner(tessdataPath), null);
    }

    /**
     * Core structure-driven cropper using auto-detected structure.
     */
    public CropResult detectAndCropFromLines(List<BufferedImage> pages,
                                             List<List<LineToken>> pagesLines,
                                             RecoveryOcrRunner recoveryRunner) {
        return detectAndCropFromLines(pages, pagesLines, recoveryRunner, null);
    }

    /**
     * Structure-driven cropper accepting an optional authoritative confirmed PaperStructure.
     * When authoritativeStructure is supplied, its sections, expectedCounts, marksEach, and hasAlternatives
     * override auto-detected heading guesses.
     */
    public CropResult detectAndCropFromLines(List<BufferedImage> pages,
                                             List<List<LineToken>> pagesLines,
                                             RecoveryOcrRunner recoveryRunner,
                                             PaperStructure authoritativeStructure) {
        CropResult result = new CropResult();
        result.pageCount = pages != null ? pages.size() : 0;
        if (pages == null || pages.isEmpty()) {
            result.needsReview = true;
            result.reviewReasons.add("No pages found in document.");
            return result;
        }

        // 1. Parse paper structure directly from OCR lines unless authoritative structure was confirmed by admin
        PaperStructure structure;
        if (authoritativeStructure != null && !authoritativeStructure.sections.isEmpty()) {
            structure = authoritativeStructure;
        } else {
            List<List<String>> textLinesPerPage = new ArrayList<>();
            for (int p = 0; p < pages.size(); p++) {
                List<LineToken> toks = (pagesLines != null && p < pagesLines.size()) ? pagesLines.get(p) : Collections.emptyList();
                List<String> strList = new ArrayList<>(toks.size());
                for (LineToken lt : toks) {
                    if (lt.text != null && !lt.text.isBlank()) strList.add(lt.text);
                }
                textLinesPerPage.add(strList);
            }
            structure = paperStructureParser.parse(textLinesPerPage);
        }
        result.structure = structure;

        boolean isImplicitMainOnly = structure.sections.size() == 1
                && "MAIN".equalsIgnoreCase(structure.sections.get(0).name);
        String defaultInitialSection = isImplicitMainOnly ? "MAIN" : "A";

        // 2. Scan anchors across pages with strict "(b)" after "(a) + Or" rule
        List<List<Anchor>> pageAnchors = new ArrayList<>();
        StringBuilder headerBuilder = new StringBuilder();

        String activeSection = defaultInitialSection;
        boolean seenSectionContentOnPage1 = false;
        Anchor activeMainAnchor = null;
        Anchor pendingOrAnchor = null;

        for (int p = 0; p < pages.size(); p++) {
            BufferedImage pageImg = pages.get(p);
            int w = pageImg.getWidth();
            int h = pageImg.getHeight();
            int[] rowInk = computeRowInkCounts(pageImg);
            List<LineToken> lines = (pagesLines != null && p < pagesLines.size()) ? pagesLines.get(p) : Collections.emptyList();

            List<Anchor> anchors = new ArrayList<>();

            for (LineToken line : lines) {
                String txt = line.text == null ? "" : line.text.trim();
                if (txt.isEmpty()) continue;
                Rectangle box = line.box;

                // Footer digit check (bottom 12% of page)
                if (box.y > h * 0.88 && FOOTER_DIGIT_PATTERN.matcher(txt).matches()) {
                    anchors.add(makeAnchor(AnchorType.FOOTER, p, box, txt, activeSection));
                    continue;
                }

                // Explicit PART A / B / C heading
                Matcher partM = PART_HEADING_PATTERN.matcher(txt);
                if (partM.find()) {
                    activeSection = partM.group(1).toUpperCase(Locale.ROOT);
                    seenSectionContentOnPage1 = true;
                    activeMainAnchor = null;
                    pendingOrAnchor = null;
                    anchors.add(makeAnchor(AnchorType.PART_HEADING, p, box, txt, activeSection));
                    continue;
                }

                // Header capture on page 1 before first PART heading or first main question
                if (p == 0 && !seenSectionContentOnPage1) {
                    headerBuilder.append(txt).append("\n");
                }

                // Standalone centred "Or" / "OR" divider in vertical gap
                if (OR_PATTERN.matcher(txt).matches()) {
                    double cx = box.x + box.width / 2.0;
                    if (cx > w * 0.25 && cx < w * 0.75) {
                        Anchor orAnchor = makeAnchor(AnchorType.OR_DIVIDER, p, box, txt, activeSection);
                        anchors.add(orAnchor);
                        pendingOrAnchor = orAnchor;
                        continue;
                    }
                }

                // Main question number in left margin (x < 0.17 * width)
                if (box.x < w * MAIN_NUM_MAX_X_RATIO) {
                    Matcher numM = MAIN_NUMBER_PATTERN.matcher(txt);
                    if (numM.matches()) {
                        Integer d = safeParseInt(numM.group(1));
                        if (d != null && d >= 1 && d <= 30) {
                            Anchor mainAnchor = makeAnchor(AnchorType.MAIN_NUMBER, p, box, txt, activeSection);
                            mainAnchor.digit = d;
                            String rest = numM.group(2) != null ? numM.group(2) : "";
                            mainAnchor.hasChoiceA = SUB_A_INLINE_PATTERN.matcher(rest).find();
                            anchors.add(mainAnchor);
                            seenSectionContentOnPage1 = true;
                            activeMainAnchor = mainAnchor;
                            pendingOrAnchor = null;
                            continue;
                        }
                    }
                }

                // Track "(a)" sub-item when it starts on a subsequent line inside the active question before OR
                if (activeMainAnchor != null && pendingOrAnchor == null && box.x < w * SUB_B_MAX_X_RATIO) {
                    if (SUB_A_INLINE_PATTERN.matcher(txt).find()) {
                        activeMainAnchor.hasChoiceA = true;
                        continue;
                    }
                }

                // "(b)" starts an alternative ONLY IF:
                // (i) section allows alternatives AND
                // (ii) standalone "Or"/"OR" line sits directly above it AND
                // (iii) either preceding main had "(a)" or active section is Part B/C (with OR divider present)
                SectionSpec activeSpec = structure.findSection(activeSection);
                boolean sectionAllowsAlt = activeSpec == null || activeSpec.hasAlternatives;
                boolean hasValidPendingOr = pendingOrAnchor != null
                        && pendingOrAnchor.sectionName.equals(activeSection)
                        && (pendingOrAnchor.pageIndex == p || (pendingOrAnchor.pageIndex == p - 1 && box.y < h * 0.35));

                if (sectionAllowsAlt
                        && hasValidPendingOr
                        && activeMainAnchor != null
                        && activeMainAnchor.sectionName.equals(activeSection)) {
                    boolean isEgSection = "MAIN".equalsIgnoreCase(activeSection) && (activeSpec == null || activeSpec.hasAlternatives);
                    boolean isPartBOrC = "B".equalsIgnoreCase(activeSection) || "C".equalsIgnoreCase(activeSection) || isEgSection;
                    boolean explicitOrTolerantB = (box.x < w * SUB_B_MAX_X_RATIO)
                            && (SUB_B_PATTERN.matcher(txt).find() || SUB_B_AFTER_OR_PATTERN.matcher(txt).matches());
                    // Fallback: in Part B/C or EG MAIN right after a centered OR divider, the first body line below OR
                    // belongs to alternative (b) even if OCR missed/garbled the "(b)" marker
                    boolean fallbackFirstLineAfterOr = isPartBOrC
                            && box.x < w * OR_FALLBACK_MAX_X_RATIO
                            && !FOOTER_DIGIT_PATTERN.matcher(txt).matches();

                    boolean choiceACondition = activeMainAnchor.hasChoiceA || isPartBOrC;

                    if (choiceACondition && (explicitOrTolerantB || fallbackFirstLineAfterOr)) {
                        Anchor subB = makeAnchor(AnchorType.SUB_B, p, box, txt, activeSection);
                        subB.digit = activeMainAnchor.digit;
                        activeMainAnchor.matchesAlternativeB = true;
                        anchors.add(subB);
                        pendingOrAnchor = null;
                    }
                }
            }

            // Detect horizontal footer separator rule in bottom half
            int footerRuleY = detectBottomRuleY(pageImg, rowInk, w, h);
            if (footerRuleY > 0) {
                boolean hasEarlierFooter = anchors.stream().anyMatch(a -> a.type == AnchorType.FOOTER && a.topY <= footerRuleY);
                if (!hasEarlierFooter) {
                    Rectangle r = new Rectangle(0, footerRuleY, w, 4);
                    anchors.add(makeAnchor(AnchorType.FOOTER, p, r, "[FOOTER_RULE]", activeSection));
                }
            }

            anchors.sort(Comparator.comparingInt(a -> a.topY));
            pageAnchors.add(anchors);
        }

        result.headerText = headerBuilder.toString().trim();

        // 3. Enforce increasing sequence per section (marking sequence-breaking anchors EXTRA_ANCHOR without cutting),
        //    and run PSM-6 recovery OCR for missing numbers / count deficits.
        Map<String, List<Integer>> unresolvedGapsBySection = new LinkedHashMap<>();
        Map<Integer, String> recoveredExtraNotes = new HashMap<>(); // parentQuestionIdentity -> EXTRA_ANCHOR
        validateSequenceAndRecoverGaps(
                pages, pageAnchors, structure, recoveryRunner, unresolvedGapsBySection, recoveredExtraNotes
        );

        // Remove sequence-breaking EXTRA_ANCHORs so they are swallowed by the parent question's crop
        for (List<Anchor> anchors : pageAnchors) {
            anchors.removeIf(a -> a.extraSequenceBreak);
        }

        // Link SUB_B -> preceding MAIN_NUMBER choices after any recovery insertions
        relinkSubChoices(pageAnchors);

        // 4. Slice trimmed PNG crop boxes across pages
        boolean isEgGroupPaper = structure.sections.size() == 1
                && "MAIN".equalsIgnoreCase(structure.sections.get(0).name)
                && structure.sections.get(0).hasAlternatives
                && structure.sections.get(0).expectedCount != null
                && structure.sections.get(0).expectedCount == 5;
        String currentSection = isImplicitMainOnly ? "MAIN" : null;
        int lastMainNum = 0;
        CroppedQuestion lastQuestion = null;
        List<CropBox> activeGroupCrops = null;
        Map<String, Integer> sectionMainCounts = new LinkedHashMap<>();

        for (int p = 0; p < pages.size(); p++) {
            BufferedImage pageImg = pages.get(p);
            int w = pageImg.getWidth();
            int h = pageImg.getHeight();
            int[] rowInk = computeRowInkCounts(pageImg);
            List<Anchor> anchors = pageAnchors.get(p);

            int footerY = h;
            for (Anchor a : anchors) {
                if (a.type == AnchorType.FOOTER && a.topY < footerY) {
                    footerY = findGapAbove(rowInk, a.topY, Math.max(0, a.topY - 40));
                }
            }

            List<Anchor> contentAnchors = new ArrayList<>();
            for (Anchor a : anchors) {
                if (a.type != AnchorType.FOOTER && a.topY < footerY) {
                    contentAnchors.add(a);
                }
            }

            // Multi-page continuation before first anchor on page p > 0
            if (p > 0 && lastQuestion != null) {
                int contEndY = contentAnchors.isEmpty()
                        ? footerY
                        : findGapAbove(rowInk, contentAnchors.get(0).topY, 0);
                int topStart = Math.max(0, findFirstInkRow(rowInk, 0, contEndY));
                if (topStart < contEndY && hasSubstantialInk(pageImg, 0, topStart, w, contEndY - topStart, 120)) {
                    CropBox contBox = buildTrimmedCropBox(pageImg, p + 1, topStart, contEndY);
                    if (contBox != null) {
                        lastQuestion.crops.add(contBox);
                    }
                }
                // For EG groups spanning onto page p, also capture continuation up to the next MAIN_NUMBER into groupCrops
                if (activeGroupCrops != null && (contentAnchors.isEmpty() || contentAnchors.get(0).type != AnchorType.MAIN_NUMBER)) {
                    int nextMainY = footerY;
                    for (Anchor ca : contentAnchors) {
                        if (ca.type == AnchorType.MAIN_NUMBER || ca.type == AnchorType.PART_HEADING) {
                            nextMainY = findGapAbove(rowInk, ca.topY, 0);
                            break;
                        }
                    }
                    int groupContStart = Math.max(0, findFirstInkRow(rowInk, 0, nextMainY));
                    if (groupContStart < nextMainY && hasSubstantialInk(pageImg, 0, groupContStart, w, nextMainY - groupContStart, 120)) {
                        CropBox groupContBox = buildTrimmedCropBox(pageImg, p + 1, groupContStart, nextMainY);
                        if (groupContBox != null) {
                            activeGroupCrops.add(groupContBox);
                        }
                    }
                }
            }

            for (int i = 0; i < contentAnchors.size(); i++) {
                Anchor a = contentAnchors.get(i);

                if (a.type == AnchorType.PART_HEADING) {
                    currentSection = a.sectionName;
                    activeGroupCrops = null;
                    continue;
                }
                if (a.type == AnchorType.OR_DIVIDER) {
                    continue;
                }

                int prevBottom = (i > 0) ? contentAnchors.get(i - 1).bottomY : 0;
                int startY = findGapAbove(rowInk, a.topY, prevBottom);
                int endY = footerY;
                if (i + 1 < contentAnchors.size()) {
                    endY = findGapAbove(rowInk, contentAnchors.get(i + 1).topY, a.bottomY);
                }
                if (endY <= startY) {
                    endY = Math.min(footerY, a.bottomY + 12);
                }

                CropBox crop = buildTrimmedCropBox(pageImg, p + 1, startY, endY);

                CroppedQuestion q = new CroppedQuestion();
                String secName = currentSection != null ? currentSection : (a.sectionName != null ? a.sectionName : "MAIN");
                q.part = secName;

                // Resolve section-level marks precedence: HEADING -> TOTAL_LINE -> null (later INLINE/MISSING)
                SectionSpec secSpec = structure.findSection(secName);
                boolean isEgGroupSec = isEgGroupPaper || ("MAIN".equalsIgnoreCase(secName) && secSpec != null && secSpec.hasAlternatives);
                if (secSpec != null && secSpec.marksEach != null) {
                    q.marks = secSpec.marksEach;
                    q.marksSource = secSpec.marksSource != null ? secSpec.marksSource : MarksSource.HEADING;
                } else if (structure.globalTotalLine != null) {
                    q.marks = structure.globalTotalLine.marksEach;
                    q.marksSource = MarksSource.TOTAL_LINE;
                } else {
                    q.marks = null;
                    q.marksSource = MarksSource.MISSING;
                }

                if (a.type == AnchorType.MAIN_NUMBER) {
                    lastMainNum = a.digit != null ? a.digit : (lastMainNum + 1);
                    q.ocrDigit = a.digit;
                    q.groupNumber = lastMainNum;
                    int secIdx = sectionMainCounts.merge(secName, 1, Integer::sum);

                    if (isEgGroupSec) {
                        int groupEndY = footerY;
                        for (int j = i + 1; j < contentAnchors.size(); j++) {
                            Anchor nextA = contentAnchors.get(j);
                            if (nextA.type == AnchorType.MAIN_NUMBER || nextA.type == AnchorType.PART_HEADING) {
                                groupEndY = findGapAbove(rowInk, nextA.topY, a.bottomY);
                                break;
                            }
                        }
                        if (groupEndY <= startY) {
                            groupEndY = Math.min(footerY, a.bottomY + 12);
                        }
                        CropBox groupBox = buildTrimmedCropBox(pageImg, p + 1, startY, groupEndY);
                        activeGroupCrops = new ArrayList<>();
                        if (groupBox != null) {
                            activeGroupCrops.add(groupBox);
                        }
                        q.groupCrops = activeGroupCrops;
                    } else {
                        activeGroupCrops = null;
                    }

                    if (a.matchesAlternativeB) {
                        q.subChoice = "a"; // Has paired (b) alternative after Or
                        q.questionNumber = isEgGroupSec ? (lastMainNum + " (a)") : (lastMainNum + "(a)");
                    } else {
                        q.subChoice = null;
                        q.questionNumber = String.valueOf(lastMainNum);
                    }

                    // Flag surplus questions if section exceeds expectedCount
                    if (secSpec != null && secSpec.expectedCount != null && secIdx > secSpec.expectedCount) {
                        q.needsReview = true;
                        q.reviewReasonCodes.add("EXTRA_ANCHOR");
                        q.reviewReasons.add("Section " + secName + " has more questions than expected (" + secSpec.expectedCount + ").");
                    }

                    String extraNote = recoveredExtraNotes.get(System.identityHashCode(a));
                    if (extraNote != null) {
                        q.needsReview = true;
                        if (!q.reviewReasonCodes.contains("EXTRA_ANCHOR")) {
                            q.reviewReasonCodes.add("EXTRA_ANCHOR");
                        }
                        q.reviewReasons.add(extraNote);
                    }
                } else if (a.type == AnchorType.SUB_B) {
                    q.subChoice = "b";
                    q.ocrDigit = null;
                    int grp = lastMainNum > 0 ? lastMainNum : 1;
                    q.groupNumber = grp;
                    q.questionNumber = isEgGroupSec ? (grp + " (b)") : (grp + "(b)");
                    if (isEgGroupSec && activeGroupCrops != null) {
                        q.groupCrops = activeGroupCrops;
                    }
                }

                if (crop != null) {
                    q.crops.add(crop);
                    validateCropSize(q, crop, pageImg, h);
                } else {
                    q.needsReview = true;
                    q.reviewReasonCodes.add("EMPTY_CROP");
                    q.reviewReasons.add("Empty crop detected for question " + q.questionNumber);
                }

                result.questions.add(q);
                lastQuestion = q;
            }
        }

        // 5. Create placeholders for any unresolved NUMBER_GAP items so admin can draw boxes in CropReviewModal
        for (Map.Entry<String, List<Integer>> entry : unresolvedGapsBySection.entrySet()) {
            String secName = entry.getKey();
            SectionSpec secSpec = structure.findSection(secName);
            for (Integer missingNo : entry.getValue()) {
                CroppedQuestion placeholder = new CroppedQuestion();
                placeholder.part = secName;
                placeholder.questionNumber = String.valueOf(missingNo);
                placeholder.ocrDigit = missingNo;
                if (secSpec != null && secSpec.marksEach != null) {
                    placeholder.marks = secSpec.marksEach;
                    placeholder.marksSource = secSpec.marksSource != null ? secSpec.marksSource : MarksSource.HEADING;
                } else if (structure.globalTotalLine != null) {
                    placeholder.marks = structure.globalTotalLine.marksEach;
                    placeholder.marksSource = MarksSource.TOTAL_LINE;
                } else {
                    placeholder.marks = null;
                    placeholder.marksSource = MarksSource.MISSING;
                }
                placeholder.needsReview = true;
                placeholder.reviewReasonCodes.add("NUMBER_GAP");
                placeholder.reviewReasons.add("Question " + missingNo + " not found - draw a box");
                result.questions.add(placeholder);
            }
        }

        // Sort questions by section order -> numeric questionNumber -> subChoice ("a" before "b")
        result.questions.sort((a, b) -> {
            int sa = partOrderRank(a.part);
            int sb = partOrderRank(b.part);
            if (sa != sb) return Integer.compare(sa, sb);
            int na = extractLeadingNumber(a.questionNumber);
            int nb = extractLeadingNumber(b.questionNumber);
            if (na != nb) return Integer.compare(na, nb);
            String ca = a.subChoice == null ? "" : a.subChoice;
            String cb = b.subChoice == null ? "" : b.subChoice;
            return ca.compareTo(cb);
        });

        // Soft warning if parsed structure expected counts still mismatch
        for (SectionSpec sec : structure.sections) {
            if (sec.expectedCount == null) continue;
            long actualMain = result.questions.stream()
                    .filter(q -> sec.name.equalsIgnoreCase(q.part))
                    .filter(q -> !"b".equalsIgnoreCase(q.subChoice))
                    .count();
            if (actualMain != sec.expectedCount) {
                result.needsReview = true;
                result.reviewReasons.add("Section " + sec.name + " found " + actualMain + " questions (expected " + sec.expectedCount + ").");
            }
        }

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
     * Validates increasing question numbering per section, flags out-of-sequence numbers as EXTRA_ANCHOR,
     * and runs a single PSM-6 gap recovery pass (relaxed x < 0.25) for each missing question number.
     */
    private void validateSequenceAndRecoverGaps(List<BufferedImage> pages,
                                                List<List<Anchor>> pageAnchors,
                                                PaperStructure structure,
                                                RecoveryOcrRunner recoveryRunner,
                                                Map<String, List<Integer>> unresolvedGapsBySection,
                                                Map<Integer, String> extraNotesOnAnchorId) {

        // Build linear ordered list of non-footer anchors with section bounds
        List<Anchor> linear = new ArrayList<>();
        for (List<Anchor> pa : pageAnchors) {
            for (Anchor a : pa) {
                if (a.type != AnchorType.FOOTER) linear.add(a);
            }
        }

        // Collect main anchors grouped by section in encounter order
        List<String> sectionOrder = new ArrayList<>();
        Map<String, List<Anchor>> mainsBySection = new LinkedHashMap<>();
        Map<String, Anchor> headingBySection = new LinkedHashMap<>();

        for (Anchor a : linear) {
            if (!sectionOrder.contains(a.sectionName)) {
                sectionOrder.add(a.sectionName);
            }
            if (a.type == AnchorType.PART_HEADING) {
                headingBySection.putIfAbsent(a.sectionName, a);
            } else if (a.type == AnchorType.MAIN_NUMBER && a.digit != null) {
                mainsBySection.computeIfAbsent(a.sectionName, k -> new ArrayList<>()).add(a);
            }
        }
        // Include sections from PaperStructure even if zero anchors were found
        for (SectionSpec spec : structure.sections) {
            if (!sectionOrder.contains(spec.name)) {
                sectionOrder.add(spec.name);
            }
        }

        int runningNextExpectedStart = 1;

        for (String secName : sectionOrder) {
            SectionSpec spec = structure.findSection(secName);
            List<Anchor> rawMains = mainsBySection.getOrDefault(secName, new ArrayList<>());

            // Resolve section starting number
            int startNo = runningNextExpectedStart;
            if (!rawMains.isEmpty()) {
                int firstSeen = rawMains.get(0).digit;
                if (firstSeen == runningNextExpectedStart || firstSeen == runningNextExpectedStart + 1) {
                    startNo = runningNextExpectedStart;
                } else if (firstSeen > runningNextExpectedStart) {
                    startNo = firstSeen;
                }
            }

            // Filter increasing sequence and auto-correct single isolated digit misreads
            List<Anchor> acceptedMains = new ArrayList<>();
            int prevAccepted = startNo - 1;
            Anchor lastValidAnchor = headingBySection.get(secName);

            for (int i = 0; i < rawMains.size(); i++) {
                Anchor cur = rawMains.get(i);
                int d = cur.digit;
                if (d <= prevAccepted) {
                    // Sequence-breaking anchor -> mark EXTRA_ANCHOR (never cut crop here)
                    cur.extraSequenceBreak = true;
                    if (lastValidAnchor != null) {
                        extraNotesOnAnchorId.put(
                                System.identityHashCode(lastValidAnchor),
                                "Ignored out-of-sequence anchor '" + d + "' inside Q" + lastValidAnchor.digit
                        );
                    }
                    continue;
                }
                // Check isolated OCR digit misread e.g. 1, 9, 3 -> auto-correct 9 -> 2
                if (d > prevAccepted + 1 && (i + 1 < rawMains.size()) && rawMains.get(i + 1).digit == prevAccepted + 2) {
                    cur.digit = prevAccepted + 1;
                    d = cur.digit;
                }
                acceptedMains.add(cur);
                prevAccepted = d;
                lastValidAnchor = cur;
            }

            int maxObserved = acceptedMains.isEmpty() ? (startNo - 1) : acceptedMains.get(acceptedMains.size() - 1).digit;
            int expectedEnd = (spec != null && spec.expectedCount != null)
                    ? (startNo + spec.expectedCount - 1)
                    : maxObserved;
            int scanEnd = Math.max(expectedEnd, maxObserved);

            Set<Integer> presentDigits = new HashSet<>();
            for (Anchor a : acceptedMains) presentDigits.add(a.digit);

            // Detect gaps (inside sequence or tail below expectedCount) and recover via PSM-6 OCR
            for (int expectedNo = startNo; expectedNo <= scanEnd; expectedNo++) {
                if (presentDigits.contains(expectedNo)) continue;

                // Neighbor anchors bounding the gap in linear order
                Anchor prevBound = headingBySection.get(secName);
                Anchor nextBound = findNextSectionHeading(linear, secName);

                for (Anchor am : acceptedMains) {
                    if (am.digit < expectedNo) prevBound = am;
                    else if (am.digit > expectedNo) {
                        nextBound = am;
                        break;
                    }
                }

                Anchor recovered = attemptGapRecovery(
                        pages, pageAnchors, prevBound, nextBound, secName, expectedNo, recoveryRunner
                );
                if (recovered != null) {
                    recovered.recoveredFromGap = true;
                    pageAnchors.get(recovered.pageIndex).add(recovered);
                    pageAnchors.get(recovered.pageIndex).sort(Comparator.comparingInt(a -> a.topY));
                    presentDigits.add(expectedNo);
                } else {
                    unresolvedGapsBySection.computeIfAbsent(secName, k -> new ArrayList<>()).add(expectedNo);
                }
            }

            runningNextExpectedStart = scanEnd + 1;
        }
    }

    private Anchor attemptGapRecovery(List<BufferedImage> pages,
                                      List<List<Anchor>> pageAnchors,
                                      Anchor prevBound,
                                      Anchor nextBound,
                                      String secName,
                                      int missingNo,
                                      RecoveryOcrRunner recoveryRunner) {
        if (recoveryRunner == null) return null;

        int startPage = (prevBound != null) ? prevBound.pageIndex : 0;
        int endPage = (nextBound != null) ? nextBound.pageIndex : pages.size() - 1;
        if (startPage > endPage) return null;

        Pattern targetPat = Pattern.compile("^\\s*" + missingNo + "\\s*[.)]\\s*(.*)$");

        for (int p = startPage; p <= endPage; p++) {
            BufferedImage pageImg = pages.get(p);
            int w = pageImg.getWidth();
            int h = pageImg.getHeight();

            int regionTop = (p == startPage && prevBound != null) ? Math.max(0, prevBound.bottomY + 2) : 0;
            int regionBottom = (p == endPage && nextBound != null) ? Math.min(h, nextBound.topY - 2) : footerLimitOnPage(pageAnchors.get(p), h);

            if (regionBottom - regionTop < 18) continue;

            BufferedImage region = pageImg.getSubimage(0, regionTop, w, regionBottom - regionTop);
            List<LineToken> tokens = recoveryRunner.ocrGapRegion(region);
            if (tokens == null) continue;

            for (LineToken lt : tokens) {
                if (lt.text == null || lt.box == null) continue;
                // Relaxed left-margin threshold x < 0.25 * pageWidth
                if (lt.box.x < w * RECOVERY_NUM_MAX_X_RATIO) {
                    Matcher m = targetPat.matcher(lt.text.trim());
                    if (m.matches()) {
                        Rectangle absBox = new Rectangle(
                                lt.box.x,
                                regionTop + lt.box.y,
                                lt.box.width,
                                lt.box.height
                        );
                        Anchor rec = makeAnchor(AnchorType.MAIN_NUMBER, p, absBox, lt.text.trim(), secName);
                        rec.digit = missingNo;
                        String rest = m.group(1) != null ? m.group(1) : "";
                        rec.hasChoiceA = SUB_A_INLINE_PATTERN.matcher(rest).find();
                        return rec;
                    }
                }
            }
        }
        return null;
    }

    private void relinkSubChoices(List<List<Anchor>> pageAnchors) {
        Anchor lastMain = null;
        for (List<Anchor> pa : pageAnchors) {
            for (Anchor a : pa) {
                if (a.type == AnchorType.PART_HEADING) {
                    lastMain = null;
                } else if (a.type == AnchorType.MAIN_NUMBER) {
                    a.matchesAlternativeB = false;
                    lastMain = a;
                } else if (a.type == AnchorType.SUB_B && lastMain != null && lastMain.sectionName.equals(a.sectionName)) {
                    a.digit = lastMain.digit;
                    lastMain.matchesAlternativeB = true;
                }
            }
        }
    }

    private Anchor findNextSectionHeading(List<Anchor> linear, String currentSection) {
        boolean seenCurrent = false;
        for (Anchor a : linear) {
            if (a.type == AnchorType.PART_HEADING) {
                if (currentSection.equals(a.sectionName)) {
                    seenCurrent = true;
                } else if (seenCurrent) {
                    return a;
                }
            }
        }
        return null;
    }

    private int footerLimitOnPage(List<Anchor> anchors, int pageH) {
        int limit = pageH;
        for (Anchor a : anchors) {
            if (a.type == AnchorType.FOOTER && a.topY < limit) limit = a.topY;
        }
        return limit;
    }

    private void validateCropSize(CroppedQuestion q, CropBox crop, BufferedImage pageImg, int pageHeight) {
        if (crop.h < MIN_CROP_HEIGHT_PX) {
            q.needsReview = true;
            q.reviewReasons.add("Crop height unusually small (" + crop.h + "px).");
        }
        double maxRatio = "MAIN".equalsIgnoreCase(q.part) ? MAX_CROP_HEIGHT_RATIO_EG : MAX_CROP_HEIGHT_RATIO;
        if (crop.h > pageHeight * maxRatio) {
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

    private int detectBottomRuleY(BufferedImage gray, int[] rowInk, int pageW, int pageH) {
        int start = (int) (pageH * 0.40);
        int end = (int) (pageH * 0.90);
        int minRun = (int) (pageW * 0.22);
        for (int y = start; y < end; y++) {
            if (rowInk[y] < minRun) continue;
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

    public BufferedImage cropImage(BufferedImage pageImg, CropBox box) {
        int x = Math.max(0, Math.min(pageImg.getWidth() - 1, box.x));
        int y = Math.max(0, Math.min(pageImg.getHeight() - 1, box.y));
        int w = Math.max(1, Math.min(pageImg.getWidth() - x, box.w));
        int h = Math.max(1, Math.min(pageImg.getHeight() - y, box.h));
        return pageImg.getSubimage(x, y, w, h);
    }

    private Anchor makeAnchor(AnchorType type, int pageIndex, Rectangle box, String text, String sectionName) {
        Anchor a = new Anchor();
        a.type = type;
        a.pageIndex = pageIndex;
        a.topY = box.y;
        a.bottomY = box.y + box.height;
        a.leftX = box.x;
        a.rightX = box.x + box.width;
        a.text = text;
        a.sectionName = sectionName;
        return a;
    }

    private Integer safeParseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private int partOrderRank(String p) {
        if (p == null) return 4;
        return switch (p.trim().toUpperCase(Locale.ROOT)) {
            case "MAIN" -> 0;
            case "A" -> 1;
            case "B" -> 2;
            case "C" -> 3;
            default -> 4;
        };
    }

    private int extractLeadingNumber(String qNo) {
        if (qNo == null) return Integer.MAX_VALUE;
        Matcher m = Pattern.compile("^(\\d+)").matcher(qNo.trim());
        return m.find() ? Integer.parseInt(m.group(1)) : Integer.MAX_VALUE;
    }

    public Path resolveCropPath(Path examDir, String fileName) {
        Path normalized = examDir.resolve(fileName).normalize();
        if (!normalized.startsWith(examDir.normalize())) {
            throw new SecurityException("Invalid file path traversal attempt: " + fileName);
        }
        return normalized;
    }
}
