package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import com.nandhatech.nexusobe.service.ChromaService.ChromaMatch;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Year;
import java.util.*;

@Service
public class ExamPlannerService {

    private final BlueprintConfigService blueprintConfigService;
    private final ChromaService chromaService;
    private final HistoricalQuestionRepository historicalQuestionRepository;

    @Autowired(required = false)
    private EngineeringGraphicsTemplateService engineeringGraphicsTemplateService;

    private EngineeringGraphicsTemplateService getOrCreateEgService() {
        if (engineeringGraphicsTemplateService == null) {
            engineeringGraphicsTemplateService = new EngineeringGraphicsTemplateService(
                    new NemotronService(), null, historicalQuestionRepository);
        }
        return engineeringGraphicsTemplateService;
    }

    @Autowired
    public ExamPlannerService(BlueprintConfigService blueprintConfigService,
                              ChromaService chromaService,
                              HistoricalQuestionRepository historicalQuestionRepository) {
        this.blueprintConfigService = blueprintConfigService;
        this.chromaService = chromaService;
        this.historicalQuestionRepository = historicalQuestionRepository;
    }

    /**
     * Convenience constructor for pure unit tests without Spring/DB.
     */
    public ExamPlannerService(BlueprintConfigService blueprintConfigService, ChromaService chromaService) {
        this.blueprintConfigService = blueprintConfigService;
        this.chromaService = chromaService;
        this.historicalQuestionRepository = null;
    }

    public ExamPlan buildPlan(Course course, String examType, int pattern) {
        List<HistoricalQuestion> archive = Collections.emptyList();
        if (historicalQuestionRepository != null && course != null && course.getCourseId() != null) {
            archive = historicalQuestionRepository.findForEngine(course.getCourseId());
        }
        return buildPlan(course, examType, pattern, archive, Year.now().getValue());
    }

