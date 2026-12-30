package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.service.ExamSlotValidatorService.ValidationResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validates and shuffles generated MCQ quiz slots using deterministic seeded randomization
 * and heuristic quality rules (similarity, stem length, answer leak, option length parity,
 * "all/none of the above" cap, and longest-option bias cap).
 */
@Service
public class McqValidatorService {

    public static final String[] OPTION_LABELS = {"A", "B", "C", "D"};
    public static final int MAX_STEM_WORDS = 25;
    public static final double MAX_OPTION_SIMILARITY = 0.85;
    public static final double MAX_ALL_OR_NONE_RATIO = 0.10;
    public static final double MAX_LONGEST_CORRECT_RATIO = 0.40;
    public static final double MAX_OPTION_LENGTH_DEVIATION = 0.40;

    private static final Pattern OPTION_PREFIX_PATTERN = Pattern.compile(
            "^(?:\\(?[A-Da-d]\\)?[.):\\-]\\s+)(.+)$");
    private static final Pattern ALL_OR_NONE_PATTERN = Pattern.compile(
            "(?i)\\b(all|none)\\s+of\\s+(the\\s+)?(above|these|given|them)\\b");
    private static final Pattern LEADING_NUMBER_PATTERN = Pattern.compile(
            "^\\s*(?:Q\\.?\\s*)?\\d{1,2}[.):]\\s+");

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "has", "have",
            "in", "is", "it", "its", "of", "on", "or", "that", "the", "this", "to", "was",
            "were", "which", "with", "into", "not", "only", "both", "each", "can", "will"
    );

    public static class McqAggregateStats {
        public final int totalSlots;
        public int acceptedCount = 0;
        public int allOrNoneCount = 0;
        public int longestCorrectCount = 0;
        public final Map<String, Integer> correctLabelCounts = new LinkedHashMap<>();

        public McqAggregateStats(int totalSlots) {
            this.totalSlots = Math.max(1, totalSlots);
            for (String l : OPTION_LABELS) {
                correctLabelCounts.put(l, 0);
            }
        }

        public void record(SlotContent content) {
            if (content == null || content.options == null || content.options.isEmpty()) return;
            acceptedCount++;
            if (containsAllOrNoneOption(content)) {
                allOrNoneCount++;
            }
            if (isLongestOptionCorrect(content)) {
                longestCorrectCount++;
            }
            if (content.correctLabel != null) {
                correctLabelCounts.merge(content.correctLabel.toUpperCase(Locale.ROOT), 1, Integer::sum);
            }
        }
    }

    private final ExamSlotValidatorService validatorService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public McqValidatorService(ExamSlotValidatorService validatorService) {
        this.validatorService = validatorService;
    }

    public McqValidatorService() {
        this.validatorService = null;
    }

    /**
     * Parses raw Ollama JSON response into SlotContent for an MCQ slot.
     * Supports options as strings or {label, text} objects; first item is treated as the correct answer prior to shuffle.
     */
    public SlotContent parseMcqSlotJson(String raw) {
        if (raw == null || raw.isBlank()) return null;
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start == -1 || end <= start) return null;
        String jsonStr = raw.substring(start, end + 1);
        try {
            JsonNode root = objectMapper.readTree(jsonStr);
            if (!root.isObject()) return null;

            SlotContent sc = new SlotContent();
            sc.stem = sanitizeStem(root.path("stem").asText(""));
            sc.explanation = root.hasNonNull("explanation")
                    ? collapseSpaces(root.get("explanation").asText(""))
                    : "";

            JsonNode optsNode = root.get("options");
            if (optsNode != null && optsNode.isArray()) {
                int idx = 0;
                for (JsonNode n : optsNode) {
                    if (idx >= 4) break;
                    String rawText;
                    if (n.isObject()) {
                        rawText = n.path("text").asText("");
                    } else {
                        rawText = n.asText("");
                    }
                    String cleanText = stripOptionPrefix(collapseSpaces(rawText));
                    McqOption opt = new McqOption();
                    opt.label = OPTION_LABELS[idx];
                    opt.text = cleanText;
                    sc.options.add(opt);
                    idx++;
                }
            }
            if (!sc.options.isEmpty()) {
                sc.correctLabel = sc.options.get(0).label;
            }
            return sc;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Moves the correct answer (assumed at index 0 before shuffling) to a balanced,
     * deterministic position A..D and shuffles distractors using a seeded Random.
     */
    public void shuffleOptionsSeeded(SlotContent content, long seed, int slotIndex) {
        if (content == null || content.options == null || content.options.size() != 4) {
            return;
        }
        int correctSourceIdx = 0;
        if (content.correctLabel != null) {
            for (int i = 0; i < content.options.size(); i++) {
                if (content.correctLabel.equalsIgnoreCase(content.options.get(i).label)) {
                    correctSourceIdx = i;
                    break;
                }
            }
        }

        String correctText = content.options.get(correctSourceIdx).text;
        List<String> distractors = new ArrayList<>(3);
        for (int i = 0; i < 4; i++) {
            if (i != correctSourceIdx) {
                distractors.add(content.options.get(i).text);
            }
        }

        // Compute a balanced permutation per 4-question block so A/B/C/D stay evenly distributed
        int block = Math.max(0, slotIndex) / 4;
        int posInBlock = Math.max(0, slotIndex) % 4;
        List<Integer> blockOrder = new ArrayList<>(List.of(0, 1, 2, 3));
        Collections.shuffle(blockOrder, new Random(seed ^ (block * 0x9E3779B97F4A7C15L)));
        int targetIdx = blockOrder.get(posInBlock);

        Collections.shuffle(distractors, new Random((seed * 31L) + (slotIndex * 131L) + 17L));

        List<McqOption> arranged = new ArrayList<>(4);
        int dCursor = 0;
        for (int i = 0; i < 4; i++) {
            String txt = (i == targetIdx) ? correctText : distractors.get(dCursor++);
            arranged.add(new McqOption(OPTION_LABELS[i], txt));
        }

        content.options = arranged;
        content.correctLabel = OPTION_LABELS[targetIdx];
    }

    public ValidationResult validateMcq(SlotContent content,
                                        PlannedSlot slot,
                                        List<HistoricalQuestion> archive,
                                        List<String> acceptedPaperTexts,
                                        McqAggregateStats stats,
                                        double duplicateThreshold) {
        ValidationResult res = new ValidationResult();
        if (content == null) {
            res.valid = false;
            res.violations.add("Invalid MCQ JSON output: expected {stem, options, explanation}.");
            return res;
        }

        String stem = sanitizeStem(content.stem);
        content.stem = stem;
        if (stem.isBlank()) {
            res.violations.add("MCQ stem must not be empty.");
        } else {
            int wc = countWords(stem);
            if (wc > MAX_STEM_WORDS) {
                res.violations.add("MCQ stem must be at most " + MAX_STEM_WORDS + " words (found " + wc + " words).");
            }
            if (stem.matches("(?s).*<(table|tr|td|th|div|b|strong|br)\\b.*")) {
                res.violations.add("Raw HTML tags are forbidden inside MCQ stem.");
            }
        }
        res.wordCount = countWords(stem);

        if (content.subparts != null && !content.subparts.isEmpty()) {
            res.violations.add("MCQ slot must not have subparts.");
        }

        if (content.options == null || content.options.size() != 4) {
            res.violations.add("MCQ must have exactly 4 options (A, B, C, D).");
            res.valid = false;
            return res;
        }

        for (int i = 0; i < 4; i++) {
            McqOption opt = content.options.get(i);
            if (opt == null || opt.text == null || opt.text.isBlank()) {
                res.violations.add("Option " + OPTION_LABELS[i] + " must be non-empty.");
            } else {
                opt.text = stripOptionPrefix(collapseSpaces(opt.text));
                if (opt.text.isBlank()) {
                    res.violations.add("Option " + OPTION_LABELS[i] + " must not be blank.");
                }
            }
        }

        if (!res.violations.isEmpty() && content.options.stream().anyMatch(o -> o == null || o.text == null || o.text.isBlank())) {
            res.valid = false;
            return res;
        }

        // Pairwise option similarity <= 0.85
        for (int i = 0; i < 4; i++) {
            for (int j = i + 1; j < 4; j++) {
                String a = content.options.get(i).text;
                String b = content.options.get(j).text;
                double sim = computeOptionSimilarity(a, b);
                if (sim > MAX_OPTION_SIMILARITY) {
                    res.violations.add(String.format(Locale.ROOT,
                            "Options %s and %s are too similar (%.0f%% > 85%%); provide distinct distractors.",
                            OPTION_LABELS[i], OPTION_LABELS[j], sim * 100.0));
                }
            }
        }

        // Option length balance: each option within ~40% of average option length
        double sumLen = 0.0;
        for (McqOption o : content.options) {
            sumLen += o.text.length();
        }
        double avgLen = sumLen / 4.0;
        double effectiveBaseline = Math.max(avgLen, 10.0);
        for (int i = 0; i < 4; i++) {
            int len = content.options.get(i).text.length();
            double deviation = Math.abs(len - avgLen) / effectiveBaseline;
            if (deviation > MAX_OPTION_LENGTH_DEVIATION) {
                res.violations.add(String.format(Locale.ROOT,
                        "Option %s length (%d chars) deviates more than 40%% from average option length (%.1f chars); balance all 4 options.",
                        OPTION_LABELS[i], len, avgLen));
            }
        }

        // Answer must not appear in stem
        McqOption correctOpt = resolveCorrectOption(content);
        if (correctOpt != null && doesStemLeakAnswer(stem, correctOpt.text)) {
            res.violations.add("Stem leaks the correct answer phrase; rephrase stem without giving away the answer.");
        }

        // Aggregate bias checks across quiz
        int totalSlots = stats != null ? stats.totalSlots : 10;
        if (containsAllOrNoneOption(content)) {
            int currentCount = stats != null ? stats.allOrNoneCount : 0;
            int maxAllowed = (int) Math.floor(totalSlots * MAX_ALL_OR_NONE_RATIO);
            if (currentCount + 1 > maxAllowed) {
                res.violations.add("Too many questions use 'All/None of the above' (limit <= 10% of quiz); replace with a concrete distractor.");
            }
        }

        if (isLongestOptionCorrect(content)) {
            int currentCount = stats != null ? stats.longestCorrectCount : 0;
            int maxAllowed = (int) Math.floor(totalSlots * MAX_LONGEST_CORRECT_RATIO);
            if (currentCount + 1 > maxAllowed) {
                res.violations.add("Correct option is the longest option too often across the quiz (limit <= 40%); shorten the correct option or expand distractors.");
            }
        }

        // Duplicate similarity against accepted paper questions & historical archive
        if (validatorService != null && !stem.isBlank()) {
            double threshold = duplicateThreshold > 0 ? duplicateThreshold : 0.82;
            ExamSlotValidatorService.ValidationResult dupCheck = validatorService.checkExternalDuplicates(
                    stem, slot, archive, acceptedPaperTexts, threshold);
            if (dupCheck != null) {
                res.maxSimilarity = dupCheck.maxSimilarity;
                res.matchedDuplicate = dupCheck.matchedDuplicate;
                res.violations.addAll(dupCheck.violations);
            }
        }

        res.valid = res.violations.isEmpty();
        return res;
    }

    public static boolean containsAllOrNoneOption(SlotContent content) {
        if (content == null || content.options == null) return false;
        for (McqOption o : content.options) {
            if (o != null && o.text != null && ALL_OR_NONE_PATTERN.matcher(o.text).find()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isLongestOptionCorrect(SlotContent content) {
        if (content == null || content.options == null || content.options.size() < 2) return false;
        McqOption correct = resolveCorrectOption(content);
        if (correct == null || correct.text == null) return false;
        int correctLen = correct.text.trim().length();
        int maxLen = 0;
        int minLen = Integer.MAX_VALUE;
        for (McqOption o : content.options) {
            if (o == null || o.text == null) continue;
            int l = o.text.trim().length();
            if (l > maxLen) maxLen = l;
            if (l < minLen) minLen = l;
        }
        return maxLen > minLen && correctLen == maxLen;
    }

    public static McqOption resolveCorrectOption(SlotContent content) {
        if (content == null || content.options == null || content.options.isEmpty()) return null;
        if (content.correctLabel != null) {
            for (McqOption o : content.options) {
                if (o != null && content.correctLabel.equalsIgnoreCase(o.label)) {
                    return o;
                }
            }
        }
        return content.options.get(0);
    }

    public static boolean doesStemLeakAnswer(String stem, String correctAnswer) {
        if (stem == null || stem.isBlank() || correctAnswer == null || correctAnswer.isBlank()) return false;
        String normStem = normalizeAlphaSpace(stem);
        String normAns = normalizeAlphaSpace(correctAnswer);
        if (normAns.length() >= 8 && normStem.contains(normAns)) {
            return true;
        }
        List<String> ansWords = extractContentWords(normAns);
        if (ansWords.size() >= 2) {
            for (int i = 0; i <= ansWords.size() - 2; i++) {
                String bigram = ansWords.get(i) + " " + ansWords.get(i + 1);
                if (bigram.length() >= 10 && normStem.contains(bigram)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Normalized string & token similarity in [0, 1].
     * Combines token Jaccard and Levenshtein normalized ratio so near-identical paraphrases or typos > 85% are caught.
     */
    public static double computeOptionSimilarity(String rawA, String rawB) {
        String a = normalizeAlphaSpace(rawA);
        String b = normalizeAlphaSpace(rawB);
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        if (a.equals(b)) return 1.0;

        int maxLen = Math.max(a.length(), b.length());
        int dist = levenshtein(a, b);
        double charSim = 1.0 - ((double) dist / maxLen);

        Set<String> tokA = new HashSet<>(Arrays.asList(a.split("\\s+")));
        Set<String> tokB = new HashSet<>(Arrays.asList(b.split("\\s+")));
        Set<String> inter = new HashSet<>(tokA);
        inter.retainAll(tokB);
        Set<String> union = new HashSet<>(tokA);
        union.addAll(tokB);
        double tokSim = union.isEmpty() ? 0.0 : (double) inter.size() / union.size();

        return Math.max(charSim, tokSim);
    }

    private static int levenshtein(String s, String t) {
        int n = s.length();
        int m = t.length();
        if (Math.abs(n - m) > Math.max(n, m) * 0.4 && Math.max(n, m) > 20) {
            // Fast upper bound skip isn't needed for short options; standard DP
        }
        int[] prev = new int[m + 1];
        int[] curr = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= n; i++) {
            curr[0] = i;
            char sc = s.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                int cost = (sc == t.charAt(j - 1)) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[m];
    }

    private static List<String> extractContentWords(String norm) {
        List<String> out = new ArrayList<>();
        for (String w : norm.split("\\s+")) {
            if (w.length() >= 4 && !STOP_WORDS.contains(w)) {
                out.add(w);
            }
        }
        return out;
    }

    private static String normalizeAlphaSpace(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String sanitizeStem(String s) {
        if (s == null) return "";
        String cleaned = LEADING_NUMBER_PATTERN.matcher(s).replaceFirst("");
        return collapseSpaces(cleaned);
    }

    private static String stripOptionPrefix(String s) {
        if (s == null) return "";
        Matcher m = OPTION_PREFIX_PATTERN.matcher(s.trim());
        return m.matches() ? m.group(1).trim() : s.trim();
    }

    private static String collapseSpaces(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    public static int countWords(String s) {
        if (s == null || s.isBlank()) return 0;
        return s.trim().split("\\s+").length;
    }
}
