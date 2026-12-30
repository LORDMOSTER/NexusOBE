package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.service.*;
import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EngineeringGraphicsUnitTest {

    private Course createEgCourse() {
        Course c = new Course("GE3251", "Engineering Graphics", null);
        List<SyllabusUnit> units = new ArrayList<>();
        units.add(new SyllabusUnit(1, "Plane Curves", "Ellipse, parabola, hyperbola, cycloid, involute, freehand sketching", c));
        units.add(new SyllabusUnit(2, "Projection of Points, Lines and Planes", "Points, straight lines inclined to HP and VP, polygonal planes", c));
        units.add(new SyllabusUnit(3, "Projection of Solids", "Prisms, pyramids, cylinders, cones inclined axes", c));
        units.add(new SyllabusUnit(4, "Section of Solids and Development", "Section planes, true shape, lateral surface development", c));
        units.add(new SyllabusUnit(5, "Isometric and Perspective Projections", "Isometric projection, frustum, visual ray perspective", c));
        c.setSyllabusUnits(units);
        return c;
    }

    @Test
    void testEgBlueprintNoPartHeadingsAndTotal100() {
        BlueprintConfigService bpService = new BlueprintConfigService();
        BlueprintDef bp = bpService.getBlueprint("END_SEM", "EG_5x20_EITHER_OR");
        assertNotNull(bp);
        assertEquals(3, bp.pattern);
        assertEquals(100, bp.totalMarks);
        assertEquals(5, bp.groups.size());
        assertEquals(10, bp.slots.size());
        assertTrue(bp.slots.stream().allMatch(s -> "MAIN".equals(s.part) && s.marks == 20));
    }

    @Test
    void testPureJavaRulesAndSeededReproducibility() {
        EngineeringGraphicsTemplateService svc = new EngineeringGraphicsTemplateService(new NemotronService(), null, null);
        assertTrue(svc.evaluateRules(List.of("sumMax(theta, phi, 80)"), Map.of("theta", 35, "phi", 40)));
        assertFalse(svc.evaluateRules(List.of("sumMax(theta, phi, 80)"), Map.of("theta", 45, "phi", 45)));
        assertTrue(svc.evaluateRules(List.of("lessThan(a, b)", "multipleOf(b, 5)", "oneOf(k, [25, 30, 35])"),
                Map.of("a", 20, "b", 45, "k", 30)));
        assertFalse(svc.evaluateRules(List.of("lessThan(a, b)"), Map.of("a", 50, "b", 45)));

        EngineeringGraphicsTemplateService.EgTemplate tpl = svc.findTemplateById("EG_U2_LINE_INCLINED_BOTH");
        assertNotNull(tpl);
        EngineeringGraphicsTemplateService.SampledParams sp1 = svc.sampleValidParams(tpl, 12345L);
        EngineeringGraphicsTemplateService.SampledParams sp2 = svc.sampleValidParams(tpl, 12345L);
        assertNotNull(sp1);
        assertNotNull(sp2);
        assertEquals(svc.buildSignature(tpl.id, sp1.formatted), svc.buildSignature(tpl.id, sp2.formatted));
    }

    @Test
    void testPlannerEgParityCooldownAndSkipsGivenFigureTemplates() {
        Course course = createEgCourse();
        BlueprintConfigService bpService = new BlueprintConfigService();
        ChromaService chroma = new ChromaService();
        ExamPlannerService planner = new ExamPlannerService(bpService, chroma);

        ExamPlan plan = planner.buildPlan(course, "END_SEM", 3, Collections.emptyList(), 2026);
        assertEquals(10, plan.slots.size());
        assertEquals(5, plan.unitSlotCounts.size());

        Set<String> seenTemplates = new HashSet<>();
        for (int g = 1; g <= 5; g++) {
            final int grp = g;
            List<PlannedSlot> pair = plan.slots.stream().filter(s -> ("M" + grp).equals(s.pairId)).toList();
            assertEquals(2, pair.size());
            PlannedSlot a = pair.get(0);
            PlannedSlot b = pair.get(1);
            assertEquals(grp, a.unit);
            assertEquals(grp, b.unit);
            assertEquals("CO" + grp, a.co);
            assertEquals(a.co, b.co);
            assertEquals(20, a.marks);
            assertEquals(20, b.marks);
            assertEquals(a.bloomLevel, b.bloomLevel);
            assertNotNull(a.templateId);
            assertNotNull(b.templateId);
            assertNotEquals(a.templateId, b.templateId);
            assertNotEquals("EG_U1_ORTHO_GIVEN_FIG", a.templateId);
            assertNotEquals("EG_U1_ORTHO_GIVEN_FIG", b.templateId);
            assertTrue(seenTemplates.add(a.templateId));
            assertTrue(seenTemplates.add(b.templateId));
        }

        // Simulate cooldown exhaustion using archive questions carrying every Unit 1 non-figure template
        List<HistoricalQuestion> exhaustedArchive = new ArrayList<>();
        HistoricalExam he = new HistoricalExam();
        he.setId(99L);
        for (String tid : List.of("EG_U1_ELLIPSE_ECC", "EG_U1_PARABOLA_ECC", "EG_U1_HYPERBOLA_ECC", "EG_U1_CYCLOID_ROLL", "EG_U1_INVOLUTE_CIRCLE")) {
            HistoricalQuestion hq = new HistoricalQuestion();
            hq.setHistoricalExam(he);
            hq.setTemplateId(tid);
            hq.setTagStatus("CONFIRMED");
            hq.setText("Construct curve " + tid);
            exhaustedArchive.add(hq);
        }
        ExamPlan cooldownPlan = planner.buildPlan(course, "END_SEM", 3, exhaustedArchive, 2026);
        assertTrue(cooldownPlan.slots.stream().anyMatch(s -> s.templateCooldownWarning != null && !s.templateCooldownWarning.isBlank()));
    }

    @Test
    void testAiWordingGuardAndFallbackPlusRegenerateVsRephrase() {
        final String[] fakeAiResponse = {
                // Deliberately alters numbers & omits HP/VP to fail validation
                "Project a 999 mm line slanted without angle."
        };
        NemotronService stubAi = new NemotronService() {
            @Override
            public String generateExamContent(String prompt) {
                return fakeAiResponse[0];
            }
        };

        EngineeringGraphicsTemplateService svc = new EngineeringGraphicsTemplateService(stubAi, null, null);
        svc.setUseAiWording(true);

        PlannedSlot slot = new PlannedSlot();
        slot.id = "M2a";
        slot.part = "MAIN";
        slot.unit = 2;
        slot.co = "CO2";
        slot.marks = 20;
        slot.bloomLevel = "K3";
        slot.templateId = "EG_U2_LINE_INCLINED_BOTH";
        slot.problemType = "line";

        // 1. Invalid AI wording must fall back silently to plain template statement
        GeneratedSlotResult res1 = svc.generateSlotContent(slot, null);
        assertTrue(res1.finalValid);
        assertFalse(res1.content.aiWordingUsed);
        assertFalse(res1.content.stem.contains("999"));
        String sig1 = res1.slot.templateSignature;
        String plain1 = res1.slot.plainTemplateStatement;

        // 2. Regenerate changes parameters/signature
        GeneratedSlotResult res2 = svc.generateOrEditSlot(slot, res1.content, "Regenerate new question", null);
        assertNotEquals(sig1, res2.slot.templateSignature);

        // 3. Rephrase keeps exact same parameters/seed and accepts valid concise AI wording
        String validReword = res2.slot.plainTemplateStatement.replace("A straight line AB", "Line AB");
        fakeAiResponse[0] = validReword;
        String sigBeforeRephrase = res2.slot.templateSignature;
        Long seedBeforeRephrase = res2.slot.seed;
        GeneratedSlotResult res3 = svc.generateOrEditSlot(res2.slot, res2.content, "Rephrase wording concisely", null);
        assertEquals(sigBeforeRephrase, res3.slot.templateSignature);
        assertEquals(seedBeforeRephrase, res3.slot.seed);
        assertTrue(res3.content.aiWordingUsed);
        assertEquals(validReword, res3.content.stem);
        assertNotEquals(plain1, "unreachable");
    }

    @Test
    void testEgTaggingAndCropperGroupWithDrawingArea() {
        Course course = createEgCourse();
        QuestionTaggingService tagger = new QuestionTaggingService(new NemotronService());
        assertEquals("K3", tagger.detectBloomByVerb("Sketch freehand orthographic views of the bracket."));
        assertEquals("K3", tagger.detectBloomByVerb("Project the top view of the cone."));
        assertEquals("K3", tagger.detectBloomByVerb("Develop the lateral surface of the prism."));
        assertEquals("K3", tagger.detectBloomByVerb("Trace the cycloid curve."));
        assertEquals("K1", tagger.detectBloomByVerb("State the eccentricity values of conic sections."));
        assertEquals("ellipse", tagger.detectProblemType("Construct an ellipse with distance 50 mm."));
        assertEquals("isometric", tagger.detectProblemType("Draw the isometric projection of the frustum."));

        QuestionTaggingService.TagOutcome outcome = tagger.tagQuestion(course, "Project the hexagonal prism.", 20, 3);
        assertEquals(3, outcome.suggestedUnit);
        assertEquals("CO3", outcome.co);
        assertEquals(0.6, outcome.coConfidence);
        assertTrue(outcome.flagged);
        assertEquals("solid", outcome.problemType);

        // Synthetic single-page EG 5x20 paper with Q1 (a) Or (b) + drawing ink extending near Q2
        PaperStructureParser parser = new PaperStructureParser();
        List<List<String>> textPages = List.of(List.of(
                "Answer ALL questions (5 x 20 = 100)",
                "1. (a) Construct an ellipse of eccentricity 2/3.",
                "Or",
                "(b) Draw an involute of a circle of diameter 40 mm.",
                "2. (a) Project a line inclined to both planes."
        ));
        PaperStructureParser.PaperStructure st = parser.parse(textPages);
        assertEquals(1, st.sections.size());
        assertEquals("MAIN", st.sections.get(0).name);
        assertTrue(st.sections.get(0).hasAlternatives);
        assertEquals(5, st.sections.get(0).expectedCount);

        BufferedImage img = new BufferedImage(800, 1000, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 1000);
        g.setColor(Color.BLACK);
        // Simulate drawing rectangle ink between (b) at y=280 and Q2 at y=680 (large non-text drawing region at y=360..620)
        g.drawRect(120, 360, 500, 260);
        g.drawLine(40, 110, 400, 110); // Q1(a) line
        g.drawLine(360, 200, 430, 200); // Or line
        g.drawLine(60, 280, 420, 280); // Q1(b) line
        g.drawLine(40, 680, 420, 680); // Q2(a) line
        g.dispose();

        List<QuestionCropperService.LineToken> lines = List.of(
                new QuestionCropperService.LineToken("1. (a) Construct an ellipse of eccentricity 2/3.", new Rectangle(40, 100, 360, 22)),
                new QuestionCropperService.LineToken("Or", new Rectangle(370, 190, 40, 20)),
                new QuestionCropperService.LineToken("(b) Draw an involute of a circle.", new Rectangle(60, 270, 360, 22)),
                new QuestionCropperService.LineToken("2. (a) Project a line inclined to both planes.", new Rectangle(40, 670, 380, 22))
        );

        QuestionCropperService cropper = new QuestionCropperService(parser);
        QuestionCropperService.CropResult cr = cropper.detectAndCropFromLines(List.of(img), List.of(lines), null, st);
        assertEquals(3, cr.questions.size()); // Q1(a), Q1(b), Q2
        QuestionCropperService.CroppedQuestion q1a = cr.questions.get(0);
        QuestionCropperService.CroppedQuestion q1b = cr.questions.get(1);
        assertEquals("1 (a)", q1a.questionNumber);
        assertEquals("1 (b)", q1b.questionNumber);
        assertFalse(q1b.crops.isEmpty());
        // Verify Q1(b) crop captured the large drawing area down to y >= 610
        assertTrue(q1b.crops.get(0).y + q1b.crops.get(0).h >= 610);
        // Verify combined group crop spans Q1(a) through drawing below Q1(b)
        assertFalse(q1a.groupCrops.isEmpty());
        assertEquals(q1a.groupCrops, q1b.groupCrops);
        assertTrue(q1a.groupCrops.get(0).h >= 500);
    }

    @Test
    void testEgHtmlRenderAndComplianceReport() {
        Course course = createEgCourse();
        ExamPlannerService planner = new ExamPlannerService(new BlueprintConfigService(), new ChromaService());
        ExamPlan plan = planner.buildPlan(course, "END_SEM", 3, Collections.emptyList(), 2026);

        EngineeringGraphicsTemplateService egSvc = new EngineeringGraphicsTemplateService(new NemotronService(), null, null);
        egSvc.setUseAiWording(false);

        List<GeneratedSlotResult> results = new ArrayList<>();
        for (PlannedSlot s : plan.slots) {
            results.add(egSvc.generateSlotContent(s, null));
        }

        ExamTemplateBuilder builder = new ExamTemplateBuilder();
        String html = builder.renderPaperHtmlFromSlots(plan, results);
        assertFalse(html.contains("PART A"));
        assertFalse(html.contains("PART B"));
        assertTrue(html.contains("class=\"nx-or-cell\">Or</td>"));
        assertTrue(html.contains("class=\"nx-editor-only nx-template-tag\""));
        assertTrue(html.contains("class=\"nx-eg-choice-marks\""));

        ComplianceReportService compSvc = new ComplianceReportService();
        ComplianceReport report = compSvc.buildReport(1L, plan, results, 0.82);
        assertTrue(report.isEgPattern);
        assertTrue(report.egUnitsComplete);
        assertTrue(report.egParityValid);
        assertEquals(100, report.totalMarks);
        assertTrue(report.egWarnings.isEmpty());
    }
}
