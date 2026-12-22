package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.service.*;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService.ValidationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class ExamPlannerAndValidatorUnitTest {

    private BlueprintConfigService blueprintConfig;
    private ChromaService chromaService;
    private ExamPlannerService plannerService;
    private ExamSlotValidatorService validatorService;
    private ExamTemplateBuilder templateBuilder;
    private ComplianceReportService complianceService;

    @BeforeEach
    void setup() {
        blueprintConfig = new BlueprintConfigService();
        chromaService = new ChromaService();
        plannerService = new ExamPlannerService(blueprintConfig, chromaService);
        validatorService = new ExamSlotValidatorService(blueprintConfig, chromaService);
        templateBuilder = new ExamTemplateBuilder();
        complianceService = new ComplianceReportService();
    }

    private Course buildSampleCourse(String partAMaxBloom) {
        Course c = new Course();
        c.setCourseId("CS3401");
        c.setCourseName("Algorithms");
        c.setPartAMaxBloomLevel(partAMaxBloom);
        c.setSyllabusUnits(List.of(
                new SyllabusUnit(1, "Algorithm Analysis",
                        "Asymptotic notations - Time complexity analysis - Space complexity - Recurrence relations - Substitution method - Master theorem - Linear search - Binary search", c),
                new SyllabusUnit(2, "Graph Algorithms",
                        "Graph representation - Breadth first search - Depth first search - Topological sort - Dijkstra shortest path - Bellman Ford algorithm - Prim spanning tree - Kruskal algorithm", c),
                new SyllabusUnit(3, "Divide Conquer Greedy",
                        "Merge sort algorithm - Quicksort partitioning - Strassen matrix multiplication - Greedy elements - Huffman coding - Fractional knapsack - Activity selection - Optimal merge", c),
                new SyllabusUnit(4, "Dynamic Programming Backtracking",
                        "Optimal binary search tree - Matrix chain multiplication - Longest common subsequence - All pairs shortest path - N queens backtracking - Graph coloring - Subset sum - Hamiltonian circuit", c),
                new SyllabusUnit(5, "NP Completeness Approximation",
                        "Branch and bound knapsack - Travelling salesman approximation - P and NP classes - Polynomial time reduction - NP complete problems - Randomized algorithms - Vertex cover", c)
        ));
        return c;
    }

    @Test
    void testAllBlueprintsAndPatternsDeterministicPlan() {
        Course course = buildSampleCourse("K2");

        for (String examType : List.of("CAT-1", "CAT-2", "END_SEM")) {
            for (int pattern : List.of(1, 2)) {
                ExamPlan plan = plannerService.buildPlan(course, examType, pattern, Collections.emptyList(), 2026);
                assertEquals(100, plan.totalMarks, examType + " Pattern " + pattern + " must total 100 marks");

                int expectedSlots = (pattern == 1) ? 20 : 22; // 10 Part A + 10 Part B (+ 2 Part C for pattern 2)
                assertEquals(expectedSlots, plan.slots.size(), examType + " Pattern " + pattern + " slot count");

                // Verify zero topic repetition across the entire paper
                Set<String> seenTopics = new HashSet<>();
                for (PlannedSlot s : plan.slots) {
                    assertNotNull(s.topic);
                    assertFalse(s.topic.isBlank());
                    assertTrue(seenTopics.add(s.topic.toLowerCase(Locale.ROOT)),
                            "Duplicate topic in " + examType + " P" + pattern + ": " + s.topic);
                }

                // Verify (a)/(b) pairs share K, CO, marks, subMarks, and have different topics from same unit
                Map<String, List<PlannedSlot>> pairs = new LinkedHashMap<>();
                for (PlannedSlot s : plan.slots) {
                    if (s.pairId != null) pairs.computeIfAbsent(s.pairId, k -> new ArrayList<>()).add(s);
                }
                for (Map.Entry<String, List<PlannedSlot>> entry : pairs.entrySet()) {
                    assertEquals(2, entry.getValue().size(), "Pair " + entry.getKey() + " must have (a) and (b)");
                    PlannedSlot a = entry.getValue().get(0);
                    PlannedSlot b = entry.getValue().get(1);
                    assertEquals(a.bloomLevel, b.bloomLevel);
                    assertEquals(a.co, b.co);
                    assertEquals(a.marks, b.marks);
                    assertEquals(a.subMarks, b.subMarks);
                    assertEquals(a.unit, b.unit);
                    assertNotEquals(a.topic, b.topic);
                }

                // Verify CAT-1 / CAT-2 / END_SEM CO allocations
                if ("CAT-1".equals(examType)) {
                    assertEquals("CO1", plan.slots.get(0).co); // A1
                    assertEquals("CO2", plan.slots.get(4).co); // A5
                    assertEquals("CO3", plan.slots.get(8).co); // A9
                    assertEquals("CO3", plan.slots.get(18).co); // B15a
                } else if ("CAT-2".equals(examType)) {
                    assertEquals("CO3", plan.slots.get(0).co); // A1
                    assertEquals("CO4", plan.slots.get(2).co); // A3
                    assertEquals("CO5", plan.slots.get(6).co); // A7
                    assertEquals("SECOND", plan.slots.get(0).unitHalf);
                    assertEquals("SECOND", plan.slots.get(10).unitHalf); // B11a
                } else {
                    // END_SEM: 2 per unit Part A, 1 per unit Part B
                    assertEquals("CO1", plan.slots.get(0).co);
                    assertEquals("CO2", plan.slots.get(2).co);
                    assertEquals("CO3", plan.slots.get(4).co);
                    assertEquals("CO4", plan.slots.get(6).co);
                    assertEquals("CO5", plan.slots.get(8).co);
                    assertEquals(1, plan.slots.get(10).unit); // B11a
                    assertEquals(5, plan.slots.get(18).unit); // B15a
                }

                // Check K1+K2 <= 40% and K3+ >= 60% via ComplianceReportService
                List<GeneratedSlotResult> mockResults = new ArrayList<>();
                for (PlannedSlot s : plan.slots) {
                    GeneratedSlotResult gr = new GeneratedSlotResult();
                    gr.slot = s;
                    gr.finalValid = true;
                    mockResults.add(gr);
                }
                ComplianceReport rep = complianceService.buildReport(1L, plan, mockResults, 0.85);
                assertTrue(rep.bloomRuleSatisfied, "Bloom 40/60 rule must pass for " + examType + " P" + pattern);
                assertTrue(rep.actualK1K2Percent <= 40.0);
                assertTrue(rep.actualK3PlusPercent >= 60.0);
            }
        }
    }

    @Test
    void testConfirmedVsSuggestedAndThreeYearLookbackInPlanner() {
        Course course = buildSampleCourse("K2");
        HistoricalExam recentExam = new HistoricalExam(2025, "April/May", "QP1", "2025", course);
        HistoricalExam oldExam = new HistoricalExam(2020, "Nov/Dec", "QP0", "2020", course);

        // Heavily covered topic "Asymptotic notations" with CONFIRMED tag in 2025
        HistoricalQuestion qConfirmed = new HistoricalQuestion("1", "Define asymptotic notations.", "A", "CO1", "K1", 2);
        qConfirmed.setHistoricalExam(recentExam);
        qConfirmed.setTagStatus("CONFIRMED");

        // SUGGESTED tag on "Master theorem" in 2025 -> MUST be ignored for coverage statistics
        HistoricalQuestion qSuggested = new HistoricalQuestion("2", "Define Master theorem for recurrences.", "A", "CO1", "K1", 2);
        qSuggested.setHistoricalExam(recentExam);
        qSuggested.setTagStatus("SUGGESTED");

        // CONFIRMED but older than 3 years (2020) -> MUST be ignored for last-3-years stats
        HistoricalQuestion qOld = new HistoricalQuestion("3", "Define Master theorem.", "A", "CO1", "K1", 2);
        qOld.setHistoricalExam(oldExam);
        qOld.setTagStatus("CONFIRMED");

        ExamPlan plan = plannerService.buildPlan(course, "CAT-1", 2, List.of(qConfirmed, qSuggested, qOld), 2026);
        assertEquals(1, plan.confirmedHistoricalCount);
        assertEquals(1, plan.ignoredSuggestedCount);

        // Slot A1 should pick an uncovered (0-count) topic from Unit 1 rather than "Asymptotic notations"
        PlannedSlot a1 = plan.slots.get(0);
        assertFalse(a1.topic.toLowerCase(Locale.ROOT).contains("asymptotic"),
                "Least-covered topic should be chosen ahead of confirmed 2025 'Asymptotic notations', got: " + a1.topic);
        assertEquals(0, a1.historicalCoverageCount);
    }

    @Test
    void testCoursePartAK3OverrideAndRuleRelaxationStep() throws Exception {
        Course courseK3 = buildSampleCourse("K3");
        ExamPlan planK3 = plannerService.buildPlan(courseK3, "CAT-1", 2, Collections.emptyList(), 2026);
        assertTrue(planK3.partAAllowedLevels.contains("K3"));
        assertTrue(planK3.slots.stream().filter(s -> "A".equals(s.part)).anyMatch(s -> "K3".equals(s.bloomLevel)));

        // Load a restrictive blueprint JSON where K1/K2 is the only allowed tier for all slots -> forces 5% step relaxations
        String restrictiveJson = """
        {
          "rules": { "maxK1K2Percent": 40.0, "minK3PlusPercent": 60.0, "relaxStepPercent": 5.0 },
          "blueprints": {
            "CAT-1": {
              "1": {
                "examType": "CAT-1", "pattern": 1, "totalMarks": 100,
                "slots": [
                  { "id": "A1", "part": "A", "qNo": "1", "marks": 20, "unit": 1, "co": "CO1", "allowedKLevels": ["K1"], "subMarksOptions": [[20]] },
                  { "id": "B11a", "part": "B", "qNo": "11.(a)", "marks": 80, "unit": 2, "co": "CO2", "pairId": "B11", "choice": "a", "allowedKLevels": ["K2"], "subMarksOptions": [[40,40]] },
                  { "id": "B11b", "part": "B", "qNo": "11.(b)", "marks": 80, "unit": 2, "co": "CO2", "pairId": "B11", "choice": "b", "allowedKLevels": ["K2"], "subMarksOptions": [[40,40]] }
                ]
              }
            }
          }
        }
        """;
        BlueprintConfigService restrictiveCfg = new BlueprintConfigService(
                new java.io.ByteArrayInputStream(restrictiveJson.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        ExamPlannerService restrictivePlanner = new ExamPlannerService(restrictiveCfg, chromaService);
        ExamPlan relaxed = restrictivePlanner.buildPlan(buildSampleCourse("K2"), "CAT-1", 1, Collections.emptyList(), 2026);
        assertFalse(relaxed.ruleRelaxations.isEmpty(), "Expected 5% step relaxations to be recorded");
        assertEquals(12, relaxed.ruleRelaxations.size()); // 40% -> 100% in 5% steps = 12 steps
        assertEquals(100.0, relaxed.effectiveMaxK1K2Percent);
        assertEquals(0.0, relaxed.effectiveMinK3PlusPercent);
    }

    @Test
    void testDuplicateCalibrationOnRealArchivePairs() {
        double dup1 = ChromaService.computeTextSimilarity(
                "2. List the aggregate functions supported by SQL.",
                "2. Give few SQL Aggregate functions.");
        double dup2 = ChromaService.computeTextSimilarity(
                "List the elements of Greedy strategy.",
                "State the elements of greedy approach.");
        double nonDupRelated = ChromaService.computeTextSimilarity(
                "Define Divide and Conquer approach.",
                "What kinds of problems are solved using divide and conquer approach?");
        double nonDupDistinct = ChromaService.computeTextSimilarity(
                "4. What is BCNF?",
                "(b) Illustrate how to preserve Functional Dependencies during decomposition.");
        double nonDupLocks = ChromaService.computeTextSimilarity(
                "5. State the need for concurrency control.",
                "6. What benefit does strict two-phase locking provide? What disadvantages result?");

        System.out.printf("CALIBRATION (threshold=0.82) | SQL Aggregate dup=%.3f | Greedy elements dup=%.3f | Related non-dup=%.3f | BCNF vs FD=%.3f | Concurrency vs 2PL=%.3f%n",
                dup1, dup2, nonDupRelated, nonDupDistinct, nonDupLocks);

        assertTrue(dup1 >= 0.82, "Real duplicate pair 1 must exceed calibrated 0.82, got " + dup1);
        assertTrue(dup2 >= 0.82, "Real duplicate pair 2 must exceed calibrated 0.82, got " + dup2);
        assertTrue(nonDupRelated < 0.82, "Related non-duplicate must stay below calibrated 0.82, got " + nonDupRelated);
        assertTrue(nonDupDistinct < 0.82, "Distinct pair must stay below calibrated 0.82, got " + nonDupDistinct);
        assertTrue(nonDupLocks < 0.82, "Distinct locking pair must stay below calibrated 0.82, got " + nonDupLocks);
    }

    @Test
    void testValidatorsVerbTierMarksSubpartsPartAAndDuplicates() {
        Course course = buildSampleCourse("K2");

        // 1. Verb violation: "Analyze what an array is" on a K1 slot must FAIL
        PlannedSlot k1Slot = new PlannedSlot();
        k1Slot.id = "A1"; k1Slot.part = "A"; k1Slot.qNo = "1"; k1Slot.marks = 2;
        k1Slot.unit = 1; k1Slot.unitTitle = "Algorithm Analysis"; k1Slot.topic = "Asymptotic notations";
        k1Slot.co = "CO1"; k1Slot.bloomLevel = "K1"; k1Slot.subMarks = List.of(2);

        SlotContent wrongVerb = new SlotContent();
        wrongVerb.stem = "Analyze what asymptotic notations in algorithm analysis are.";
        ValidationResult r1 = validatorService.validateSlot(k1Slot, wrongVerb, Collections.emptyList(), Collections.emptyList(), 0.85);
        assertFalse(r1.valid, "'Analyze...' must fail K1 slot");
        assertTrue(r1.violations.stream().anyMatch(v -> v.toLowerCase(Locale.ROOT).contains("higher tier")));

        // 2. Part A word count (>15 and >20 hard reject), multiple sentences (>1), and subparts
        SlotContent longPartA = new SlotContent();
        longPartA.stem = "Define asymptotic notations carefully across every single algorithm runtime scenario for all input sizes including worst average and best cases in great detail. Explain another sentence here.";
        SubpartItem badSub = new SubpartItem(); badSub.text = "Extra"; badSub.marks = 2;
        longPartA.subparts.add(badSub);
        ValidationResult r2 = validatorService.validateSlot(k1Slot, longPartA, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertFalse(r2.valid);
        assertTrue(r2.violations.stream().anyMatch(v -> v.contains("NO subparts")));
        assertTrue(r2.violations.stream().anyMatch(v -> v.contains("1 sentence")));
        assertTrue(r2.violations.stream().anyMatch(v -> v.contains("word limit exceeded")));

        // 3. Valid Part A (<= 15 words, 1 sentence) passes cleanly
        SlotContent validPartA = new SlotContent();
        validPartA.stem = "Define big-oh asymptotic notation with an example.";
        ValidationResult r3 = validatorService.validateSlot(k1Slot, validPartA, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertTrue(r3.valid, "Expected valid Part A, violations: " + r3.violations);

        // 4. Part B marks & subpart split check (13 marks = 7 + 6 vs invalid 7 + 5)
        PlannedSlot bSlot = new PlannedSlot();
        bSlot.id = "B11a"; bSlot.part = "B"; bSlot.qNo = "11. (a)"; bSlot.marks = 13;
        bSlot.unit = 1; bSlot.unitTitle = "Algorithm Analysis"; bSlot.topic = "Recurrence relations";
        bSlot.co = "CO1"; bSlot.bloomLevel = "K3"; bSlot.pairId = "B11"; bSlot.choice = "a";
        bSlot.subMarks = List.of(7, 6);

        SlotContent badSplit = new SlotContent();
        SubpartItem sp1 = new SubpartItem(); sp1.marks = 7; sp1.text = "Calculate recurrence relation runtime using master theorem.";
        SubpartItem sp2 = new SubpartItem(); sp2.marks = 5; sp2.text = "Demonstrate substitution method.";
        badSplit.subparts = List.of(sp1, sp2);
        ValidationResult r4 = validatorService.validateSlot(bSlot, badSplit, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertFalse(r4.valid);
        assertTrue(r4.violations.stream().anyMatch(v -> v.contains("sum (12)")));

        // 5. Pair parity validator
        PlannedSlot bSlotB = new PlannedSlot();
        bSlotB.id = "B11b"; bSlotB.part = "B"; bSlotB.qNo = "11. (b)"; bSlotB.marks = 13;
        bSlotB.unit = 1; bSlotB.co = "CO1"; bSlotB.bloomLevel = "K4"; // mismatch K4 vs K3
        bSlotB.pairId = "B11"; bSlotB.choice = "b"; bSlotB.subMarks = List.of(8, 5); // mismatch [8,5] vs [7,6]
        List<String> pairErrs = validatorService.validatePairConsistency(bSlot, badSplit, bSlotB, badSplit);
        assertEquals(2, pairErrs.size());

        // 6. Duplicate detection against accepted paper question and archive
        List<String> accepted = List.of("Define big-oh asymptotic notation with an example.");
        SlotContent dupPartA = new SlotContent();
        dupPartA.stem = "State big-oh asymptotic notation with an example.";
        ValidationResult rDup = validatorService.validateSlot(k1Slot, dupPartA, Collections.emptyList(), accepted, 0.82);
        assertFalse(rDup.valid, "Expected duplicate rejection");
        assertTrue(rDup.maxSimilarity >= 0.82);

        // 7. Render HTML includes data-slot, right-aligned flex marks, and structured table without raw HTML
        SlotContent tableSlot = new SlotContent();
        tableSlot.stem = "";
        SubpartItem t1 = new SubpartItem(); t1.marks = 7; t1.text = "Calculate recurrence relation edge weights.";
        SubpartItem t2 = new SubpartItem(); t2.marks = 6; t2.text = "Find total MST weight.";
        tableSlot.subparts = List.of(t1, t2);
        SlotTable tbl = new SlotTable();
        tbl.headers = List.of("Edge", "Weight");
        tbl.rows = List.of(List.of("A-B", "4"), List.of("B-C", "2"));
        tableSlot.table = tbl;

        GeneratedSlotResult gRes = new GeneratedSlotResult();
        gRes.slot = bSlot;
        gRes.content = tableSlot;
        gRes.finalValid = true;
        ExamPlan p = plannerService.buildPlan(course, "CAT-1", 2, Collections.emptyList(), 2026);
        String html = templateBuilder.renderPartHtmlFromSlots(p, List.of(gRes), "B");
        assertTrue(html.contains("data-slot=\"B11a\""));
        assertTrue(html.contains("data-slot-group=\"Q11\""));
        assertTrue(html.contains("(i)"));
        assertTrue(html.contains("(7)"));
        assertTrue(html.contains("data-subpart-marks=\"true\""));
        assertTrue(html.contains("A-B"));
    }

    @Test
    void testAnnaUniversityBrevityAnswerLeakSanitizerAndOverlapRules() {
        PlannedSlot partASlot = new PlannedSlot();
        partASlot.id = "A1"; partASlot.part = "A"; partASlot.qNo = "1"; partASlot.marks = 2;
        partASlot.unit = 1; partASlot.unitTitle = "Distributed Systems"; partASlot.topic = "global state";
        partASlot.co = "CO1"; partASlot.bloomLevel = "K1"; partASlot.subMarks = List.of(2);

        // 1. Reject 60-word Part A
        SlotContent sixtyWords = new SlotContent();
        sixtyWords.stem = "Define global state and " + "word ".repeat(56) + "end.";
        ValidationResult r60 = validatorService.validateSlot(partASlot, sixtyWords, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertFalse(r60.valid, "60-word Part A must be rejected");
        assertTrue(r60.violations.stream().anyMatch(v -> v.toLowerCase(Locale.ROOT).contains("hard word limit")));

        // 2. Reject Part B sub-part that restates the other sub-part (>60% overlap) or includes non-empty stem
        PlannedSlot partBSub = new PlannedSlot();
        partBSub.id = "B11a"; partBSub.part = "B"; partBSub.qNo = "11. (a)"; partBSub.marks = 13;
        partBSub.unit = 1; partBSub.unitTitle = "Distributed Systems"; partBSub.topic = "snapshot algorithm";
        partBSub.co = "CO1"; partBSub.bloomLevel = "K2"; partBSub.pairId = "B11"; partBSub.choice = "a";
        partBSub.subMarks = List.of(7, 6);

        SlotContent repeatedSub = new SlotContent();
        repeatedSub.stem = "Repeated background stem about snapshot algorithm.";
        SubpartItem rSp1 = new SubpartItem(); rSp1.marks = 7; rSp1.text = "Explain Chandy Lamport snapshot algorithm for global state.";
        SubpartItem rSp2 = new SubpartItem(); rSp2.marks = 6; rSp2.text = "Describe Chandy Lamport snapshot algorithm in global state.";
        repeatedSub.subparts = List.of(rSp1, rSp2);
        ValidationResult rRep = validatorService.validateSlot(partBSub, repeatedSub, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertFalse(rRep.valid);
        assertTrue(rRep.violations.stream().anyMatch(v -> v.contains("stem must be empty")));
        assertTrue(rRep.violations.stream().anyMatch(v -> v.contains("repeats")));

        // 3. Reject sub-part containing "also known as" (answer leak)
        SlotContent leakSub = new SlotContent();
        leakSub.stem = "";
        SubpartItem lSp1 = new SubpartItem(); lSp1.marks = 7; lSp1.text = "Explain snapshot algorithm also known as Chandy Lamport.";
        SubpartItem lSp2 = new SubpartItem(); lSp2.marks = 6; lSp2.text = "Summarize marker messages in channels.";
        leakSub.subparts = List.of(lSp1, lSp2);
        ValidationResult rLeak = validatorService.validateSlot(partBSub, leakSub, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertFalse(rLeak.valid);
        assertTrue(rLeak.violations.stream().anyMatch(v -> v.contains("also known as")));

        // 4. Reject corrupted token "disadv0011ts"
        SlotContent corrupt = new SlotContent();
        corrupt.stem = "Define global state and its disadv0011ts.";
        ValidationResult rCor = validatorService.validateSlot(partASlot, corrupt, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertFalse(rCor.valid);
        assertTrue(rCor.violations.stream().anyMatch(v -> v.contains("disadv0011ts")));

        // 5. Sanitizer strips leading "i " / "(i)" and inline "(8)" without rejecting
        String stripped1 = validatorService.sanitizeQuestionText("i Discuss snapshot algorithm in distributed systems (8)");
        assertEquals("Discuss snapshot algorithm in distributed systems", stripped1);
        String stripped2 = validatorService.sanitizeQuestionText("ii. Explain marker rules [6 marks]");
        assertEquals("Explain marker rules", stripped2);
    }

    @Test
    void testInstructionParserAndQuestionQualityRules() {
        InstructionParser parser = new InstructionParser();

        // 1. Single 16-mark instruction parsing
        ParsedInstruction dSingle = parser.parse("change 13 a to a single 16 mark question", 13, List.of(7, 6));
        assertEquals("SINGLE", dSingle.shape);
        assertEquals(16, dSingle.marks);

        // 2. Explicit split + K4 + table parsing
        ParsedInstruction dSplit = parser.parse("make this a two part 8+8 question in K4 with a table", 16, List.of(16));
        assertEquals("SPLIT", dSplit.shape);
        assertEquals(List.of(8, 8), dSplit.subMarks);
        assertEquals("K4", dSplit.kLevel);
        assertTrue(dSplit.addTable);

        // 3. InstructionSatisfied: returning subparts for a SINGLE instruction must FAIL
        PlannedSlot single16 = new PlannedSlot();
        single16.id = "B13a"; single16.part = "B"; single16.qNo = "13. (a)";
        single16.marks = 16; single16.unit = 2; single16.unitTitle = "Data Wrangling";
        single16.topic = "outlier detection"; single16.co = "CO2";
        single16.bloomLevel = "K2"; single16.subMarks = List.of(16);

        SlotContent wrongSubparts = new SlotContent();
        wrongSubparts.stem = "";
        SubpartItem ws1 = new SubpartItem(); ws1.marks = 10; ws1.text = "Explain outlier detection steps.";
        SubpartItem ws2 = new SubpartItem(); ws2.marks = 6; ws2.text = "Describe z-score.";
        wrongSubparts.subparts = List.of(ws1, ws2);
        ValidationResult rSingleFail = validatorService.validateSlot(
                single16, wrongSubparts, Collections.emptyList(), Collections.emptyList(), 0.82, false, dSingle);
        assertFalse(rSingleFail.valid, "Subparts must fail a SINGLE instruction");

        // 4. Depth by marks: short verb ("Define") or <14 words fails 16-mark single item
        SlotContent shallowSingle = new SlotContent();
        shallowSingle.stem = "Define outlier detection.";
        ValidationResult rShallow = validatorService.validateSlot(
                single16, shallowSingle, Collections.emptyList(), Collections.emptyList(), 0.82, false, dSingle);
        assertFalse(rShallow.valid);
        assertTrue(rShallow.violations.stream().anyMatch(v -> v.contains("too short")));
        assertTrue(rShallow.violations.stream().anyMatch(v -> v.toLowerCase(Locale.ROOT).contains("short-answer verb")));

        // 5. Proper 16-mark single question (>= 14 words, long-answer verb) passes cleanly
        SlotContent deepSingle = new SlotContent();
        deepSingle.stem = "Explain outlier detection techniques using interquartile range and clustering approaches for noisy numerical datasets.";
        ValidationResult rDeep = validatorService.validateSlot(
                single16, deepSingle, Collections.emptyList(), Collections.emptyList(), 0.82, false, dSingle);
        assertTrue(rDeep.valid, "Valid single 16-mark stem failed: " + rDeep.violations);

        // 6. No pasted headings: colon or trailing Overview fails
        PlannedSlot a1 = new PlannedSlot();
        a1.id = "A1"; a1.part = "A"; a1.qNo = "1"; a1.marks = 2;
        a1.unit = 1; a1.unitTitle = "Data Science Process"; a1.topic = "Data Science Process";
        a1.co = "CO1"; a1.bloomLevel = "K1"; a1.subMarks = List.of(2);

        SlotContent headingStem = new SlotContent();
        headingStem.stem = "Define Data Science Process: Overview.";
        ValidationResult rHeading = validatorService.validateSlot(
                a1, headingStem, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertFalse(rHeading.valid);
        assertTrue(rHeading.violations.stream().anyMatch(v -> v.contains("colon") || v.contains("heading")));

        // 7. Phantom data & Numerical K3 >= 3 row table requirement
        PlannedSlot k3Num = new PlannedSlot();
        k3Num.id = "B14a"; k3Num.part = "B"; k3Num.qNo = "14. (a)";
        k3Num.marks = 16; k3Num.unit = 2; k3Num.unitTitle = "Statistics";
        k3Num.topic = "correlation coefficient"; k3Num.co = "CO2";
        k3Num.bloomLevel = "K3"; k3Num.subMarks = List.of(16);

        SlotContent phantomData = new SlotContent();
        phantomData.stem = "Calculate Karl Pearson correlation coefficient for the given data points across X and Y observations.";
        ValidationResult rPhantom = validatorService.validateSlot(
                k3Num, phantomData, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertFalse(rPhantom.valid);
        assertTrue(rPhantom.violations.stream().anyMatch(v -> v.contains("Phantom data") || v.contains("without providing an actual table")));
        assertTrue(rPhantom.violations.stream().anyMatch(v -> v.contains("at least 3 data rows")));

        // Attach a real 3-row table -> passes cleanly
        SlotTable realTbl = new SlotTable();
        realTbl.headers = List.of("X", "Y");
        realTbl.rows = List.of(List.of("10", "12"), List.of("15", "18"), List.of("20", "24"));
        phantomData.table = realTbl;
        ValidationResult rRealTbl = validatorService.validateSlot(
                k3Num, phantomData, Collections.emptyList(), Collections.emptyList(), 0.82);
        assertTrue(rRealTbl.valid, "Expected numerical K3 with 3-row table to pass, got: " + rRealTbl.violations);

        // 8. Split subparts starting with same verb fail + Planner populates 2 distinct subtopics
        Course sample = buildSampleCourse("K2");
        ExamPlan p = plannerService.buildPlan(sample, "CAT-1", 2, Collections.emptyList(), 2026);
        p.slots.stream()
                .filter(s -> s.subMarks != null && s.subMarks.size() > 1)
                .forEach(s -> {
                    assertEquals(s.subMarks.size(), s.subtopics.size(), "Split slot " + s.id + " must have distinct subtopics");
                    assertNotEquals(s.subtopics.get(0), s.subtopics.get(1));
                });

        // 9. Header HTML puts 26mm logo in top-left corner, spellcheck="false", and QP code box
        String hdrHtml = templateBuilder.buildExamHeaderHtml(
                "Nandha College of Technology",
                "Autonomous",
                "/logo.png",
                13,
                "B.E. / B.Tech. DEGREE EXAMINATIONS",
                "CAT-1",
                "CSE",
                "III / V",
                "CS3352 Foundations of Data Science",
                "2026-12-23",
                "FN",
                "3 Hours",
                "100",
                "2026-27",
                "CS3352-CAT1-DEC26-01"
        );
        assertTrue(hdrHtml.contains("nx-hdr-logo-corner"));
        assertTrue(hdrHtml.contains("spellcheck=\"false\""));
        assertTrue(hdrHtml.contains("CS3352-CAT1-DEC26-01"));
    }
}
