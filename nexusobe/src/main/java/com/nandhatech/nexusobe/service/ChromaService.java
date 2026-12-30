package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalExam.ArchiveStatus;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ChromaService {

    private static final Logger logger = LoggerFactory.getLogger(ChromaService.class);

    @Value("${chroma.api.url:http://localhost:8000}")
    private String chromaUrl;

    private final RestTemplate restTemplate = new RestTemplate();

    private static final String DEFAULT_COLLECTION = "nexus_historical_questions";

    private static final Set<String> STOP_AND_VERB_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has",
            "had", "what", "which", "when", "where", "who", "how", "why", "into", "about", "given",
            "following", "using", "used", "use", "any", "all", "its", "their", "between", "below",
            "above", "suitable", "example", "examples", "brief", "briefly", "detail", "details",
            "few", "some", "various", "different", "types", "kind", "kinds", "main", "role", "need",
            "define", "list", "state", "name", "explain", "describe", "differentiate", "summarize",
            "find", "calculate", "determine", "draw", "construct", "demonstrate", "apply", "analyze",
            "examine", "categorize", "compare", "evaluate", "appraise", "justify", "design", "formulate",
            "propose", "give", "mention", "outline", "write", "illustrate", "discuss",
            "supported", "support", "note", "short", "respectively"
    );

    private static final Map<String, String> SYNONYM_MAP = Map.ofEntries(
            Map.entry("strategy", "method"),
            Map.entry("strategies", "method"),
            Map.entry("approach", "method"),
            Map.entry("approaches", "method"),
            Map.entry("technique", "method"),
            Map.entry("techniques", "method"),
            Map.entry("methods", "method"),
            Map.entry("advantage", "benefit"),
            Map.entry("advantages", "benefit"),
            Map.entry("merits", "benefit"),
            Map.entry("merit", "benefit"),
            Map.entry("benefits", "benefit"),
            Map.entry("disadvantage", "drawback"),
            Map.entry("disadvantages", "drawback"),
            Map.entry("demerits", "drawback"),
            Map.entry("limitations", "drawback"),
            Map.entry("limitation", "drawback"),
            Map.entry("functions", "function"),
            Map.entry("functionalities", "function"),
            Map.entry("operations", "operation"),
            Map.entry("properties", "property"),
            Map.entry("characteristics", "property"),
            Map.entry("features", "property"),
            Map.entry("distinction", "difference"),
            Map.entry("differences", "difference"),
            Map.entry("algorithms", "algorithm")
    );

    public static class ChromaMatch {
        public String docId;
        public String text;
        public double similarity;
        public Map<String, Object> metadata = new HashMap<>();

        public ChromaMatch() {}

        public ChromaMatch(String docId, String text, double similarity, Map<String, Object> metadata) {
            this.docId = docId;
            this.text = text;
            this.similarity = similarity;
            if (metadata != null) this.metadata = metadata;
        }
    }

    public static class ScoredQueryResult {
        public List<ChromaMatch> matches = new ArrayList<>();
        public boolean usedFallback;
    }

    /**
     * Pushes parsed historical questions and metadata into ChromaDB collection.
     */
    public void upsertQuestions(String courseId, Integer examYear, List<HistoricalQuestion> questions) {
        if (questions == null || questions.isEmpty()) {
            return;
        }

        try {
            String collectionId = getOrCreateCollection(DEFAULT_COLLECTION);
            if (collectionId == null) {
                logger.warn("Could not retrieve collection ID from ChromaDB. Vector ingestion skipped.");
                return;
            }

            List<String> ids = new ArrayList<>();
            List<String> documents = new ArrayList<>();
            List<Map<String, Object>> metadatas = new ArrayList<>();

            for (HistoricalQuestion q : questions) {
                if (q.getText() == null || q.getText().trim().isEmpty()) continue;
                String docId = "hq_" + (q.getId() != null ? q.getId() : UUID.randomUUID().toString());
                ids.add(docId);
                documents.add(q.getText());

                Map<String, Object> meta = new HashMap<>();
                meta.put("courseId", courseId != null ? courseId : "UNKNOWN");
                meta.put("examYear", examYear != null ? examYear : 0);
                meta.put("part", q.getPart() != null ? q.getPart() : "A");
                meta.put("co", q.getCo() != null ? q.getCo() : "");
                meta.put("bloomLevel", q.getBloomLevel() != null ? q.getBloomLevel() : "");
                meta.put("marks", q.getMarks() != null ? q.getMarks() : 0);
                meta.put("tagStatus", q.getTagStatus() != null ? q.getTagStatus() : "SUGGESTED");
                meta.put("source", q.getSource() != null ? q.getSource().name() : "UPLOADED");
                meta.put("archiveStatus", q.getArchiveStatus() != null ? q.getArchiveStatus().name() : "ACTIVE");
                long visEpoch = 0L;
                if (q.getVisibleFrom() != null) {
                    visEpoch = q.getVisibleFrom().toEpochSecond();
                } else if (q.getHistoricalExam() != null && q.getHistoricalExam().getVisibleFrom() != null) {
                    visEpoch = q.getHistoricalExam().getVisibleFrom().toEpochSecond();
                }
                meta.put("visible_from_epoch", visEpoch);
                if (q.getHistoricalExam() != null && q.getHistoricalExam().getPaperCode() != null) {
                    meta.put("paperCode", q.getHistoricalExam().getPaperCode());
                }
                if (q.getQuestionNumber() != null) {
                    meta.put("questionNumber", q.getQuestionNumber());
                }
                if (q.getSourceExamId() != null) {
                    meta.put("sourceExamId", q.getSourceExamId());
                }
                if (q.getId() != null) {
                    meta.put("questionId", q.getId());
                }
                metadatas.add(meta);
            }

            if (ids.isEmpty()) return;

            Map<String, Object> addBody = new HashMap<>();
            addBody.put("ids", ids);
            addBody.put("documents", documents);
            addBody.put("metadatas", metadatas);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(addBody, headers);

            String addUrl = chromaUrl + "/api/v1/collections/" + collectionId + "/upsert";
            restTemplate.postForEntity(addUrl, entity, String.class);
            logger.info("Successfully pushed {} vectorized questions to ChromaDB collection '{}'", ids.size(), DEFAULT_COLLECTION);

        } catch (Exception e) {
            logger.warn("ChromaDB vector ingestion unavailable (is ChromaDB running on {}?): {}", chromaUrl, e.getMessage());
        }
    }

    /**
     * Queries top-k similar historical questions for human-facing archive/style search
     * (enforces visibleFrom <= now AND archiveStatus = ACTIVE).
     */
    public List<String> querySimilarHistoricalQuestions(String courseId, String topic, int topK) {
        return querySimilarHistoricalQuestions(courseId, topic, topK, Collections.emptyList());
    }

    public List<String> querySimilarHistoricalQuestions(String courseId,
                                                        String topic,
                                                        int topK,
                                                        List<HistoricalQuestion> humanFallbackArchive) {
        ScoredQueryResult scored = querySimilarScored(
                courseId, topic, null, topK, humanFallbackArchive, true, Instant.now().getEpochSecond());
        List<String> out = new ArrayList<>();
        for (ChromaMatch m : scored.matches) {
            if (m.text != null && !m.text.isBlank()) {
                out.add(m.text);
            }
        }
        return out;
    }

    /**
     * Backward-compatible overload enforcing human visibility by default unless called with enforceHumanVisibility=false.
     */
    public List<ChromaMatch> querySimilarWithScores(String courseId,
                                                    String queryText,
                                                    Map<String, Object> whereFilters,
                                                    int topK,
                                                    List<HistoricalQuestion> fallbackArchive) {
        return querySimilarScored(
                courseId, queryText, whereFilters, topK, fallbackArchive, true, Instant.now().getEpochSecond()
        ).matches;
    }

    /**
     * Queries ChromaDB with similarity scores (cosine 0..1), falling back gracefully to
     * calibrated Java semantic similarity over fallbackArchive if ChromaDB is unavailable.
     * Applies archiveStatus=ACTIVE and (when enforceHumanVisibility=true) visible_from_epoch <= nowEpoch
     * in BOTH the Chroma `where` filter and in Java after retrieval as a safety net.
     */
    @SuppressWarnings("unchecked")
    public ScoredQueryResult querySimilarScored(String courseId,
                                                String queryText,
                                                Map<String, Object> whereFilters,
                                                int topK,
                                                List<HistoricalQuestion> fallbackArchive,
                                                boolean enforceHumanVisibility,
                                                long nowEpoch) {
        ScoredQueryResult scored = new ScoredQueryResult();
        if (queryText == null || queryText.isBlank() || topK <= 0) {
            return scored;
        }

        try {
            String collectionId = getOrCreateCollection(DEFAULT_COLLECTION);
            if (collectionId != null) {
                Map<String, Object> queryBody = new HashMap<>();
                queryBody.put("query_texts", List.of(queryText));
                queryBody.put("n_results", enforceHumanVisibility ? Math.max(topK * 3, topK) : topK);
                queryBody.put("include", List.of("documents", "metadatas", "distances"));

                Map<String, Object> where = buildWhereClause(courseId, whereFilters, enforceHumanVisibility, nowEpoch);
                if (!where.isEmpty()) {
                    queryBody.put("where", where);
                }

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                HttpEntity<Map<String, Object>> entity = new HttpEntity<>(queryBody, headers);

                String queryUrl = chromaUrl + "/api/v1/collections/" + collectionId + "/query";
                ResponseEntity<Map> response = restTemplate.postForEntity(queryUrl, entity, Map.class);
                if (response.getBody() != null && response.getBody().containsKey("documents")) {
                    List<List<String>> docsList = (List<List<String>>) response.getBody().get("documents");
                    List<List<String>> idsList = (List<List<String>>) response.getBody().get("ids");
                    List<List<Number>> distList = (List<List<Number>>) response.getBody().get("distances");
                    List<List<Map<String, Object>>> metaList = (List<List<Map<String, Object>>>) response.getBody().get("metadatas");

                    if (docsList != null && !docsList.isEmpty()) {
                        List<String> docs = docsList.get(0);
                        List<String> ids = (idsList != null && !idsList.isEmpty()) ? idsList.get(0) : Collections.emptyList();
                        List<Number> dists = (distList != null && !distList.isEmpty()) ? distList.get(0) : Collections.emptyList();
                        List<Map<String, Object>> metas = (metaList != null && !metaList.isEmpty()) ? metaList.get(0) : Collections.emptyList();

                        for (int i = 0; i < docs.size(); i++) {
                            String doc = docs.get(i);
                            String id = i < ids.size() ? ids.get(i) : ("chroma_" + i);
                            Map<String, Object> meta = i < metas.size() ? metas.get(i) : Collections.emptyMap();
                            if (!passesJavaVisibilitySafetyNet(meta, enforceHumanVisibility, nowEpoch)) {
                                continue;
                            }
                            double sim;
                            if (i < dists.size() && dists.get(i) != null) {
                                double d = dists.get(i).doubleValue();
                                // Convert Chroma cosine/L2 distance to bounded [0..1] similarity
                                sim = d <= 1.0 ? Math.max(0.0, 1.0 - d) : Math.max(0.0, 1.0 - (d / 2.0));
                            } else {
                                sim = computeTextSimilarity(queryText, doc);
                            }
                            scored.matches.add(new ChromaMatch(id, doc, sim, meta));
                        }
                        if (scored.matches.size() > topK) {
                            scored.matches = new ArrayList<>(scored.matches.subList(0, topK));
                        }
                        if (!scored.matches.isEmpty()) {
                            scored.usedFallback = false;
                            return scored;
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.debug("ChromaDB scored query unavailable ({}), using calibrated Java similarity fallback.", e.getMessage());
        }

        // Fallback across stored PostgreSQL historical questions when ChromaDB is offline
        scored.usedFallback = true;
        if (fallbackArchive != null && !fallbackArchive.isEmpty()) {
            for (HistoricalQuestion q : fallbackArchive) {
                if (q.getText() == null || q.getText().isBlank()) continue;
                if (!matchesFilters(q, courseId, whereFilters, enforceHumanVisibility, nowEpoch)) continue;
                double sim = computeTextSimilarity(queryText, q.getText());
                Map<String, Object> meta = new HashMap<>();
                meta.put("questionId", q.getId());
                meta.put("part", q.getPart());
                meta.put("marks", q.getMarks());
                meta.put("co", q.getCo());
                meta.put("bloomLevel", q.getBloomLevel());
                meta.put("tagStatus", q.getTagStatus());
                meta.put("source", q.getSource() != null ? q.getSource().name() : "UPLOADED");
                meta.put("archiveStatus", q.getArchiveStatus() != null ? q.getArchiveStatus().name() : "ACTIVE");
                meta.put("questionNumber", q.getQuestionNumber());
                if (q.getHistoricalExam() != null) {
                    meta.put("examYear", q.getHistoricalExam().getExamYear());
                    meta.put("paperCode", q.getHistoricalExam().getPaperCode());
                    meta.put("sourceExamId", q.getHistoricalExam().getSourceExamId());
                    meta.put("visible_from_epoch", q.getHistoricalExam().getVisibleFrom() != null
                            ? q.getHistoricalExam().getVisibleFrom().toEpochSecond() : 0L);
                }
                scored.matches.add(new ChromaMatch("hq_" + q.getId(), q.getText(), sim, meta));
            }
            scored.matches.sort((a, b) -> Double.compare(b.similarity, a.similarity));
            if (scored.matches.size() > topK) {
                scored.matches = new ArrayList<>(scored.matches.subList(0, topK));
            }
        }
        return scored;
    }

    private Map<String, Object> buildWhereClause(String courseId,
                                                 Map<String, Object> extra,
                                                 boolean enforceHumanVisibility,
                                                 long nowEpoch) {
        List<Map<String, Object>> clauses = new ArrayList<>();
        if (courseId != null && !courseId.isBlank()) {
            clauses.add(Map.of("courseId", courseId));
        }
        clauses.add(Map.of("archiveStatus", "ACTIVE"));
        if (enforceHumanVisibility) {
            clauses.add(Map.of("visible_from_epoch", Map.of("$lte", nowEpoch)));
        }
        if (extra != null) {
            for (Map.Entry<String, Object> e : extra.entrySet()) {
                if (e.getValue() != null) {
                    clauses.add(Map.of(e.getKey(), e.getValue()));
                }
            }
        }
        if (clauses.isEmpty()) return Collections.emptyMap();
        if (clauses.size() == 1) return clauses.get(0);
        return Map.of("$and", clauses);
    }

    public boolean passesJavaVisibilitySafetyNet(Map<String, Object> meta,
                                                 boolean enforceHumanVisibility,
                                                 long nowEpoch) {
        if (meta == null) return !enforceHumanVisibility;
        Object st = meta.get("archiveStatus");
        if (st != null && "WITHDRAWN".equalsIgnoreCase(String.valueOf(st))) {
            return false;
        }
        if (enforceHumanVisibility) {
            Object visObj = meta.get("visible_from_epoch");
            if (visObj instanceof Number num) {
                if (num.longValue() > nowEpoch) return false;
            } else if (visObj != null) {
                try {
                    if (Long.parseLong(String.valueOf(visObj)) > nowEpoch) return false;
                } catch (NumberFormatException ignored) {}
            }
        }
        return true;
    }

    private boolean matchesFilters(HistoricalQuestion q,
                                   String courseId,
                                   Map<String, Object> filters,
                                   boolean enforceHumanVisibility,
                                   long nowEpoch) {
        if (q.getArchiveStatus() == ArchiveStatus.WITHDRAWN) return false;
        HistoricalExam ex = q.getHistoricalExam();
        if (ex != null && ex.getArchiveStatus() == ArchiveStatus.WITHDRAWN) return false;
        if (enforceHumanVisibility) {
            long qVis = q.getVisibleFrom() != null
                    ? q.getVisibleFrom().toEpochSecond()
                    : (ex != null && ex.getVisibleFrom() != null ? ex.getVisibleFrom().toEpochSecond() : 0L);
            if (qVis > nowEpoch) return false;
        }
        if (courseId != null && !courseId.isBlank() && ex != null && ex.getCourse() != null) {
            if (!courseId.equalsIgnoreCase(ex.getCourse().getCourseId())) return false;
        }
        if (filters == null || filters.isEmpty()) return true;
        if (filters.containsKey("part") && filters.get("part") != null) {
            String p = String.valueOf(filters.get("part"));
            if (q.getPart() == null || !q.getPart().equalsIgnoreCase(p)) return false;
        }
        if (filters.containsKey("marks") && filters.get("marks") instanceof Number m) {
            if (q.getMarks() == null || q.getMarks().intValue() != m.intValue()) return false;
        }
        if (filters.containsKey("tagStatus") && filters.get("tagStatus") != null) {
            String ts = String.valueOf(filters.get("tagStatus"));
            if (!ts.equalsIgnoreCase(q.getTagStatus())) return false;
        }
        return true;
    }

    /**
     * Calibrated Java semantic similarity (0.0 .. 1.0):
     * strips leading question numbers/action verbs, normalizes synonyms & stems,
     * and blends concept-token cosine (0.70) + character 3-gram cosine (0.30).
     */
    public static double computeTextSimilarity(String textA, String textB) {
        if (textA == null || textB == null || textA.isBlank() || textB.isBlank()) {
            return 0.0;
        }
        String normA = stripBoilerplate(textA);
        String normB = stripBoilerplate(textB);
        if (normA.isEmpty() || normB.isEmpty()) {
            return 0.0;
        }
        if (normA.equals(normB)) {
            return 1.0;
        }

        Map<String, Double> vecA = buildConceptVector(normA);
        Map<String, Double> vecB = buildConceptVector(normB);
        double conceptCos = cosine(vecA, vecB);

        Map<String, Double> charA = buildCharNgramVector(String.join(" ", vecA.keySet()), 3);
        Map<String, Double> charB = buildCharNgramVector(String.join(" ", vecB.keySet()), 3);
        double charCos = cosine(charA, charB);

        return Math.min(1.0, Math.max(0.0, 0.70 * conceptCos + 0.30 * charCos));
    }

    private static String stripBoilerplate(String s) {
        String clean = s.toLowerCase(Locale.ROOT)
                .replaceAll("\\$[^$]*\\$", " math ")
                .replaceAll("(?m)^\\s*(?:\\d{1,2}\\s*[.,)]\\s*)?(?:\\([a-zivx]+\\)\\s*)*", "")
                .replaceAll("[^a-z0-9+\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return clean;
    }

    private static Map<String, Double> buildConceptVector(String clean) {
        Map<String, Double> freq = new HashMap<>();
        Matcher m = Pattern.compile("[a-z0-9+]{2,}").matcher(clean);
        while (m.find()) {
            String raw = m.group();
            if (STOP_AND_VERB_WORDS.contains(raw)) continue;
            String mapped = SYNONYM_MAP.getOrDefault(raw, stem(raw));
            if (STOP_AND_VERB_WORDS.contains(mapped) || mapped.length() < 2) continue;
            freq.merge(mapped, 1.0, Double::sum);
        }
        return freq;
    }

    private static String stem(String w) {
        if (w.length() <= 4) return w;
        if (w.endsWith("ies") && w.length() > 5) return w.substring(0, w.length() - 3) + "y";
        if (w.endsWith("ing") && w.length() > 6) return w.substring(0, w.length() - 3);
        if (w.endsWith("ed") && w.length() > 5) return w.substring(0, w.length() - 2);
        if (w.endsWith("es") && w.length() > 5) return w.substring(0, w.length() - 2);
        if (w.endsWith("s") && !w.endsWith("ss") && w.length() > 4) return w.substring(0, w.length() - 1);
        return w;
    }

    private static Map<String, Double> buildCharNgramVector(String text, int n) {
        Map<String, Double> vec = new HashMap<>();
        String s = text.replaceAll("\\s+", " ").trim();
        if (s.length() < n) {
            if (!s.isEmpty()) vec.put(s, 1.0);
            return vec;
        }
        for (int i = 0; i <= s.length() - n; i++) {
            String gram = s.substring(i, i + n);
            vec.merge(gram, 1.0, Double::sum);
        }
        return vec;
    }

    private static double cosine(Map<String, Double> a, Map<String, Double> b) {
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        double dot = 0.0, normA = 0.0, normB = 0.0;
        for (Map.Entry<String, Double> e : a.entrySet()) {
            normA += e.getValue() * e.getValue();
            Double bv = b.get(e.getKey());
            if (bv != null) dot += e.getValue() * bv;
        }
        for (double bv : b.values()) {
            normB += bv * bv;
        }
        if (normA == 0.0 || normB == 0.0) return 0.0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    /**
     * Deletes vectorized historical questions from ChromaDB by their database IDs.
     */
    public void deleteQuestions(List<Long> questionIds) {
        if (questionIds == null || questionIds.isEmpty()) {
            return;
        }
        try {
            String collectionId = getOrCreateCollection(DEFAULT_COLLECTION);
            if (collectionId == null) {
                logger.debug("ChromaDB unavailable; skipping vector deletion.");
                return;
            }
            List<String> ids = new ArrayList<>();
            for (Long id : questionIds) {
                if (id != null) {
                    ids.add("hq_" + id);
                }
            }
            if (ids.isEmpty()) return;

            Map<String, Object> body = Map.of("ids", ids);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

            String deleteUrl = chromaUrl + "/api/v1/collections/" + collectionId + "/delete";
            restTemplate.postForEntity(deleteUrl, entity, String.class);
            logger.info("Deleted {} question vectors from ChromaDB collection '{}'", ids.size(), DEFAULT_COLLECTION);
        } catch (Exception e) {
            logger.warn("ChromaDB vector deletion unavailable: {}", e.getMessage());
        }
    }

    private String getOrCreateCollection(String name) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            Map<String, Object> body = Map.of("name", name, "metadata", Map.of("hnsw:space", "cosine"));
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

            String url = chromaUrl + "/api/v1/collections";
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);

            if (response.getBody() != null && response.getBody().containsKey("id")) {
                return (String) response.getBody().get("id");
            }
        } catch (Exception e) {
            // Collection might already exist, fetch it by name
            try {
                String getUrl = chromaUrl + "/api/v1/collections/" + name;
                ResponseEntity<Map> response = restTemplate.getForEntity(getUrl, Map.class);
                if (response.getBody() != null && response.getBody().containsKey("id")) {
                    return (String) response.getBody().get("id");
                }
            } catch (Exception ex) {
                logger.debug("ChromaDB connection check failed: {}", ex.getMessage());
            }
        }
        return null;
    }
}