    /**
     * Deterministic exam planner:
     * 1. Resolves blueprint slots for examType + pattern.
     * 2. Splits syllabus unit contents into clean topic phrases (respecting Unit III half splits).
     * 3. Counts last-3-years historical coverage using ONLY CONFIRMED tags (ignores SUGGESTED).
     * 4. Assigns least-covered unique topics to slots (no repeats; (a) and (b) get distinct topics).
     * 5. Assigns K levels and subMarks splits satisfying K1+K2 <= 40% & K3+ >= 60%, relaxing in 5% steps if needed.
     */
    public ExamPlan buildPlan(Course course,
                              String examType,
                              int pattern,
                              List<HistoricalQuestion> allArchiveQuestions,
                              int referenceYear) {

        BlueprintRules rules = blueprintConfigService.getRules();
        BlueprintDef bp = blueprintConfigService.getBlueprint(examType, pattern);

        if (course == null || course.getCourseName() == null || course.getCourseName().isBlank()) {
            throw new IllegalArgumentException("Course with valid code and name is required before planning.");
        }

        ExamPlan plan = new ExamPlan();
        plan.examType = bp.examType;
        plan.pattern = bp.pattern;
        plan.courseId = course.getCourseId() != null ? course.getCourseId() : "";
        plan.courseName = course.getCourseName().trim();
        plan.totalMarks = bp.totalMarks;
        plan.maxK1K2PercentRule = rules.maxK1K2Percent;
        plan.minK3PlusPercentRule = rules.minK3PlusPercent;

        boolean allowK3InPartA = course != null && "K3".equalsIgnoreCase(course.getPartAMaxBloomLevel());
        List<String> partALevels = allowK3InPartA
                ? rules.partAExtendedAllowedLevels
                : rules.partADefaultAllowedLevels;
        plan.partAAllowedLevels = String.join(",", partALevels);

        // Filter historical archive: only last 3 years & ACTIVE & CONFIRMED for topic coverage statistics (Engine view ignores visibleFrom)
        int minYear = referenceYear - rules.historicalLookbackYears;
        List<HistoricalQuestion> confirmedRecent = new ArrayList<>();
        int ignoredSuggested = 0;

        if (allArchiveQuestions != null) {
            for (HistoricalQuestion q : allArchiveQuestions) {
                if (q == null || q.getText() == null || q.getText().isBlank()) continue;
                if (q.getArchiveStatus() == com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus.WITHDRAWN) continue;
                if (q.getHistoricalExam() != null && q.getHistoricalExam().getArchiveStatus() == com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus.WITHDRAWN) continue;
                Integer yr = (q.getHistoricalExam() != null) ? q.getHistoricalExam().getExamYear() : null;
                boolean withinLookback = (yr == null || yr >= minYear);
                if (!withinLookback) continue;

                if ("CONFIRMED".equalsIgnoreCase(q.getTagStatus())) {
                    confirmedRecent.add(q);
                } else {
                    ignoredSuggested++;
                }
            }
        }
        plan.confirmedHistoricalCount = confirmedRecent.size();
        plan.ignoredSuggestedCount = ignoredSuggested;

        // Index syllabus units 1..5
        Map<Integer, SyllabusUnit> unitMap = new LinkedHashMap<>();
        if (course != null && course.getSyllabusUnits() != null) {
            for (SyllabusUnit u : course.getSyllabusUnits()) {
                if (u != null && u.getUnitNumber() != null) {
                    unitMap.put(u.getUnitNumber(), u);
                }
            }
        }

        boolean isEgBlueprint = bp.pattern == 3
                || "EG_5x20_EITHER_OR".equalsIgnoreCase(bp.patternCode)
                || (bp.slots != null && !bp.slots.isEmpty() && bp.slots.stream().allMatch(s -> "MAIN".equalsIgnoreCase(s.part)));

        if (isEgBlueprint) {
            List<PlannedSlot> egSlots = new ArrayList<>();
            for (BlueprintSlot bs : bp.slots) {
                PlannedSlot ps = new PlannedSlot();
                ps.id = bs.id;
                ps.part = bs.part != null ? bs.part : "MAIN";
                ps.qNo = bs.qNo;
                ps.marks = bs.marks > 0 ? bs.marks : 20;
                ps.pairId = bs.pairId;
                ps.choice = bs.choice;
                ps.unitHalf = "FULL";
                ps.unit = bs.unit;
                SyllabusUnit su = unitMap.get(bs.unit);
                ps.unitTitle = (su != null && su.getUnitTitle() != null) ? su.getUnitTitle() : ("Unit " + bs.unit);
                ps.co = (bs.co != null && !bs.co.isBlank()) ? bs.co : ("CO" + bs.unit);
                ps.allowedKLevels = (bs.allowedKLevels != null && !bs.allowedKLevels.isEmpty())
                        ? new ArrayList<>(bs.allowedKLevels) : List.of("K3");
                ps.bloomLevel = ps.allowedKLevels.get(0);
                ps.subMarks = List.of(ps.marks);
                ps.topic = ps.unitTitle;
                if (bs.choice == null || "a".equalsIgnoreCase(bs.choice)) {
                    plan.unitSlotCounts.merge(ps.unit, 1, Integer::sum);
                }
                egSlots.add(ps);
            }
            plan.slots = egSlots;
            getOrCreateEgService().planEgSlots(course, plan, allArchiveQuestions);
            return plan;
        }

        // Pre-split & rank topic phrases per unit+half by ascending confirmed historical coverage
        Map<String, List<RankedTopic>> topicPoolCache = new LinkedHashMap<>();
        Set<String> usedTopicKeys = new HashSet<>();

        List<PlannedSlot> plannedSlots = new ArrayList<>();
        Map<String, PlannedSlot> pairFirstSlot = new LinkedHashMap<>();

        for (BlueprintSlot bs : bp.slots) {
            PlannedSlot ps = new PlannedSlot();
            ps.id = bs.id;
            ps.part = bs.part;
            ps.qNo = bs.qNo;
            ps.marks = bs.marks;
            ps.pairId = bs.pairId;
            ps.choice = bs.choice;
            ps.unitHalf = bs.unitHalf != null ? bs.unitHalf : "FULL";

            // Resolve unit/CO (supporting pooled Part C slots cleanly)
            int chosenUnit = bs.unit;
            String chosenCo = bs.co;
            if (bs.unitPool != null && !bs.unitPool.isEmpty()) {
                if (bs.pairId != null && pairFirstSlot.containsKey(bs.pairId)) {
                    PlannedSlot sibling = pairFirstSlot.get(bs.pairId);
                    chosenUnit = sibling.unit;
                    chosenCo = sibling.co;
                } else {
                    // Pick least-covered unit from unitPool based on current unitSlotCounts + historical counts
                    chosenUnit = selectLeastUsedPoolUnit(bs.unitPool, bs.unitHalf, unitMap, confirmedRecent, plan.unitSlotCounts, topicPoolCache, usedTopicKeys);
                    chosenCo = (bs.co != null && bs.co.contains("-")) ? bs.co : ("CO" + chosenUnit);
                }
            }
            ps.unit = chosenUnit;
            ps.co = chosenCo;
            SyllabusUnit su = unitMap.get(chosenUnit);
            ps.unitTitle = su != null && su.getUnitTitle() != null ? su.getUnitTitle() : ("Unit " + chosenUnit);

            // Allowed K levels
            if ("A".equalsIgnoreCase(bs.part)) {
                ps.allowedKLevels = new ArrayList<>(partALevels);
            } else {
                ps.allowedKLevels = bs.allowedKLevels != null && !bs.allowedKLevels.isEmpty()
                        ? new ArrayList<>(bs.allowedKLevels)
                        : List.of("K3", "K4");
            }

            // Pick least-covered unused topic phrase from unit (or half)
            RankedTopic picked = pickNextTopic(chosenUnit, ps.unitHalf, su, confirmedRecent, topicPoolCache, usedTopicKeys);
            ps.topic = picked.phrase;
            ps.subTopic = picked.phrase;
            ps.historicalCoverageCount = picked.confirmedCount;
            usedTopicKeys.add(normalizeTopicKey(picked.phrase));

            // Pick subMarks (matching sibling if paired)
            if (bs.pairId != null && pairFirstSlot.containsKey(bs.pairId)) {
                ps.subMarks = new ArrayList<>(pairFirstSlot.get(bs.pairId).subMarks);
            } else {
                ps.subMarks = pickSubMarks(bs);
            }

            // Pick distinct subtopics for split questions (avoiding overlap between (i) and (ii))
            if (ps.subMarks != null && ps.subMarks.size() > 1) {
                ps.subtopics = pickSplitSubtopics(ps.topic, chosenUnit, ps.unitHalf, su, confirmedRecent, topicPoolCache, usedTopicKeys);
            }

            // Populate ChromaDB/archive style examples & 5 nearest avoid questions
            populateHistoricalHints(ps, plan.courseId, allArchiveQuestions);

            if (bs.pairId != null && !pairFirstSlot.containsKey(bs.pairId)) {
                pairFirstSlot.put(bs.pairId, ps);
            }

            // Count logical unit coverage (count each pair once in unitSlotCounts for balance, or each slot)
            if (bs.choice == null || "a".equalsIgnoreCase(bs.choice)) {
                plan.unitSlotCounts.merge(chosenUnit, 1, Integer::sum);
            }
            plannedSlots.add(ps);
        }

        // Assign Bloom K levels deterministically to satisfy K1+K2 <= 40% and K3+ >= 60%
        assignBloomLevelsWithRelaxation(plannedSlots, rules, plan);

        plan.slots = plannedSlots;
        return plan;
    }

