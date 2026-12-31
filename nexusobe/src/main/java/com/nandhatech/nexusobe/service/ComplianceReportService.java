package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class ComplianceReportService {

    private final ExamSlotValidatorService validatorService;

    public ComplianceReportService() {
        this.validatorService = null;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ComplianceReportService(ExamSlotValidatorService validatorService) {
        this.validatorService = validatorService;
    }

    public ComplianceReport buildReport(Long examId,
                                        ExamPlan plan,
                                        List<GeneratedSlotResult> results,
                                        double duplicateThreshold) {
        ComplianceReport report = new ComplianceReport();
        report.examId = examId;
        report.examType = plan != null ? plan.examType : "";
        report.pattern = plan != null ? plan.pattern : 1;
        report.courseId = plan != null ? plan.courseId : "";
        report.duplicateThresholdUsed = duplicateThreshold;
        report.maxK1K2PercentRule = plan != null ? plan.effectiveMaxK1K2Percent : 40.0;
        report.minK3PlusPercentRule = plan != null ? plan.effectiveMinK3PlusPercent : 60.0;
        if (plan != null && plan.ruleRelaxations != null) {
            report.relaxations.addAll(plan.ruleRelaxations);
        }

        for (int k = 1; k <= 6; k++) {
            report.marksPerBloom.put("K" + k, 0);
            report.percentPerBloom.put("K" + k, 0.0);
        }

        // Track logical marks once per standalone slot or (a)/(b) pair
        Set<String> countedPairs = new HashSet<>();
        int totalMarks = 0;
        Map<String, List<Integer>> wordsPerPart = new LinkedHashMap<>();

        for (GeneratedSlotResult res : results) {
            if (res == null || res.slot == null) continue;
            PlannedSlot s = res.slot;
            if (report.modelUsed == null && res.modelUsed != null) {
                report.modelUsed = res.modelUsed;
            }

            int wc = countWords(res.content);
            String pKey = s.part != null ? s.part.toUpperCase(Locale.ROOT) : "A";
            wordsPerPart.computeIfAbsent(pKey, k -> new ArrayList<>()).add(wc);

            SlotComplianceSummary summary = new SlotComplianceSummary();
            summary.slotId = s.id;
            summary.part = s.part;
            summary.qNo = s.qNo;
            summary.unit = s.unit;
            summary.co = s.co;
            summary.bloomLevel = s.bloomLevel;
            summary.marks = s.marks;
            summary.subMarks = s.subMarks;
            summary.topic = s.topic;
            summary.attempts = res.totalAttempts;
            summary.finalValid = res.finalValid;
            summary.needsReview = res.needsReview || res.translationNeedsReview;
            summary.translationNeedsReview = res.translationNeedsReview;
            summary.translationVerified = res.content != null && res.content.translationVerified;
            summary.translationReason = res.translationReason;
            summary.maxSimilarity = res.maxSimilarity;
            summary.matchedDuplicate = res.matchedDuplicate;
            summary.wordCount = wc;
            if (res.attemptLogs != null && !res.attemptLogs.isEmpty()) {
                SlotAttemptLog last = res.attemptLogs.get(res.attemptLogs.size() - 1);
                summary.violations = new ArrayList<>(last.violations);
            }
            if (res.translationNeedsReview && res.translationReason != null && !res.translationReason.isBlank()) {
                summary.violations.add(res.translationReason);
            }
            if (validatorService != null && validatorService.hasNumericDataMissingWarning(res.content)) {
                summary.warningCodes.add("NUMERIC_DATA_MISSING");
                summary.warnings.add("Calculation question has fewer than two given values with units and no figure — add data or attach a figure.");
            }
            report.slotLogs.add(summary);

            if (res.needsReview || res.translationNeedsReview) {
                report.needsReviewCount++;
            }
            if (res.maxSimilarity >= duplicateThreshold) {
                report.duplicateCount++;
            }

            boolean isCountableLogical = s.pairId == null || s.pairId.isBlank() || countedPairs.add(s.pairId);
            if (isCountableLogical) {
                totalMarks += s.marks;
                String bl = s.bloomLevel != null ? s.bloomLevel.toUpperCase(Locale.ROOT) : "K1";
                report.marksPerBloom.merge(bl, s.marks, Integer::sum);
                if (s.co != null && !s.co.isBlank()) {
                    report.marksPerCo.merge(s.co, s.marks, Integer::sum);
                }
                report.unitCoverage.merge(s.unit, 1, Integer::sum);
            }
        }

        for (Map.Entry<String, List<Integer>> wp : wordsPerPart.entrySet()) {
            List<Integer> list = wp.getValue();
            if (list.isEmpty()) continue;
            double avg = list.stream().mapToInt(Integer::intValue).average().orElse(0.0);
            int max = list.stream().mapToInt(Integer::intValue).max().orElse(0);
            report.avgWordsPerPart.put(wp.getKey(), Math.round(avg * 10.0) / 10.0);
            report.maxWordsPerPart.put(wp.getKey(), max);
        }

        report.totalMarks = totalMarks;
        int k12 = report.marksPerBloom.getOrDefault("K1", 0) + report.marksPerBloom.getOrDefault("K2", 0);
        int k3Plus = totalMarks - k12;

        if (totalMarks > 0) {
            for (int k = 1; k <= 6; k++) {
                String key = "K" + k;
                double pct = Math.round((report.marksPerBloom.get(key) * 1000.0) / totalMarks) / 10.0;
                report.percentPerBloom.put(key, pct);
            }
            report.actualK1K2Percent = Math.round((k12 * 1000.0) / totalMarks) / 10.0;
            report.actualK3PlusPercent = Math.round((k3Plus * 1000.0) / totalMarks) / 10.0;
        }

        report.bloomRuleSatisfied = (report.actualK1K2Percent <= report.maxK1K2PercentRule + 1e-6)
                && (report.actualK3PlusPercent >= report.minK3PlusPercentRule - 1e-6);

        // Engineering Graphics 5x20 compliance checks
        boolean hasMain = results != null && results.stream()
                .anyMatch(r -> r != null && r.slot != null && "MAIN".equalsIgnoreCase(r.slot.part));
        report.isEgPattern = (plan != null && plan.pattern == 3) || hasMain;
        if (report.isEgPattern) {
            validateEgCompliance(report, results);
        }

        report.overallNeedsReview = report.needsReviewCount > 0 || !report.egWarnings.isEmpty();
        return report;
    }

    private void validateEgCompliance(ComplianceReport report, List<GeneratedSlotResult> results) {
        Map<String, List<GeneratedSlotResult>> groups = new LinkedHashMap<>();
        Set<Integer> distinctUnits = new TreeSet<>();
        Set<String> seenTemplates = new HashSet<>();
        boolean parityOk = true;

        for (GeneratedSlotResult res : results) {
            if (res == null || res.slot == null) continue;
            PlannedSlot s = res.slot;
            String pid = (s.pairId != null && !s.pairId.isBlank()) ? s.pairId : s.id;
            groups.computeIfAbsent(pid, k -> new ArrayList<>()).add(res);
            if (s.unit >= 1 && s.unit <= 5) distinctUnits.add(s.unit);

            if (s.templateId != null && !s.templateId.isBlank() && !seenTemplates.add(s.templateId)) {
                report.egWarnings.add("Duplicate template used inside paper: " + s.templateId);
            }
            if (s.templateCooldownWarning != null && !s.templateCooldownWarning.isBlank()
                    && !report.egWarnings.contains(s.templateCooldownWarning)) {
                report.egWarnings.add(s.templateCooldownWarning);
            }
            if (s.difficultyParityWarning != null && !s.difficultyParityWarning.isBlank()
                    && !report.egWarnings.contains(s.difficultyParityWarning)) {
                report.egWarnings.add(s.difficultyParityWarning);
            }
        }

        if (groups.size() != 5) {
            report.egWarnings.add("EG paper requires 5 either-or question groups (found " + groups.size() + ").");
        }
        if (report.totalMarks != 100) {
            report.egWarnings.add("EG 5x20 total marks must equal 100 (found " + report.totalMarks + ").");
        }
        report.egUnitsComplete = (distinctUnits.size() == 5);
        if (!report.egUnitsComplete) {
            report.egWarnings.add("EG paper must cover all 5 distinct units 1..5 (covered: " + distinctUnits + ").");
        }

        for (Map.Entry<String, List<GeneratedSlotResult>> entry : groups.entrySet()) {
            List<GeneratedSlotResult> pair = entry.getValue();
            if (pair.size() != 2) {
                parityOk = false;
                report.egWarnings.add("Group " + entry.getKey() + " must have both (a) and (b) alternatives.");
                continue;
            }
            PlannedSlot a = pair.get(0).slot;
            PlannedSlot b = pair.get(1).slot;
            if (a.marks != 20 || b.marks != 20) {
                parityOk = false;
                report.egWarnings.add("Group " + entry.getKey() + " marks must be 20 for both (a) and (b).");
            }
            if (a.unit != b.unit || !Objects.equals(a.co, b.co) || !Objects.equals(a.bloomLevel, b.bloomLevel)) {
                parityOk = false;
                report.egWarnings.add("Group " + entry.getKey() + " (a)/(b) mismatch on unit/CO/K level.");
            }
        }
        report.egParityValid = parityOk;
        for (String w : report.egWarnings) {
            if (!report.relaxations.contains(w)) report.relaxations.add(w);
        }
    }

    private int countWords(SlotContent c) {
        if (c == null) return 0;
        StringBuilder sb = new StringBuilder();
        if (c.stem != null && !c.stem.isBlank()) sb.append(c.stem.trim());
        if (c.subparts != null) {
            for (SubpartItem sp : c.subparts) {
                if (sp != null && sp.text != null && !sp.text.isBlank()) {
                    if (sb.length() > 0) sb.append(" ");
                    sb.append(sp.text.trim());
                }
            }
        }
        String flat = sb.toString().trim();
        return flat.isEmpty() ? 0 : flat.split("\\s+").length;
    }
}
