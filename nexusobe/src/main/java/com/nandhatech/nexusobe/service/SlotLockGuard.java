package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Protects unit, CO, K-level, marks, and part locks during chat edits,
 * requiring explicit confirmation + coverage impact display when unitOverride changes CO distribution.
 */
@Service
public class SlotLockGuard {

    private final BlueprintConfigService blueprintConfigService;

    @Autowired
    public SlotLockGuard(BlueprintConfigService blueprintConfigService) {
        this.blueprintConfigService = blueprintConfigService;
    }

    public PlannedSlot enforceLocksAndBuildTarget(PlannedSlot baseSlot,
                                                  ParsedInstruction parsed,
                                                  List<String> unitTopicsOverride) {
        PlannedSlot copy = new PlannedSlot();
        copy.id = baseSlot.id;
        copy.part = baseSlot.part;
        copy.qNo = baseSlot.qNo;
        copy.marks = baseSlot.marks; // Marks, part stay locked unless explicit split/merge preserves total
        copy.pairId = baseSlot.pairId;
        copy.choice = baseSlot.choice;
        copy.unitHalf = baseSlot.unitHalf != null ? baseSlot.unitHalf : "FULL";
        copy.historicalCoverageCount = baseSlot.historicalCoverageCount;
        copy.allowedKLevels = baseSlot.allowedKLevels != null ? new ArrayList<>(baseSlot.allowedKLevels) : new ArrayList<>();
        copy.styleExamples = baseSlot.styleExamples != null ? new ArrayList<>(baseSlot.styleExamples) : new ArrayList<>();
        copy.avoidQuestions = baseSlot.avoidQuestions != null ? new ArrayList<>(baseSlot.avoidQuestions) : new ArrayList<>();

        EditIntent intent = parsed != null ? parsed.intent : null;
        EditConstraints c = intent != null ? intent.constraints : null;

        // Unit & CO lock: only change when user explicitly asked for a different unit (unitOverride)
        if (c != null && c.unitOverride != null && c.unitOverride >= 1 && c.unitOverride <= 5) {
            copy.unit = c.unitOverride;
            copy.co = "CO" + c.unitOverride;
        } else {
            copy.unit = baseSlot.unit;
            copy.co = baseSlot.co;
        }

        // K-level lock: allow EASIER/HARDER/explicit K[1-6] inside bounds when requested, else preserve locked K
        String resolvedK = baseSlot.bloomLevel;
        if (parsed != null && parsed.kLevel != null && !parsed.kLevel.isBlank()) {
            resolvedK = parsed.kLevel.toUpperCase(Locale.ROOT);
        } else if (c != null && c.kLevelDelta != null && c.kLevelDelta != 0) {
            int cur = parseTier(baseSlot.bloomLevel);
            int shifted = Math.max(1, Math.min(6, cur + c.kLevelDelta));
            resolvedK = "K" + shifted;
        }
        copy.bloomLevel = resolvedK;

        // Shape changes preserve slot total marks
        if (parsed != null && "SINGLE".equals(parsed.shape)) {
            copy.subMarks = List.of(copy.marks);
        } else if (parsed != null && "SPLIT".equals(parsed.shape)) {
            if (parsed.subMarks != null && parsed.subMarks.size() > 1
                    && parsed.subMarks.stream().mapToInt(Integer::intValue).sum() == copy.marks) {
                copy.subMarks = new ArrayList<>(parsed.subMarks);
            } else {
                copy.subMarks = new ArrayList<>(baseSlot.subMarks);
            }
        } else {
            copy.subMarks = baseSlot.subMarks != null && !baseSlot.subMarks.isEmpty()
                    ? new ArrayList<>(baseSlot.subMarks)
                    : List.of(copy.marks);
        }

        copy.unitTitle = baseSlot.unitTitle;
        if (c != null && !c.topicKeywords.isEmpty()) {
            copy.topic = String.join(" ", c.topicKeywords);
        } else if (unitTopicsOverride != null && !unitTopicsOverride.isEmpty()) {
            copy.topic = unitTopicsOverride.get(0);
        } else {
            copy.topic = baseSlot.topic;
        }
        copy.subTopic = baseSlot.subTopic;
        copy.subtopics = baseSlot.subtopics != null ? new ArrayList<>(baseSlot.subtopics) : new ArrayList<>();
        if (copy.subMarks.size() > 1 && copy.subtopics.size() < 2 && copy.topic != null) {
            copy.subtopics.clear();
            copy.subtopics.add(copy.topic);
            copy.subtopics.add(copy.topic + " design and application");
        }
        return copy;
    }