    private int selectLeastUsedPoolUnit(List<Integer> pool,
                                        String half,
                                        Map<Integer, SyllabusUnit> unitMap,
                                        List<HistoricalQuestion> confirmedRecent,
                                        Map<Integer, Integer> unitSlotCounts,
                                        Map<String, List<RankedTopic>> cache,
                                        Set<String> usedTopicKeys) {
        int bestUnit = pool.get(0);
        int bestScore = Integer.MAX_VALUE;
        for (Integer u : pool) {
            List<RankedTopic> ranked = getRankedTopics(u, half, unitMap.get(u), confirmedRecent, cache);
            int unusedHistMin = ranked.stream()
                    .filter(t -> !usedTopicKeys.contains(normalizeTopicKey(t.phrase)))
                    .mapToInt(t -> t.confirmedCount)
                    .min()
                    .orElse(999);
            int paperCount = unitSlotCounts.getOrDefault(u, 0);
            int score = unusedHistMin * 10 + paperCount;
            if (score < bestScore) {
                bestScore = score;
                bestUnit = u;
            }
        }
        return bestUnit;
    }

    private RankedTopic pickNextTopic(int unitNum,
                                      String half,
                                      SyllabusUnit su,
                                      List<HistoricalQuestion> confirmedRecent,
                                      Map<String, List<RankedTopic>> cache,
                                      Set<String> usedTopicKeys) {
        List<RankedTopic> primary = getRankedTopics(unitNum, half, su, confirmedRecent, cache);
        for (RankedTopic rt : primary) {
            if (!usedTopicKeys.contains(normalizeTopicKey(rt.phrase))) {
                return rt;
            }
        }
        // If half exhausted, borrow from full unit before synthesizing angle variants
        if (!"FULL".equalsIgnoreCase(half)) {
            List<RankedTopic> full = getRankedTopics(unitNum, "FULL", su, confirmedRecent, cache);
            for (RankedTopic rt : full) {
                if (!usedTopicKeys.contains(normalizeTopicKey(rt.phrase))) {
                    return rt;
                }
            }
        }
        // Synthesize distinct sub-angle on least-covered base topic so topic text never repeats
        String[] angles = {"design and analysis", "algorithmic formulation", "comparative evaluation", "practical case study", "problem solving"};
        int baseIdx = 0;
        for (String angle : angles) {
            RankedTopic base = primary.get(baseIdx % primary.size());
            baseIdx++;
            String candidate = base.phrase + " (" + angle + ")";
            if (!usedTopicKeys.contains(normalizeTopicKey(candidate))) {
                return new RankedTopic(candidate, base.confirmedCount);
            }
        }
        String fallback = primary.get(0).phrase + " (variant " + (usedTopicKeys.size() + 1) + ")";
        return new RankedTopic(fallback, primary.get(0).confirmedCount);
    }

