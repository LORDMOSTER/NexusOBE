package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.model.HistoricalQuestion.MarksSource;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.service.PaperStructureParser;
import com.nandhatech.nexusobe.service.PaperStructureParser.EquationMatch;
import com.nandhatech.nexusobe.service.PaperStructureParser.PaperStructure;
import com.nandhatech.nexusobe.service.QuestionCropperService;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropResult;
import com.nandhatech.nexusobe.service.QuestionCropperService.CroppedQuestion;
import com.nandhatech.nexusobe.service.QuestionCropperService.LineToken;
import com.nandhatech.nexusobe.service.QuestionTaggingService;
import com.nandhatech.nexusobe.service.QuestionTaggingService.TagOutcome;
import com.nandhatech.nexusobe.service.NemotronService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class HistoricalHardeningUnitTest {

    private PaperStructureParser structureParser;
    private QuestionCropperService cropperService;
    private QuestionTaggingService taggingService;

    @BeforeEach
    void setup() {
        structureParser = new PaperStructureParser();
        cropperService = new QuestionCropperService(structureParser);
        // Stub NemotronService returning empty/null so verb rules & LOW_CONFIDENCE fallbacks test deterministically
        NemotronService stubNemotron = new NemotronService() {
            @Override
            public String generateExamContent(String prompt) {
                return "";
            }
        };
        taggingService = new QuestionTaggingService(stubNemotron);
    }

    @Test
    void testPaperStructureParserRealWorldPatternsAndSlipTolerance() {
        // 1. Standard PART A/B/C headings + multiplication variants (x, X, *, multiplication sign)
        EquationMatch eq1 = structureParser.parseEquation("PART A (10 x 2 = 20 Marks)");
        assertNotNull(eq1);
        assertEquals(10, eq1.count);
        assertEquals(2, eq1.marksEach);
        assertEquals(20, eq1.totalMarks);

        EquationMatch eq2 = structureParser.parseEquation("Answer ALL questions: 5 X 20 = 100");
        assertNotNull(eq2);
        assertEquals(5, eq2.count);
        assertEquals(20, eq2.marksEach);
        assertEquals(100, eq2.totalMarks);

        EquationMatch eq3 = structureParser.parseEquation("5 * 20 = 100 marks");
        assertNotNull(eq3);
        assertEquals(5, eq3.count);

        EquationMatch eq4 = structureParser.parseEquation("11 \u00D7 2 = 22");
        assertNotNull(eq4);
        assertEquals(11, eq4.count);
        assertEquals(2, eq4.marksEach);

        // Single-digit OCR slip recovery: 5 x 28 = 100 -> 100 / 5 = 20 (differs by 1 digit from 28)
        EquationMatch slip = structureParser.reconcileEquation(5, 28, 100);
        assertNotNull(slip);
        assertEquals(5, slip.count);
        assertEquals(20, slip.marksEach);
        assertEquals(100, slip.totalMarks);

        // 2. GE3251 Engineering Graphics: NO PART headings -> implicit MAIN section using global 5 x 20 = 100
        PaperStructure geStructure = structureParser.parse("""
                GE3251 ENGINEERING GRAPHICS
                Answer ALL questions.
                5 x 20 = 100
                1. (a) Draw the projections...
                """);
        assertEquals(1, geStructure.sections.size());
        assertEquals("MAIN", geStructure.sections.get(0).name);
        assertEquals(5, geStructure.sections.get(0).expectedCount);
        assertEquals(20, geStructure.sections.get(0).marksEach);
        assertEquals(MarksSource.TOTAL_LINE, geStructure.sections.get(0).marksSource);
    }

    @Test
    void testEnglishBloomVerbsMultiWordFirst25WordsAndLowConfidenceFallback() {
        Course englishCourse = new Course();
        englishCourse.setCourseId("HS3252");
        englishCourse.setCourseName("Professional English II");
        englishCourse.setSyllabusUnits(List.of(
                new SyllabusUnit(1, "Grammar and Vocabulary", "Fill in blanks tenses active passive voice phrasal verbs", englishCourse)
        ));

        // K1 multi-word phrase must match BEFORE single word or later words
        assertEquals("K1", taggingService.detectBloomByVerb("1. (a) Fill in the blanks with suitable prepositions."));
        assertEquals("K1", taggingService.detectBloomByVerb("Pick out the synonyms for the underlined expressions."));
        assertEquals("K2", taggingService.detectBloomByVerb("Change the voice of the following sentences."));
        assertEquals("K3", taggingService.detectBloomByVerb("Frame sentences using the given phrasal verbs."));

        // Only first 25 words of stem count; K4 word at word 30 must NOT override K1 verb at word 1
        String longStem = "Define metaphor in classical poetry "
                + "and consider each rhetorical device very carefully across multiple paragraphs while reading prose passages for academic writing tasks analyze the imagery.";
        assertEquals("K1", taggingService.detectBloomByVerb(longStem));

        // Fallback when nothing matches and marks <= 2 -> suggest K2 with confidence 0.5 & LOW_CONFIDENCE
        TagOutcome fallback2 = taggingService.tagQuestion(englishCourse, "Provide appropriate idioms for each context.", 2);
        assertEquals("K2", fallback2.bloomLevel);
        assertEquals(0.5, fallback2.bloomConfidence);
        assertTrue(fallback2.flagged);
        assertTrue(fallback2.flagCodes.contains("LOW_CONFIDENCE"));
    }

    @Test
    void testBOnlyAlternativeAfterOrStrictCropperSequenceAndGapRecovery() {
        // Synthetic 800x1200 clean white page with black ink stripes at each question region
        BufferedImage page = new BufferedImage(800, 1200, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = page.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 1200);
        g.setColor(Color.BLACK);
        // Ink bands for Q1(a)(b)(c)(d), Q2, Q4 (with Q3 missing in scan), and Q11(a)/Or/(b)
        g.fillRect(80, 150, 500, 20);  // PART A heading
        g.fillRect(80, 210, 500, 20);  // 1. Choose the right word:
        g.fillRect(95, 250, 400, 18);  // (a) first item
        g.fillRect(95, 290, 400, 18);  // (b) second item inside Q1 (NO OR above -> must stay in Q1!)
        g.fillRect(95, 330, 400, 18);  // (c) third item
        g.fillRect(80, 410, 500, 20);  // 2. Fill in the blanks.
        g.fillRect(80, 500, 500, 20);  // gap region where Q3 will be recovered OR placeholder
        g.fillRect(80, 610, 500, 20);  // 4. Frame sentences.
        g.fillRect(80, 720, 500, 20);  // PART B heading
        g.fillRect(80, 790, 500, 20);  // 5. (a) Explain report writing.
        g.fillRect(380, 845, 40, 18);  // OR centered
        g.fillRect(95, 895, 500, 20);  // (b) Rewrite the essay.
        g.dispose();

        List<LineToken> pageLines = List.of(
                new LineToken("PART A (4 x 2 = 8 Marks)", new Rectangle(240, 150, 320, 22)),
                new LineToken("1. Choose the correct option:", new Rectangle(60, 210, 300, 22)),
                new LineToken("(a) Option one", new Rectangle(95, 250, 200, 20)),
                new LineToken("(b) Option two inside Q1", new Rectangle(95, 290, 250, 20)),
                new LineToken("(c) Option three", new Rectangle(95, 330, 200, 20)),
                new LineToken("2. Fill in the blanks.", new Rectangle(60, 410, 250, 22)),
                // Q3 omitted from PSM-4 initial scan!
                new LineToken("2. Stray number inside diagram", new Rectangle(60, 560, 250, 18)), // EXTRA_ANCHOR breaking sequence!
                new LineToken("4. Frame sentences.", new Rectangle(60, 610, 250, 22)),
                new LineToken("PART B (1 x 16 = 16 Marks)", new Rectangle(240, 720, 320, 22)),
                new LineToken("5. (a) Explain report writing.", new Rectangle(60, 790, 350, 22)),
                new LineToken("OR", new Rectangle(380, 845, 40, 18)),
                new LineToken("(b) Rewrite the essay.", new Rectangle(95, 895, 350, 22))
        );

        // Case A: Recovery OCR finds nothing -> Q3 becomes NUMBER_GAP placeholder with empty crops,
        // Q1 keeps (a)(b)(c) intact (NO false 1(b)), and stray "2." becomes EXTRA_ANCHOR without cutting
        CropResult resUnresolved = cropperService.detectAndCropFromLines(
                List.of(page), List.of(pageLines), region -> Collections.emptyList()
        );

        long partACount = resUnresolved.questions.stream().filter(q -> "A".equals(q.part)).count();
        assertEquals(4, partACount, "Part A should have Q1, Q2, Q3 placeholder, Q4 (no spurious 1(b))");

        CroppedQuestion q1 = resUnresolved.questions.stream().filter(q -> "1".equals(q.questionNumber)).findFirst().orElseThrow();
        assertNull(q1.subChoice, "Part A Q1 with (a)(b)(c) must stay ONE question");
        assertEquals(2, q1.marks);
        assertEquals(MarksSource.HEADING, q1.marksSource);

        CroppedQuestion q2 = resUnresolved.questions.stream().filter(q -> "2".equals(q.questionNumber)).findFirst().orElseThrow();
        assertTrue(q2.reviewReasonCodes.contains("EXTRA_ANCHOR"), "Stray breaking anchor '2.' should flag Q2 EXTRA_ANCHOR");

        CroppedQuestion q3 = resUnresolved.questions.stream().filter(q -> "3".equals(q.questionNumber)).findFirst().orElseThrow();
        assertTrue(q3.crops.isEmpty(), "Unresolved Q3 gap must have empty crops");
        assertTrue(q3.reviewReasonCodes.contains("NUMBER_GAP"));

        long partBCount = resUnresolved.questions.stream().filter(q -> "B".equals(q.part)).count();
        assertEquals(2, partBCount, "Part B Q5(a) and Q5(b) separated by OR must produce 2 alternatives");
        assertEquals("a", resUnresolved.questions.stream().filter(q -> "5(a)".equals(q.questionNumber)).findFirst().orElseThrow().subChoice);
        assertEquals("b", resUnresolved.questions.stream().filter(q -> "5(b)".equals(q.questionNumber)).findFirst().orElseThrow().subChoice);

        // Case B: PSM-6 recovery OCR finds "3. Summarize the passage." at relaxed margin x = 180 (< 0.25*800 = 200) -> recovers Q3 crop!
        CropResult resRecovered = cropperService.detectAndCropFromLines(
                List.of(page),
                List.of(pageLines),
                region -> List.of(new LineToken("3. Summarize the passage.", new Rectangle(180, 60, 300, 20)))
        );
        CroppedQuestion recoveredQ3 = resRecovered.questions.stream().filter(q -> "3".equals(q.questionNumber)).findFirst().orElseThrow();
        assertFalse(recoveredQ3.crops.isEmpty(), "PSM-6 recovery at relaxed margin should create crop for Q3");
        assertFalse(recoveredQ3.reviewReasonCodes.contains("NUMBER_GAP"));
    }

    @Test
    void testHistoricalQuestionNullableMarksAndManualResolutionModel() {
        HistoricalQuestion q = new HistoricalQuestion();
        q.setQuestionNumber("1");
        q.setPart("MAIN");
        q.setMarks(null);
        q.setMarksSource(MarksSource.MISSING);
        q.addReviewReasonCode("MARKS_MISSING");
        q.setNeedsReview(true);

        assertNull(q.getMarks());
        assertEquals(MarksSource.MISSING, q.getMarksSource());
        assertTrue(q.getReviewReasons().contains("MARKS_MISSING"));

        q.setMarks(20);
        q.setMarksSource(MarksSource.MANUAL);
        q.removeReviewReasonCode("MARKS_MISSING");
        q.setNeedsReview(false);
        assertEquals(20, q.getMarks());
        assertEquals(MarksSource.MANUAL, q.getMarksSource());
        assertFalse(q.getReviewReasons().contains("MARKS_MISSING"));
    }
}
