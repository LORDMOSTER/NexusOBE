package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ExamSlotValidatorService {

    private static final Logger logger = LoggerFactory.getLogger(ExamSlotValidatorService.class);

    private static final Set<String> TOPIC_STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "are", "using", "used",
            "into", "about", "overview", "introduction", "basic", "basics", "concepts",
            "concept", "unit", "core", "study", "case", "problem", "solving", "analysis",
            "applications", "application", "issues", "advantages", "disadvantages", "types"
    );

    private static final Set<String> OVERLAP_STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were",
            "have", "has", "what", "how", "why", "which", "is", "does", "do", "in", "on",
            "of", "to", "a", "an", "by", "or", "as", "at", "its", "it", "their"
    );

    private static final List<String> ANSWER_LEAK_PHRASES = List.of(
            " is a ", " is an ", "also known as", "it ensures", "which allows",
            "is defined as", "refers to", "means that", "this means"
    );

    private static final Set<String> EXTRA_INSTRUCTION_STARTERS = Set.of(
            "what", "how", "why", "which", "is", "does", "do", "can", "when", "where",
            "distinguish", "mention", "outline", "illustrate", "show", "derive", "trace",
            "discuss", "write", "compute", "solve", "prove", "consider", "given", "suppose"
    );

    private final BlueprintConfigService blueprintConfigService;
    private final ChromaService chromaService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<Integer, List<String>> bloomVerbs = new LinkedHashMap<>();

    @Autowired
    public ExamSlotValidatorService(BlueprintConfigService blueprintConfigService, ChromaService chromaService) {
        this.blueprintConfigService = blueprintConfigService;
        this.chromaService = chromaService;
        loadBloomVerbs();
    }

    private void loadBloomVerbs() {
        Properties props = new Properties();
        try (InputStream is = new ClassPathResource("bloom-verbs.properties").getInputStream()) {
            props.load(is);
            for (int k = 1; k <= 6; k++) {
                String raw = props.getProperty("K" + k, "");
                List<String> list = new ArrayList<>();
                for (String p : raw.split(",")) {
                    String v = p.trim().toLowerCase(Locale.ROOT);
                    if (!v.isEmpty()) list.add(v);
                }
                bloomVerbs.put(k, list);
            }
        } catch (Exception e) {
            logger.warn("Could not load bloom-verbs.properties: {}", e.getMessage());
        }
    }

    public Map<Integer, List<String>> getBloomVerbsByTier() {
        return Collections.unmodifiableMap(bloomVerbs);
    }

    public List<String> getPermittedVerbs(String bloomLevel) {
        int tier = parseTier(bloomLevel);
        return bloomVerbs.getOrDefault(tier, Collections.emptyList());
    }

    public List<String> getForbiddenVerbs(String bloomLevel) {
        int tier = parseTier(bloomLevel);
        List<String> forbidden = new ArrayList<>();
        for (Map.Entry<Integer, List<String>> e : bloomVerbs.entrySet()) {
            if (e.getKey() != tier) {
                forbidden.addAll(e.getValue());
            }
        }
        return forbidden;
    }

    public static class ValidationResult {
        public boolean valid;
        public List<String> violations = new ArrayList<>();
        public double maxSimilarity;
        public String matchedDuplicate;
        public int wordCount;
    }

    /**
     * Parses raw LLM JSON output into SlotContent and auto-sanitizes leading numbering/marks.
     */
    public SlotContent parseSlotJson(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String cleaned = raw.trim()
                .replaceAll("(?s)```json\\s*(.*?)\\s*```", "$1")
                .replaceAll("(?s)```\\s*(.*?)\\s*```", "$1")
                .trim();
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start == -1 || end <= start) return null;
        try {
            JsonNode root = objectMapper.readTree(cleaned.substring(start, end + 1));
            if (root.has("error") && !root.has("stem") && !root.has("subparts")) {
                return null;
            }
            SlotContent content = new SlotContent();
            content.stem = root.has("stem") && !root.get("stem").isNull() ? root.get("stem").asText("").trim() : "";

            if (root.has("subparts") && root.get("subparts").isArray()) {
                for (JsonNode spNode : root.get("subparts")) {
                    SubpartItem item = new SubpartItem();
                    item.text = spNode.has("text") ? spNode.get("text").asText("").trim() : "";
                    item.marks = spNode.has("marks") ? spNode.get("marks").asInt(0) : 0;
                    if (!item.text.isEmpty() || item.marks > 0) {
                        content.subparts.add(item);
                    }
                }
            }

            if (root.has("table") && !root.get("table").isNull() && root.get("table").isObject()) {
                JsonNode tNode = root.get("table");
                SlotTable tbl = new SlotTable();
                if (tNode.has("headers") && tNode.get("headers").isArray()) {
                    for (JsonNode h : tNode.get("headers")) {
                        tbl.headers.add(h.asText(""));
                    }
                }
                if (tNode.has("rows") && tNode.get("rows").isArray()) {
                    for (JsonNode r : tNode.get("rows")) {
                        if (r.isArray()) {
                            List<String> row = new ArrayList<>();
                            for (JsonNode cell : r) row.add(cell.asText(""));
                            tbl.rows.add(row);
                        }
                    }
                }
                if (!tbl.headers.isEmpty() || !tbl.rows.isEmpty()) {
                    content.table = tbl;
                }
            }
            return sanitizeSlotContent(content);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Auto-fixes leading numbering tokens ("i.", "ii", "(i)", "a)", "Q1.") and
     * inline marks ("(8)", "[8 marks]") without rejecting valid questions.
     */
    public SlotContent sanitizeSlotContent(SlotContent content) {
        if (content == null) return null;
        if (content.stem != null) {
            content.stem = sanitizeQuestionText(content.stem);
        }
        if (content.subparts != null) {
            for (SubpartItem sp : content.subparts) {
                if (sp != null && sp.text != null) {
                    sp.text = sanitizeQuestionText(sp.text);
                }
            }
        }
        return content;
    }

    public String sanitizeQuestionText(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        // Repeatedly strip leading "i.", "ii", "(i)", "a)", "(a)", "Q1.", "11." tokens
        for (int pass = 0; pass < 3; pass++) {
            String next = s
                    .replaceAll("(?i)^(?:Q\\.?\\s*\\d{1,2}\\s*(?:\\([ab]\\))?\\s*[.):-]?\\s*)", "")
                    .replaceAll("^\\(\\s*(?:i{1,3}|iv|v|[ab]|\\d{1,2})\\s*\\)\\s*[.):-]?\\s*", "")
                    .replaceAll("(?i)^(?:i{1,3}|[ab]|\\d{1,2})[.)]\\s+", "")
                    .replaceAll("^(?:i{1,3}|[ab])\\s+(?=[A-Z])", "")
                    .trim();
            if (next.equals(s)) break;
            s = next;
        }
        // Strip trailing or inline marks markers like "(8)", "[8 marks]", "(7 marks)"
        s = s.replaceAll("(?i)\\s*\\[\\s*\\d{1,2}\\s*(?:marks?|m)?\\s*\\]", "");
        s = s.replaceAll("(?i)\\s*\\(\\s*\\d{1,2}\\s*(?:marks?|m)\\s*\\)", "");
        s = s.replaceAll("\\s*\\(\\s*\\d{1,2}\\s*\\)\\s*$", "");
        // Collapse double spaces
        s = s.replaceAll("\\s{2,}", " ").trim();
        return s;
    }

    public ValidationResult validateSlot(PlannedSlot slot,
                                         SlotContent content,
                                         List<HistoricalQuestion> archiveQuestions,
                                         List<String> acceptedPaperTexts,
                                         double duplicateThresholdOverride) {
        return validateSlot(slot, content, archiveQuestions, acceptedPaperTexts, duplicateThresholdOverride, false, null);
    }

    public ValidationResult validateSlot(PlannedSlot slot,
                                         SlotContent rawContent,
                                         List<HistoricalQuestion> archiveQuestions,
                                         List<String> acceptedPaperTexts,
                                         double duplicateThresholdOverride,
                                         boolean allowLongerOverride) {
        return validateSlot(slot, rawContent, archiveQuestions, acceptedPaperTexts, duplicateThresholdOverride, allowLongerOverride, null);
    }

    /**
     * Pure-Java validation of a single generated slot against all rules loaded from blueprints.json
     * plus optional ParsedInstruction constraints from chat edits.
     */
    public ValidationResult validateSlot(PlannedSlot slot,
                                         SlotContent rawContent,
                                         List<HistoricalQuestion> archiveQuestions,
                                         List<String> acceptedPaperTexts,
                                         double duplicateThresholdOverride,
                                         boolean allowLongerOverride,
                                         ParsedInstruction instruction) {
        ValidationResult res = new ValidationResult();
        BlueprintRules rules = blueprintConfigService.getRules();
        double threshold = duplicateThresholdOverride > 0 ? duplicateThresholdOverride : rules.duplicateThreshold;

        if (rawContent == null) {
            res.valid = false;
            res.violations.add("Invalid JSON output: response could not be parsed into {stem, subparts, table}.");
            return res;
        }

        // Auto-sanitize numbering/marks before rule evaluation
        SlotContent content = sanitizeSlotContent(rawContent);
        String combinedText = flattenSlotText(content);
        res.wordCount = countWords(combinedText);

        if (combinedText.isBlank()) {
            res.violations.add("Generated question content is empty.");
        }

        // 0. Reject raw HTML, ASCII art, control/garbage chars, and corrupted mixed letter-digit tokens (e.g. disadv0011ts)
        if (combinedText.matches("(?s).*<(table|tr|td|th|div|b|strong|br)\\b.*")) {
            res.violations.add("Raw HTML tags are forbidden inside JSON slot text.");
        }
        if (combinedText.contains("+---") || combinedText.contains("|---|")) {
            res.violations.add("ASCII art tables are forbidden; put tabular data in the table JSON field.");
        }
        String corrupted = findCorruptedToken(combinedText);
        if (corrupted != null) {
            res.violations.add("Corrupted or garbage token detected: '" + corrupted + "'. Rewrite using clean English words.");
        }
        if (hasControlOrGarbageChars(combinedText)) {
            res.violations.add("Non-ASCII control or replacement garbage character detected.");
        }

        // 1. Subparts mutual exclusion: if subparts is non-empty, stem MUST be ""
        boolean hasSubparts = content.subparts != null && !content.subparts.isEmpty();
        if (hasSubparts && content.stem != null && !content.stem.isBlank()) {
            res.violations.add("When subparts is non-empty, stem must be empty \"\" (no repeated background stem).");
        }

        // 2. Part-specific word, sentence, and sub-part split limits
        String part = slot.part != null ? slot.part.toUpperCase(Locale.ROOT) : "A";
        if ("A".equals(part)) {
            if (hasSubparts && !rules.partASubpartsAllowed) {
                res.violations.add("Part A must have NO subparts (subparts array must be []).");
            }
            String partAText = content.stem != null ? content.stem.trim() : "";
            int sentences = countSentences(partAText);
            if (sentences > rules.partAMaxSentences) {
                res.violations.add("Part A must be 1 sentence (found " + sentences + " sentences).");
            }
            int words = countWords(partAText);
            if (!allowLongerOverride) {
                if (words > rules.partAHardRejectWords) {
                    res.violations.add("Part A hard word limit exceeded (" + words + " > " + rules.partAHardRejectWords + " words). Cut down to <=" + rules.partAMaxWords + " words.");
                } else if (words > rules.partAMaxWords) {
                    res.violations.add("Part A must be at most " + rules.partAMaxWords + " words (found " + words + " words).");
                }
            }
            validateSentenceTasksAndAnswerLeak(partAText, slot.bloomLevel, false, rules.maxTasksPerSentence, res.violations);
        } else {
            int expectedSubCount = slot.subMarks != null ? slot.subMarks.size() : 1;
            if (expectedSubCount > 1) {
                if (!hasSubparts || content.subparts.size() != expectedSubCount) {
                    res.violations.add("Expected " + expectedSubCount + " subparts matching split " + slot.subMarks
                            + ", found " + (content.subparts != null ? content.subparts.size() : 0) + ".");
                } else {
                    int sum = 0;
                    for (int i = 0; i < content.subparts.size(); i++) {
                        SubpartItem sp = content.subparts.get(i);
                        sum += sp.marks;
                        String spText = sp.text != null ? sp.text.trim() : "";
                        if (spText.isEmpty()) {
                            res.violations.add("Sub-part " + (i + 1) + " text cannot be empty.");
                            continue;
                        }
                        if (sp.marks != slot.subMarks.get(i)) {
                            res.violations.add("Sub-part " + (i + 1) + " marks=" + sp.marks
                                    + " does not match planned split " + slot.subMarks + ".");
                        }
                        int spSentences = countSentences(spText);
                        if (spSentences > rules.subpartMaxSentences) {
                            res.violations.add("Sub-part " + (i + 1) + " must be 1 sentence (found " + spSentences + ").");
                        }
                        int spWords = countWords(spText);
                        if (!allowLongerOverride && spWords > rules.partBSubpartMaxWords) {
                            res.violations.add("Sub-part " + (i + 1) + " must be at most " + rules.partBSubpartMaxWords
                                    + " words (found " + spWords + " words).");
                        }
                        validateNoPastedHeading(spText, slot, rules, res.violations);
                        validateSentenceTasksAndAnswerLeak(spText, slot.bloomLevel, false, rules.maxTasksPerSentence, res.violations);
                    }
                    if (sum != slot.marks) {
                        res.violations.add("Subpart marks sum (" + sum + ") does not equal slot marks (" + slot.marks + ").");
                    }
                    // Check stem-repeat, same-verb start, and >75% similarity between sub-parts
                    checkSubpartOverlap(content.subparts, rules.maxSubpartWordOverlap, rules.maxSubpartSimilarity, res.violations);
                }
                if ("C".equals(part) && !allowLongerOverride && res.wordCount > rules.partCCaseMaxWords) {
                    res.violations.add("Part C total words (" + res.wordCount + ") exceed max " + rules.partCCaseMaxWords + ".");
                }
            } else {
                // Single-question Part B, Part C, or EG MAIN
                if (hasSubparts) {
                    res.violations.add("Single-question slot expects stem with subparts=[].");
                }
                String sText = content.stem != null ? content.stem.trim() : "";
                int sentences = countSentences(sText);
                int maxSent = "MAIN".equals(part) ? Math.max(4, rules.partBCSingleMaxSentences) : rules.partBCSingleMaxSentences;
                if (sentences > maxSent) {
                    res.violations.add("Single Part " + part + " question must be at most "
                            + maxSent + " sentences (found " + sentences + ").");
                }
                int words = countWords(sText);
                boolean hasFigure = content.figure != null
                        || (instruction != null && instruction.intent != null && instruction.intent.constraints != null
                        && Boolean.TRUE.equals(instruction.intent.constraints.figureRequired));
                int baseMin = "MAIN".equals(part) ? 8 : rules.partBLongAnswerMinWords;
                int minWords = hasFigure ? Math.max(8, (int) Math.ceil(baseMin * 0.70)) : baseMin;
                if (slot.marks >= 13 && words < minWords) {
                    res.violations.add(slot.marks + "-mark question is too brief (" + words + " < " + minWords
                            + " words). Add the data or attach a figure, or expand the required analysis.");
                }
                if (!allowLongerOverride) {
                    if ("B".equals(part) && words > rules.partBSingleMaxWords) {
                        res.violations.add("Part B single question must be at most " + rules.partBSingleMaxWords
                                + " words (found " + words + " words).");
                    } else if ("C".equals(part)) {
                        int limit = (sentences <= 1) ? rules.partCSingleMaxWords : rules.partCCaseMaxWords;
                        if (words > limit) {
                            res.violations.add("Part C question exceeds word limit (" + words + " > " + limit + " words).");
                        }
                    } else if ("MAIN".equals(part) && words > 75) {
                        res.violations.add("EG question exceeds word limit (" + words + " > 75 words).");
                    }
                }
                if (slot.marks >= 13) {
                    validateDepthVerbByMarks(sText, content, slot, rules, res.violations);
                }
                validateNoPastedHeading(sText, slot, rules, res.violations);
                validateSentenceTasksAndAnswerLeak(sText, slot.bloomLevel, "C".equals(part) && sentences > 1, rules.maxTasksPerSentence, res.violations);
            }
        }

        // 2b. No pasted headings on Part A too
        if ("A".equals(part) && content.stem != null && !content.stem.isBlank()) {
            validateNoPastedHeading(content.stem.trim(), slot, rules, res.violations);
        }

        // 2c. No phantom data references & numerical K3 >= 3 row table requirement (skip for graphical MAIN drawings)
        if (!"MAIN".equals(part)) {
            validateDataAndTableRules(combinedText, content, slot, rules, res.violations);
        }

        // 3. First action verb belongs to slot's K level and not a higher tier
        String primaryActionText = extractPrimaryPromptText(content);
        validateFirstActionVerb(slot.bloomLevel, primaryActionText, res.violations);

        // 3b. Enforce chat edit ParsedInstruction directive if provided
        if (instruction != null) {
            validateInstructionSatisfied(instruction, content, slot, rules, res.violations);
        }

        // 4. Topic & unit relevance check (stem or subparts must reference planner topic)
        if (!isRelevantToTopicOrUnit(combinedText, slot.topic, slot.unitTitle)) {
            res.violations.add("Question must explicitly contain topic '" + slot.topic
                    + "' from unit '" + slot.unitTitle + "'.");
        }

        // 5. Duplicate check against last 3 years archive & accepted slots in current paper
        checkExternalDuplicates(combinedText, slot, archiveQuestions, acceptedPaperTexts, threshold, res);

        res.valid = res.violations.isEmpty();
        return res;
    }

    /**
     * Checks similarity against accepted questions in the current paper and past historical archive questions.
     */
    public ValidationResult checkExternalDuplicates(String combinedText,
                                                    PlannedSlot slot,
                                                    List<HistoricalQuestion> archiveQuestions,
                                                    List<String> acceptedPaperTexts,
                                                    double threshold) {
        ValidationResult res = new ValidationResult();
        checkExternalDuplicates(combinedText, slot, archiveQuestions, acceptedPaperTexts, threshold, res);
        res.valid = res.violations.isEmpty();
        return res;
    }

    private void checkExternalDuplicates(String combinedText,
                                         PlannedSlot slot,
                                         List<HistoricalQuestion> archiveQuestions,
                                         List<String> acceptedPaperTexts,
                                         double threshold,
                                         ValidationResult res) {
        double maxSim = 0.0;
        String matchedText = null;

        if (acceptedPaperTexts != null) {
            for (String prev : acceptedPaperTexts) {
                if (prev == null || prev.isBlank()) continue;
                double sim = ChromaService.computeTextSimilarity(combinedText, prev);
                if (sim > maxSim) {
                    maxSim = sim;
                    matchedText = "[Current Paper] " + compact(prev, 120);
                }
            }
        }

        if (chromaService != null) {
            List<ChromaService.ChromaMatch> archiveMatches = chromaService.querySimilarScored(
                    null, combinedText, null, 3, archiveQuestions, false, 0L).matches;
            for (ChromaService.ChromaMatch m : archiveMatches) {
                if (m.similarity > maxSim) {
                    maxSim = m.similarity;
                    matchedText = "[Archive] " + compact(m.text, 120);
                }
            }
        }

        res.maxSimilarity = Math.round(maxSim * 1000.0) / 1000.0;
        res.matchedDuplicate = matchedText;
        if (maxSim >= threshold) {
            res.violations.add(String.format(Locale.ROOT,
                    "Duplicate detected (similarity=%.3f >= %.2f) against %s.",
                    maxSim, threshold, matchedText != null ? matchedText : "existing question"));
        }
    }

    private void validateSentenceTasksAndAnswerLeak(String text,
                                                    String targetBloom,
                                                    boolean allowSetupSentence,
                                                    int maxTasksPerSentence,
                                                    List<String> violations) {
        if (text == null || text.isBlank()) return;
        String paddedLower = " " + text.toLowerCase(Locale.ROOT) + " ";
        for (String leak : ANSWER_LEAK_PHRASES) {
            if (paddedLower.contains(leak)) {
                violations.add("Answer/definition leak detected ('" + leak.trim() + "'): questions must ask for work, never explain or define answers.");
                break;
            }
        }

        List<String> sentences = splitSentencesList(text);
        Set<String> allInstructionVerbs = getAllKnownInstructionVerbs();
        List<String> tierVerbs = getPermittedVerbs(targetBloom);

        for (int idx = 0; idx < sentences.size(); idx++) {
            String sent = sentences.get(idx).trim();
            if (sent.isEmpty()) continue;
            String firstWord = sent.split("\\s+")[0].replaceAll("[^a-zA-Z]", "").toLowerCase(Locale.ROOT);

            boolean validStarter = allInstructionVerbs.contains(firstWord) || tierVerbs.contains(firstWord);
            if (!validStarter && !(allowSetupSentence && idx == 0 && sentences.size() > 1)) {
                violations.add("Sentence must begin with an instruction verb or question word (What/How/Why/Which/Is/Does), not '" + firstWord + "'.");
            }

            // Count distinct action tasks in this sentence (max 2)
            int taskVerbs = countActionTaskVerbs(sent);
            if (taskVerbs > maxTasksPerSentence) {
                violations.add("Sentence asks too many chained tasks (" + taskVerbs + " > " + maxTasksPerSentence + " verbs). Keep <=2 tasks.");
            }
        }
    }

    private int countActionTaskVerbs(String sentence) {
        String lower = sentence.toLowerCase(Locale.ROOT);
        Set<String> bloomVerbSet = new HashSet<>();
        for (List<String> list : bloomVerbs.values()) bloomVerbSet.addAll(list);
        bloomVerbSet.addAll(List.of("outline", "distinguish", "mention", "illustrate", "show", "derive", "trace", "discuss", "write"));

        int count = 0;
        String[] tokens = lower.split("\\s+");
        for (int i = 0; i < tokens.length; i++) {
            String tok = tokens[i].replaceAll("[^a-z]", "");
            if (!bloomVerbSet.contains(tok)) continue;
            // Count only verb positions: start of sentence or after conjunction/comma/punctuation
            if (i == 0 || tokens[i - 1].endsWith(",") || Set.of("and", "or", "then", "also").contains(tokens[i - 1].replaceAll("[^a-z]", ""))) {
                count++;
            }
        }
        return count;
    }

    private void checkSubpartOverlap(List<SubpartItem> subparts,
                                     double maxOverlap,
                                     double maxSimilarity,
                                     List<String> violations) {
        if (subparts == null || subparts.size() < 2) return;
        for (int i = 0; i < subparts.size(); i++) {
            for (int j = i + 1; j < subparts.size(); j++) {
                String t1 = subparts.get(i).text != null ? subparts.get(i).text.trim() : "";
                String t2 = subparts.get(j).text != null ? subparts.get(j).text.trim() : "";
                String v1 = extractLeadingWord(t1);
                String v2 = extractLeadingWord(t2);
                if (!v1.isEmpty() && v1.equals(v2)) {
                    violations.add("Sub-parts (" + (i + 1) + ") and (" + (j + 1) + ") must start with different verbs (both start with '" + v1 + "').");
                }
                double cosSim = ChromaService.computeTextSimilarity(t1, t2);
                if (cosSim > maxSimilarity) {
                    violations.add(String.format(Locale.ROOT,
                            "Sub-part %d and %d are too similar (similarity=%.2f > %.2f). Test two distinct subtopics.",
                            i + 1, j + 1, cosSim, maxSimilarity));
                }
                Set<String> w1 = extractOverlapWords(t1);
                Set<String> w2 = extractOverlapWords(t2);
                if (w1.isEmpty() || w2.isEmpty()) continue;
                int common = 0;
                for (String w : w1) {
                    if (w2.contains(w)) common++;
                }
                double ratio = (double) common / Math.min(w1.size(), w2.size());
                if (ratio > maxOverlap) {
                    violations.add(String.format(Locale.ROOT,
                            "Sub-part %d repeats %.0f%% of sub-part %d words (max %.0f%%). Ask two distinct questions.",
                            j + 1, ratio * 100.0, i + 1, maxOverlap * 100.0));
                }
            }
        }
    }

    public String extractLeadingWord(String text) {
        if (text == null || text.isBlank()) return "";
        String clean = sanitizeQuestionText(text);
        if (clean.isEmpty()) return "";
        return clean.split("\\s+")[0].replaceAll("[^a-zA-Z]", "").toLowerCase(Locale.ROOT);
    }

    private void validateDepthVerbByMarks(String text,
                                          SlotContent content,
                                          PlannedSlot slot,
                                          BlueprintRules rules,
                                          List<String> violations) {
        String lead = extractLeadingWord(text);
        if (lead.isEmpty()) return;
        boolean hasTable = content.table != null && content.table.rows != null && !content.table.rows.isEmpty();
        Set<String> shortSet = new HashSet<>(rules.shortAnswerVerbs != null ? rules.shortAnswerVerbs : List.of());
        Set<String> calcSet = new HashSet<>(rules.calculationVerbs != null ? rules.calculationVerbs : List.of());
        if (shortSet.contains(lead) && !(hasTable && calcSet.contains(lead))) {
            violations.add("Short-answer verb '" + lead + "' is not suitable for a " + slot.marks
                    + "-mark single question. Use Explain, Discuss, Illustrate, Outline, Compare, Analyze, Evaluate, Design, or attach a table for Find/Calculate.");
        }
    }

    private void validateNoPastedHeading(String text,
                                         PlannedSlot slot,
                                         BlueprintRules rules,
                                         List<String> violations) {
        if (text == null || text.isBlank()) return;
        String withoutMath = text.replaceAll("\\$[^$]*\\$", "MATH");
        if (withoutMath.contains(":")) {
            violations.add("Question contains ':' (looks like a pasted syllabus heading). Write a clean question without colons.");
        }
        String stripped = withoutMath.replaceAll("[?.!\\s]+$", "").trim();
        if (!stripped.isEmpty()) {
            String[] words = stripped.split("\\s+");
            String last = words[words.length - 1].replaceAll("[^a-zA-Z]", "").toLowerCase(Locale.ROOT);
            if (rules.headingTrailingWords != null && rules.headingTrailingWords.contains(last)) {
                violations.add("Question ends with heading word '" + last + "' instead of asking an exam question.");
            }
        }
        if (slot.topic != null && !slot.topic.isBlank()) {
            double topicSim = ChromaService.computeTextSimilarity(withoutMath, slot.topic);
            if (topicSim > rules.maxHeadingSimilarity) {
                violations.add(String.format(Locale.ROOT,
                        "Question copies the syllabus topic heading verbatim (similarity=%.2f > %.2f).",
                        topicSim, rules.maxHeadingSimilarity));
            }
        }
        if (slot.unitTitle != null && !slot.unitTitle.isBlank()) {
            double unitSim = ChromaService.computeTextSimilarity(withoutMath, slot.unitTitle);
            if (unitSim > rules.maxHeadingSimilarity) {
                violations.add(String.format(Locale.ROOT,
                        "Question copies the unit title verbatim (similarity=%.2f > %.2f).",
                        unitSim, rules.maxHeadingSimilarity));
            }
        }
    }

    private void validateDataAndTableRules(String combinedText,
                                           SlotContent content,
                                           PlannedSlot slot,
                                           BlueprintRules rules,
                                           List<String> violations) {
        String lower = combinedText == null ? "" : combinedText.toLowerCase(Locale.ROOT);
        int rowCount = (content.table != null && content.table.rows != null) ? content.table.rows.size() : 0;

        if (rowCount == 0 && rules.phantomDataPhrases != null) {
            for (String phrase : rules.phantomDataPhrases) {
                if (lower.contains(phrase.toLowerCase(Locale.ROOT))) {
                    violations.add("Question refers to '" + phrase + "' without providing an actual table in the JSON \"table\" field.");
                    break;
                }
            }
        }

        if ("K3".equalsIgnoreCase(slot.bloomLevel) && isNumericalK3Prompt(lower) && rowCount < rules.numericalK3MinTableRows) {
            violations.add("Numerical K3 question must include a real \"table\" with at least "
                    + rules.numericalK3MinTableRows + " data rows (found " + rowCount + ").");
        }
    }

    private boolean isNumericalK3Prompt(String lower) {
        if (lower == null || lower.isBlank()) return false;
        String lead = extractLeadingWord(lower);
        if (Set.of("calculate", "compute", "solve").contains(lead)) return true;
        return Pattern.compile("\\b(calculate|compute|mean|median|variance|standard deviation|correlation coefficient|regression|entropy|information gain|confusion matrix|frequency|histogram|matrix|shortest path|dataset|marks scored|values)\\b")
                .matcher(lower).find();
    }

    public void validateInstructionSatisfied(ParsedInstruction instruction,
                                             SlotContent content,
                                             PlannedSlot slot,
                                             BlueprintRules rules,
                                             List<String> violations) {
        if (instruction == null || content == null) return;
        boolean hasSubparts = content.subparts != null && !content.subparts.isEmpty();

        if ("SINGLE".equals(instruction.shape)) {
            if (hasSubparts || content.stem == null || content.stem.isBlank()) {
                violations.add("Instruction requires a SINGLE question (stem non-empty, subparts must be []).");
            }
        } else if ("SPLIT".equals(instruction.shape)) {
            int expected = instruction.subpartCount > 0 ? instruction.subpartCount : 2;
            if (!hasSubparts || content.subparts.size() != expected || (content.stem != null && !content.stem.isBlank())) {
                violations.add("Instruction requires SPLIT into " + expected + " sub-parts with stem=\"\".");
            } else if (instruction.subMarks != null && !instruction.subMarks.isEmpty()) {
                int targetSum = instruction.subMarks.stream().mapToInt(Integer::intValue).sum();
                int actualSum = content.subparts.stream().mapToInt(s -> s.marks).sum();
                if (actualSum != targetSum) {
                    violations.add("Instruction split marks sum (" + actualSum + ") must equal " + targetSum + ".");
                }
            }
        }

        if (instruction.marks != null) {
            if (hasSubparts) {
                int sum = content.subparts.stream().mapToInt(s -> s.marks).sum();
                if (sum != instruction.marks) {
                    violations.add("Requested " + instruction.marks + " marks, but subparts sum to " + sum + ".");
                }
            } else if (slot.marks != instruction.marks) {
                violations.add("Requested " + instruction.marks + " marks, got " + slot.marks + ".");
            }
        }

        if (instruction.kLevel != null && !instruction.kLevel.isBlank()) {
            String primary = extractPrimaryPromptText(content);
            int expectedTier = parseTier(instruction.kLevel);
            String lead = extractLeadingWord(primary);
            List<String> expectedVerbs = getPermittedVerbs(instruction.kLevel);
            if (expectedTier > 0 && !expectedVerbs.contains(lead)) {
                violations.add("Instruction requested " + instruction.kLevel
                        + " (starter verb must be one of " + expectedVerbs + ", got '" + lead + "').");
            }
        }

        if (instruction.addTable) {
            int rows = (content.table != null && content.table.rows != null) ? content.table.rows.size() : 0;
            int minRows = Math.max(2, rules != null ? rules.numericalK3MinTableRows : 3);
            if (rows < minRows) {
                violations.add("Instruction requested a table, so \"table\" must be non-null with at least " + minRows + " rows.");
            }
        }

        if (instruction.addEquation) {
            String raw = flattenSlotText(content);
            if (!raw.contains("$") && !raw.contains("=")) {
                violations.add("Instruction requested an equation/formula in LaTeX ($...$).");
            }
        }
    }

    private Set<String> extractOverlapWords(String text) {
        Set<String> out = new HashSet<>();
        if (text == null) return out;
        Matcher m = Pattern.compile("[a-z0-9]{2,}").matcher(text.toLowerCase(Locale.ROOT));
        while (m.find()) {
            String w = m.group();
            if (!OVERLAP_STOP_WORDS.contains(w)) out.add(stemWord(w));
        }
        return out;
    }

    public String findCorruptedToken(String text) {
        if (text == null) return null;
        // Strip $...$ LaTeX before scanning for corrupted word tokens
        String clean = text.replaceAll("\\$[^$]*\\$", " ");
        Matcher m = Pattern.compile("\\b[a-zA-Z0-9]+\\b").matcher(clean);
        while (m.find()) {
            String tok = m.group();
            if (tok.matches("[a-zA-Z]{2,}[0-9]+[a-zA-Z]+") || tok.matches("[a-zA-Z]+[0-9]{2,}[a-zA-Z]+")) {
                return tok;
            }
        }
        return null;
    }

    public boolean hasControlOrGarbageChars(String text) {
        if (text == null) return false;
        String clean = text.replaceAll("\\$[^$]*\\$", " ");
        for (int i = 0; i < clean.length(); i++) {
            char ch = clean.charAt(i);
            if (ch == '\uFFFD') return true;
            if (Character.isISOControl(ch) && ch != '\n' && ch != '\r' && ch != '\t') return true;
            if (ch > 127 && !Set.of('\u2013', '\u2014', '\u2018', '\u2019', '\u201C', '\u201D', '\u2264', '\u2265', '\u00D7').contains(ch)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> getAllKnownInstructionVerbs() {
        Set<String> all = new HashSet<>(EXTRA_INSTRUCTION_STARTERS);
        for (List<String> list : bloomVerbs.values()) {
            all.addAll(list);
        }
        return all;
    }

    /**
     * Pure-Java check ensuring an (a)/(b) pair agrees on K level, CO, total marks, and subpart split.
     */
    public List<String> validatePairConsistency(PlannedSlot aSlot,
                                                SlotContent aContent,
                                                PlannedSlot bSlot,
                                                SlotContent bContent) {
        List<String> errors = new ArrayList<>();
        if (aSlot == null || bSlot == null) return errors;

        if (!Objects.equals(aSlot.bloomLevel, bSlot.bloomLevel)) {
            errors.add("Pair " + aSlot.pairId + " K-level mismatch: (a)=" + aSlot.bloomLevel + ", (b)=" + bSlot.bloomLevel);
        }
        if (!Objects.equals(aSlot.co, bSlot.co)) {
            errors.add("Pair " + aSlot.pairId + " CO mismatch: (a)=" + aSlot.co + ", (b)=" + bSlot.co);
        }
        if (aSlot.marks != bSlot.marks) {
            errors.add("Pair " + aSlot.pairId + " marks mismatch: (a)=" + aSlot.marks + ", (b)=" + bSlot.marks);
        }
        if (!Objects.equals(aSlot.subMarks, bSlot.subMarks)) {
            errors.add("Pair " + aSlot.pairId + " planned split mismatch: (a)=" + aSlot.subMarks + ", (b)=" + bSlot.subMarks);
        }
        if (aContent != null && bContent != null) {
            List<Integer> aActual = aContent.subparts.stream().map(s -> s.marks).toList();
            List<Integer> bActual = bContent.subparts.stream().map(s -> s.marks).toList();
            if (!Objects.equals(aActual, bActual)) {
                errors.add("Pair " + aSlot.pairId + " generated subpart split mismatch: (a)=" + aActual + ", (b)=" + bActual);
            }
        }
        return errors;
    }

    private void validateFirstActionVerb(String targetBloom, String text, List<String> violations) {
        int targetTier = parseTier(targetBloom);
        if (targetTier <= 0 || text == null || text.isBlank()) {
            violations.add("Missing Bloom level or question text.");
            return;
        }

        String normalized = text.trim().toLowerCase(Locale.ROOT);
        String earliestVerb = null;
        int earliestTier = -1;
        int earliestPos = Integer.MAX_VALUE;

        for (Map.Entry<Integer, List<String>> entry : bloomVerbs.entrySet()) {
            int tier = entry.getKey();
            for (String verb : entry.getValue()) {
                Matcher m = Pattern.compile("\\b" + Pattern.quote(verb) + "\\b").matcher(normalized);
                if (m.find() && m.start() < earliestPos) {
                    earliestPos = m.start();
                    earliestVerb = verb;
                    earliestTier = tier;
                }
            }
        }

        if (earliestVerb == null) {
            // Allow interrogative Anna University starters (What/How/Why/Which) on K1/K2 slots if no higher verb appears
            String firstWord = normalized.split("\\s+")[0].replaceAll("[^a-z]", "");
            if (targetTier <= 2 && Set.of("what", "how", "why", "which", "distinguish", "mention", "outline").contains(firstWord)) {
                return;
            }
            violations.add("Question must open with a permitted " + targetBloom + " action verb from "
                    + getPermittedVerbs(targetBloom) + ".");
            return;
        }

        if (earliestTier > targetTier) {
            violations.add("First action verb '" + earliestVerb + "' belongs to higher tier K" + earliestTier
                    + ", but slot requires " + targetBloom + " " + getPermittedVerbs(targetBloom) + ".");
        } else if (earliestTier != targetTier) {
            violations.add("First action verb '" + earliestVerb + "' belongs to K" + earliestTier
                    + ", expected " + targetBloom + " verb from " + getPermittedVerbs(targetBloom) + ".");
        }
    }

    private String extractPrimaryPromptText(SlotContent content) {
        if (content.stem != null && !content.stem.isBlank()) {
            return content.stem;
        }
        if (content.subparts != null && !content.subparts.isEmpty()) {
            return content.subparts.get(0).text;
        }
        return "";
    }

    /**
     * Validates that every numeric measurement/magnitude mentioned in a figure-based question
     * exists in the figure's confirmed facts (allows small structural indices such as 1..30 or step counts).
     */
    public boolean validateFigureFactsOnly(SlotContent content,
                                           com.nandhatech.nexusobe.dto.figure.FigureDtos.FigureFactsDto facts,
                                           List<String> outErrors) {
        if (content == null || facts == null) return true;
        Set<String> allowedNumbers = new HashSet<>();
        if (facts.values != null) {
            for (var v : facts.values) {
                if (v == null) continue;
                collectNumericTokens(v.name, allowedNumbers);
                collectNumericTokens(v.value, allowedNumbers);
            }
        }
        if (facts.labels != null) {
            for (String l : facts.labels) collectNumericTokens(l, allowedNumbers);
        }
        collectNumericTokens(facts.structure, allowedNumbers);
        if (allowedNumbers.isEmpty()) return true;

        String combined = flattenSlotText(content);
        java.util.regex.Matcher m = NUMERIC_VALUE_UNIT_PATTERN.matcher(combined);
        List<String> ungrounded = new ArrayList<>();
        while (m.find()) {
            java.util.regex.Matcher nm = Pattern.compile("\\d+(?:\\.\\d+)?").matcher(m.group());
            if (nm.find()) {
                String num = normalizeNumToken(nm.group());
                if (!allowedNumbers.contains(num)) {
                    ungrounded.add(m.group().trim());
                }
            }
        }
        if (!ungrounded.isEmpty()) {
            if (outErrors != null) {
                outErrors.add("FIGURE_FACTS_ONLY: Value(s) not found in diagram facts: " + String.join(", ", ungrounded));
            }
            return false;
        }
        return true;
    }

    private void collectNumericTokens(String text, Set<String> out) {
        if (text == null || text.isBlank()) return;
        java.util.regex.Matcher nm = Pattern.compile("\\d+(?:\\.\\d+)?").matcher(text);
        while (nm.find()) {
            out.add(normalizeNumToken(nm.group()));
        }
    }

    private String normalizeNumToken(String raw) {
        try {
            return new java.math.BigDecimal(raw).stripTrailingZeros().toPlainString();
        } catch (Exception e) {
            return raw;
        }
    }

    private boolean isRelevantToTopicOrUnit(String questionText, String topic, String unitTitle) {
        String qLower = questionText.toLowerCase(Locale.ROOT);
        Set<String> topicTokens = extractTopicKeywords(topic);
        if (topicTokens.isEmpty()) topicTokens = extractTopicKeywords(unitTitle);
        if (topicTokens.isEmpty()) return true;

        for (String tok : topicTokens) {
            String stem = stemWord(tok);
            if (qLower.contains(stem)) {
                return true;
            }
        }
        return false;
    }

    private String stemWord(String w) {
        if (w.length() <= 4) return w;
        if (w.endsWith("ies") && w.length() > 5) return w.substring(0, w.length() - 3) + "y";
        if (w.endsWith("ing") && w.length() > 6) return w.substring(0, w.length() - 3);
        if (w.endsWith("ed") && w.length() > 5) return w.substring(0, w.length() - 2);
        if (w.endsWith("es") && w.length() > 5) return w.substring(0, w.length() - 2);
        if (w.endsWith("s") && !w.endsWith("ss") && w.length() > 4) return w.substring(0, w.length() - 1);
        return w;
    }

    private Set<String> extractTopicKeywords(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null || text.isBlank()) return out;
        Matcher m = Pattern.compile("[a-z0-9]{3,}").matcher(text.toLowerCase(Locale.ROOT));
        while (m.find()) {
            String tok = m.group();
            if (!TOPIC_STOP_WORDS.contains(tok)) {
                out.add(tok);
            }
        }
        return out;
    }

    private List<String> splitSentencesList(String text) {
        if (text == null || text.isBlank()) return Collections.emptyList();
        String clean = text
                .replaceAll("\\$[^$]*\\$", "MATH")
                .replaceAll("(?i)\\b(?:e\\.g\\.|i\\.e\\.|etc\\.|vs\\.|dr\\.|prof\\.|fig\\.)\\b", "abbr")
                .replaceAll("\\d+\\.\\d+", "NUM")
                .trim();
        String[] parts = clean.split("[.!?]+(?:\\s+|$)");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            if (!p.trim().isEmpty()) out.add(p.trim());
        }
        return out;
    }

    public int countSentences(String text) {
        return Math.max(text == null || text.isBlank() ? 0 : 1, splitSentencesList(text).size());
    }

    public static final Pattern CALCULATION_ACTION_PATTERN = Pattern.compile(
            "\\b(calculate|find|determine|compute)\\b", Pattern.CASE_INSENSITIVE
    );
    public static final Pattern NUMERIC_VALUE_UNIT_PATTERN = Pattern.compile(
            "\\b\\d+(?:\\.\\d+)?\\s*(?:mm|cm|m|km|deg|degrees|°|%|ms|sec|s|hz|khz|mhz|ghz|bytes?|kb|mb|gb|tb|kv|mv|v|ma|a|kw|mw|w|ohm|ohms|Ω|kΩ|mΩ|kg|g|mg|kn|n|pa|kpa|mpa|gpa|kj|j|k|rpm|mol|atm|bar|rad|min|hrs?|hours?|students?|nodes?|packets?|items?|samples?|records?|rows?|trials?|bits?|bps|kbps|mbps)\\b",
            Pattern.CASE_INSENSITIVE
    );

    /**
     * Soft compliance check: flags calculation stems using calculate/find/determine/compute
     * that supply fewer than two numeric values with units and have no attached figure or table.
     */
    public boolean hasNumericDataMissingWarning(SlotContent content) {
        if (content == null) return false;
        if (content.figure != null && content.figure.figureId != null) return false;
        if (content.table != null && content.table.rows != null && !content.table.rows.isEmpty()) return false;
        String combined = flattenSlotText(content);
        if (!CALCULATION_ACTION_PATTERN.matcher(combined).find()) return false;
        Matcher m = NUMERIC_VALUE_UNIT_PATTERN.matcher(combined);
        int count = 0;
        while (m.find()) count++;
        return count < 2;
    }

    public int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        String clean = text.trim().replaceAll("\\s+", " ");
        return clean.split(" ").length;
    }

    public String flattenSlotText(SlotContent c) {
        if (c == null) return "";
        StringBuilder sb = new StringBuilder();
        if (c.stem != null && !c.stem.isBlank()) {
            sb.append(c.stem.trim());
        }
        if (c.subparts != null) {
            for (SubpartItem sp : c.subparts) {
                if (sp.text != null && !sp.text.isBlank()) {
                    if (sb.length() > 0) sb.append(" ");
                    sb.append(sp.text.trim());
                }
            }
        }
        return sb.toString().trim();
    }

    private int parseTier(String bloomLevel) {
        if (bloomLevel == null) return -1;
        Matcher m = Pattern.compile("K([1-6])", Pattern.CASE_INSENSITIVE).matcher(bloomLevel.trim());
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private String compact(String s, int max) {
        if (s == null) return "";
        String c = s.replaceAll("\\s+", " ").trim();
        return c.length() > max ? c.substring(0, max) + "..." : c;
    }
}
