package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.service.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ChatEditSafetyUnitTest {

    private ExamPlan samplePlan() {
        ExamPlan plan = new ExamPlan();
        plan.courseId = "CS3301";
        plan.courseName = "Data Structures";
        plan.examType = "END_SEM";
        plan.pattern = 2;
        plan.totalMarks = 100;

        for (int i = 1; i <= 10; i++) {
            PlannedSlot a = new PlannedSlot();
            a.id = "A" + i;
            a.part = "A";
            a.qNo = String.valueOf(i);
            a.marks = 2;
            a.unit = ((i - 1) / 2) + 1;
            a.co = "CO" + a.unit;
            a.bloomLevel = (i % 2 == 0) ? "K2" : "K1";
            a.subMarks = List.of(2);
            a.topic = "Unit " + a.unit + " topic " + i;
            plan.slots.add(a);
        }
        for (int q = 11; q <= 15; q++) {
            int unit = q - 10;
            for (String ch : List.of("a", "b")) {
                PlannedSlot b = new PlannedSlot();
                b.id = "B" + q + ch;
                b.part = "B";
                b.qNo = q + ". (" + ch + ")";
                b.marks = 13;
                b.unit = unit;
                b.co = "CO" + unit;
                b.pairId = "B" + q;
                b.choice = ch;
                b.bloomLevel = "K3";
                b.subMarks = List.of(13);
                b.topic = unit == 2 ? "Hashing and Trees" : ("Topic " + q + ch);
                b.subTopic = unit == 2 ? ("a".equals(ch) ? "Open Addressing" : "AVL Trees") : b.topic;
                plan.slots.add(b);
            }
        }
        return plan;
    }

    @Test
    void testInstructionParserActionsAndMultiSlotCap() {
        InstructionParser parser = new InstructionParser();
        ExamPlan plan = samplePlan();

        // Natural change phrases never fall back to KEEP
        assertEquals(EditAction.NEW_QUESTION, parser.parseIntent("change this", "B11a", plan).action);
        assertEquals(EditAction.NEW_QUESTION, parser.parseIntent("another question please", "B11a", plan).action);
        assertEquals(EditAction.REPLACE_TOPIC, parser.parseIntent("make it about hashing", "B12a", plan).action);
        assertTrue(parser.parseIntent("make it about hashing", "B12a", plan).constraints.topicKeywords.stream()
                .anyMatch(k -> k.toLowerCase(Locale.ROOT).contains("hashing")));

        EditIntent verbSwap = parser.parseIntent("use compare instead of explain", "B12a", plan);
        assertEquals(EditAction.CHANGE_VERB, verbSwap.action);
        assertEquals("compare", verbSwap.constraints.verb);
        assertTrue(verbSwap.constraints.mustExclude.contains("explain"));

        EditIntent unitOv = parser.parseIntent("from unit 3 make it numerical with mm values", "B12a", plan);
        assertEquals(3, unitOv.constraints.unitOverride);
        assertTrue(unitOv.constraints.numerical);

        assertEquals(EditAction.SHORTEN, parser.parseIntent("make this shorter under 15 words", "B11a", plan).action);
        assertEquals(15, parser.parseIntent("make this shorter under 15 words", "B11a", plan).constraints.maxWords);
        assertEquals(EditAction.ADD_TABLE, parser.parseIntent("add a table", "B12a", plan).action);
        assertEquals(EditAction.REMOVE_TABLE, parser.parseIntent("remove table", "B12a", plan).action);

        // KEEP only on explicit leave/keep; UNKNOWN on vague/missing target
        assertEquals(EditAction.KEEP, parser.parseIntent("keep it unchanged", "B11a", plan).action);
        EditIntent unk = parser.parseIntent("hmm do something", "B11a", plan);
        assertEquals(EditAction.UNKNOWN, unk.action);
        assertNotNull(unk.clarifyingQuestion);

        EditIntent missingTarget = parser.parseIntent("make it harder", null, plan);
        assertEquals(EditAction.UNKNOWN, missingTarget.action);
        assertTrue(missingTarget.targetSlots.isEmpty());

        // Multi-slot parsing + cap of 6
        EditIntent pairMulti = parser.parseIntent("change Q11a and Q12b", null, plan);
        assertEquals(List.of("B11a", "B12b"), pairMulti.targetSlots);

        EditIntent partBMany = parser.parseIntent("regenerate all of Part B", null, plan);
        assertEquals(6, partBMany.targetSlots.size());
        assertTrue(partBMany.requestedMoreThanCap);
    }

    @Test
    void testSatisfactionCheckerRejectsUnchangedAndEnforcesSubTopicVerbShorten() {
        BlueprintConfigService bp = new BlueprintConfigService();
        ExamSlotValidatorService validator = new ExamSlotValidatorService(bp, new ChromaService());
        InstructionSatisfactionChecker checker = new InstructionSatisfactionChecker(validator, bp);
        InstructionParser parser = new InstructionParser();
        ExamPlan plan = samplePlan();

        PlannedSlot slot = plan.slots.stream().filter(s -> "B12a".equals(s.id)).findFirst().orElseThrow();
        SlotContent before = new SlotContent();
        before.stem = "Solve the linear probing collision sequence for keys 12, 22, 32, 42 using hashing modulo ten table.";

        // 1. Identical text fails CHANGED
        EditIntent newQIntent = parser.parseIntent("change this question", "B12a", plan);
        ParsedInstruction newQDir = parser.parse("change this question", 13, List.of(13), "B12a", plan);
        CheckReport identicalRep = checker.checkCandidate(
                newQIntent, newQDir, slot, slot, before, before,
                Collections.emptyList(), Collections.emptyList(), Collections.emptySet(),
                List.of("Open Addressing", "AVL Trees"), Collections.emptyList(), 0.82);
        assertFalse(identicalRep.allPassed);
        assertTrue(identicalRep.failedCodes.contains("CHANGED"));

        // 2. SHORTEN enforces >= 20% word reduction
        SlotContent stillLong = new SlotContent();
        stillLong.stem = "Solve linear probing collision resolution sequence for integer keys 12, 22, 32, 42 using modular hash table size ten.";
        EditIntent shortenIntent = parser.parseIntent("make this shorter", "B12a", plan);
        ParsedInstruction shortenDir = parser.parse("make this shorter", 13, List.of(13), "B12a", plan);
        CheckReport shortenFail = checker.checkCandidate(
                shortenIntent, shortenDir, slot, slot, before, stillLong,
                Collections.emptyList(), Collections.emptyList(), Collections.emptySet(),
                List.of("Open Addressing", "AVL Trees"), Collections.emptyList(), 0.82);
        assertFalse(shortenFail.allPassed);
        assertTrue(shortenFail.failedCodes.contains("CHANGED"));

        // 3. Same-part subTopic collision rejected on REPLACE_TOPIC
        EditIntent topicIntent = parser.parseIntent("make it about trees", "B12a", plan);
        ParsedInstruction topicDir = parser.parse("make it about trees", 13, List.of(13), "B12a", plan);
        SlotContent collidesAvl = new SlotContent();
        collidesAvl.stem = "Construct a balanced binary search AVL trees structure step by step after inserting sorted numeric keys cleanly.";
        CheckReport subTopicFail = checker.checkCandidate(
                topicIntent, topicDir, slot, slot, before, collidesAvl,
                Collections.emptyList(), Collections.emptyList(), Set.of("avl trees"),
                List.of("Open Addressing", "AVL Trees"), Collections.emptyList(), 0.82);
        assertFalse(subTopicFail.allPassed);
        assertTrue(subTopicFail.failedCodes.contains("SUBTOPIC"));
    }

    @Test
    void testChatLoopRetriesProgressiveTempAndReturnsHonestFailed() {
        BlueprintConfigService bp = new BlueprintConfigService();
        ExamSlotValidatorService validator = new ExamSlotValidatorService(bp, new ChromaService());
        List<Double> seenTemps = new ArrayList<>();

        NemotronService alwaysEchoStub = new NemotronService() {
            @Override
            public String generateStructuredJson(String sys, String usr, Map<String, Object> schema,
                                                 String modelOverride, Double tempOverride, Integer numPredict) {
                seenTemps.add(tempOverride);
                // Keeps echoing old text -> CHANGED must fail on all 4 attempts, never passing!
                return "{\"stem\":\"Solve linear probing hash collisions for keys 12, 22, 32.\",\"table\":null}";
            }
        };

        ExamSlotGeneratorService gen = new ExamSlotGeneratorService(alwaysEchoStub, validator, bp, new InstructionParser());
        ExamPlan plan = samplePlan();
        PlannedSlot slot = plan.slots.stream().filter(s -> "B12a".equals(s.id)).findFirst().orElseThrow();
        SlotContent current = new SlotContent();
        current.stem = "Solve linear probing hash collisions for keys 12, 22, 32.";

        InstructionParser parser = new InstructionParser();
        EditIntent intent = parser.parseIntent("change this question", "B12a", plan);
        ParsedInstruction dir = parser.parse("change this question", 13, List.of(13), "B12a", plan);

        GeneratedSlotResult res = gen.generateChatEditWithGuards(
                "Data Structures", slot, intent, dir,
                Collections.emptyList(), Collections.emptyList(), Collections.emptySet(),
                List.of("Open Addressing", "AVL Trees"), Collections.emptyList(),
                current, null, null, 777L);

        assertEquals(List.of(0.3, 0.5, 0.7, 0.8), seenTemps);
        assertEquals("FAILED", res.status);
        assertFalse(res.finalValid);
        assertNull(res.content); // Never presents unchanged text as new proposal
        assertTrue(res.honestMessage.contains("CO2") && res.honestMessage.contains("K3"));
        assertTrue(res.failedCheckCodes.contains("CHANGED"));
    }

    @Test
    void testSlotLockGuardProtectsLocksAndWarnsOnUnitOverride() {
        BlueprintConfigService bp = new BlueprintConfigService();
        SlotLockGuard guard = new SlotLockGuard(bp);
        InstructionParser parser = new InstructionParser();
        ExamPlan plan = samplePlan();
        PlannedSlot b12a = plan.slots.stream().filter(s -> "B12a".equals(s.id)).findFirst().orElseThrow();

        // Normal rewrite preserves unit, CO, K level, marks, part
        ParsedInstruction normal = parser.parse("replace this question", b12a.marks, b12a.subMarks, "B12a", plan);
        PlannedSlot guarded = guard.enforceLocksAndBuildTarget(b12a, normal, null);
        assertEquals(b12a.unit, guarded.unit);
        assertEquals(b12a.co, guarded.co);
        assertEquals(b12a.bloomLevel, guarded.bloomLevel);
        assertEquals(b12a.marks, guarded.marks);
        assertEquals(b12a.part, guarded.part);

        // Explicit unit override changes CO & requires confirmation with coverage warning
        ParsedInstruction unitChange = parser.parse("change this from unit 4", b12a.marks, b12a.subMarks, "B12a", plan);
        PlannedSlot overridden = guard.enforceLocksAndBuildTarget(b12a, unitChange, List.of("Graphs"));
        assertEquals(4, overridden.unit);
        assertEquals("CO4", overridden.co);

        CoverageImpact impact = guard.computeCoverageImpact(plan, b12a, overridden, 0.1, 0.82, List.of("Topic: A -> B"));
        assertTrue(impact.requiresConfirmation);
        assertTrue(impact.breaksCoverage);
        assertNotNull(impact.warning);
    }
}
