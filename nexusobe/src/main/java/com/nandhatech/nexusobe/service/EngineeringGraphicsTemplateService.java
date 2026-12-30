package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.Exam;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class EngineeringGraphicsTemplateService {

    private static final Logger logger = LoggerFactory.getLogger(EngineeringGraphicsTemplateService.class);
    private static final int MAX_PARAM_TRIES = 50;
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{([a-zA-Z0-9_]+)\\}");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\d+(?:\\.\\d+)?");

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ParamSpec {
        public Double min;
        public Double max;
        public Double step;
        public String unit;
        public List<String> allowedValues;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EgTemplate {
        public String id;
        public int unit;
        public String problemType;
        public String verb;
        public String coCode;
        public String kLevel = "K3";
        public int difficulty = 2;
        public boolean givenFigureRequired;
        public String statementPattern;
        public Map<String, ParamSpec> params = new LinkedHashMap<>();
        public List<String> rules = new ArrayList<>();
        public List<Integer> splitMarks;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EgTemplatesFile {
        public Map<String, List<EgTemplate>> courses = new LinkedHashMap<>();
    }

    private final NemotronService nemotronService;
    private final ExamRepository examRepository;
    private final HistoricalQuestionRepository historicalQuestionRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final EgTemplatesFile templatesFile;

    @Value("${nexus.eg.use-ai-wording:true}")
    private boolean useAiWording = true;

    @Value("${nexus.eg.template-cooldown-exams:2}")
    private int templateCooldownExams = 2;

    @Autowired
    public EngineeringGraphicsTemplateService(NemotronService nemotronService,
                                              @Autowired(required = false) ExamRepository examRepository,
                                              @Autowired(required = false) HistoricalQuestionRepository historicalQuestionRepository) {
        this.nemotronService = nemotronService;
        this.examRepository = examRepository;
        this.historicalQuestionRepository = historicalQuestionRepository;
        this.templatesFile = loadFromClasspath("engineering-graphics-templates.json");
    }

    public EngineeringGraphicsTemplateService(InputStream templatesStream,
                                              NemotronService nemotronService,
                                              ExamRepository examRepository,
                                              HistoricalQuestionRepository historicalQuestionRepository) {
        this.nemotronService = nemotronService;
        this.examRepository = examRepository;
        this.historicalQuestionRepository = historicalQuestionRepository;
        try {
            this.templatesFile = objectMapper.readValue(templatesStream, EgTemplatesFile.class);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load EG templates from stream", e);
        }
    }

    private EgTemplatesFile loadFromClasspath(String path) {
        try (InputStream is = new ClassPathResource(path).getInputStream()) {
            EgTemplatesFile loaded = objectMapper.readValue(is, EgTemplatesFile.class);
            logger.info("Loaded {} course template sets from {}",
                    loaded.courses != null ? loaded.courses.size() : 0, path);
            return loaded;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load " + path, e);
        }
    }

    public void setUseAiWording(boolean useAiWording) {
        this.useAiWording = useAiWording;
    }

    public void setTemplateCooldownExams(int templateCooldownExams) {
        this.templateCooldownExams = Math.max(0, templateCooldownExams);
    }

    public List<EgTemplate> getTemplatesForCourseAndUnit(String courseCode, int unit) {
        if (templatesFile == null || templatesFile.courses == null) return Collections.emptyList();
        List<EgTemplate> pool = null;
        if (courseCode != null && !courseCode.isBlank()) {
            pool = templatesFile.courses.get(courseCode.trim().toUpperCase(Locale.ROOT));
        }
        if (pool == null || pool.isEmpty()) {
            pool = templatesFile.courses.get("DEFAULT");
        }
        if (pool == null) return Collections.emptyList();

        List<EgTemplate> out = new ArrayList<>();
        for (EgTemplate t : pool) {
            if (t != null && t.unit == unit) {
                if (t.givenFigureRequired && !hasReadyEngineeringFigure(courseCode, unit)) {
                    continue; // Skip silently until Figure feature is enabled with READY ENGINEERING_DRAWING figure
                }
                out.add(t);
            }
        }
        return out;
    }

    /**
     * Figure feature is optional and currently absent; returns false so givenFigureRequired=true
     * templates are skipped silently unless figures exist later.
     */
    protected boolean hasReadyEngineeringFigure(String courseCode, int unit) {
        return false;
    }

    public boolean isEgPlan(ExamPlan plan) {
        if (plan == null || plan.slots == null || plan.slots.isEmpty()) return false;
        return plan.pattern == 3 || plan.slots.stream().anyMatch(s -> "MAIN".equalsIgnoreCase(s.part));
    }

    public void planEgSlots(Course course, ExamPlan plan, List<HistoricalQuestion> archive) {
        String courseId = course != null && course.getCourseId() != null ? course.getCourseId().trim() : "";

        CooldownContext cooldown = collectCooldownContext(courseId, archive);
        Set<String> usedTemplatesInPaper = new HashSet<>();
        Set<String> usedProblemTypesInPaper = new HashSet<>();
        long baseSeed = System.nanoTime() ^ ((long) courseId.hashCode() * 1315423911L);

        // Group slots by pairId (M1..M5)
        Map<String, List<PlannedSlot>> byPair = new LinkedHashMap<>();
        for (PlannedSlot s : plan.slots) {
            String key = (s.pairId != null && !s.pairId.isBlank()) ? s.pairId : s.id;
            byPair.computeIfAbsent(key, k -> new ArrayList<>()).add(s);
        }

        int pairIdx = 0;
        for (Map.Entry<String, List<PlannedSlot>> entry : byPair.entrySet()) {
            pairIdx++;
            List<PlannedSlot> pair = entry.getValue();
            PlannedSlot slotA = pair.get(0);
            PlannedSlot slotB = pair.size() > 1 ? pair.get(1) : null;

            int unit = slotA.unit > 0 ? slotA.unit : pairIdx;
            List<EgTemplate> candidates = getTemplatesForCourseAndUnit(courseId, unit);
            if (candidates.isEmpty()) {
                continue;
            }

            SelectionOutcome pickA = pickAndSample(
                    candidates,
                    usedTemplatesInPaper,
                    usedProblemTypesInPaper,
                    cooldown.templateIds,
                    cooldown.recentProblemTypes,
                    null,
                    baseSeed + pairIdx * 101L
            );

            if (pickA != null) {
                applySelectionToSlot(slotA, pickA);
                usedTemplatesInPaper.add(pickA.template.id);
                if (pickA.template.problemType != null) {
                    usedProblemTypesInPaper.add(pickA.template.problemType.toLowerCase(Locale.ROOT));
                }
                if (pickA.cooldownRelaxed && pickA.cooldownWarning != null) {
                    slotA.templateCooldownWarning = pickA.cooldownWarning;
                    if (!plan.ruleRelaxations.contains(pickA.cooldownWarning)) {
                        plan.ruleRelaxations.add(pickA.cooldownWarning);
                    }
                }
            }

            if (slotB != null) {
                Integer targetDiff = pickA != null ? pickA.template.difficulty : null;
                SelectionOutcome pickB = pickAndSample(
                        candidates,
                        usedTemplatesInPaper,
                        usedProblemTypesInPaper,
                        cooldown.templateIds,
                        cooldown.recentProblemTypes,
                        targetDiff,
                        baseSeed + pairIdx * 101L + 37L
                );
                if (pickB != null) {
                    applySelectionToSlot(slotB, pickB);
                    usedTemplatesInPaper.add(pickB.template.id);
                    if (pickB.template.problemType != null) {
                        usedProblemTypesInPaper.add(pickB.template.problemType.toLowerCase(Locale.ROOT));
                    }
                    if (pickB.cooldownRelaxed && pickB.cooldownWarning != null) {
                        slotB.templateCooldownWarning = pickB.cooldownWarning;
                        if (!plan.ruleRelaxations.contains(pickB.cooldownWarning)) {
                            plan.ruleRelaxations.add(pickB.cooldownWarning);
                        }
                    }
                    if (pickA != null) {
                        int diffDelta = Math.abs(pickB.template.difficulty - pickA.template.difficulty);
                        if (diffDelta > 0) {
                            String w = String.format("Group %d difficulty parity relaxed (diff=%d: %s d=%d vs %s d=%d).",
                                    pairIdx, diffDelta, pickA.template.id, pickA.template.difficulty,
                                    pickB.template.id, pickB.template.difficulty);
                            slotB.difficultyParityWarning = w;
                            if (!plan.ruleRelaxations.contains(w)) {
                                plan.ruleRelaxations.add(w);
                            }
                        }
                    }
                }
            }
        }
    }

    private void applySelectionToSlot(PlannedSlot slot, SelectionOutcome sel) {
        slot.templateId = sel.template.id;
        slot.problemType = sel.template.problemType;
        slot.difficulty = sel.template.difficulty;
        slot.seed = sel.seed;
        slot.templateParams = sel.params;
        slot.templateSignature = buildSignature(sel.template.id, sel.params);
        slot.plainTemplateStatement = sel.statement;
        if (sel.template.kLevel != null && !sel.template.kLevel.isBlank()) {
            slot.bloomLevel = sel.template.kLevel.trim().toUpperCase(Locale.ROOT);
        }
        if (sel.template.problemType != null && !sel.template.problemType.isBlank()) {
            slot.topic = capitalize(sel.template.problemType) + " (Unit " + sel.template.unit + ")";
        }
        if (sel.template.splitMarks != null && !sel.template.splitMarks.isEmpty()) {
            slot.subMarks = new ArrayList<>(sel.template.splitMarks);
        } else {
            slot.subMarks = List.of(slot.marks > 0 ? slot.marks : 20);
        }
    }

    private static class SelectionOutcome {
        EgTemplate template;
        long seed;
        Map<String, String> params;
        String statement;
        boolean cooldownRelaxed;
        String cooldownWarning;
    }

    private static class CooldownContext {
        Set<String> templateIds = new LinkedHashSet<>();
        Set<String> recentProblemTypes = new LinkedHashSet<>();
    }

    private CooldownContext collectCooldownContext(String courseId, List<HistoricalQuestion> archive) {
        CooldownContext ctx = new CooldownContext();
        if (templateCooldownExams <= 0) return ctx;

        // 1. Last K exams in examRepository for this course (engine view, includes unsealed/drafts/completed)
        if (examRepository != null && courseId != null && !courseId.isBlank()) {
            try {
                List<Exam> recentExams = examRepository.findByCourseIdOrderByUpdatedAtDesc(courseId);
                int counted = 0;
                for (Exam ex : recentExams) {
                    if (ex == null || ex.getPlanJson() == null || ex.getPlanJson().isBlank()) continue;
                    if ("DISCARDED".equalsIgnoreCase(ex.getStatus())) continue;
                    try {
                        ExamPlan pastPlan = objectMapper.readValue(ex.getPlanJson(), ExamPlan.class);
                        if (!isEgPlan(pastPlan)) continue;
                        boolean foundAnyTemplate = false;
                        for (PlannedSlot ps : pastPlan.slots) {
                            if (ps != null && ps.templateId != null && !ps.templateId.isBlank()) {
                                ctx.templateIds.add(ps.templateId);
                                foundAnyTemplate = true;
                            }
                            if (ps != null && ps.problemType != null && !ps.problemType.isBlank()) {
                                ctx.recentProblemTypes.add(ps.problemType.toLowerCase(Locale.ROOT));
                            }
                        }
                        if (foundAnyTemplate) {
                            counted++;
                            if (counted >= templateCooldownExams) break;
                        }
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Also include archived historical questions (e.g. scanned papers problemType + archived EG templateIds)
        if (archive != null) {
            Set<Long> seenExams = new HashSet<>();
            for (HistoricalQuestion hq : archive) {
                if (hq == null) continue;
                Long exId = hq.getHistoricalExam() != null ? hq.getHistoricalExam().getId() : null;
                if (exId != null && seenExams.size() >= templateCooldownExams && !seenExams.contains(exId)) {
                    continue;
                }
                if (hq.getTemplateId() != null && !hq.getTemplateId().isBlank()) {
                    ctx.templateIds.add(hq.getTemplateId());
                    if (exId != null) seenExams.add(exId);
                }
                if (hq.getProblemType() != null && !hq.getProblemType().isBlank()) {
                    ctx.recentProblemTypes.add(hq.getProblemType().toLowerCase(Locale.ROOT));
                    if (exId != null) seenExams.add(exId);
                }
            }
        }
        return ctx;
    }

    private SelectionOutcome pickAndSample(List<EgTemplate> unitPool,
                                           Set<String> usedInPaper,
                                           Set<String> usedTypesInPaper,
                                           Set<String> cooldownIds,
                                           Set<String> recentProblemTypes,
                                           Integer preferredDifficulty,
                                           long baseSeed) {
        if (unitPool == null || unitPool.isEmpty()) return null;

        List<EgTemplate> fresh = new ArrayList<>();
        List<EgTemplate> cooling = new ArrayList<>();

        for (EgTemplate t : unitPool) {
            if (t == null || t.id == null) continue;
            if (usedInPaper.contains(t.id)) continue;
            if (cooldownIds.contains(t.id)) cooling.add(t);
            else fresh.add(t);
        }

        boolean relaxedCooldown = false;
        List<EgTemplate> candidates = new ArrayList<>(fresh);
        if (candidates.isEmpty()) {
            candidates.addAll(cooling);
            relaxedCooldown = !cooling.isEmpty();
        }
        if (candidates.isEmpty()) {
            candidates.addAll(unitPool);
        }

        // Order candidates by: (1) difficulty parity delta, (2) problemType not in paper, (3) problemType not recent, (4) seeded tie-break
        Random tieRng = new Random(baseSeed);
        Map<String, Integer> jitter = new HashMap<>();
        for (EgTemplate t : candidates) {
            jitter.put(t.id, tieRng.nextInt(1000));
        }

        candidates.sort((a, b) -> {
            int diffA = preferredDifficulty != null ? Math.abs(a.difficulty - preferredDifficulty) : 0;
            int diffB = preferredDifficulty != null ? Math.abs(b.difficulty - preferredDifficulty) : 0;
            if (diffA != diffB) return Integer.compare(diffA, diffB);

            boolean paperTypeA = a.problemType != null && usedTypesInPaper.contains(a.problemType.toLowerCase(Locale.ROOT));
            boolean paperTypeB = b.problemType != null && usedTypesInPaper.contains(b.problemType.toLowerCase(Locale.ROOT));
            if (paperTypeA != paperTypeB) return Boolean.compare(paperTypeA, paperTypeB);

            boolean recA = a.problemType != null && recentProblemTypes.contains(a.problemType.toLowerCase(Locale.ROOT));
            boolean recB = b.problemType != null && recentProblemTypes.contains(b.problemType.toLowerCase(Locale.ROOT));
            if (recA != recB) return Boolean.compare(recA, recB);

            return Integer.compare(jitter.getOrDefault(a.id, 0), jitter.getOrDefault(b.id, 0));
        });

        for (EgTemplate tpl : candidates) {
            SampledParams sp = sampleValidParams(tpl, baseSeed ^ tpl.id.hashCode());
            if (sp == null) continue;
            SelectionOutcome out = new SelectionOutcome();
            out.template = tpl;
            out.seed = sp.seed;
            out.params = sp.formatted;
            out.statement = fillStatement(tpl.statementPattern, sp.formatted);
            if (relaxedCooldown || cooldownIds.contains(tpl.id)) {
                out.cooldownRelaxed = true;
                out.cooldownWarning = "All templates for Unit " + tpl.unit + " were within the " + templateCooldownExams
                        + "-exam cooldown; reused " + tpl.id + ".";
            }
            return out;
        }
        return null;
    }

    public static class SampledParams {
        public long seed;
        public Map<String, Object> raw = new LinkedHashMap<>();
        public Map<String, String> formatted = new LinkedHashMap<>();
    }

    public SampledParams sampleValidParams(EgTemplate tpl, long seedBase) {
        if (tpl == null) return null;
        if (tpl.params == null || tpl.params.isEmpty()) {
            SampledParams empty = new SampledParams();
            empty.seed = seedBase;
            return evaluateRules(tpl.rules, empty.raw) ? empty : null;
        }

        for (int attempt = 0; attempt < MAX_PARAM_TRIES; attempt++) {
            long trySeed = seedBase + (attempt * 2654435761L);
            Random rng = new Random(trySeed);
            Map<String, Object> raw = new LinkedHashMap<>();
            Map<String, String> formatted = new LinkedHashMap<>();

            for (Map.Entry<String, ParamSpec> entry : tpl.params.entrySet()) {
                String name = entry.getKey();
                ParamSpec spec = entry.getValue();
                if (spec == null) continue;
                if (spec.allowedValues != null && !spec.allowedValues.isEmpty()) {
                    String chosen = spec.allowedValues.get(rng.nextInt(spec.allowedValues.size()));
                    raw.put(name, parseNumericIfPossible(chosen));
                    formatted.put(name, chosen);
                } else {
                    double min = spec.min != null ? spec.min : 10.0;
                    double max = spec.max != null ? spec.max : min;
                    double step = (spec.step != null && spec.step > 0) ? spec.step : 1.0;
                    int steps = Math.max(0, (int) Math.floor((max - min) / step + 1e-9));
                    int pickedStep = steps > 0 ? rng.nextInt(steps + 1) : 0;
                    double val = min + pickedStep * step;
                    if (Math.abs(val - Math.rint(val)) < 1e-6) {
                        long lv = Math.round(val);
                        raw.put(name, lv);
                        formatted.put(name, String.valueOf(lv));
                    } else {
                        raw.put(name, val);
                        formatted.put(name, String.format(Locale.ROOT, "%.2f", val));
                    }
                }
            }

            if (evaluateRules(tpl.rules, raw)) {
                SampledParams out = new SampledParams();
                out.seed = trySeed;
                out.raw = raw;
                out.formatted = formatted;
                return out;
            }
        }
        return null;
    }

    private Object parseNumericIfPossible(String s) {
        if (s == null) return "";
        try {
            if (s.contains("/")) {
                String[] parts = s.split("/");
                if (parts.length == 2) {
                    return Double.parseDouble(parts[0].trim()) / Double.parseDouble(parts[1].trim());
                }
            }
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return s.trim();
        }
    }

    /**
     * Pure-Java rule evaluator supporting sumMax, lessThan, multipleOf, and oneOf.
     */
    public boolean evaluateRules(List<String> rules, Map<String, Object> params) {
        if (rules == null || rules.isEmpty()) return true;
        for (String rule : rules) {
            if (rule == null || rule.isBlank()) continue;
            if (!evaluateSingleRule(rule.trim(), params)) {
                return false;
            }
        }
        return true;
    }

    private boolean evaluateSingleRule(String rule, Map<String, Object> params) {
        Matcher m = Pattern.compile("^([a-zA-Z]+)\\((.+)\\)$").matcher(rule);
        if (!m.matches()) return true;
        String fn = m.group(1).trim();
        String argsRaw = m.group(2).trim();

        if ("oneOf".equalsIgnoreCase(fn)) {
            int bracketOpen = argsRaw.indexOf('[');
            int bracketClose = argsRaw.lastIndexOf(']');
            int comma = argsRaw.indexOf(',');
            if (comma < 0 || bracketOpen < 0 || bracketClose <= bracketOpen) return false;
            String key = argsRaw.substring(0, comma).trim();
            Double actual = resolveDouble(key, params);
            if (actual == null) return false;
            String listPart = argsRaw.substring(bracketOpen + 1, bracketClose);
            for (String item : listPart.split(",")) {
                Double cand = parseDoubleSafe(item.trim());
                if (cand != null && Math.abs(actual - cand) < 1e-6) return true;
            }
            return false;
        }

        String[] parts = argsRaw.split(",");
        switch (fn.toLowerCase(Locale.ROOT)) {
            case "summax" -> {
                if (parts.length != 3) return false;
                Double a = resolveDouble(parts[0].trim(), params);
                Double b = resolveDouble(parts[1].trim(), params);
                Double limit = resolveDouble(parts[2].trim(), params);
                return a != null && b != null && limit != null && (a + b) <= limit + 1e-6;
            }
            case "lessthan" -> {
                if (parts.length != 2) return false;
                Double a = resolveDouble(parts[0].trim(), params);
                Double b = resolveDouble(parts[1].trim(), params);
                return a != null && b != null && a < b - 1e-6;
            }
            case "multipleof" -> {
                if (parts.length != 2) return false;
                Double a = resolveDouble(parts[0].trim(), params);
                Double mod = resolveDouble(parts[1].trim(), params);
                if (a == null || mod == null || mod <= 0) return false;
                long modInt = Math.round(mod);
                long valInt = Math.round(a);
                return modInt > 0 && Math.abs(a - valInt) < 1e-6 && (valInt % modInt == 0);
            }
            default -> {
                return true;
            }
        }
    }

    private Double resolveDouble(String token, Map<String, Object> params) {
        if (params != null && params.containsKey(token)) {
            Object v = params.get(token);
            if (v instanceof Number n) return n.doubleValue();
            return parseDoubleSafe(String.valueOf(v));
        }
        return parseDoubleSafe(token);
    }

    private Double parseDoubleSafe(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    public String fillStatement(String pattern, Map<String, String> params) {
        if (pattern == null) return "";
        if (params == null || params.isEmpty()) return pattern;
        Matcher m = PLACEHOLDER_PATTERN.matcher(pattern);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String key = m.group(1);
            String val = params.getOrDefault(key, m.group(0));
            m.appendReplacement(sb, Matcher.quoteReplacement(val));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public String buildSignature(String templateId, Map<String, String> params) {
        StringBuilder sb = new StringBuilder(templateId != null ? templateId : "EG");
        if (params != null && !params.isEmpty()) {
            TreeMap<String, String> sorted = new TreeMap<>(params);
            for (Map.Entry<String, String> e : sorted.entrySet()) {
                sb.append("|").append(e.getKey()).append("=").append(e.getValue());
            }
        }
        return sb.toString();
    }

    public GeneratedSlotResult generateSlotContent(PlannedSlot slot, String modelOverride) {
        return generateOrEditSlot(slot, null, null, modelOverride);
    }

    public GeneratedSlotResult generateOrEditSlot(PlannedSlot slot,
                                                  SlotContent currentSlot,
                                                  String instruction,
                                                  String modelOverride) {
        GeneratedSlotResult res = new GeneratedSlotResult();
        res.slot = slot;
        res.modelUsed = (modelOverride != null && !modelOverride.isBlank())
                ? modelOverride : (nemotronService != null ? nemotronService.getActiveModelName() : "deterministic-template");
        res.totalAttempts = 1;
        res.templateCooldownRelaxed = slot.templateCooldownWarning != null && !slot.templateCooldownWarning.isBlank();
        res.templateCooldownWarning = slot.templateCooldownWarning;
        res.difficultyParityWarning = slot.difficultyParityWarning;

        boolean hasInstr = instruction != null && !instruction.isBlank();
        boolean rephraseOnly = hasInstr && isRephraseOnlyInstruction(instruction);

        if (hasInstr && !rephraseOnly) {
            // Regenerate with a new seed / parameter combination (never identical signature when possible)
            mutateForRegenerate(slot);
        } else if ((slot.plainTemplateStatement == null || slot.plainTemplateStatement.isBlank()) && slot.templateId != null) {
            EgTemplate tpl = findTemplateById(slot.templateId);
            if (tpl != null) {
                SampledParams sp = sampleValidParams(tpl, slot.seed != null ? slot.seed : System.nanoTime());
                if (sp != null) {
                    slot.seed = sp.seed;
                    slot.templateParams = sp.formatted;
                    slot.templateSignature = buildSignature(tpl.id, sp.formatted);
                    slot.plainTemplateStatement = fillStatement(tpl.statementPattern, sp.formatted);
                }
            }
        }

        String plain = slot.plainTemplateStatement != null ? slot.plainTemplateStatement : "";
        String finalText = plain;
        boolean aiUsed = false;

        if (!plain.isBlank() && (useAiWording || rephraseOnly)) {
            WordingOutcome wording = rewriteWordingWithValidation(plain, slot.problemType, modelOverride);
            finalText = wording.text;
            aiUsed = wording.aiUsed;
        }
        slot.aiWordingUsed = aiUsed;

        SlotContent content = new SlotContent();
        if (slot.subMarks != null && slot.subMarks.size() > 1 && finalText.contains("||")) {
            content.stem = "";
            String[] segs = finalText.split("\\s*\\|\\|\\s*");
            for (int i = 0; i < slot.subMarks.size(); i++) {
                SubpartItem sp = new SubpartItem();
                sp.marks = slot.subMarks.get(i);
                sp.text = i < segs.length ? segs[i].trim() : finalText;
                content.subparts.add(sp);
            }
        } else {
            content.stem = finalText;
            content.subparts = new ArrayList<>();
        }
        content.templateId = slot.templateId;
        content.problemType = slot.problemType;
        content.seed = slot.seed;
        content.templateSignature = slot.templateSignature;
        content.templateParams = slot.templateParams;
        content.aiWordingUsed = aiUsed;

        res.content = content;
        res.finalValid = !finalText.isBlank();
        res.needsReview = !res.finalValid
                || (slot.templateCooldownWarning != null && !slot.templateCooldownWarning.isBlank())
                || (slot.difficultyParityWarning != null && !slot.difficultyParityWarning.isBlank());
        if (slot.templateCooldownWarning != null) {
            res.reviewReason = slot.templateCooldownWarning;
        } else if (slot.difficultyParityWarning != null) {
            res.reviewReason = slot.difficultyParityWarning;
        }

        SlotAttemptLog log = new SlotAttemptLog();
        log.attempt = 1;
        log.valid = res.finalValid;
        log.violations = new ArrayList<>();
        res.attemptLogs.add(log);
        return res;
    }

    private boolean isRephraseOnlyInstruction(String instr) {
        String lower = instr.toLowerCase(Locale.ROOT);
        boolean wantsWording = lower.contains("rephrase") || lower.contains("reword") || lower.contains("wording");
        boolean wantsChangeValues = lower.contains("new parameter") || lower.contains("new values")
                || lower.contains("new number") || lower.contains("new question") || lower.contains("regenerate");
        return wantsWording && !wantsChangeValues;
    }

    private void mutateForRegenerate(PlannedSlot slot) {
        String prevSig = slot.templateSignature;
        EgTemplate tpl = findTemplateById(slot.templateId);
        if (tpl != null) {
            long base = (slot.seed != null ? slot.seed : System.nanoTime()) + 7919L;
            for (int t = 0; t < 15; t++) {
                SampledParams sp = sampleValidParams(tpl, base + t * 104729L);
                if (sp != null) {
                    String newSig = buildSignature(tpl.id, sp.formatted);
                    if (!newSig.equals(prevSig)) {
                        slot.seed = sp.seed;
                        slot.templateParams = sp.formatted;
                        slot.templateSignature = newSig;
                        slot.plainTemplateStatement = fillStatement(tpl.statementPattern, sp.formatted);
                        return;
                    }
                }
            }
        }
        // Fallback: switch to another template in the same unit if available
        List<EgTemplate> pool = getTemplatesForCourseAndUnit(null, slot.unit);
        for (EgTemplate cand : pool) {
            if (cand.id != null && !cand.id.equals(slot.templateId)) {
                SampledParams sp = sampleValidParams(cand, System.nanoTime());
                if (sp != null) {
                    slot.templateId = cand.id;
                    slot.problemType = cand.problemType;
                    slot.difficulty = cand.difficulty;
                    slot.seed = sp.seed;
                    slot.templateParams = sp.formatted;
                    slot.templateSignature = buildSignature(cand.id, sp.formatted);
                    slot.plainTemplateStatement = fillStatement(cand.statementPattern, sp.formatted);
                    return;
                }
            }
        }
    }

    public EgTemplate findTemplateById(String templateId) {
        if (templateId == null || templatesFile == null || templatesFile.courses == null) return null;
        for (List<EgTemplate> list : templatesFile.courses.values()) {
            if (list == null) continue;
            for (EgTemplate t : list) {
                if (templateId.equalsIgnoreCase(t.id)) return t;
            }
        }
        return null;
    }

    public static class WordingOutcome {
        public String text;
        public boolean aiUsed;

        public WordingOutcome(String text, boolean aiUsed) {
            this.text = text;
            this.aiUsed = aiUsed;
        }
    }

    /**
     * Rewrites the filled template into clean 1-2 sentence exam phrasing using the existing AI,
     * keeping every number, unit, angle, point name, and technical term unchanged.
     * Validates numbers multiset + key technical terms + <=130% word count; retries once,
     * otherwise falls back silently to plain text. Never throws or fails generation.
     */
    public WordingOutcome rewriteWordingWithValidation(String plainStatement,
                                                       String problemType,
                                                       String modelOverride) {
        if (plainStatement == null || plainStatement.isBlank() || nemotronService == null) {
            return new WordingOutcome(plainStatement, false);
        }

        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                String prompt = "Rephrase this Engineering Graphics exam question into clear, concise Anna University "
                        + "exam wording (1 to 2 sentences).\n"
                        + "STRICT RULES:\n"
                        + "1. Keep EVERY single number, dimension, fraction, angle, unit (mm, degrees), point name (A, B, P, Q, HP, VP, PP, GP), and technical term IDENTICAL.\n"
                        + "2. Do NOT add or remove numerical values.\n"
                        + "3. Do NOT exceed " + Math.max(8, (int) Math.ceil(countWords(plainStatement) * 1.30)) + " words.\n"
                        + "4. Output ONLY the rephrased question text with no quotes or preamble.\n\n"
                        + "QUESTION:\n" + plainStatement;

                String candidate = nemotronService.generateExamContent(prompt);
                if (candidate == null || candidate.isBlank()
                        || candidate.startsWith("Error generating")
                        || candidate.startsWith("Failed to generate")) {
                    continue;
                }
                String cleaned = candidate.trim()
                        .replaceAll("^\"|\"$", "")
                        .replaceAll("\\s+", " ")
                        .trim();
                if (validateRewordedStatement(plainStatement, cleaned, problemType)) {
                    return new WordingOutcome(cleaned, true);
                }
            } catch (Exception ex) {
                logger.debug("EG AI wording attempt {} failed safely: {}", attempt, ex.getMessage());
            }
        }
        return new WordingOutcome(plainStatement, false);
    }

    public boolean validateRewordedStatement(String original, String candidate, String problemType) {
        if (original == null || candidate == null || candidate.isBlank()) return false;

        // 1. Word count <= 130% of template statement
        int origWords = countWords(original);
        int candWords = countWords(candidate);
        if (origWords > 0 && candWords > Math.ceil(origWords * 1.30)) {
            return false;
        }

        // 2. Identical sorted multiset of all numeric tokens
        List<String> origNums = extractNumbersMultiset(original);
        List<String> candNums = extractNumbersMultiset(candidate);
        if (!origNums.equals(candNums)) {
            return false;
        }

        // 3. Preserve key technical terms and uppercase drawing plane/point references
        String candLower = candidate.toLowerCase(Locale.ROOT);
        if (problemType != null && !problemType.isBlank()) {
            String pt = problemType.toLowerCase(Locale.ROOT);
            if (original.toLowerCase(Locale.ROOT).contains(pt) && !candLower.contains(pt)) {
                return false;
            }
        }
        for (String ref : List.of("HP", "VP", "PP", "GP", "XY", "mm")) {
            Pattern p = Pattern.compile("\\b" + Pattern.quote(ref) + "\\b");
            if (p.matcher(original).find() && !p.matcher(candidate).find()) {
                return false;
            }
        }
        return true;
    }

    private List<String> extractNumbersMultiset(String text) {
        List<String> nums = new ArrayList<>();
        Matcher m = NUMBER_PATTERN.matcher(text);
        while (m.find()) {
            nums.add(m.group());
        }
        Collections.sort(nums);
        return nums;
    }

    private int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        return text.trim().split("\\s+").length;
    }

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