    /**
     * Picks two distinct subtopics from the unit for a split question so (i) and (ii)
     * test different concepts instead of repeating the same phrase.
     */
    private List<String> pickSplitSubtopics(String primaryTopic,
                                            int unitNum,
                                            String half,
                                            SyllabusUnit su,
                                            List<HistoricalQuestion> confirmedRecent,
                                            Map<String, List<RankedTopic>> cache,
                                            Set<String> usedTopicKeys) {
        List<String> result = new ArrayList<>();
        result.add(primaryTopic);

        List<RankedTopic> primaryPool = getRankedTopics(unitNum, half, su, confirmedRecent, cache);
        for (RankedTopic rt : primaryPool) {
            if (!normalizeTopicKey(rt.phrase).equals(normalizeTopicKey(primaryTopic))
                    && !usedTopicKeys.contains(normalizeTopicKey(rt.phrase))) {
                result.add(rt.phrase);
                usedTopicKeys.add(normalizeTopicKey(rt.phrase));
                return result;
            }
        }
        if (!"FULL".equalsIgnoreCase(half)) {
            List<RankedTopic> fullPool = getRankedTopics(unitNum, "FULL", su, confirmedRecent, cache);
            for (RankedTopic rt : fullPool) {
                if (!normalizeTopicKey(rt.phrase).equals(normalizeTopicKey(primaryTopic))
                        && !usedTopicKeys.contains(normalizeTopicKey(rt.phrase))) {
                    result.add(rt.phrase);
                    usedTopicKeys.add(normalizeTopicKey(rt.phrase));
                    return result;
                }
            }
        }
        // Fallback: pick another distinct phrase from the unit, or a distinct analytical aspect
        for (RankedTopic rt : getRankedTopics(unitNum, "FULL", su, confirmedRecent, cache)) {
            if (!normalizeTopicKey(rt.phrase).equals(normalizeTopicKey(primaryTopic))) {
                result.add(rt.phrase);
                return result;
            }
        }
        result.add(primaryTopic + " algorithmic implementation and complexity");
        return result;
    }

    private List<RankedTopic> getRankedTopics(int unitNum,
                                              String half,
                                              SyllabusUnit su,
                                              List<HistoricalQuestion> confirmedRecent,
                                              Map<String, List<RankedTopic>> cache) {
        String key = unitNum + ":" + (half != null ? half.toUpperCase(Locale.ROOT) : "FULL");
        if (cache.containsKey(key)) {
            return cache.get(key);
        }

        List<String> allPhrases = splitUnitIntoTopics(su, unitNum);
        List<String> slice;
        if ("FIRST".equalsIgnoreCase(half) && allPhrases.size() > 1) {
            int mid = Math.max(1, (int) Math.ceil(allPhrases.size() / 2.0));
            slice = allPhrases.subList(0, mid);
        } else if ("SECOND".equalsIgnoreCase(half) && allPhrases.size() > 1) {
            int mid = Math.min(allPhrases.size() - 1, allPhrases.size() / 2);
            slice = allPhrases.subList(mid, allPhrases.size());
        } else {
            slice = allPhrases;
        }

        List<RankedTopic> ranked = new ArrayList<>();
        for (String phrase : slice) {
            int count = countConfirmedCoverage(phrase, confirmedRecent);
            ranked.add(new RankedTopic(phrase, count));
        }
        ranked.sort(Comparator.comparingInt(r -> r.confirmedCount));
        cache.put(key, ranked);
        return ranked;
    }

