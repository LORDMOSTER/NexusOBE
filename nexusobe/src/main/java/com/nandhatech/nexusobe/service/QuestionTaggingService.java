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
        public Integer suggestedUnit;   // Resolved syllabus unit number
        public String problemType;      // Detected EG topic type (ellipse, parabola, line, solid, etc.)
        public String tagStatus = "SUGGESTED";
        public Double bloomConfidence;
        public boolean flagged;
        public List<String> flagCodes = new ArrayList<>();
        public List<String> flagReasons = new ArrayList<>();
    }

    /**
     * Backward-compatible overload when question marks are unknown/not passed.
     */
    public TagOutcome tagQuestion(Course course, String questionText) {
        return tagQuestion(course, questionText, null);
    }

    /**
     * Tags a single question:
     * 1. Bloom level via verb rules from bloom-verbs.properties (multi-word first,
     *    case-insensitive, first 25 words of stem, first match wins). Calls Ollama ONLY if no verb matches.
     *    If nothing matches and marks <= 2, suggests K2 with confidence 0.5 and flags LOW_CONFIDENCE.
     *    Never leaves Bloom unassigned without a reason.
     * 2. CO via Ollama syllabus matching (JSON {"unit":1-5,"confidence":0-1}) cross-checked with
     *    keyword overlap score. Flags LOW_CONFIDENCE if they disagree or confidence < 0.7.
     *    If the course has no syllabus units, leaves CO null and flags NO_UNITS.
     */
    public TagOutcome tagQuestion(Course course, String questionText, Integer marks) {
        return tagQuestion(course, questionText, marks, null);
    }

    /**
     * Tags a single question. When egQuestionPosition is provided (EG 5x20 MAIN papers),
     * unit/CO defaults from the real course unit matching that position with confidence 0.60
     * and sets problemType + LOW_CONFIDENCE review flag.
     */
    public TagOutcome tagQuestion(Course course, String questionText, Integer marks, Integer egQuestionPosition) {
        TagOutcome out = new TagOutcome();
        out.problemType = detectProblemType(questionText);
        if (egQuestionPosition != null && egQuestionPosition > 0) {
            return tagEgQuestion(course, questionText, marks, egQuestionPosition, out);
        }
        if (questionText == null || questionText.isBlank()) {
            if (marks != null && marks <= 2) {
                out.bloomLevel = "K2";
                out.bloomConfidence = 0.5;
                out.bloomSource = "LOW_CONFIDENCE_FALLBACK";
            }
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("Empty question text; cannot determine tags reliably.");
            return out;
        }

        // 1. Bloom level by verb rules (first 25 words, multi-word first, first match wins)
        String ruleBloom = detectBloomByVerb(questionText);
        if (ruleBloom != null) {
            out.bloomLevel = ruleBloom;
            out.bloomConfidence = 1.0;
            out.bloomSource = "VERB_RULE";
        } else {
            String llmBloom = detectBloomWithOllama(questionText);
            if (llmBloom != null) {
                out.bloomLevel = llmBloom;
                out.bloomConfidence = 0.8;
                out.bloomSource = "OLLAMA";
            } else if (marks != null && marks <= 2) {
                out.bloomLevel = "K2";
                out.bloomConfidence = 0.5;
                out.bloomSource = "LOW_CONFIDENCE_FALLBACK";
                out.flagged = true;
                out.flagCodes.add("LOW_CONFIDENCE");
                out.flagReasons.add("No Bloom verb matched; suggested K2 (confidence 0.50) for <=2 mark item.");
            } else {
                out.bloomLevel = null;
                out.bloomConfidence = 0.0;
                out.bloomSource = "NONE";
                out.flagged = true;
                out.flagCodes.add("LOW_CONFIDENCE");
                out.flagReasons.add("Bloom unassigned: no verb rule matched first 25 words and Ollama returned no K-level.");
            }
        }

        // 2. CO by syllabus matching
        List<SyllabusUnit> units = (course != null && course.getSyllabusUnits() != null)
                ? new ArrayList<>(course.getSyllabusUnits())
                : Collections.emptyList();
        units.sort(Comparator.comparingInt(u -> u.getUnitNumber() != null ? u.getUnitNumber() : 0));

        if (units.isEmpty()) {
            out.co = null;
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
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
                out.flagCodes.add("LOW_CONFIDENCE");
                String confStr = llmCo.confidence != null ? String.format("%.2f", llmCo.confidence) : "n/a";
                out.flagReasons.add("CO disagreement: LLM=CO" + llmCo.unit + " (conf " + confStr + "), keywords=CO" + out.keywordUnit + ".");
            } else if (lowConf) {
                out.flagged = true;
                out.flagCodes.add("LOW_CONFIDENCE");
                String confStr = llmCo.confidence != null ? String.format("%.2f", llmCo.confidence) : "n/a";
                out.flagReasons.add("Low CO confidence (" + confStr + " < 0.70).");
            }
        } else if (out.keywordUnit != null) {
            out.co = "CO" + out.keywordUnit;
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("Ollama CO response missing/invalid; suggested CO" + out.keywordUnit + " from keyword overlap.");
        } else {
            out.co = null;
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("Could not determine CO (Ollama invalid and no keyword overlap).");
        }

        return out;
    }

    /**
     * Matches verbs from bloom-verbs.properties against the FIRST 25 words of the stem.
     * Multi-word verbs are checked before single-word verbs, case-insensitively; the FIRST match wins.
     */
    public String detectBloomByVerb(String questionText) {
        if (questionText == null || questionText.isBlank()) return null;
        String stemWindow = extractFirstStemWords(questionText, 25).toLowerCase(Locale.ROOT);
        if (stemWindow.isEmpty()) return null;

        // Flatten (verb, tier) sorted multi-word first, then longest length first
        List<Map.Entry<String, Integer>> entries = new ArrayList<>();
        for (Map.Entry<Integer, List<String>> entry : bloomVerbs.entrySet()) {
            int k = entry.getKey();
            for (String verb : entry.getValue()) {
                entries.add(Map.entry(verb.trim().toLowerCase(Locale.ROOT), k));
            }
        }
        entries.sort((a, b) -> {
            int wa = a.getKey().split("\\s+").length;
            int wb = b.getKey().split("\\s+").length;
            if (wa != wb) return Integer.compare(wb, wa);
            return Integer.compare(b.getKey().length(), a.getKey().length());
        });

        int bestStart = Integer.MAX_VALUE;
        int bestWordCount = -1;
        int bestLength = -1;
        int bestTier = 0;

        for (Map.Entry<String, Integer> entry : entries) {
            String verb = entry.getKey();
            if (verb.isEmpty()) continue;
            // Allow flexible whitespace inside multi-word phrases
            String[] parts = verb.split("\\s+");
            StringBuilder regex = new StringBuilder("\\b");
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) regex.append("\\s+");
                regex.append(Pattern.quote(parts[i]));
            }
            regex.append("\\b");
            Matcher m = Pattern.compile(regex.toString()).matcher(stemWindow);
            if (m.find()) {
                int pos = m.start();
                int wc = parts.length;
                int len = verb.length();
                if (pos < bestStart || (pos == bestStart && (wc > bestWordCount || (wc == bestWordCount && len > bestLength)))) {
                    bestStart = pos;
                    bestWordCount = wc;
                    bestLength = len;
                    bestTier = entry.getValue();
                }
            }
        }
        return bestTier > 0 ? ("K" + bestTier) : null;
    }

    private String extractFirstStemWords(String rawText, int maxWords) {
        if (rawText == null) return "";
        String stripped = rawText.trim()
                .replaceAll("^(?i)(?:Q\\.?\\s*)?\\d{1,2}\\s*(?:\\([ab]\\))?\\s*[.):-]?\\s*", "")
                .replaceAll("^\\(\\s*(?:[a-d]|i{1,3})\\s*\\)\\s*", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (stripped.isEmpty()) return "";
        String[] words = stripped.split("\\s+");
        if (words.length <= maxWords) return stripped;
        return String.join(" ", Arrays.copyOfRange(words, 0, maxWords));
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

    public static class BatchQuestionInput {
        public String questionNumber;
        public String text;
        public Integer marks;
        public String part;
        public Integer egPosition;

        public BatchQuestionInput() {}

        public BatchQuestionInput(String questionNumber, String text, Integer marks) {
            this.questionNumber = questionNumber;
            this.text = text;
            this.marks = marks;
        }

        public BatchQuestionInput(String questionNumber, String text, Integer marks, String part, Integer egPosition) {
            this.questionNumber = questionNumber;
            this.text = text;
            this.marks = marks;
            this.part = part;
            this.egPosition = egPosition;
        }
    }

    /**
     * Tags a whole paper in ONE batched Ollama request (JSON array in, JSON array out),
     * while evaluating Bloom verb rules & keyword CO deterministically in Java.
     * Falls back per-question to tagQuestion(...) -> keyword/default if the batched JSON response
     * is missing or cannot be parsed.
     */
    public List<TagOutcome> tagQuestionsBatch(Course course, List<BatchQuestionInput> items) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        List<TagOutcome> results = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            results.add(null);
        }

        List<SyllabusUnit> units = (course != null && course.getSyllabusUnits() != null)
                ? new ArrayList<>(course.getSyllabusUnits())
                : Collections.emptyList();
        units.sort(Comparator.comparingInt(u -> u.getUnitNumber() != null ? u.getUnitNumber() : 0));

        // 1. Pre-compute deterministic verb-rule Bloom & keyword overlap CO for all questions
        String[] ruleBlooms = new String[items.size()];
        Integer[] keywordUnits = new Integer[items.size()];
        String[] problemTypes = new String[items.size()];
        List<Map<String, Object>> llmPayloadList = new ArrayList<>();

        for (int i = 0; i < items.size(); i++) {
            BatchQuestionInput item = items.get(i);
            problemTypes[i] = detectProblemType(item.text);
            if ("MAIN".equalsIgnoreCase(item.part) && item.egPosition != null && item.egPosition > 0) {
                results.set(i, tagQuestion(course, item.text, item.marks, item.egPosition));
                continue;
            }
            String text = item.text != null ? item.text.trim() : "";
            ruleBlooms[i] = detectBloomByVerb(text);
            keywordUnits[i] = units.isEmpty() ? null : findBestKeywordUnit(units, text);
            if (!text.isEmpty()) {
                String compact = text.replaceAll("\\s+", " ").trim();
                if (compact.length() > 280) compact = compact.substring(0, 280) + "...";
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("idx", i);
                entry.put("text", compact);
                if (ruleBlooms[i] == null) {
                    entry.put("needBloom", true);
                }
                llmPayloadList.add(entry);
            }
        }

        // 2. ONE batched Ollama request for the entire paper (only if units exist or Bloom needs inference)
        Map<Integer, JsonNode> batchParsedByIdx = new HashMap<>();
        boolean batchOk = false;
        boolean batchTransportFailed = false;
        if (!llmPayloadList.isEmpty() && (!units.isEmpty() || Arrays.stream(ruleBlooms).anyMatch(Objects::isNull))) {
            try {
                StringBuilder unitsText = new StringBuilder();
                if (units.isEmpty()) {
                    unitsText.append("(No syllabus units configured)\n");
                } else {
                    for (SyllabusUnit u : units) {
                        if (u.getUnitNumber() == null) continue;
                        String content = u.getContent() != null ? u.getContent().replaceAll("\\s+", " ").trim() : "";
                        if (content.length() > 220) content = content.substring(0, 220) + "...";
                        unitsText.append("Unit ").append(u.getUnitNumber()).append(" - ")
                                .append(u.getUnitTitle() != null ? u.getUnitTitle() : "")
                                .append(": ").append(content).append("\n");
                    }
                }
                String qArrayJson = objectMapper.writeValueAsString(llmPayloadList);
                String prompt = "You are an Outcome-Based Education expert.\n" +
                        "Classify each question below against the syllabus units (1.." + Math.max(1, units.size()) + ") " +
                        "and Bloom level (K1..K6 when needBloom is true).\n" +
                        "Respond ONLY with a valid JSON array matching EVERY idx in input:\n" +
                        "[{\"idx\":0,\"unit\":1,\"confidence\":0.85,\"bloomLevel\":\"K2\"}]\n\n" +
                        "COURSE: " + (course != null ? course.getCourseId() + " - " + course.getCourseName() : "") + "\n" +
                        "SYLLABUS UNITS:\n" + unitsText + "\n" +
                        "QUESTIONS JSON:\n" + qArrayJson + "\n\nJSON ARRAY:";

                String raw = nemotronService.generateExamContent(prompt);
                if (raw == null || raw.isBlank() || raw.startsWith("Error generating") || raw.startsWith("Failed to generate")) {
                    batchTransportFailed = true;
                    logger.warn("Batched Ollama tagging transport/timeout error ({}); skipping slow per-question LLM loop and using deterministic keyword/verb fallback.", raw);
                } else {
                    JsonNode arrNode = parseBatchArrayNode(raw);
                    if (arrNode != null && arrNode.isArray()) {
                        for (JsonNode el : arrNode) {
                            Integer parsedIdx = parseIdxField(el);
                            if (parsedIdx != null) {
                                batchParsedByIdx.put(parsedIdx, el);
                            }
                        }
                        batchOk = !batchParsedByIdx.isEmpty();
                    }
                }
            } catch (Exception e) {
                batchTransportFailed = true;
                logger.warn("Batched Ollama tagging failed ({}); using deterministic keyword/verb fallback.", e.getMessage());
            }
        }

        // 3. Build outcomes from batch JSON, falling back per question if missing/unparsed
        Set<Integer> validUnits = new HashSet<>();
        for (SyllabusUnit u : units) {
            if (u.getUnitNumber() != null) validUnits.add(u.getUnitNumber());
        }

        int consecutivePerQuestionFails = 0;
        for (int i = 0; i < items.size(); i++) {
            if (results.get(i) != null) continue;
            BatchQuestionInput item = items.get(i);
            JsonNode batchNode = batchOk ? batchParsedByIdx.get(i) : null;

            if (item.text == null || item.text.isBlank()) {
                TagOutcome fb = tagQuestionsDeterministicFallback(item, ruleBlooms[i], keywordUnits[i], units);
                fb.problemType = problemTypes[i];
                fb.suggestedUnit = keywordUnits[i];
                results.set(i, fb);
                continue;
            }
            if (batchOk && batchNode != null) {
                TagOutcome out = new TagOutcome();
                out.problemType = problemTypes[i];
                // Bloom: verb rule always wins; otherwise read batch bloom or fall back safely
                if (ruleBlooms[i] != null) {
                    out.bloomLevel = ruleBlooms[i];
                    out.bloomConfidence = 1.0;
                    out.bloomSource = "VERB_RULE";
                } else {
                    String batchBl = (batchNode.has("bloomLevel") && !batchNode.get("bloomLevel").isNull())
                            ? batchNode.get("bloomLevel").asText("").trim().toUpperCase()
                            : "";
                    if (batchBl.matches("K[1-6]")) {
                        out.bloomLevel = batchBl;
                        out.bloomConfidence = 0.8;
                        out.bloomSource = "OLLAMA_BATCH";
                    } else if (item.marks != null && item.marks <= 2) {
                        out.bloomLevel = "K2";
                        out.bloomConfidence = 0.5;
                        out.bloomSource = "LOW_CONFIDENCE_FALLBACK";
                        out.flagged = true;
                        out.flagCodes.add("LOW_CONFIDENCE");
                        out.flagReasons.add("No Bloom verb matched; suggested K2 (confidence 0.50) for <=2 mark item.");
                    } else {
                        out.bloomLevel = null;
                        out.bloomConfidence = 0.0;
                        out.bloomSource = "NONE";
                        out.flagged = true;
                        out.flagCodes.add("LOW_CONFIDENCE");
                        out.flagReasons.add("Bloom unassigned: no verb rule matched first 25 words.");
                    }
                }

                // CO: from batch JSON cross-checked with keyword overlap
                out.keywordUnit = keywordUnits[i];
                if (units.isEmpty()) {
                    out.co = null;
                    out.flagged = true;
                    out.flagCodes.add("LOW_CONFIDENCE");
                    out.flagReasons.add("Course has no syllabus units configured.");
                } else {
                    Integer llmUnit = (batchNode.has("unit") && !batchNode.get("unit").isNull()) ? batchNode.get("unit").asInt(-1) : null;
                    Double conf = (batchNode.has("confidence") && !batchNode.get("confidence").isNull()) ? batchNode.get("confidence").asDouble(-1.0) : null;
                    if (llmUnit != null && validUnits.contains(llmUnit)) {
                        out.llmUnit = llmUnit;
                        out.suggestedUnit = llmUnit;
                        out.coConfidence = (conf != null && conf >= 0.0 && conf <= 1.0) ? conf : null;
                        out.co = "CO" + llmUnit;
                        boolean lowConf = (out.coConfidence == null || out.coConfidence < MIN_CONFIDENCE);
                        boolean disagree = (out.keywordUnit != null && !out.keywordUnit.equals(llmUnit));
                        if (disagree) {
                            out.flagged = true;
                            out.flagCodes.add("LOW_CONFIDENCE");
                            out.flagReasons.add("CO disagreement: LLM=CO" + llmUnit + ", keywords=CO" + out.keywordUnit + ".");
                        } else if (lowConf) {
                            out.flagged = true;
                            out.flagCodes.add("LOW_CONFIDENCE");
                            out.flagReasons.add("Low CO confidence (< 0.70).");
                        }
                    } else if (out.keywordUnit != null) {
                        out.suggestedUnit = out.keywordUnit;
                        out.co = "CO" + out.keywordUnit;
                        out.flagged = true;
                        out.flagCodes.add("LOW_CONFIDENCE");
                        out.flagReasons.add("Suggested CO" + out.keywordUnit + " from keyword overlap.");
                    } else {
                        out.co = null;
                        out.flagged = true;
                        out.flagCodes.add("LOW_CONFIDENCE");
                        out.flagReasons.add("Could not determine CO.");
                    }
                }
                results.set(i, out);
            } else if (batchTransportFailed || consecutivePerQuestionFails >= 2) {
                TagOutcome fb = tagQuestionsDeterministicFallback(item, ruleBlooms[i], keywordUnits[i], units);
                fb.problemType = problemTypes[i];
                fb.suggestedUnit = keywordUnits[i];
                results.set(i, fb);
            } else {
                // Fallback per-question Ollama -> keyword/verb fallback
                TagOutcome single = tagQuestion(course, item.text, item.marks, item.egPosition);
                if (single.llmUnit == null && !units.isEmpty()) {
                    consecutivePerQuestionFails++;
                } else {
                    consecutivePerQuestionFails = 0;
                }
                if (single.suggestedUnit == null && single.llmUnit != null) {
                    single.suggestedUnit = single.llmUnit;
                } else if (single.suggestedUnit == null && single.keywordUnit != null) {
                    single.suggestedUnit = single.keywordUnit;
                }
                results.set(i, single);
            }
        }
        return results;
    }

    /**
     * Engineering Graphics deterministic tagging:
     * - Bloom via verb rules (draw/construct/sketch/project/develop/trace = K3; name/identify/state = K1)
     * - Unit & CO defaulted from question position mapped against actual course syllabus units (never hardcoded)
     * - Confidence 0.60 and flagged for confirmation + problemType inferred from keywords
     */
    private TagOutcome tagEgQuestion(Course course,
                                     String questionText,
                                     Integer marks,
                                     int egPosition,
                                     TagOutcome out) {
        String ruleBloom = detectBloomByVerb(questionText);
        if (ruleBloom != null) {
            out.bloomLevel = ruleBloom;
            out.bloomConfidence = 1.0;
            out.bloomSource = "VERB_RULE";
        } else {
            out.bloomLevel = null;
            out.bloomConfidence = 0.0;
            out.bloomSource = "NONE";
            out.flagReasons.add("Bloom unassigned: no EG verb rule matched.");
        }

        List<SyllabusUnit> units = (course != null && course.getSyllabusUnits() != null)
                ? new ArrayList<>(course.getSyllabusUnits())
                : Collections.emptyList();
        units.sort(Comparator.comparingInt(u -> u.getUnitNumber() != null ? u.getUnitNumber() : Integer.MAX_VALUE));

        SyllabusUnit matchedUnit = null;
        for (SyllabusUnit u : units) {
            if (u.getUnitNumber() != null && u.getUnitNumber() == egPosition) {
                matchedUnit = u;
                break;
            }
        }
        if (matchedUnit == null && egPosition >= 1 && egPosition <= units.size()) {
            matchedUnit = units.get(egPosition - 1);
        }

        if (matchedUnit != null && matchedUnit.getUnitNumber() != null) {
            out.suggestedUnit = matchedUnit.getUnitNumber();
            out.co = "CO" + matchedUnit.getUnitNumber();
            out.coConfidence = 0.6;
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("EG position default: Unit " + matchedUnit.getUnitNumber() + " (" + out.co + "), confidence 0.60 — confirm tags.");
        } else {
            out.co = null;
            out.coConfidence = 0.6;
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("Course has no syllabus unit configured for EG question position " + egPosition + ".");
        }
        return out;
    }

    /**
     * Infers EG problemType keyword for repeat-avoidance across past and generated papers.
     */
    public String detectProblemType(String text) {
        if (text == null || text.isBlank()) return null;
        String lower = text.toLowerCase(Locale.ROOT);
        if (Pattern.compile("\\b(?:isometric)\\b").matcher(lower).find()) return "isometric";
        if (Pattern.compile("\\b(?:perspective)\\b").matcher(lower).find()) return "perspective";
        if (Pattern.compile("\\b(?:orthographic)\\b").matcher(lower).find()) return "orthographic";
        if (Pattern.compile("\\b(?:ellipse|ellipses|elliptical)\\b").matcher(lower).find()) return "ellipse";
        if (Pattern.compile("\\b(?:parabola|parabolas|parabolic)\\b").matcher(lower).find()) return "parabola";
        if (Pattern.compile("\\b(?:hyperbola|hyperbolas|hyperbolic)\\b").matcher(lower).find()) return "hyperbola";
        if (Pattern.compile("\\b(?:cycloid|cycloids|epicycloid|hypocycloid)\\b").matcher(lower).find()) return "cycloid";
        if (Pattern.compile("\\b(?:involute|involutes)\\b").matcher(lower).find()) return "involute";
        if (Pattern.compile("\\b(?:development|developments)\\b").matcher(lower).find()) return "development";
        if (Pattern.compile("\\b(?:section|sections|sectional)\\b").matcher(lower).find()) return "section";
        if (Pattern.compile("\\b(?:solid|solids|prism|pyramid|cylinder|cone|tetrahedron)\\b").matcher(lower).find()) return "solid";
        if (Pattern.compile("\\b(?:plane|planes|lamina)\\b").matcher(lower).find()) return "plane";
        if (Pattern.compile("\\b(?:line|lines)\\b").matcher(lower).find()) return "line";
        if (Pattern.compile("\\b(?:point|points)\\b").matcher(lower).find()) return "point";
        return null;
    }

    private TagOutcome tagQuestionsDeterministicFallback(BatchQuestionInput item,
                                                           String ruleBloom,
                                                           Integer keywordUnit,
                                                           List<SyllabusUnit> units) {
        TagOutcome out = new TagOutcome();
        if (ruleBloom != null) {
            out.bloomLevel = ruleBloom;
            out.bloomConfidence = 1.0;
            out.bloomSource = "VERB_RULE";
        } else if (item.marks != null && item.marks <= 2) {
            out.bloomLevel = "K2";
            out.bloomConfidence = 0.5;
            out.bloomSource = "LOW_CONFIDENCE_FALLBACK";
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("No Bloom verb matched; suggested K2 (confidence 0.50) for <=2 mark item.");
        } else {
            out.bloomLevel = null;
            out.bloomConfidence = 0.0;
            out.bloomSource = "NONE";
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("Bloom unassigned: no verb rule matched first 25 words.");
        }
        out.keywordUnit = keywordUnit;
        if (units.isEmpty()) {
            out.co = null;
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("Course has no syllabus units configured.");
        } else if (keywordUnit != null) {
            out.co = "CO" + keywordUnit;
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("Suggested CO" + keywordUnit + " from keyword overlap.");
        } else {
            out.co = null;
            out.flagged = true;
            out.flagCodes.add("LOW_CONFIDENCE");
            out.flagReasons.add("Could not determine CO from keywords.");
        }
        return out;
    }

    private JsonNode parseBatchArrayNode(String raw) {
        JsonNode arr = parseFirstJsonArray(raw);
        if (arr != null && arr.isArray()) return arr;
        JsonNode obj = parseFirstJsonObject(raw);
        if (obj != null && obj.isObject()) {
            for (String key : List.of("items", "questions", "results", "data")) {
                if (obj.has(key) && obj.get(key).isArray()) {
                    return obj.get(key);
                }
            }
        }
        return null;
    }

    private Integer parseIdxField(JsonNode el) {
        if (el == null || !el.has("idx") || el.get("idx").isNull()) return null;
        JsonNode node = el.get("idx");
        if (node.isInt()) return node.asInt();
        try {
            return Integer.parseInt(node.asText().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private JsonNode parseFirstJsonArray(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String cleaned = raw.trim()
                .replaceAll("(?s)```json\\s*(.*?)\\s*```", "$1")
                .replaceAll("(?s)```\\s*(.*?)\\s*```", "$1")
                .trim();
        int start = cleaned.indexOf('[');
        int end = cleaned.lastIndexOf(']');
        if (start == -1 || end <= start) return null;
        try {
            return objectMapper.readTree(cleaned.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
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
