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
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${exam.generation.max-retries:3}")
    private int maxRetries = 3;

    @Value("${exam.duplicate.threshold:0.82}")
    private double duplicateThreshold = 0.82;

    @Value("${exam.generation.temperature:0.3}")
    private double temperature = 0.3;

    @Autowired
    public ExamSlotGeneratorService(NemotronService nemotronService,
                                    ExamSlotValidatorService validatorService,
                                    BlueprintConfigService blueprintConfigService,
                                    InstructionParser instructionParser) {
        this.nemotronService = nemotronService;
        this.validatorService = validatorService;
        this.blueprintConfigService = blueprintConfigService;
        this.instructionParser = instructionParser;
    }

    public ExamSlotGeneratorService(NemotronService nemotronService,
                                    ExamSlotValidatorService validatorService,
                                    BlueprintConfigService blueprintConfigService) {
        this(nemotronService, validatorService, blueprintConfigService, new InstructionParser());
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
            GeneratedSlotResult res = generateSingleSlotWithRetries(
                    plan.courseName, slot, archive, acceptedPaperTexts, null, null, null, modelOverride, overusedVerbs);
            results.add(res);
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
        boolean isChatEdit = editInstruction != null && !editInstruction.isBlank();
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

        boolean hasSubparts = workingSlot.subMarks != null && workingSlot.subMarks.size() > 1;
        int subpartCount = hasSubparts ? workingSlot.subMarks.size() : 0;
        String systemPrompt = buildSystemPrompt(hasSubparts);
        Map<String, Object> schema = buildSlotJsonSchema(hasSubparts, subpartCount);
        int numPredict = resolveNumPredict(workingSlot.part);

        for (int attempt = 1; attempt <= maxAttempts + 1; attempt++) {
            // Allow an extra attempt ONLY if self-check failed once on a chat edit
            if (attempt > maxAttempts && !selfCheckRetried) {
                break;
            }
            String userPrompt = buildSlotUserPrompt(
                    courseName, workingSlot, currentSlot, editInstruction, selectedText,
                    directive, forbiddenStarters, lastViolations);

            String raw = nemotronService.generateStructuredJson(
                    systemPrompt, userPrompt, schema, modelOverride, temperature, numPredict);
            SlotContent parsed = validatorService.parseSlotJson(raw);
            ValidationResult vr = validatorService.validateSlot(
                    workingSlot, parsed, archive, acceptedPaperTexts, duplicateThreshold, allowLonger, directive);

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

            if (vr.valid && isChatEdit) {
                SelfCheckOutcome selfCheck = performChatSelfCheck(editInstruction, parsed, modelOverride);
                if (!selfCheck.ok) {
                    if (!selfCheckRetried) {
                        selfCheckRetried = true;
                        vr.violations.add("Self-check did not confirm instruction compliance: " + selfCheck.reason);
                        vr.valid = false;
                        lastViolations = vr.violations;
                        SlotAttemptLog failLog = new SlotAttemptLog();
                        failLog.attempt = attempt;
                        failLog.valid = false;
                        failLog.violations = new ArrayList<>(vr.violations);
                        failLog.maxSimilarity = vr.maxSimilarity;
                        failLog.matchedDuplicate = vr.matchedDuplicate;
                        failLog.rawOutput = raw != null && raw.length() > 600 ? raw.substring(0, 600) + "..." : raw;
                        finalRes.attemptLogs.add(failLog);
                        logger.info("Slot {} self-check rejected attempt {}: {}", workingSlot.id, attempt, selfCheck.reason);
                        continue;
                    } else {
                        vr.violations.add("AI self-check warning: " + selfCheck.reason);
                        vr.valid = false;
                    }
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
            bestContent = buildEmergencyFallbackSlot(workingSlot);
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
        boolean ok = true;
        String reason = "";
    }

    private SelfCheckOutcome performChatSelfCheck(String instruction, SlotContent candidate, String modelOverride) {
        SelfCheckOutcome outcome = new SelfCheckOutcome();
        try {
            String candidateJson = objectMapper.writeValueAsString(candidate);
            Map<String, Object> checkSchema = Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "ok", Map.of("type", "boolean"),
                            "reason", Map.of("type", "string")
                    ),
                    "required", List.of("ok", "reason")
            );
            String sys = "You are a strict exam QA reviewer. Verify whether the generated question JSON strictly complies with the faculty edit instruction. Reply with JSON {\"ok\": boolean, \"reason\": string}.";
            String usr = "Given the instruction '" + instruction + "' and this question JSON:\n"
                    + candidateJson
                    + "\nDoes it comply? If shape (single vs subparts), marks, K level, or table requirement is violated, return ok=false with reason.";
            String raw = nemotronService.generateStructuredJson(sys, usr, checkSchema, modelOverride, 0.1, 120);
            if (raw != null && !raw.isBlank()) {
                int s = raw.indexOf('{');
                int e = raw.lastIndexOf('}');
                if (s != -1 && e > s) {
                    JsonNode node = objectMapper.readTree(raw.substring(s, e + 1));
                    if (node.has("ok")) {
                        outcome.ok = node.get("ok").asBoolean(true);
                    }
                    if (node.has("reason")) {
                        outcome.reason = node.get("reason").asText("").trim();
                    }
                }
            }
        } catch (Exception e) {
            logger.debug("Chat self-check skipped due to parse/runtime error: {}", e.getMessage());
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