    public List<String> splitUnitIntoTopics(SyllabusUnit su, int unitNum) {
        if (su == null || su.getContent() == null || su.getContent().isBlank()) {
            throw new IllegalArgumentException("Syllabus Unit " + unitNum + " must have at least one topic filled.");
        }

        String raw = su.getContent()
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replaceAll("\\r?\\n+", " - ");

        // Split on dashes, semicolons, colons, or commas outside parentheses
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int parenDepth = 0;
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch == '(') parenDepth++;
            else if (ch == ')' && parenDepth > 0) parenDepth--;

            boolean splitHere = false;
            if (parenDepth == 0) {
                if (ch == ';' || ch == ',' || ch == '\n') {
                    splitHere = true;
                } else if (ch == '-' && i > 0 && i + 1 < raw.length()
                        && ((raw.charAt(i - 1) == ' ' && raw.charAt(i + 1) == ' ')
                        || raw.charAt(i - 1) == '-' || raw.charAt(i + 1) == '-')) {
                    splitHere = true;
                }
            }

            if (splitHere) {
                addCleanPhrase(tokens, current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        addCleanPhrase(tokens, current.toString());

        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("Syllabus Unit " + unitNum + " must contain at least one valid topic.");
        }
        return tokens;
    }

    private void addCleanPhrase(List<String> out, String raw) {
        String clean = raw.replaceAll("\\s+", " ")
                .replaceAll("^(?i)(?:introduction|preliminaries)\\s*:\\s*", "")
                .replaceAll("^[\\s.:\\-]+|[\\s.:\\-]+$", "")
                .trim();
        if (clean.length() < 4) return;
        if (Set.of("introduction", "preliminaries", "overview", "background", "definitions", "background and definitions")
                .contains(clean.toLowerCase(Locale.ROOT))) {
            return;
        }
        // Attach tiny orphan qualifiers like "applications" or "properties" to the preceding phrase
        if (clean.split("\\s+").length == 1 && clean.length() < 15 && !out.isEmpty()
                && Set.of("applications", "application", "examples", "properties", "types", "issues", "advantages", "disadvantages").contains(clean.toLowerCase(Locale.ROOT))) {
            int last = out.size() - 1;
            out.set(last, out.get(last) + " - " + clean);
            return;
        }
        if (!out.contains(clean)) {
            out.add(clean);
        }
    }

    private int countConfirmedCoverage(String topicPhrase, List<HistoricalQuestion> confirmedRecent) {
        if (confirmedRecent == null || confirmedRecent.isEmpty()) {
            return 0;
        }
        int hits = 0;
        for (HistoricalQuestion q : confirmedRecent) {
            if (q.getText() == null) continue;
            double sim = ChromaService.computeTextSimilarity(topicPhrase, q.getText());
            if (sim >= 0.45) {
                hits++;
            }
        }
        return hits;
    }

    private List<Integer> pickSubMarks(BlueprintSlot bs) {
        if (bs.subMarksOptions == null || bs.subMarksOptions.isEmpty()) {
            return List.of(bs.marks);
        }
        int idx = Math.abs(bs.id.hashCode()) % bs.subMarksOptions.size();
        return new ArrayList<>(bs.subMarksOptions.get(idx));
    }

