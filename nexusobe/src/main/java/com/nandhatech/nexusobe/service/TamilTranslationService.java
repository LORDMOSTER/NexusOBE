package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.PaperLanguage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Translates generated English exam slot content into Tamil script while keeping
 * English source fields untouched, preserving numbers, units, and $...$ math,
 * and enforcing a >=60% Tamil Unicode (U+0B80-U+0BFF) script quality gate.
 */
@Service
public class TamilTranslationService {

    public static final double MIN_TAMIL_LETTER_RATIO = 0.60;
    public static final int MAX_ATTEMPTS = 3;

    private static final Logger logger = LoggerFactory.getLogger(TamilTranslationService.class);
    private static final Pattern INLINE_MATH_PATTERN = Pattern.compile("\\$([^$\\n]+?)\\$");

    public static class TamilValidationResult {
        public boolean valid;
        public double tamilRatio;
        public String reason;

        public static TamilValidationResult ok(double ratio) {
            TamilValidationResult r = new TamilValidationResult();
            r.valid = true;
            r.tamilRatio = ratio;
            return r;
        }

        public static TamilValidationResult fail(double ratio, String reason) {
            TamilValidationResult r = new TamilValidationResult();
            r.valid = false;
            r.tamilRatio = ratio;
            r.reason = reason;
            return r;
        }
    }

    private final NemotronService nemotronService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${nexus.ai.translation-model:}")
    private String configuredTranslationModel;

    @Autowired
    public TamilTranslationService(NemotronService nemotronService) {
        this.nemotronService = nemotronService;
    }

    public TamilTranslationService(NemotronService nemotronService, String modelOverride) {
        this.nemotronService = nemotronService;
        this.configuredTranslationModel = modelOverride;
    }

    public String resolveTranslationModel() {
        if (configuredTranslationModel != null && !configuredTranslationModel.isBlank()) {
            return configuredTranslationModel.trim();
        }
        return nemotronService != null ? nemotronService.getActiveModelName() : "phi3:mini";
    }

    public void translateResultIfNeeded(GeneratedSlotResult res, PaperLanguage language) {
        if (res == null || res.content == null || language == null || language == PaperLanguage.EN) {
            return;
        }
        SlotContent sc = res.content;
        String model = resolveTranslationModel();

        List<String> lastFailures = Collections.emptyList();
        double bestScore = -1.0;
        TranslatedBundle bestBundle = null;
        int attemptsUsed = 0;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            attemptsUsed = attempt;
            TranslatedBundle candidate = invokeTranslateModel(sc, model, lastFailures);
            List<String> failures = new ArrayList<>();
            double score = evaluateBundle(sc, candidate, failures);

            if (score > bestScore && candidate != null) {
                bestScore = score;
                bestBundle = candidate;
            }
            if (failures.isEmpty()) {
                applyBundle(sc, candidate);
                sc.translationNeedsReview = false;
                sc.translationVerified = false;
                sc.translationAttempts = attemptsUsed;
                sc.translationReason = null;
                res.translationNeedsReview = false;
                res.translationAttempts = attemptsUsed;
                res.translationReason = null;
                return;
            }
            lastFailures = failures;
            logger.info("Tamil translation attempt {} for slot {} failed gate: {}",
                    attempt, res.slot != null ? res.slot.id : "?", failures);
        }

        if (bestBundle != null) {
            applyBundle(sc, bestBundle);
        }
        String reason = "translation needs manual review: " + (lastFailures.isEmpty()
                ? "quality gate not met after " + MAX_ATTEMPTS + " attempts"
                : String.join("; ", lastFailures));
        sc.translationNeedsReview = true;
        sc.translationVerified = false;
        sc.translationAttempts = attemptsUsed;
        sc.translationReason = reason;

