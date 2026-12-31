package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService.ValidationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Consumer;

@Service
public class ExamSlotGeneratorService {

    private static final Logger logger = LoggerFactory.getLogger(ExamSlotGeneratorService.class);

    private final NemotronService nemotronService;
    private final ExamSlotValidatorService validatorService;
    private final BlueprintConfigService blueprintConfigService;
    private final InstructionParser instructionParser;
    private final McqValidatorService mcqValidatorService;
    private final TamilTranslationService tamilTranslationService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    private EngineeringGraphicsTemplateService engineeringGraphicsTemplateService;

    private EngineeringGraphicsTemplateService resolveEgService() {
        if (engineeringGraphicsTemplateService == null) {
            engineeringGraphicsTemplateService = new EngineeringGraphicsTemplateService(nemotronService, null, null);
        }
        return engineeringGraphicsTemplateService;
    }

    public void setEngineeringGraphicsTemplateService(EngineeringGraphicsTemplateService service) {
        this.engineeringGraphicsTemplateService = service;
    }

    @Value("${exam.generation.max-retries:3}")
    private int maxRetries = 3;

    @Value("${exam.duplicate.threshold:0.82}")
    private double duplicateThreshold = 0.82;

    @Value("${exam.generation.temperature:0.3}")
    private double temperature = 0.3;

    @Value("${nexus.chat.edit-timeout-seconds:90}")
    private int chatEditTimeoutSeconds = 90;

    @Autowired(required = false)
    private InstructionSatisfactionChecker satisfactionChecker;

    @Autowired(required = false)
    private SlotLockGuard slotLockGuard;

    public void setChatEditTimeoutSeconds(int seconds) {
        this.chatEditTimeoutSeconds = Math.max(1, seconds);
    }

    private InstructionSatisfactionChecker resolveSatisfactionChecker() {
        if (satisfactionChecker == null) {
            satisfactionChecker = new InstructionSatisfactionChecker(validatorService, blueprintConfigService);
        }
        return satisfactionChecker;
    }

    private SlotLockGuard resolveSlotLockGuard() {
        if (slotLockGuard == null) {
            slotLockGuard = new SlotLockGuard(blueprintConfigService);
        }
        return slotLockGuard;
    }

    @Autowired
    public ExamSlotGeneratorService(NemotronService nemotronService,
                                    ExamSlotValidatorService validatorService,
                                    BlueprintConfigService blueprintConfigService,
                                    InstructionParser instructionParser,
                                    @Autowired(required = false) McqValidatorService mcqValidatorService,
                                    @Autowired(required = false) TamilTranslationService tamilTranslationService) {
        this.nemotronService = nemotronService;
        this.validatorService = validatorService;
        this.blueprintConfigService = blueprintConfigService;
        this.instructionParser = instructionParser;
        this.mcqValidatorService = mcqValidatorService != null
                ? mcqValidatorService
                : new McqValidatorService(validatorService);
        this.tamilTranslationService = tamilTranslationService != null
                ? tamilTranslationService
                : new TamilTranslationService(nemotronService);
    }

    public ExamSlotGeneratorService(NemotronService nemotronService,
                                    ExamSlotValidatorService validatorService,
                                    BlueprintConfigService blueprintConfigService,
                                    InstructionParser instructionParser) {
        this(nemotronService, validatorService, blueprintConfigService, instructionParser,
                new McqValidatorService(validatorService), new TamilTranslationService(nemotronService));
    }

    public ExamSlotGeneratorService(NemotronService nemotronService,
                                    ExamSlotValidatorService validatorService,
                                    BlueprintConfigService blueprintConfigService) {
        this(nemotronService, validatorService, blueprintConfigService, new InstructionParser(),
                new McqValidatorService(validatorService), new TamilTranslationService(nemotronService));
    }

    public Map<String, Object> buildSlotJsonSchema() {
        return buildSlotJsonSchema(false, 0);
    }

