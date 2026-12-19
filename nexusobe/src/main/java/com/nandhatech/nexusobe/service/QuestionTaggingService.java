package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class QuestionTaggingService {

    private static final Logger logger = LoggerFactory.getLogger(QuestionTaggingService.class);
    private static final double MIN_CONFIDENCE = 0.7;

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has",
            "had", "what", "which", "when", "where", "who", "how", "why", "into", "about", "given",
            "following", "using", "used", "use", "explain", "describe", "define", "list", "state",
            "name", "differentiate", "summarize", "find", "calculate", "determine", "draw", "construct",
            "demonstrate", "apply", "analyze", "examine", "categorize", "compare", "evaluate",
            "appraise", "justify", "design", "formulate", "propose", "example", "detail", "brief",
            "write", "note", "give", "overview", "summary", "suitable", "any", "all", "its", "their",
            "between", "below", "above", "total", "result", "suppose"
    );

    private final NemotronService nemotronService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    // Ordered K1..K6 -> list of verbs loaded from bloom-verbs.properties
    private final Map<Integer, List<String>> bloomVerbs = new LinkedHashMap<>();

    public QuestionTaggingService(NemotronService nemotronService) {
        this.nemotronService = nemotronService;
        loadBloomVerbs();
    }

    private void loadBloomVerbs() {
        Properties props = new Properties();
        try (InputStream is = new ClassPathResource("bloom-verbs.properties").getInputStream()) {
            props.load(is);
            for (int k = 1; k <= 6; k++) {
                String raw = props.getProperty("K" + k, "");
                List<String> verbs = new ArrayList<>();
                for (String part : raw.split(",")) {
                    String v = part.trim().toLowerCase();
                    if (!v.isEmpty()) verbs.add(v);
                }
                bloomVerbs.put(k, verbs);
            }
            logger.info("Loaded Bloom verb rules from bloom-verbs.properties: {}", bloomVerbs);
        } catch (Exception e) {
            logger.error("Failed to load bloom-verbs.properties: {}", e.getMessage());
        }
    }

    public static class TagOutcome {
        public String co;               // e.g. "CO1" or null
        public String bloomLevel;       // e.g. "K2" or null
        public String bloomSource;      // "VERB_RULE" | "OLLAMA" | "NONE"
        public Double coConfidence;     // 0..1 from Ollama if returned
        public Integer llmUnit;         // 1..N from Ollama
        public Integer keywordUnit;     // 1..N from keyword overlap
        public String tagStatus = "SUGGESTED";
        public boolean flagged;
        public List<String> flagReasons = new ArrayList<>();
    }

    /**
     * Tags a single question:
     * 1. Bloom level via verb rules from bloom-verbs.properties (highest K-level wins for sub-parts).
     *    Calls Ollama ONLY if no verb matches.
     * 2. CO via Ollama syllabus matching (JSON {"unit":1-5,"confidence":0-1}) cross-checked with
     *    keyword overlap score. Flags for review if they disagree or confidence < 0.7.
     *    If the course has no syllabus units, leaves CO null.
     */
    public TagOutcome tagQuestion(Course course, String questionText) {
        TagOutcome out = new TagOutcome();
        if (questionText == null || questionText.isBlank()) {
            out.flagged = true;
            out.flagReasons.add("Empty question text.");
            return out;
        }

        // 1. Bloom level by verb rules
        String ruleBloom = detectBloomByVerb(questionText);
        if (ruleBloom != null) {
            out.bloomLevel = ruleBloom;
            out.bloomSource = "VERB_RULE";
        } else {
            String llmBloom = detectBloomWithOllama(questionText);
            out.bloomLevel = llmBloom;
            out.bloomSource = (llmBloom != null) ? "OLLAMA" : "NONE";
        }

        // 2. CO by syllabus matching
        List<SyllabusUnit> units = (course != null && course.getSyllabusUnits() != null)
                ? new ArrayList<>(course.getSyllabusUnits())
                : Collections.emptyList();
        units.sort(Comparator.comparingInt(u -> u.getUnitNumber() != null ? u.getUnitNumber() : 0));

        if (units.isEmpty()) {
            out.co = null;
            out.flagged = true;
            out.flagReasons.add("Course has no syllabus units configured.");
            return out;
        }

        out.keywordUnit = findBestKeywordUnit(units, questionText);
        CoLlmResult llmCo = matchCoWithOllama(course, units, questionText);
        out.llmUnit = llmCo.unit;
        out.coConfidence = llmCo.confidence;

        if (llmCo.unit != null) {
            out.co = "CO" + llmCo.unit;
            boolean lowConf = (llmCo.confidence == null || llmCo.confidence < MIN_CONFIDENCE);
            boolean disagree = (out.keywordUnit != null && !out.keywordUnit.equals(llmCo.unit));
            if (disagree) {
                out.flagged = true;
                String confStr = llmCo.confidence != null ? String.format("%.2f", llmCo.confidence) : "n/a";
                out.flagReasons.add("CO disagreement: LLM=CO" + llmCo.unit + " (conf " + confStr + "), keywords=CO" + out.keywordUnit + ".");
            } else if (lowConf) {
                out.flagged = true;
                String confStr = llmCo.confidence != null ? String.format("%.2f", llmCo.confidence) : "n/a";
                out.flagReasons.add("Low CO confidence (" + confStr + " < 0.70).");
            }
        } else if (out.keywordUnit != null) {
            out.co = "CO" + out.keywordUnit;
            out.flagged = true;
            out.flagReasons.add("Ollama CO response missing/invalid; suggested CO" + out.keywordUnit + " from keyword overlap.");
        } else {
            out.co = null;
            out.flagged = true;
            out.flagReasons.add("Could not determine CO (Ollama invalid and no keyword overlap).");
        }

        return out;
    }

    /**
     * Matches verbs from bloom-verbs.properties against the question text.
     * For questions with multiple verbs/sub-parts, returns the HIGHEST matching K-level.
     */
    public String detectBloomByVerb(String questionText) {
        if (questionText == null || questionText.isBlank()) return null;
        String lower = questionText.toLowerCase();
        int highestK = 0;

        for (Map.Entry<Integer, List<String>> entry : bloomVerbs.entrySet()) {
            int k = entry.getKey();
            for (String verb : entry.getValue()) {
                Pattern p = Pattern.compile("\\b" + Pattern.quote(verb) + "\\b");
                if (p.matcher(lower).find()) {
                    if (k > highestK) {
                        highestK = k;
                    }
                }
            }
        }
        return highestK > 0 ? ("K" + highestK) : null;
    }

    private String detectBloomWithOllama(String questionText) {
        String prompt = "Classify the Bloom's taxonomy level (K1..K6) for this exam question.\n" +
                "K1=Remember, K2=Understand, K3=Apply, K4=Analyze, K5=Evaluate, K6=Create.\n" +
                "For sub-parts, return the highest level.\n" +
                "Respond with ONLY valid JSON: {\"bloomLevel\":\"K2\"}\n\n" +
                "QUESTION:\n" + questionText;
        try {
            String raw = nemotronService.generateExamContent(prompt);
            JsonNode node = parseFirstJsonObject(raw);
            if (node != null && node.has("bloomLevel") && !node.get("bloomLevel").isNull()) {
                String bl = node.get("bloomLevel").asText().trim().toUpperCase();
                if (bl.matches("K[1-6]")) return bl;
            }
        } catch (Exception e) {
            logger.warn("Ollama Bloom fallback failed: {}", e.getMessage());
        }
        return null;
    }

    private CoLlmResult matchCoWithOllama(Course course, List<SyllabusUnit> units, String questionText) {
        CoLlmResult res = new CoLlmResult();
        StringBuilder unitsText = new StringBuilder();
        Set<Integer> validUnits = new HashSet<>();
        for (SyllabusUnit u : units) {
            if (u.getUnitNumber() == null) continue;
            validUnits.add(u.getUnitNumber());
            unitsText.append("Unit ").append(u.getUnitNumber()).append(" - ")
                    .append(u.getUnitTitle() != null ? u.getUnitTitle() : "")
                    .append(": ")
                    .append(u.getContent() != null ? u.getContent().replaceAll("\\s+", " ").trim() : "")
                    .append("\n");
        }

        String prompt = "You are an Outcome-Based Education expert.\n" +
                "Match the ONE exam question below to the single best matching syllabus unit (1 to " + validUnits.size() + ").\n" +
                "Respond with ONLY valid JSON and nothing else: {\"unit\": 1, \"confidence\": 0.85}\n\n" +
                "COURSE: " + course.getCourseId() + " - " + course.getCourseName() + "\n" +
                "SYLLABUS UNITS:\n" + unitsText + "\n" +
                "QUESTION:\n" + questionText + "\n\n" +
                "JSON:";

        try {
            String raw = nemotronService.generateExamContent(prompt);
            if (raw == null || raw.isBlank() || raw.startsWith("Error generating") || raw.startsWith("Failed to generate")) {
                logger.warn("Ollama CO call error: {}", raw);
                return res;
            }
            JsonNode node = parseFirstJsonObject(raw);
            if (node == null) {
                logger.warn("Ollama CO response had no valid JSON object: {}", raw);
                return res;
            }
            if (node.has("unit") && !node.get("unit").isNull()) {
                int u = node.get("unit").asInt(-1);
                if (validUnits.contains(u)) {
                    res.unit = u;
                }
            }
            if (node.has("confidence") && !node.get("confidence").isNull()) {
                double c = node.get("confidence").asDouble(-1.0);
                if (c >= 0.0 && c <= 1.0) {
                    res.confidence = c;
                }
            }
        } catch (Exception e) {
            logger.warn("Ollama CO matching failed: {}", e.getMessage());
        }
        return res;
    }

    /**
     * Scores keyword overlap between the question tokens and each unit's title + content.
     * Title keyword matches are weighted 2x; content matches are weighted 1x.
     */
    public Integer findBestKeywordUnit(List<SyllabusUnit> units, String questionText) {
        Set<String> qTokens = tokenize(questionText);
        if (qTokens.isEmpty()) return null;

        Integer bestUnit = null;
        int bestScore = 0;

        for (SyllabusUnit u : units) {
            if (u.getUnitNumber() == null) continue;
            Set<String> titleTokens = tokenize(u.getUnitTitle());
            Set<String> contentTokens = tokenize(u.getContent());

            int score = 0;
            for (String tok : qTokens) {
                if (titleTokens.contains(tok)) score += 2;
                else if (contentTokens.contains(tok)) score += 1;
            }
            if (score > bestScore) {
                bestScore = score;
                bestUnit = u.getUnitNumber();
            }
        }
        return bestScore > 0 ? bestUnit : null;
    }

    private Set<String> tokenize(String text) {
        Set<String> tokens = new HashSet<>();
        if (text == null || text.isBlank()) return tokens;
        Matcher m = Pattern.compile("[a-zA-Z]{3,}").matcher(text.toLowerCase());
        while (m.find()) {
            String tok = m.group();
            if (!STOP_WORDS.contains(tok)) {
                tokens.add(tok);
            }
        }
        return tokens;
    }

    private JsonNode parseFirstJsonObject(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String cleaned = raw.trim()
                .replaceAll("(?s)```json\\s*(.*?)\\s*```", "$1")
                .replaceAll("(?s)```\\s*(.*?)\\s*```", "$1")
                .trim();
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start == -1 || end <= start) return null;
        try {
            return objectMapper.readTree(cleaned.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }

    private static class CoLlmResult {
        Integer unit;
        Double confidence;
    }
}