        res.translationNeedsReview = true;
        res.translationAttempts = attemptsUsed;
        res.translationReason = reason;
        res.needsReview = true;
        if (res.reviewReason == null || res.reviewReason.isBlank()) {
            res.reviewReason = reason;
        } else {
            res.reviewReason = res.reviewReason + "; " + reason;
        }
    }

    /**
     * Public quality gate helper:
     * - rejects empty or exact copy of English
     * - requires >= 60% of letters outside $...$ math to belong to Unicode Tamil (U+0B80..U+0BFF)
     * - verifies $...$ math blocks remain intact
     */
    public static TamilValidationResult validateTamilQuality(String englishSource, String tamilText) {
        if (tamilText == null || tamilText.isBlank()) {
            return TamilValidationResult.fail(0.0, "Tamil output is empty.");
        }
        String cleanTa = tamilText.trim().replaceAll("\\s+", " ");
        String cleanEn = englishSource != null ? englishSource.trim().replaceAll("\\s+", " ") : "";
        if (!cleanEn.isEmpty() && cleanTa.equalsIgnoreCase(cleanEn)) {
            return TamilValidationResult.fail(0.0, "Tamil output is an exact copy of English.");
        }

        // Preserve $...$ LaTeX expressions count
        List<String> enMath = extractMathBlocks(cleanEn);
        List<String> taMath = extractMathBlocks(cleanTa);
        if (!enMath.isEmpty() && taMath.size() < enMath.size()) {
            return TamilValidationResult.fail(0.0, "Missing $...$ mathematical expressions in translation.");
        }

        String textOutsideMath = INLINE_MATH_PATTERN.matcher(cleanTa).replaceAll(" ");
        int tamilLetters = 0;
        int totalLetters = 0;
        for (int i = 0; i < textOutsideMath.length(); ) {
            int cp = textOutsideMath.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetter(cp)) {
                totalLetters++;
                if (cp >= 0x0B80 && cp <= 0x0BFF) {
                    tamilLetters++;
                }
            }
        }
        if (totalLetters == 0) {
            return TamilValidationResult.fail(0.0, "Translated text contains no letters.");
        }
        double ratio = tamilLetters / (double) totalLetters;
        if (ratio < MIN_TAMIL_LETTER_RATIO) {
            return TamilValidationResult.fail(ratio, String.format(Locale.ROOT,
                    "Tamil script ratio %.0f%% is below required 60%% threshold.", ratio * 100.0));
        }
        return TamilValidationResult.ok(ratio);
    }

    private static List<String> extractMathBlocks(String s) {
        if (s == null || s.isEmpty()) return Collections.emptyList();
        List<String> list = new ArrayList<>();
        Matcher m = INLINE_MATH_PATTERN.matcher(s);
        while (m.find()) {
            list.add(m.group(1).trim());
        }
        return list;
    }

    private static class TranslatedBundle {
        String stemTa = "";
        List<String> subpartsTa = new ArrayList<>();
        List<String> headersTa = new ArrayList<>();
        List<String> optionsTa = new ArrayList<>();
    }

    private TranslatedBundle invokeTranslateModel(SlotContent sc, String model, List<String> previousFailures) {
        if (nemotronService == null) return null;

        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "stemTa", Map.of("type", "string"),
                        "subpartsTa", Map.of("type", "array", "items", Map.of("type", "string")),
                        "headersTa", Map.of("type", "array", "items", Map.of("type", "string")),
                        "optionsTa", Map.of("type", "array", "items", Map.of("type", "string"))
                ),
                "required", List.of("stemTa", "subpartsTa", "headersTa", "optionsTa")
        );

        String sysPrompt = "You are a university engineering exam translator converting English questions into formal academic Tamil (Unicode U+0B80-U+0BFF). "
                + "Return ONLY JSON matching {\"stemTa\": string, \"subpartsTa\": [string], \"headersTa\": [string], \"optionsTa\": [string]}. "
                + "RULES: "
                + "(1) Translate clearly into Tamil script (>= 60% Tamil letters). "
                + "(2) Keep all numbers, SI units, and $...$ LaTeX expressions UNCHANGED verbatim. "
                + "(3) You may keep essential standard English technical terms in brackets alongside Tamil (e.g., டெட்லாக் (Deadlock)). "
                + "(4) Preserve array lengths exactly matching input subparts, table headers, and MCQ options.";

        StringBuilder usr = new StringBuilder();
        usr.append("Translate these fields into Tamil:\n");
        usr.append("stem: ").append(sc.stem != null ? sc.stem : "").append("\n");
        if (sc.subparts != null && !sc.subparts.isEmpty()) {
            usr.append("subparts (").append(sc.subparts.size()).append(" items):\n");
            for (int i = 0; i < sc.subparts.size(); i++) {
                usr.append("  ").append(i + 1).append(". ").append(sc.subparts.get(i).text).append("\n");
            }
        }
        if (sc.table != null && sc.table.headers != null && !sc.table.headers.isEmpty()) {
            usr.append("tableHeaders (").append(sc.table.headers.size()).append(" items): ")
                    .append(String.join(" | ", sc.table.headers)).append("\n");
        }
        if (sc.options != null && !sc.options.isEmpty()) {
            usr.append("mcqOptions (").append(sc.options.size()).append(" items):\n");
            for (int i = 0; i < sc.options.size(); i++) {
                usr.append("  ").append(sc.options.get(i).label).append(". ").append(sc.options.get(i).text).append("\n");
            }
        }
        if (previousFailures != null && !previousFailures.isEmpty()) {
            usr.append("\nFix all issues from previous attempt:\n");
            for (String f : previousFailures) {
                usr.append("- ").append(f).append("\n");
            }
        }

        String raw = nemotronService.generateStructuredJson(sysPrompt, usr.toString(), schema, model, 0.2, 480);
        return parseBundle(raw);
    }

    private TranslatedBundle parseBundle(String raw) {
        if (raw == null || raw.isBlank()) return null;
        int s = raw.indexOf('{');
        int e = raw.lastIndexOf('}');
        if (s == -1 || e <= s) return null;
        try {
            JsonNode root = objectMapper.readTree(raw.substring(s, e + 1));
            TranslatedBundle b = new TranslatedBundle();
            b.stemTa = root.path("stemTa").asText("").trim();
            if (root.has("subpartsTa") && root.get("subpartsTa").isArray()) {
                for (JsonNode n : root.get("subpartsTa")) b.subpartsTa.add(n.asText("").trim());
            }
            if (root.has("headersTa") && root.get("headersTa").isArray()) {
                for (JsonNode n : root.get("headersTa")) b.headersTa.add(n.asText("").trim());
            }
            if (root.has("optionsTa") && root.get("optionsTa").isArray()) {
                for (JsonNode n : root.get("optionsTa")) b.optionsTa.add(n.asText("").trim());
            }
            return b;
        } catch (Exception ex) {
            return null;
        }
    }

    private double evaluateBundle(SlotContent sc, TranslatedBundle bundle, List<String> failures) {
        if (bundle == null) {
            failures.add("Could not parse Tamil translation JSON.");
            return -1.0;
        }
        double scoreSum = 0.0;
        int checks = 0;

        if (sc.stem != null && !sc.stem.isBlank()) {
            TamilValidationResult r = validateTamilQuality(sc.stem, bundle.stemTa);
            checks++;
            scoreSum += r.tamilRatio;
            if (!r.valid) failures.add("Stem: " + r.reason);
        }

        if (sc.subparts != null && !sc.subparts.isEmpty()) {
            for (int i = 0; i < sc.subparts.size(); i++) {
                String en = sc.subparts.get(i).text;
                String ta = i < bundle.subpartsTa.size() ? bundle.subpartsTa.get(i) : "";
                TamilValidationResult r = validateTamilQuality(en, ta);
                checks++;
                scoreSum += r.tamilRatio;
                if (!r.valid) failures.add("Subpart (" + (i + 1) + "): " + r.reason);
            }
        }

        if (sc.table != null && sc.table.headers != null && !sc.table.headers.isEmpty()) {
            for (int i = 0; i < sc.table.headers.size(); i++) {
                String en = sc.table.headers.get(i);
                String ta = i < bundle.headersTa.size() ? bundle.headersTa.get(i) : "";
                TamilValidationResult r = validateTamilQuality(en, ta);
                checks++;
                scoreSum += r.tamilRatio;
                if (!r.valid) failures.add("Table header (" + (i + 1) + "): " + r.reason);
            }
        }

        if (sc.options != null && !sc.options.isEmpty()) {
            for (int i = 0; i < sc.options.size(); i++) {
                String en = sc.options.get(i).text;
                String ta = i < bundle.optionsTa.size() ? bundle.optionsTa.get(i) : "";
                TamilValidationResult r = validateTamilQuality(en, ta);
                checks++;
                scoreSum += r.tamilRatio;
                if (!r.valid) failures.add("MCQ Option (" + sc.options.get(i).label + "): " + r.reason);
            }
        }

        return checks == 0 ? 1.0 : (scoreSum / checks);
    }

    private void applyBundle(SlotContent sc, TranslatedBundle bundle) {
        if (sc == null || bundle == null) return;
        if (sc.stem != null && !sc.stem.isBlank() && bundle.stemTa != null && !bundle.stemTa.isBlank()) {
            sc.stemTa = bundle.stemTa;
        }
        if (sc.subparts != null) {
            for (int i = 0; i < sc.subparts.size() && i < bundle.subpartsTa.size(); i++) {
                if (!bundle.subpartsTa.get(i).isBlank()) {
                    sc.subparts.get(i).textTa = bundle.subpartsTa.get(i);
                }
            }
        }
        if (sc.table != null && sc.table.headers != null) {
            List<String> nextHdrs = new ArrayList<>();
            for (int i = 0; i < sc.table.headers.size(); i++) {
                String t = i < bundle.headersTa.size() && !bundle.headersTa.get(i).isBlank()
                        ? bundle.headersTa.get(i)
                        : sc.table.headers.get(i);
                nextHdrs.add(t);
            }
            sc.table.headersTa = nextHdrs;
        }
        if (sc.options != null) {
            for (int i = 0; i < sc.options.size() && i < bundle.optionsTa.size(); i++) {
                if (!bundle.optionsTa.get(i).isBlank()) {
                    sc.options.get(i).textTa = bundle.optionsTa.get(i);
                }
            }
        }
    }
}