    private void assignBloomLevelsWithRelaxation(List<PlannedSlot> slots, BlueprintRules rules, ExamPlan plan) {
        // Build logical items: each standalone slot or (a)/(b) pair counts once toward exam marks
        List<LogicalQuestionGroup> groups = buildLogicalGroups(slots);

        double maxK1K2 = rules.maxK1K2Percent;
        double minK3Plus = rules.minK3PlusPercent;

        // Assign balanced initial K levels inside each slot's allowedKLevels
        assignCandidateLevels(groups);

        if (isRuleSatisfied(groups, maxK1K2, minK3Plus)) {
            plan.effectiveMaxK1K2Percent = maxK1K2;
            plan.effectiveMinK3PlusPercent = minK3Plus;
            syncGroupLevelsToSlots(groups);
            return;
        }

        // Shift upgradeable groups from K1/K2 -> K3+ until satisfied
        for (LogicalQuestionGroup g : groups) {
            String highestK3Plus = highestAllowedAtLeastK3(g.allowedKLevels);
            if (highestK3Plus != null && isK1OrK2(g.chosenBloom)) {
                g.chosenBloom = highestK3Plus;
                if (isRuleSatisfied(groups, maxK1K2, minK3Plus)) {
                    break;
                }
            }
        }

        // If still infeasible (e.g. restrictive allowedKLevels), relax in 5% steps and record it
        double step = rules.relaxStepPercent > 0 ? rules.relaxStepPercent : 5.0;
        while (!isRuleSatisfied(groups, maxK1K2, minK3Plus) && maxK1K2 < 100.0) {
            maxK1K2 = Math.min(100.0, maxK1K2 + step);
            minK3Plus = Math.max(0.0, minK3Plus - step);
            plan.ruleRelaxations.add(String.format(
                    "Relaxed Bloom thresholds by %.0f%% to max K1+K2=%.0f%%, min K3+=%.0f%% because slot allowedKLevels could not meet %.0f%%/%.0f%%.",
                    step, maxK1K2, minK3Plus, rules.maxK1K2Percent, rules.minK3PlusPercent));
        }

        plan.effectiveMaxK1K2Percent = maxK1K2;
        plan.effectiveMinK3PlusPercent = minK3Plus;
        syncGroupLevelsToSlots(groups);
    }

    private void assignCandidateLevels(List<LogicalQuestionGroup> groups) {
        int partACursor = 0;
        int partBCursor = 0;
        int partCCursor = 0;
        for (LogicalQuestionGroup g : groups) {
            List<String> allowed = g.allowedKLevels;
            if ("A".equalsIgnoreCase(g.part)) {
                g.chosenBloom = allowed.get(partACursor % allowed.size());
                partACursor++;
            } else if ("B".equalsIgnoreCase(g.part)) {
                // Prefer K3, K4, K5, K2 rotation (keeping K2 rare so K1+K2 <= 40%)
                List<String> k3Plus = allowed.stream().filter(l -> !isK1OrK2(l)).toList();
                if (!k3Plus.isEmpty()) {
                    if (partBCursor == 4 && allowed.contains("K2")) {
                        g.chosenBloom = "K2";
                    } else {
                        g.chosenBloom = k3Plus.get(partBCursor % k3Plus.size());
                    }
                } else {
                    g.chosenBloom = allowed.get(partBCursor % allowed.size());
                }
                partBCursor++;
            } else {
                List<String> k3Plus = allowed.stream().filter(l -> !isK1OrK2(l)).toList();
                List<String> src = !k3Plus.isEmpty() ? k3Plus : allowed;
                g.chosenBloom = src.get(partCCursor % src.size());
                partCCursor++;
            }
        }
    }

    private void syncGroupLevelsToSlots(List<LogicalQuestionGroup> groups) {
        for (LogicalQuestionGroup g : groups) {
            for (PlannedSlot s : g.slots) {
                s.bloomLevel = g.chosenBloom;
            }
        }
    }

    private boolean isRuleSatisfied(List<LogicalQuestionGroup> groups, double maxK1K2Pct, double minK3PlusPct) {
        int total = 0, k12 = 0, k3plus = 0;
        for (LogicalQuestionGroup g : groups) {
            total += g.marks;
            if (isK1OrK2(g.chosenBloom)) k12 += g.marks;
            else k3plus += g.marks;
        }
        if (total == 0) return true;
        double pct12 = (k12 * 100.0) / total;
        double pct3p = (k3plus * 100.0) / total;
        return pct12 <= maxK1K2Pct + 1e-6 && pct3p >= minK3PlusPct - 1e-6;
    }

    private List<LogicalQuestionGroup> buildLogicalGroups(List<PlannedSlot> slots) {
        List<LogicalQuestionGroup> groups = new ArrayList<>();
        Map<String, LogicalQuestionGroup> byPair = new LinkedHashMap<>();
        for (PlannedSlot s : slots) {
            if (s.pairId != null && !s.pairId.isBlank()) {
                LogicalQuestionGroup existing = byPair.get(s.pairId);
                if (existing == null) {
                    existing = new LogicalQuestionGroup(s.part, s.marks, s.allowedKLevels);
                    byPair.put(s.pairId, existing);
                    groups.add(existing);
                }
                existing.slots.add(s);
            } else {
                LogicalQuestionGroup g = new LogicalQuestionGroup(s.part, s.marks, s.allowedKLevels);
                g.slots.add(s);
                groups.add(g);
            }
        }
        return groups;
    }