    public CoverageImpact computeCoverageImpact(ExamPlan plan,
                                                PlannedSlot originalSlot,
                                                PlannedSlot proposedSlot,
                                                double maxSimilarity,
                                                double duplicateThreshold,
                                                List<String> changedChips) {
        CoverageImpact impact = new CoverageImpact();
        if (changedChips != null) {
            impact.changedChips.addAll(changedChips);
        }
        BlueprintRules rules = blueprintConfigService.getRules();

        Map<String, PlannedSlot> afterSlots = new LinkedHashMap<>();
        if (plan != null && plan.slots != null) {
            for (PlannedSlot s : plan.slots) {
                if (s != null) {
                    afterSlots.put(s.id, Objects.equals(s.id, proposedSlot.id) ? proposedSlot : s);
                }
            }
        } else if (proposedSlot != null) {
            afterSlots.put(proposedSlot.id, proposedSlot);
        }

        Set<String> countedPairs = new HashSet<>();
        int totalMarks = 0;
        int k12Marks = 0;
        for (PlannedSlot s : afterSlots.values()) {
            boolean countable = s.pairId == null || s.pairId.isBlank() || countedPairs.add(s.pairId);
            if (!countable) continue;
            totalMarks += s.marks;
            if ("K1".equalsIgnoreCase(s.bloomLevel) || "K2".equalsIgnoreCase(s.bloomLevel)) {
                k12Marks += s.marks;
            }
            if (s.co != null && !s.co.isBlank()) {
                impact.marksPerCo.merge(s.co, s.marks, Integer::sum);
            }
        }

        if (totalMarks > 0) {
            impact.k1k2Percent = Math.round((k12Marks * 1000.0) / totalMarks) / 10.0;
            impact.k3PlusPercent = Math.round(((totalMarks - k12Marks) * 1000.0) / totalMarks) / 10.0;
        }
        double maxRule = plan != null && plan.effectiveMaxK1K2Percent > 0 ? plan.effectiveMaxK1K2Percent : rules.maxK1K2Percent;
        double minRule = plan != null && plan.effectiveMinK3PlusPercent > 0 ? plan.effectiveMinK3PlusPercent : rules.minK3PlusPercent;
        impact.bloomRuleSatisfied = impact.k1k2Percent <= maxRule + 1e-6 && impact.k3PlusPercent >= minRule - 1e-6;
        impact.duplicateCount = maxSimilarity >= duplicateThreshold ? 1 : 0;

        boolean unitChanged = originalSlot != null && proposedSlot != null && originalSlot.unit != proposedSlot.unit;
        if (unitChanged) {
            impact.requiresConfirmation = true;
            impact.breaksCoverage = true;
            impact.warning = String.format(Locale.ROOT,
                    "Unit override (Unit %d %s \u2192 Unit %d %s) changes CO mark distribution.",
                    originalSlot.unit, originalSlot.co, proposedSlot.unit, proposedSlot.co);
        } else if (!impact.bloomRuleSatisfied) {
            impact.breaksCoverage = true;
            impact.requiresConfirmation = true;
            impact.warning = String.format(Locale.ROOT,
                    "Bloom shift pushes K1+K2 to %.1f%% (limit \u2264%.0f%%).", impact.k1k2Percent, maxRule);
        }
        return impact;
    }

    private int parseTier(String k) {
        if (k == null || k.length() < 2) return 2;
        try {
            return Integer.parseInt(k.replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return 2;
        }
    }
}