    public Map<String, Object> buildSlotJsonSchema(boolean hasSubparts, int subpartCount) {
        Map<String, Object> tableSchema = Map.of(
                "type", List.of("object", "null"),
                "properties", Map.of(
                        "headers", Map.of("type", "array", "items", Map.of("type", "string")),
                        "rows", Map.of("type", "array", "items", Map.of("type", "array", "items", Map.of("type", "string")))
                ),
                "required", List.of("headers", "rows")
        );

        if (!hasSubparts) {
            return Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "stem", Map.of("type", "string"),
                            "table", tableSchema
                    ),
                    "required", List.of("stem")
            );
        }

        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "subparts", Map.of(
                                "type", "array",
                                "minItems", Math.max(2, subpartCount),
                                "maxItems", Math.max(2, subpartCount),
                                "items", Map.of(
                                        "type", "object",
                                        "properties", Map.of(
                                                "text", Map.of("type", "string"),
                                                "marks", Map.of("type", "integer")
                                        ),
                                        "required", List.of("text", "marks")
                                )
                        ),
                        "table", tableSchema
                ),
                "required", List.of("subparts")
        );
    }

    public List<GeneratedSlotResult> generateSlots(ExamPlan plan,
                                                   String partFilter,
                                                   List<HistoricalQuestion> archive,
                                                   String modelOverride,
                                                   Consumer<GeneratedSlotResult> onSlotDone) {
        List<GeneratedSlotResult> results = new ArrayList<>();
        List<String> acceptedPaperTexts = new ArrayList<>();
        Map<String, Integer> partBVerbCounts = new LinkedHashMap<>();
        BlueprintRules rules = blueprintConfigService.getRules();

        int quizTotal = (int) plan.slots.stream().filter(this::isMcqSlot).count();
        McqValidatorService.McqAggregateStats mcqStats = quizTotal > 0
                ? new McqValidatorService.McqAggregateStats(quizTotal)
                : null;
        long quizSeed = ((plan.courseId != null ? plan.courseId.hashCode() : 17L) * 1000003L)
                ^ System.currentTimeMillis();
        int mcqIndex = 0;

        for (PlannedSlot slot : plan.slots) {
            if (partFilter != null && !partFilter.isBlank() && !slot.part.equalsIgnoreCase(partFilter)) {
                continue;
            }
            List<String> overusedVerbs = new ArrayList<>();
            if ("B".equalsIgnoreCase(slot.part)) {
                int cap = rules.partBMaxSameVerbCount > 0 ? rules.partBMaxSameVerbCount : 3;
                for (Map.Entry<String, Integer> e : partBVerbCounts.entrySet()) {
                    if (e.getValue() >= cap) {
                        overusedVerbs.add(e.getKey());
                    }
                }
            }
            int currentMcqIdx = isMcqSlot(slot) ? mcqIndex++ : 0;
            GeneratedSlotResult res = ("MAIN".equalsIgnoreCase(slot.part) || (slot.templateId != null && !slot.templateId.isBlank()))
                    ? resolveEgService().generateSlotContent(slot, modelOverride)
                    : generateSingleSlotWithRetriesInternal(
                            plan.courseName, slot, archive, acceptedPaperTexts, null, null, null,
                            modelOverride, overusedVerbs, mcqStats, quizSeed, currentMcqIdx);
            com.nandhatech.nexusobe.model.PaperLanguage lang =
                    com.nandhatech.nexusobe.model.PaperLanguage.parseOrDefault(plan.paperLanguage);
            if (lang != com.nandhatech.nexusobe.model.PaperLanguage.EN && tamilTranslationService != null) {
                tamilTranslationService.translateResultIfNeeded(res, lang);
            }
            results.add(res);
            if (isMcqSlot(slot) && mcqStats != null && res.content != null) {
                mcqStats.record(res.content);
            }
            String flat = validatorService.flattenSlotText(res.content);
            if (!flat.isBlank()) {
                acceptedPaperTexts.add(flat);
            }
            if ("B".equalsIgnoreCase(slot.part) && res.content != null) {
                String leadVerb = validatorService.extractLeadingWord(
                        res.content.stem != null && !res.content.stem.isBlank()
                                ? res.content.stem
                                : (res.content.subparts != null && !res.content.subparts.isEmpty() ? res.content.subparts.get(0).text : ""));
                if (!leadVerb.isEmpty()) {
                    partBVerbCounts.merge(leadVerb, 1, Integer::sum);
                }
            }
            if (onSlotDone != null) {
                onSlotDone.accept(res);
            }
        }
        return results;
    }

    /**
     * Generates or edits one slot with up to maxRetries (3) retries, feeding violations back to Ollama.
     * Respects explicit faculty directives, shape changes, and performs an AI self-check on chat edits.
     */
    public GeneratedSlotResult generateSingleSlotWithRetries(String courseName,
                                                             PlannedSlot slot,
                                                             List<HistoricalQuestion> archive,
                                                             List<String> acceptedPaperTexts,
                                                             SlotContent currentSlot,
                                                             String editInstruction,
                                                             String selectedText,
                                                             String modelOverride) {
        return generateSingleSlotWithRetries(
                courseName, slot, archive, acceptedPaperTexts, currentSlot, editInstruction, selectedText, modelOverride, Collections.emptyList());
    }

    public GeneratedSlotResult generateSingleSlotWithRetries(String courseName,
                                                             PlannedSlot slot,
                                                             List<HistoricalQuestion> archive,
                                                             List<String> acceptedPaperTexts,
                                                             SlotContent currentSlot,
                                                             String editInstruction,
                                                             String selectedText,
                                                             String modelOverride,
                                                             List<String> forbiddenStarters) {
        long seed = ((slot != null && slot.id != null ? slot.id.hashCode() : 19L) * 31L) ^ System.currentTimeMillis();
        return generateSingleSlotWithRetriesInternal(
                courseName, slot, archive, acceptedPaperTexts, currentSlot, editInstruction, selectedText,
                modelOverride, forbiddenStarters, null, seed, 0);
    }

    /**
     * Hardened chat-edit loop with up to 4 attempts, progressive temperatures [0.3, 0.5, 0.7, 0.8],
     * rotated starter verb + sub-topic hint per retry, avoid-list for recent proposals,
     * timeout cap (nexus.chat.edit-timeout-seconds), SlotLockGuard, and authoritative InstructionSatisfactionChecker.
     */
    public GeneratedSlotResult generateChatEditWithGuards(String courseName,
                                                            PlannedSlot baseSlot,
                                                            EditIntent intent,
                                                            ParsedInstruction parsedInstruction,
                                                            List<HistoricalQuestion> archive,
                                                            List<String> otherPaperTexts,
                                                            Set<String> usedSubTopicsSamePart,
                                                            List<String> unitTopicsList,
                                                            List<String> avoidRecentProposals,
                                                            SlotContent currentSlot,
                                                            String selectedText,
                                                            String modelOverride,
                                                            Long seedOverride) {
        long variationSeed = (seedOverride != null && seedOverride > 0)
                ? seedOverride
                : (((baseSlot != null && baseSlot.id != null ? baseSlot.id.hashCode() : 19L) * 131L) ^ System.currentTimeMillis());

        SlotLockGuard lockGuard = resolveSlotLockGuard();
        PlannedSlot workingSlot = lockGuard.enforceLocksAndBuildTarget(baseSlot, parsedInstruction, unitTopicsList);

        GeneratedSlotResult res = new GeneratedSlotResult();
        res.slot = workingSlot;
        res.modelUsed = (modelOverride != null && !modelOverride.isBlank())
                ? modelOverride : nemotronService.getActiveModelName();
        res.seed = variationSeed;

        if ("MAIN".equalsIgnoreCase(workingSlot.part) || (workingSlot.templateId != null && !workingSlot.templateId.isBlank())) {
            GeneratedSlotResult egRes = resolveEgService().generateOrEditSlot(
                    workingSlot, currentSlot, parsedInstruction != null ? parsedInstruction.rawInstruction : "", modelOverride);
            egRes.seed = variationSeed;
            egRes.status = egRes.finalValid ? "VALID" : "FAILED";
            return egRes;
        }

        double[] attemptTemps = {0.3, 0.5, 0.7, 0.8};
        long deadlineNanos = System.nanoTime() + (long) Math.max(1, chatEditTimeoutSeconds) * 1_000_000_000L;

        InstructionSatisfactionChecker checker = resolveSatisfactionChecker();
        List<String> lastFailureReasons = Collections.emptyList();
        List<String> permittedVerbs = validatorService.getPermittedVerbs(workingSlot.bloomLevel);
        boolean isMcq = isMcqSlot(workingSlot);
        boolean hasSubparts = !isMcq && workingSlot.subMarks != null && workingSlot.subMarks.size() > 1;
        int subpartCount = hasSubparts ? workingSlot.subMarks.size() : 0;
        String systemPrompt = isMcq ? buildMcqSystemPrompt() : buildSystemPrompt(hasSubparts);
        Map<String, Object> schema = isMcq ? buildMcqJsonSchema() : buildSlotJsonSchema(hasSubparts, subpartCount);
        int numPredict = isMcq ? 360 : resolveNumPredict(workingSlot.part);

        SlotContent bestCandidate = null;
        CheckReport bestReport = null;
        int bestFailCount = Integer.MAX_VALUE;
        boolean timedOut = false;

        for (int attempt = 1; attempt <= attemptTemps.length; attempt++) {
            if (System.nanoTime() > deadlineNanos) {
                timedOut = true;
                break;
            }
            variationSeed++;
            double callTemp = attemptTemps[attempt - 1];

            // Rotate suggested opening verb & sub-topic hint across retries
            String hintVerb = (permittedVerbs != null && !permittedVerbs.isEmpty())
                    ? permittedVerbs.get((int) ((Math.abs(variationSeed) + attempt) % permittedVerbs.size()))
                    : null;
            String hintSubTopic = (unitTopicsList != null && !unitTopicsList.isEmpty())
                    ? pickAlternativeSubTopic(unitTopicsList, workingSlot.subTopic, usedSubTopicsSamePart, attempt - 1)
                    : null;

            String userPrompt = buildFocusedChatUserPrompt(
                    courseName, workingSlot, intent, parsedInstruction, currentSlot, selectedText,
                    otherPaperTexts, avoidRecentProposals, hintVerb, hintSubTopic, lastFailureReasons);

            String raw = nemotronService.generateStructuredJson(
                    systemPrompt, userPrompt, schema, modelOverride, callTemp, numPredict);

            SlotContent parsed;
            if (isMcq) {
                parsed = mcqValidatorService.parseMcqSlotJson(raw);
                if (parsed != null) mcqValidatorService.shuffleOptionsSeeded(parsed, variationSeed, attempt);
            } else {
                parsed = validatorService.parseSlotJson(raw);
            }

            CheckReport report = checker.checkCandidate(
                    intent, parsedInstruction, baseSlot, workingSlot, currentSlot, parsed,
                    archive, otherPaperTexts, usedSubTopicsSamePart, unitTopicsList, avoidRecentProposals, duplicateThreshold);

            // Second-opinion AI self-check ONLY runs if Java checks passed.
            // Self-check is strictly informational: it NEVER rejects, blocks, or triggers retries.
            String secondOpinionNote = null;
            if (report.allPassed && !isMcq) {
                SelfCheckOutcome selfCheck = performChatSelfCheck(
                        parsedInstruction != null ? parsedInstruction.rawInstruction : "", parsed, modelOverride);
                if ("FAIL".equalsIgnoreCase(selfCheck.verdict) && selfCheck.reason != null && !selfCheck.reason.isBlank()) {
                    secondOpinionNote = "AI second opinion: " + selfCheck.reason;
                }
            }

            SlotAttemptLog log = new SlotAttemptLog();
            log.attempt = attempt;
            log.valid = report.allPassed;
            log.violations = new ArrayList<>(report.failureReasons);
            log.maxSimilarity = report.maxSimilarity;
            log.matchedDuplicate = report.matchedDuplicate;
            log.rawOutput = null; // Never persist/log raw question text in attempt debug logs
            res.attemptLogs.add(log);

            if (report.failedCodes.size() < bestFailCount || (report.failedCodes.size() == bestFailCount && bestCandidate == null)) {
                bestFailCount = report.failedCodes.size();
                bestCandidate = parsed;
                bestReport = report;
            }

            if (report.allPassed) {
                if (report.matchedSubTopic != null) {
                    workingSlot.subTopic = report.matchedSubTopic;
                }
                res.content = parsed;
                res.finalValid = true;
                res.needsReview = false;
                res.status = "VALID";
                res.secondOpinionNote = secondOpinionNote;
                res.seed = variationSeed;
                res.totalAttempts = attempt;
                res.maxSimilarity = report.maxSimilarity;
                res.matchedDuplicate = report.matchedDuplicate;
                res.checks = report.checks;
                res.failedCheckCodes = Collections.emptyList();
                return res;
            }

            lastFailureReasons = report.failureReasons;
            logger.info("Chat edit slot {} attempt {} rejected codes={}", workingSlot.id, attempt, report.failedCodes);
        }

        // All attempts failed or timed out — NEVER present unchanged text as a valid/new proposal
        res.seed = variationSeed;
        res.totalAttempts = res.attemptLogs.size();
        res.finalValid = false;
        res.needsReview = true;
        res.status = "FAILED";
        if (timedOut) {
            res.honestMessage = "Chat edit timed out after " + chatEditTimeoutSeconds + "s before finding a compliant replacement for "
                    + workingSlot.co + " / " + workingSlot.bloomLevel + ".";
            res.failedCheckCodes = List.of("TIMEOUT");
            res.checks = List.of(new CheckResult("TIMEOUT", "Time limit", false, res.honestMessage));
            res.reviewReason = res.honestMessage;
            res.content = null;
        } else {
            res.honestMessage = "I could not change this question while keeping "
                    + workingSlot.co + " and " + workingSlot.bloomLevel + ".";
            res.failedCheckCodes = bestReport != null ? new ArrayList<>(bestReport.failedCodes) : List.of("VALIDATOR");
            res.checks = bestReport != null ? new ArrayList<>(bestReport.checks) : Collections.emptyList();
            res.reviewReason = bestReport != null ? String.join("; ", bestReport.failureReasons) : res.honestMessage;
            res.maxSimilarity = bestReport != null ? bestReport.maxSimilarity : 0.0;
            res.matchedDuplicate = bestReport != null ? bestReport.matchedDuplicate : null;
            // Never leak/present unchanged previous text as an After proposal
            res.content = (bestCandidate != null && (bestReport == null || !bestReport.failedCodes.contains("CHANGED")))
                    ? bestCandidate : null;
        }
        return res;
    }

    private String pickAlternativeSubTopic(List<String> unitTopics, String currentSubTopic, Set<String> usedSamePart, int rotation) {
        List<String> candidates = new ArrayList<>();
        for (String t : unitTopics) {
            if (t == null || t.isBlank()) continue;
            if (currentSubTopic != null && t.equalsIgnoreCase(currentSubTopic)) continue;
            if (usedSamePart != null && usedSamePart.contains(t.toLowerCase(Locale.ROOT))) continue;
            candidates.add(t);
        }
        if (candidates.isEmpty()) {
            for (String t : unitTopics) {
                if (t != null && !t.isBlank()) candidates.add(t);
            }
        }
        if (candidates.isEmpty()) return null;
        return candidates.get(rotation % candidates.size());
    }

    private String buildFocusedChatUserPrompt(String courseName,
                                              PlannedSlot slot,
                                              EditIntent intent,
                                              ParsedInstruction directive,
                                              SlotContent currentSlot,
                                              String selectedText,
                                              List<String> otherPaperTexts,
                                              List<String> avoidRecentProposals,
                                              String rotatedVerb,
                                              String subTopicHint,
                                              List<String> previousFailures) {
        BlueprintRules rules = blueprintConfigService.getRules();
        List<String> permitted = validatorService.getPermittedVerbs(slot.bloomLevel);
        boolean hasSubparts = slot.subMarks != null && slot.subMarks.size() > 1;
        EditConstraints c = intent != null && intent.constraints != null ? intent.constraints : new EditConstraints();
        int maxWords = c.maxWords != null ? c.maxWords
                : ("A".equalsIgnoreCase(slot.part) ? rules.partAMaxWords
                : (hasSubparts ? rules.partBSubpartMaxWords : rules.partBSingleMaxWords));

        StringBuilder sb = new StringBuilder();
        sb.append("LOCKED SLOT SPEC:\n")
                .append("Course: ").append(courseName)
                .append(" | Slot: ").append(slot.id)
                .append(" | Part ").append(slot.part)
                .append(" | Unit ").append(slot.unit)
                .append(" (").append(slot.unitTitle).append(")")
                .append(" | CO: ").append(slot.co)
                .append(" | K Level: ").append(slot.bloomLevel)
                .append(" | Marks: ").append(slot.marks).append("\n");

        sb.append("Target topic: ").append(subTopicHint != null ? subTopicHint : slot.topic).append("\n");
        if (c.verb != null && !c.verb.isBlank()) {
            sb.append("MUST start with verb: ").append(c.verb).append("\n");
        } else if (rotatedVerb != null && !rotatedVerb.isBlank()) {
            sb.append("Suggested opening verb (from ").append(slot.bloomLevel).append(" tier): ").append(rotatedVerb)
                    .append(" (other allowed: ").append(String.join(", ", permitted)).append(")\n");
        } else {
            sb.append("Allowed opening verbs: ").append(String.join(", ", permitted)).append("\n");
        }

        if (!hasSubparts) {
            sb.append("Shape: SINGLE stem question (subparts = []), max ").append(maxWords).append(" words.\n");
        } else {
            sb.append("Shape: SPLIT into ").append(slot.subMarks.size()).append(" subparts with marks ")
                    .append(slot.subMarks).append(", max ").append(maxWords).append(" words each.\n");
        }

        sb.append("\nUSER INSTRUCTION: ").append(directive != null ? directive.rawInstruction : "").append("\n");
        sb.append("DERIVED CONSTRAINTS:\n");
        if (intent != null && intent.action != null) {
            sb.append("- Action: ").append(intent.action.name()).append(" (MUST be meaningfully different from PREVIOUS)\n");
        }
        if (!c.topicKeywords.isEmpty()) sb.append("- Must test topic keyword(s): ").append(String.join(", ", c.topicKeywords)).append("\n");
        if (!c.mustInclude.isEmpty()) sb.append("- Must include: ").append(String.join(", ", c.mustInclude)).append("\n");
        if (!c.mustExclude.isEmpty()) sb.append("- Must EXCLUDE: ").append(String.join(", ", c.mustExclude)).append("\n");
        if (c.numerical) sb.append("- Must be a numerical/quantitative problem with explicit numbers and units.\n");
        if (Boolean.TRUE.equals(c.tableRequired)) {
            sb.append("- MUST include a non-null \"table\" JSON with headers and at least ")
                    .append(Math.max(2, rules.numericalK3MinTableRows)).append(" rows.\n");
        } else if (Boolean.FALSE.equals(c.tableRequired)) {
            sb.append("- MUST NOT include a table (\"table\": null).\n");
        }
        if (selectedText != null && !selectedText.isBlank()) {
            sb.append("- Focus phrase highlighted by user: ").append(selectedText).append("\n");
        }

        if (currentSlot != null) {
            String prevFlat = validatorService.flattenSlotText(currentSlot);
            if (!prevFlat.isBlank()) {
                sb.append("\nPREVIOUS (DO NOT repeat, copy, or lightly reword this):\n")
                        .append(prevFlat).append("\n");
            }
        }

        if (otherPaperTexts != null && !otherPaperTexts.isEmpty()) {
            sb.append("\nOTHER SLOTS SUMMARY (DO NOT overlap or duplicate):\n");
            int cap = Math.min(8, otherPaperTexts.size());
            for (int i = 0; i < cap; i++) {
                String t = otherPaperTexts.get(i);
                if (t != null && !t.isBlank()) {
                    sb.append("- ").append(t.length() > 110 ? t.substring(0, 110) + "..." : t).append("\n");
                }
            }
        }

        if (avoidRecentProposals != null && !avoidRecentProposals.isEmpty()) {
            sb.append("\nPREVIOUS REJECTED/RECENT PROPOSALS (MUST NOT repeat):\n");
            for (String av : avoidRecentProposals) {
                if (av != null && !av.isBlank()) sb.append("- ").append(av).append("\n");
            }
        }

        if (previousFailures != null && !previousFailures.isEmpty()) {
            sb.append("\nFIX ALL REJECTED CHECKS FROM PREVIOUS ATTEMPT:\n");
            for (String err : previousFailures) {
                sb.append("- ").append(err).append("\n");
            }
        }

        sb.append("\nOutput ONLY valid JSON.");
        return sb.toString();
    }

    private GeneratedSlotResult generateSingleSlotWithRetriesInternal(String courseName,
                                                                      PlannedSlot slot,
                                                                      List<HistoricalQuestion> archive,
                                                                      List<String> acceptedPaperTexts,
                                                                      SlotContent currentSlot,
                                                                      String editInstruction,
                                                                      String selectedText,
                                                                      String modelOverride,
                                                                      List<String> forbiddenStarters,
                                                                      McqValidatorService.McqAggregateStats mcqStats,
                                                                      long quizSeed,
                                                                      int mcqSlotIndex) {
        boolean isChatEdit = editInstruction != null && !editInstruction.isBlank();
        if ("MAIN".equalsIgnoreCase(slot.part) || (slot.templateId != null && !slot.templateId.isBlank())) {
            return resolveEgService().generateOrEditSlot(slot, currentSlot, editInstruction, modelOverride);
        }
        ParsedInstruction directive = isChatEdit
                ? instructionParser.parse(editInstruction, slot.marks, slot.subMarks)
                : null;
        PlannedSlot workingSlot = isChatEdit ? applyDirectiveToSlot(slot, directive) : slot;

        GeneratedSlotResult finalRes = new GeneratedSlotResult();
        finalRes.slot = workingSlot;
        finalRes.modelUsed = (modelOverride != null && !modelOverride.isBlank())
                ? modelOverride : nemotronService.getActiveModelName();

        boolean allowLonger = isChatEdit
                && editInstruction.toLowerCase(Locale.ROOT).matches(".*\\b(longer|expand|more words|lengthy|more detail)\\b.*");

        int maxAttempts = 1 + Math.max(0, maxRetries);
        List<String> lastViolations = Collections.emptyList();

        SlotContent bestContent = null;
        ValidationResult bestValidation = null;
        int bestViolationCount = Integer.MAX_VALUE;
        boolean selfCheckRetried = false;

        boolean isMcq = isMcqSlot(workingSlot);
        boolean hasSubparts = !isMcq && workingSlot.subMarks != null && workingSlot.subMarks.size() > 1;
        int subpartCount = hasSubparts ? workingSlot.subMarks.size() : 0;
        String systemPrompt = isMcq ? buildMcqSystemPrompt() : buildSystemPrompt(hasSubparts);
        Map<String, Object> schema = isMcq ? buildMcqJsonSchema() : buildSlotJsonSchema(hasSubparts, subpartCount);
        int numPredict = isMcq ? 360 : resolveNumPredict(workingSlot.part);

        for (int attempt = 1; attempt <= maxAttempts + 1; attempt++) {
            // Allow an extra attempt ONLY if self-check failed once on a chat edit
            if (attempt > maxAttempts && !selfCheckRetried) {
                break;
            }
            String userPrompt = isMcq
                    ? buildMcqUserPrompt(courseName, workingSlot, currentSlot, editInstruction, selectedText, lastViolations)
                    : buildSlotUserPrompt(
                            courseName, workingSlot, currentSlot, editInstruction, selectedText,
                            directive, forbiddenStarters, lastViolations);

            String raw = nemotronService.generateStructuredJson(
                    systemPrompt, userPrompt, schema, modelOverride, temperature, numPredict);

            SlotContent parsed;
            ValidationResult vr;
            if (isMcq) {
                parsed = mcqValidatorService.parseMcqSlotJson(raw);
                if (parsed != null) {
                    mcqValidatorService.shuffleOptionsSeeded(parsed, quizSeed, mcqSlotIndex);
                }
                vr = mcqValidatorService.validateMcq(
                        parsed, workingSlot, archive, acceptedPaperTexts, mcqStats, duplicateThreshold);
            } else {
                parsed = validatorService.parseSlotJson(raw);
                vr = validatorService.validateSlot(
                        workingSlot, parsed, archive, acceptedPaperTexts, duplicateThreshold, allowLonger, directive);
            }

            if (!isChatEdit && forbiddenStarters != null && !forbiddenStarters.isEmpty() && parsed != null) {
                String leadVerb = validatorService.extractLeadingWord(
                        parsed.stem != null && !parsed.stem.isBlank()
                                ? parsed.stem
                                : (parsed.subparts != null && !parsed.subparts.isEmpty() ? parsed.subparts.get(0).text : ""));
                if (forbiddenStarters.contains(leadVerb)) {
                    vr.violations.add("Opening verb '" + leadVerb + "' has reached the Part B variety cap ("
                            + blueprintConfigService.getRules().partBMaxSameVerbCount + "). Use a different verb.");
                    vr.valid = false;
                }
            }

            if (vr.valid && isChatEdit && !isMcq) {
                SelfCheckOutcome selfCheck = performChatSelfCheck(editInstruction, parsed, modelOverride);
                if ("FAIL".equalsIgnoreCase(selfCheck.verdict) && selfCheck.reason != null && !selfCheck.reason.isBlank()) {
                    finalRes.secondOpinionNote = "AI second opinion: " + selfCheck.reason;
                }
            }

            SlotAttemptLog log = new SlotAttemptLog();
            log.attempt = attempt;
            log.valid = vr.valid;
            log.violations = new ArrayList<>(vr.violations);
            log.maxSimilarity = vr.maxSimilarity;
            log.matchedDuplicate = vr.matchedDuplicate;
            log.rawOutput = raw != null && raw.length() > 600 ? raw.substring(0, 600) + "..." : raw;
            finalRes.attemptLogs.add(log);

            int score = parsed == null ? 999 : vr.violations.size();
            if (score < bestViolationCount || (score == bestViolationCount && bestContent == null)) {
                bestViolationCount = score;
                bestContent = parsed;
                bestValidation = vr;
            }

            if (vr.valid) {
                finalRes.content = parsed;
                finalRes.finalValid = true;
                finalRes.needsReview = false;
                finalRes.totalAttempts = attempt;
                finalRes.maxSimilarity = vr.maxSimilarity;
                finalRes.matchedDuplicate = vr.matchedDuplicate;
                return finalRes;
            }

            lastViolations = vr.violations;
            logger.info("Slot {} attempt {} failed validation: {}", slot.id, attempt, vr.violations);
        }

        if (bestContent == null) {
            bestContent = isMcq
                    ? buildMcqFallbackSlot(workingSlot, quizSeed, mcqSlotIndex)
                    : buildEmergencyFallbackSlot(workingSlot);
        }
        finalRes.content = bestContent;
        finalRes.finalValid = false;
        finalRes.needsReview = true;
        finalRes.reviewReason = bestValidation != null && !bestValidation.violations.isEmpty()
                ? String.join("; ", bestValidation.violations)
                : "Failed validation after " + maxAttempts + " attempts.";
        finalRes.totalAttempts = finalRes.attemptLogs.size();
        finalRes.maxSimilarity = bestValidation != null ? bestValidation.maxSimilarity : 0.0;
        finalRes.matchedDuplicate = bestValidation != null ? bestValidation.matchedDuplicate : null;
        return finalRes;
    }

    private static class SelfCheckOutcome {
        String verdict = "PASS";
        String reason = "";
    }

    private SelfCheckOutcome performChatSelfCheck(String instruction, SlotContent candidate, String modelOverride) {
        SelfCheckOutcome outcome = new SelfCheckOutcome();
        if (candidate == null) {
            return outcome;
        }
        try {
            // Expose ONLY question content & table to the self-check prompt — never internal engine fields
            // such as seed, templateSignature, templateId, or figure metadata.
            Map<String, Object> cleanPayload = new LinkedHashMap<>();
            if (candidate.subparts != null && !candidate.subparts.isEmpty()) {
                List<Map<String, Object>> partsOut = new ArrayList<>();
                for (SubpartItem sp : candidate.subparts) {
                    if (sp == null) continue;
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("text", sp.text != null ? sp.text : "");
                    item.put("marks", sp.marks);
                    partsOut.add(item);
                }
                cleanPayload.put("subparts", partsOut);
            } else {
                cleanPayload.put("stem", candidate.stem != null ? candidate.stem : "");
            }
            if (candidate.table != null) {
                cleanPayload.put("table", candidate.table);
            }

            String candidateJson = objectMapper.writeValueAsString(cleanPayload);
            Map<String, Object> checkSchema = Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "verdict", Map.of("type", "string", "enum", List.of("PASS", "FAIL", "UNSURE")),
                            "reason", Map.of("type", "string")
                    ),
                    "required", List.of("verdict", "reason")
            );
            String sys = "You are a university exam faculty reviewer. Judge ONLY two things: "
                    + "(1) whether the question matches the faculty's instruction, and "
                    + "(2) whether the question text makes academic sense for a university exam. "
                    + "NEVER judge or mention JSON formatting, schema keys, field names, seeds, or templates. "
                    + "If you are uncertain or it looks acceptable, return verdict \"UNSURE\" or \"PASS\". "
                    + "Reply strictly with JSON {\"verdict\": \"PASS\"|\"FAIL\"|\"UNSURE\", \"reason\": string}.";
            String usr = "Faculty instruction: '" + (instruction != null ? instruction : "") + "'\n"
                    + "Question content JSON:\n" + candidateJson + "\n"
                    + "Return PASS if it follows the instruction and makes sense, FAIL only for clear mismatch/nonsense, or UNSURE if unsure.";
            String raw = nemotronService.generateStructuredJson(sys, usr, checkSchema, modelOverride, 0.1, 120);
            if (raw != null && !raw.isBlank()) {
                int s = raw.indexOf('{');
                int e = raw.lastIndexOf('}');
                if (s != -1 && e > s) {
                    JsonNode node = objectMapper.readTree(raw.substring(s, e + 1));
                    String v = node.has("verdict") ? node.get("verdict").asText("PASS").trim().toUpperCase(Locale.ROOT) : "PASS";
                    String reason = node.has("reason") ? node.get("reason").asText("").trim() : "";
                    // Unsure or unparseable verdicts count as PASS; reject meta-complaints about JSON fields.
                    if ("FAIL".equals(v) && !reason.toLowerCase(Locale.ROOT).matches(".*(seed|template|json|schema|key|field).*")) {
                        outcome.verdict = "FAIL";
                        outcome.reason = reason;
                    } else {
                        outcome.verdict = "PASS";
                    }
                }
            }
        } catch (Exception e) {
            logger.debug("Chat self-check skipped due to parse/runtime error: {}", e.getMessage());
            outcome.verdict = "PASS";
        }
        return outcome;
    }

    private PlannedSlot applyDirectiveToSlot(PlannedSlot src, ParsedInstruction dir) {
        PlannedSlot copy = new PlannedSlot();
        copy.id = src.id;
        copy.part = src.part;
        copy.qNo = src.qNo;
        copy.marks = (dir != null && dir.marks != null) ? dir.marks : src.marks;
        copy.unit = src.unit;
        copy.unitHalf = src.unitHalf;
        copy.co = src.co;
        copy.pairId = src.pairId;
        copy.choice = src.choice;
        copy.bloomLevel = (dir != null && dir.kLevel != null && !dir.kLevel.isBlank())
                ? dir.kLevel
                : src.bloomLevel;
        if (dir != null && "SINGLE".equals(dir.shape)) {
            copy.subMarks = List.of(copy.marks);
        } else if (dir != null && "SPLIT".equals(dir.shape)) {
            if (dir.subMarks != null && dir.subMarks.size() > 1
                    && dir.subMarks.stream().mapToInt(Integer::intValue).sum() == copy.marks) {
                copy.subMarks = new ArrayList<>(dir.subMarks);
            } else {
                copy.subMarks = instructionParser.defaultSplitForMarks(
                        copy.marks, Math.max(2, dir.subpartCount), src.subMarks);
            }
        } else {
            if (src.subMarks != null && src.subMarks.size() > 1) {
                int oldSum = src.subMarks.stream().mapToInt(Integer::intValue).sum();
                if (oldSum == copy.marks) {
                    copy.subMarks = new ArrayList<>(src.subMarks);
                } else {
                    copy.subMarks = instructionParser.defaultSplitForMarks(copy.marks, src.subMarks.size(), src.subMarks);
                }
            } else {
                copy.subMarks = List.of(copy.marks);
            }
        }
        copy.topic = src.topic;
        copy.subtopics = src.subtopics != null ? new ArrayList<>(src.subtopics) : new ArrayList<>();
        if (copy.subMarks.size() > 1 && copy.subtopics.size() < 2 && copy.topic != null) {
            copy.subtopics.clear();
            copy.subtopics.add(copy.topic);
            copy.subtopics.add(copy.topic + " comparative analysis and practical application");
        }
        copy.unitTitle = src.unitTitle;
        copy.historicalCoverageCount = src.historicalCoverageCount;
        copy.allowedKLevels = src.allowedKLevels != null ? new ArrayList<>(src.allowedKLevels) : new ArrayList<>();
        copy.styleExamples = src.styleExamples != null ? new ArrayList<>(src.styleExamples) : new ArrayList<>();
        copy.avoidQuestions = src.avoidQuestions != null ? new ArrayList<>(src.avoidQuestions) : new ArrayList<>();
        return copy;
    }

    private int resolveNumPredict(String part) {
        BlueprintRules rules = blueprintConfigService.getRules();
        if ("A".equalsIgnoreCase(part)) return rules.partANumPredict;
        if ("C".equalsIgnoreCase(part)) return rules.partCNumPredict;
        return rules.partBNumPredict;
    }

    private String buildSystemPrompt(boolean hasSubparts) {
        if (!hasSubparts) {
            return "You are an Anna University exam question setter.\n" +
                    "Return ONLY valid JSON: { \"stem\": \"<single short exam question>\", \"table\": null }\n" +
                    "Rules:\n" +
                    "- Put the entire question in \"stem\". Never return subparts or extra keys.\n" +
                    "- Start directly with one of the allowed action verbs for the requested K level.\n" +
                    "- Never write labels like \"(i)\", \"1.\", \"(a)\" or marks inside \"stem\".\n" +
                    "- Never write answers, definitions, or background text. Put equations in $...$.";
        }
        return "You are an Anna University exam question setter.\n" +
                "Return ONLY valid JSON: { \"subparts\": [{\"text\": string, \"marks\": integer}, ...], \"table\": null }\n" +
                "Rules:\n" +
                "- Return the exact requested number of subparts and marks.\n" +
                "- Start each sub-part directly with one of the allowed action verbs for the requested K level.\n" +
                "- Never write labels like \"(i)\", \"i.\", \"(a)\" or marks like \"(7)\" inside any text.\n" +
                "- Never write answers, definitions, or HTML. Put equations in $...$.";
    }

    private String buildSlotUserPrompt(String courseName,
                                       PlannedSlot slot,
                                       SlotContent currentSlot,
                                       String editInstruction,
                                       String selectedText,
                                       ParsedInstruction directive,
                                       List<String> forbiddenStarters,
                                       List<String> previousViolations) {
        BlueprintRules rules = blueprintConfigService.getRules();
        List<String> permitted = validatorService.getPermittedVerbs(slot.bloomLevel);
        boolean hasSubparts = slot.subMarks != null && slot.subMarks.size() > 1;
        int maxWords = "A".equalsIgnoreCase(slot.part) ? rules.partAMaxWords
                : ("C".equalsIgnoreCase(slot.part) ? (hasSubparts ? rules.partBSubpartMaxWords : rules.partCSingleMaxWords)
                : (hasSubparts ? rules.partBSubpartMaxWords : rules.partBSingleMaxWords));

        StringBuilder sb = new StringBuilder();
        sb.append("Course: ").append(courseName).append("\n")
                .append("Part ").append(slot.part).append(" | Marks: ").append(slot.marks)
                .append(" | K Level: ").append(slot.bloomLevel)
                .append(" (Allowed starter verbs: ").append(String.join(", ", permitted)).append(")\n")
                .append("Topic (MUST appear in the question): ").append(slot.topic).append("\n");

        if (!hasSubparts) {
            sb.append("Format: SINGLE question in \"stem\", \"subparts\": []. ");
            if (slot.marks >= 13) {
                sb.append("At least ").append(rules.partBLongAnswerMinWords)
                        .append(" words; use a deep long-answer verb (Explain, Discuss, Illustrate, Outline, Compare, Analyze, Evaluate, Design, Derive) unless supplying a numerical data table. ");
            }
            sb.append("Never paste unit/topic titles with colons or headings like Overview/Basics/Introduction.\n");
        } else {
            sb.append("Format: \"stem\": \"\", \"subparts\": exactly ").append(slot.subMarks.size())
                    .append(" items with marks ").append(slot.subMarks)
                    .append(" (max ").append(maxWords).append(" words per sub-part). Do NOT repeat stem/context.\n");
            sb.append("Sub-parts MUST start with DIFFERENT action verbs and cover TWO DISTINCT subtopics:\n");
            if (slot.subtopics != null && slot.subtopics.size() >= slot.subMarks.size()) {
                for (int i = 0; i < slot.subMarks.size(); i++) {
                    sb.append("  Sub-part (").append(i + 1).append(") [").append(slot.subMarks.get(i))
                            .append(" marks]: focus on \"").append(slot.subtopics.get(i)).append("\"\n");
                }
            }
        }

        if ("K3".equalsIgnoreCase(slot.bloomLevel) || (directive != null && directive.addTable)) {
            sb.append("Table rule: If the question involves numerical calculation or dataset analysis (or table requested), you MUST include a real \"table\": {\"headers\":[...], \"rows\":[...]} with at least ")
                    .append(rules.numericalK3MinTableRows)
                    .append(" data rows. NEVER write 'given data', 'table below', 'dataset above', or 'as shown' unless \"table\" is populated.\n");
        } else {
            sb.append("Never refer to 'given data', 'following table', 'diagram', or 'as shown' without including an actual \"table\" array.\n");
        }

        if (forbiddenStarters != null && !forbiddenStarters.isEmpty()) {
            sb.append("Do NOT start with these overused Part B verbs: ")
                    .append(String.join(", ", forbiddenStarters)).append(".\n");
        }

        if (directive != null) {
            sb.append("\nMANDATORY EDIT DIRECTIVES:\n");
            if ("SINGLE".equals(directive.shape)) {
                sb.append("- MUST be ONE single question in \"stem\" with \"subparts\": [] carrying all ")
                        .append(slot.marks).append(" marks.\n");
            } else if ("SPLIT".equals(directive.shape)) {
                sb.append("- MUST be split into ").append(slot.subMarks.size())
                        .append(" subparts summing to ").append(slot.marks)
                        .append(" marks with marks ").append(slot.subMarks).append(".\n");
            }
            if (directive.kLevel != null) {
                sb.append("- MUST start with a ").append(directive.kLevel).append(" verb.\n");
            }
            if (directive.addTable) {
                sb.append("- MUST attach a non-null \"table\" with headers and at least ")
                        .append(rules.numericalK3MinTableRows).append(" rows.\n");
            }
            if (directive.addEquation) {
                sb.append("- MUST include a mathematical formula or equation in LaTeX ($...$).\n");
            }
            if (directive.harder) {
                sb.append("- Increase analytical depth, reasoning rigor, or design complexity.\n");
            }
            if (directive.easier) {
                sb.append("- Simplify phrasing and make the problem straightforward for undergraduates.\n");
            }
            if (directive.newTopic) {
                sb.append("- Switch to a fresh distinct aspect/sub-concept from unit '").append(slot.unitTitle).append("'.\n");
            }
        }

        if (slot.styleExamples != null && !slot.styleExamples.isEmpty()) {
            sb.append("\nStyle examples (short Anna University phrasing only — DO NOT copy):\n");
            for (String ex : slot.styleExamples) {
                sb.append("- ").append(ex).append("\n");
            }
        }

        if (slot.avoidQuestions != null && !slot.avoidQuestions.isEmpty()) {
            sb.append("\nAvoid repeating these past questions:\n");
            for (String av : slot.avoidQuestions) {
                sb.append("- ").append(av).append("\n");
            }
        }

        if (editInstruction != null && !editInstruction.isBlank()) {
            sb.append("\nEdit instruction: ").append(editInstruction).append("\n");
            if (currentSlot != null) {
                sb.append("Current question: ").append(validatorService.flattenSlotText(currentSlot)).append("\n");
            }
            if (selectedText != null && !selectedText.isBlank()) {
                sb.append("Selected text: ").append(selectedText).append("\n");
            }
        }

        if (previousViolations != null && !previousViolations.isEmpty()) {
            sb.append("\nFix all violations from previous attempt:\n");
            for (String v : previousViolations) {
                sb.append("- ").append(v).append("\n");
            }
        }

        sb.append("\nWrite ONE exam question about \"").append(slot.topic).append("\" in the style of the examples. ")
                .append("Start directly with one of these ").append(slot.bloomLevel).append(" verbs: ")
                .append(String.join(", ", permitted))
                .append(". Max ").append(maxWords)
                .append(" words. One sentence per sub-part. No answer, no definition, no background, no scenario unless Part C. Do not repeat the stem inside sub-parts. Output JSON only.");

        return sb.toString();
    }

    private boolean isMcqSlot(PlannedSlot slot) {
        return slot != null && "Q".equalsIgnoreCase(slot.part);
    }

    public Map<String, Object> buildMcqJsonSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "stem", Map.of("type", "string"),
                        "options", Map.of(
                                "type", "array",
                                "minItems", 4,
                                "maxItems", 4,
                                "items", Map.of(
                                        "type", "object",
                                        "properties", Map.of(
                                                "text", Map.of("type", "string")
                                        ),
                                        "required", List.of("text")
                                )
                        ),
                        "explanation", Map.of("type", "string")
                ),
                "required", List.of("stem", "options", "explanation")
        );
    }

    private String buildMcqSystemPrompt() {
        return "You are an Anna University OBE exam setter creating a conceptual 1-mark Multiple Choice Question (MCQ). "
                + "Return ONLY JSON matching {\"stem\": string, \"options\": [{\"text\": string}, ... (4 items)], \"explanation\": string}. "
                + "CRITICAL RULE FOR OPTION ORDERING: Put the SINGLE CORRECT option FIRST at index 0 (options[0]), and put 3 plausible distractors at indices 1, 2, 3. "
                + "The server will shuffle option positions automatically. "
                + "RULES: "
                + "(1) Stem must be concise (<= 25 words), clear, and NEVER leak or hint at the answer. "
                + "(2) All 4 options must be distinct (<= 85% similar), concise, and roughly similar in character length. "
                + "(3) Distractors must represent plausible common student misconceptions—not silly or obviously absurd choices. "
                + "(4) Avoid 'All of the above' and 'None of the above'. "
                + "(5) Do NOT include 'A.', '(a)', or question numbers in stem or option text.";
    }

    private String buildMcqUserPrompt(String courseName,
                                      PlannedSlot slot,
                                      SlotContent currentSlot,
                                      String editInstruction,
                                      String selectedText,
                                      List<String> previousViolations) {
        StringBuilder sb = new StringBuilder();
        sb.append("Course: ").append(courseName).append("\n");
        sb.append("Slot: ").append(slot.id).append(" | Unit ").append(slot.unit)
                .append(" (").append(slot.unitTitle).append(") | Topic: ").append(slot.topic)
                .append(" | Bloom: ").append(slot.bloomLevel).append(" | Marks: 1\n");
        if (editInstruction != null && !editInstruction.isBlank()) {
            sb.append("Edit instruction: ").append(editInstruction).append("\n");
            if (currentSlot != null && currentSlot.stem != null) {
                sb.append("Current stem: ").append(currentSlot.stem).append("\n");
            }
            if (selectedText != null && !selectedText.isBlank()) {
                sb.append("Selected text: ").append(selectedText).append("\n");
            }
        }
        if (previousViolations != null && !previousViolations.isEmpty()) {
            sb.append("\nFix ALL violations from the previous attempt:\n");
            for (String v : previousViolations) {
                sb.append("- ").append(v).append("\n");
            }
        }
        sb.append("\nWrite ONE crisp 1-mark MCQ testing understanding/application of \"").append(slot.topic)
                .append("\" at ").append(slot.bloomLevel)
                .append(". Remember: options[0] MUST be the correct answer and options[1..3] realistic misconceptions. Output JSON only.");
        return sb.toString();
    }

    private SlotContent buildMcqFallbackSlot(PlannedSlot slot, long seed, int index) {
        SlotContent sc = new SlotContent();
        sc.stem = "Which statement best applies to " + (slot.topic != null ? slot.topic : "this concept") + "?";
        sc.options = new ArrayList<>(List.of(
                new McqOption("A", "Standard principle of " + (slot.topic != null ? slot.topic : "the topic")),
                new McqOption("B", "Inverted dependency assumption"),
                new McqOption("C", "Unbounded latency guarantee"),
                new McqOption("D", "Static allocation bypass rule")
        ));
        sc.correctLabel = "A";
        sc.explanation = "Generated fallback MCQ — review before final approval.";
        mcqValidatorService.shuffleOptionsSeeded(sc, seed, index);
        return sc;
    }

    private SlotContent buildEmergencyFallbackSlot(PlannedSlot slot) {
        SlotContent sc = new SlotContent();
        List<String> verbs = validatorService.getPermittedVerbs(slot.bloomLevel);
        String verb = verbs.isEmpty() ? "Outline" : capitalize(verbs.get(0));
        if (slot.subMarks == null || slot.subMarks.size() <= 1) {
            sc.stem = verb + " " + slot.topic + ".";
        } else {
            sc.stem = "";
            for (int i = 0; i < slot.subMarks.size(); i++) {
                SubpartItem sp = new SubpartItem();
                sp.marks = slot.subMarks.get(i);
                sp.text = verb + " " + slot.topic + (i == 0 ? " principles." : " with an example.");
                sc.subparts.add(sp);
            }
        }
        return sc;
    }

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