    private static boolean isK1OrK2(String k) {
        return "K1".equalsIgnoreCase(k) || "K2".equalsIgnoreCase(k);
    }

    private static String highestAllowedAtLeastK3(List<String> allowed) {
        for (int i = allowed.size() - 1; i >= 0; i--) {
            String k = allowed.get(i);
            if (!isK1OrK2(k)) return k;
        }
        return null;
    }

    private void populateHistoricalHints(PlannedSlot ps, String courseId, List<HistoricalQuestion> archive) {
        // 1. Style examples: CONFIRMED tags only, same course + part + marks, top 8 from ChromaDB -> pick SHORTEST 3
        List<String> confirmedStyleCandidates = new ArrayList<>();
        if (chromaService != null) {
            Map<String, Object> styleFilter = new LinkedHashMap<>();
            styleFilter.put("part", ps.part);
            styleFilter.put("marks", ps.marks);
            styleFilter.put("tagStatus", "CONFIRMED");

            List<HistoricalQuestion> confirmedArchive = archive != null
                    ? archive.stream().filter(q -> "CONFIRMED".equalsIgnoreCase(q.getTagStatus())).toList()
                    : Collections.emptyList();

            List<ChromaMatch> styleMatches = chromaService.querySimilarScored(
                    courseId, ps.topic, styleFilter, 8, confirmedArchive, false, 0L).matches;
            for (ChromaMatch m : styleMatches) {
                if (m.text == null || m.text.isBlank()) continue;
                Object ts = m.metadata != null ? m.metadata.get("tagStatus") : null;
                if (ts != null && !"CONFIRMED".equalsIgnoreCase(String.valueOf(ts))) continue;
                confirmedStyleCandidates.add(compactSnippet(m.text, 220));
            }
        }

        // Pick the SHORTEST 3 of top 8 CONFIRMED style matches
        confirmedStyleCandidates.sort(Comparator.comparingInt(s -> s.split("\\s+").length));
        Set<String> selectedStyles = new LinkedHashSet<>();
        for (String c : confirmedStyleCandidates) {
            if (selectedStyles.size() >= 3) break;
            selectedStyles.add(c);
        }

        // Pad up to 3 using built-in Anna University seed examples if fewer than 3 CONFIRMED exist
        if (selectedStyles.size() < 3) {
            String seedKey = "A".equalsIgnoreCase(ps.part) ? "A"
                    : ("C".equalsIgnoreCase(ps.part) ? "C"
                    : (ps.subMarks != null && ps.subMarks.size() > 1 ? "B_subparts" : "B_single"));
            for (String seed : blueprintConfigService.getSeedStyleExamples(seedKey)) {
                if (selectedStyles.size() >= 3) break;
                selectedStyles.add(seed);
            }
        }
        ps.styleExamples.addAll(selectedStyles);

        // 2. Nearest 5 archive questions to avoid (prevent repetition, Engine view across all ACTIVE including upcoming locked papers)
        if (chromaService != null) {
            List<ChromaMatch> nearestMatches = chromaService.querySimilarScored(
                    courseId, ps.topic, null, 5, archive, false, 0L).matches;
            for (ChromaMatch m : nearestMatches) {
                if (m.text != null && !m.text.isBlank()) {
                    ps.avoidQuestions.add(compactSnippet(m.text, 220));
                }
            }
        }
    }

    private String compactSnippet(String s, int maxLen) {
        String clean = s.replaceAll("\\s+", " ").trim();
        return clean.length() > maxLen ? clean.substring(0, maxLen) + "..." : clean;
    }

    private String normalizeTopicKey(String t) {
        return t == null ? "" : t.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static class RankedTopic {
        final String phrase;
        final int confirmedCount;

        RankedTopic(String phrase, int confirmedCount) {
            this.phrase = phrase;
            this.confirmedCount = confirmedCount;
        }
    }

    private static class LogicalQuestionGroup {
        final String part;
        final int marks;
        final List<String> allowedKLevels;
        final List<PlannedSlot> slots = new ArrayList<>();
        String chosenBloom;

        LogicalQuestionGroup(String part, int marks, List<String> allowedKLevels) {
            this.part = part;
            this.marks = marks;
            this.allowedKLevels = allowedKLevels;
        }
    }
}
