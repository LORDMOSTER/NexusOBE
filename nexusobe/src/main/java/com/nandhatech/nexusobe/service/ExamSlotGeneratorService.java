package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService.ValidationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    @Value("${exam.generation.max-retries:3}")
    private int maxRetries = 3;

    @Value("${exam.duplicate.threshold:0.82}")
    private double duplicateThreshold = 0.82;

    @Value("${exam.generation.temperature:0.3}")
    private double temperature = 0.3;

    public ExamSlotGeneratorService(NemotronService nemotronService,
                                    ExamSlotValidatorService validatorService,
                                    BlueprintConfigService blueprintConfigService) {
        this.nemotronService = nemotronService;
        this.validatorService = validatorService;
        this.blueprintConfigService = blueprintConfigService;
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

        for (PlannedSlot slot : plan.slots) {
            if (partFilter != null && !partFilter.isBlank() && !slot.part.equalsIgnoreCase(partFilter)) {
                continue;
            }
            GeneratedSlotResult res = generateSingleSlotWithRetries(
                    plan.courseName, slot, archive, acceptedPaperTexts, null, null, null, modelOverride);
            results.add(res);
            String flat = validatorService.flattenSlotText(res.content);
            if (!flat.isBlank()) {
                acceptedPaperTexts.add(flat);
            }
            if (onSlotDone != null) {
                onSlotDone.accept(res);
            }
        }
        return results;
    }

    /**
     * Generates or edits one slot with up to maxRetries (3) retries, feeding violations back to Ollama.
     * Respects explicit faculty requests for a longer response during chat edits.
     */
    public GeneratedSlotResult generateSingleSlotWithRetries(String courseName,
                                                             PlannedSlot slot,
                                                             List<HistoricalQuestion> archive,
                                                             List<String> acceptedPaperTexts,
                                                             SlotContent currentSlot,
                                                             String editInstruction,
                                                             String selectedText,
                                                             String modelOverride) {
        GeneratedSlotResult finalRes = new GeneratedSlotResult();
        finalRes.slot = slot;
        finalRes.modelUsed = (modelOverride != null && !modelOverride.isBlank())
                ? modelOverride : nemotronService.getActiveModelName();

        boolean allowLonger = editInstruction != null
                && editInstruction.toLowerCase(Locale.ROOT).matches(".*\\b(longer|expand|more words|lengthy|more detail)\\b.*");

        int maxAttempts = 1 + Math.max(0, maxRetries);
        List<String> lastViolations = Collections.emptyList();

        SlotContent bestContent = null;
        ValidationResult bestValidation = null;
        int bestViolationCount = Integer.MAX_VALUE;

        boolean hasSubparts = slot.subMarks != null && slot.subMarks.size() > 1;
        int subpartCount = hasSubparts ? slot.subMarks.size() : 0;
        String systemPrompt = buildSystemPrompt(hasSubparts);
        Map<String, Object> schema = buildSlotJsonSchema(hasSubparts, subpartCount);
        int numPredict = resolveNumPredict(slot.part);

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            String userPrompt = buildSlotUserPrompt(
                    courseName, slot, currentSlot, editInstruction, selectedText, lastViolations);

            String raw = nemotronService.generateStructuredJson(
                    systemPrompt, userPrompt, schema, modelOverride, temperature, numPredict);
            SlotContent parsed = validatorService.parseSlotJson(raw);
            ValidationResult vr = validatorService.validateSlot(
                    slot, parsed, archive, acceptedPaperTexts, duplicateThreshold, allowLonger);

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
            bestContent = buildEmergencyFallbackSlot(slot);
        }
        finalRes.content = bestContent;
        finalRes.finalValid = false;
        finalRes.needsReview = true;
        finalRes.reviewReason = bestValidation != null && !bestValidation.violations.isEmpty()
                ? String.join("; ", bestValidation.violations)
                : "Failed validation after " + maxAttempts + " attempts.";
        finalRes.totalAttempts = maxAttempts;
        finalRes.maxSimilarity = bestValidation != null ? bestValidation.maxSimilarity : 0.0;
        finalRes.matchedDuplicate = bestValidation != null ? bestValidation.matchedDuplicate : null;
        return finalRes;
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
            sb.append("Format: single question in \"stem\", \"subparts\": [], \"table\": null (unless table requested).\n");
        } else {
            sb.append("Format: \"stem\": \"\", \"subparts\": exactly ").append(slot.subMarks.size())
                    .append(" items with marks ").append(slot.subMarks)
                    .append(" (max ").append(maxWords).append(" words per sub-part). Do NOT repeat stem/context.\n");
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
