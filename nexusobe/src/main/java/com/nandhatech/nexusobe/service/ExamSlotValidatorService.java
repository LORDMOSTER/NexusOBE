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
        return validateSlot(slot, content, archiveQuestions, acceptedPaperTexts, duplicateThresholdOverride, false);
    }

    /**
     * Pure-Java validation of a single generated slot against all rules loaded from blueprints.json.
     */
    public ValidationResult validateSlot(PlannedSlot slot,
                                         SlotContent rawContent,
                                         List<HistoricalQuestion> archiveQuestions,
                                         List<String> acceptedPaperTexts,
                                         double duplicateThresholdOverride,
                                         boolean allowLongerOverride) {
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
                        validateSentenceTasksAndAnswerLeak(spText, slot.bloomLevel, false, rules.maxTasksPerSentence, res.violations);
                    }
                    if (sum != slot.marks) {
                        res.violations.add("Subpart marks sum (" + sum + ") does not equal slot marks (" + slot.marks + ").");
                    }
                    // Check stem-repeat / >60% overlap between sub-parts
                    checkSubpartOverlap(content.subparts, rules.maxSubpartWordOverlap, res.violations);
                }
                if ("C".equals(part) && !allowLongerOverride && res.wordCount > rules.partCCaseMaxWords) {
                    res.violations.add("Part C total words (" + res.wordCount + ") exceed max " + rules.partCCaseMaxWords + ".");
                }
            } else {
                // Single-question Part B or Part C
                if (hasSubparts) {
                    res.violations.add("Single-question slot expects stem with subparts=[].");
                }
                String sText = content.stem != null ? content.stem.trim() : "";
                int sentences = countSentences(sText);
                if (sentences > rules.partBCSingleMaxSentences) {
                    res.violations.add("Single Part " + part + " question must be at most "
                            + rules.partBCSingleMaxSentences + " sentences (found " + sentences + ").");
                }
                int words = countWords(sText);
                if (!allowLongerOverride) {
                    if ("B".equals(part) && words > rules.partBSingleMaxWords) {
                        res.violations.add("Part B single question must be at most " + rules.partBSingleMaxWords
                                + " words (found " + words + " words).");
                    } else if ("C".equals(part)) {
                        int limit = (sentences <= 1) ? rules.partCSingleMaxWords : rules.partCCaseMaxWords;
                        if (words > limit) {
                            res.violations.add("Part C question exceeds word limit (" + words + " > " + limit + " words).");
                        }
                    }
                }
                validateSentenceTasksAndAnswerLeak(sText, slot.bloomLevel, "C".equals(part) && sentences > 1, rules.maxTasksPerSentence, res.violations);
            }
        }

        // 3. First action verb belongs to slot's K level and not a higher tier
        String primaryActionText = extractPrimaryPromptText(content);
        validateFirstActionVerb(slot.bloomLevel, primaryActionText, res.violations);

        // 4. Topic & unit relevance check (stem or subparts must reference planner topic)
        if (!isRelevantToTopicOrUnit(combinedText, slot.topic, slot.unitTitle)) {
            res.violations.add("Question must explicitly contain topic '" + slot.topic
                    + "' from unit '" + slot.unitTitle + "'.");
        }

        // 5. Duplicate check against last 3 years archive & accepted slots in current paper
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
            List<ChromaService.ChromaMatch> archiveMatches = chromaService.querySimilarWithScores(
                    null, combinedText, null, 3, archiveQuestions);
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

        res.valid = res.violations.isEmpty();
        return res;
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

    private void checkSubpartOverlap(List<SubpartItem> subparts, double maxOverlap, List<String> violations) {
        if (subparts == null || subparts.size() < 2) return;
        for (int i = 0; i < subparts.size(); i++) {
            for (int j = i + 1; j < subparts.size(); j++) {
                Set<String> w1 = extractOverlapWords(subparts.get(i).text);
                Set<String> w2 = extractOverlapWords(subparts.get(j).text);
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
