package com.nandhatech.nexusobe.service;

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

import java.util.*;

@Service
public class ChromaService {

    private static final Logger logger = LoggerFactory.getLogger(ChromaService.class);

    @Value("${chroma.api.url:http://localhost:8000}")
    private String chromaUrl;

    private final RestTemplate restTemplate = new RestTemplate();

    private static final String DEFAULT_COLLECTION = "nexus_historical_questions";

    /**
     * Pushes parsed historical questions and metadata into ChromaDB collection.
     */
    public void upsertQuestions(String courseId, Integer examYear, List<HistoricalQuestion> questions) {
        if (questions == null || questions.isEmpty()) {
            return;
        }

        try {
            // 1. Ensure collection exists
            String collectionId = getOrCreateCollection(DEFAULT_COLLECTION);
            if (collectionId == null) {
                logger.warn("Could not retrieve collection ID from ChromaDB. Vector ingestion skipped.");
                return;
            }

            // 2. Prepare payload for ChromaDB /add or /upsert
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
     * Queries top-k similar historical questions for anti-duplication generation.
     */
    public List<String> querySimilarHistoricalQuestions(String courseId, String topic, int topK) {
        List<String> results = new ArrayList<>();
        try {
            String collectionId = getOrCreateCollection(DEFAULT_COLLECTION);
            if (collectionId == null) return results;

            Map<String, Object> queryBody = new HashMap<>();
            queryBody.put("query_texts", List.of(topic));
            queryBody.put("n_results", topK);
            if (courseId != null && !courseId.isEmpty()) {
                queryBody.put("where", Map.of("courseId", courseId));
            }

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(queryBody, headers);

            String queryUrl = chromaUrl + "/api/v1/collections/" + collectionId + "/query";
            ResponseEntity<Map> response = restTemplate.postForEntity(queryUrl, entity, Map.class);

            if (response.getBody() != null && response.getBody().containsKey("documents")) {
                List<List<String>> docsList = (List<List<String>>) response.getBody().get("documents");
                if (docsList != null && !docsList.isEmpty()) {
                    results.addAll(docsList.get(0));
                }
            }
        } catch (Exception e) {
            logger.warn("ChromaDB query skipped: {}", e.getMessage());
        }
        return results;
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

            Map<String, String> body = Map.of("name", name);
            HttpEntity<Map<String, String>> entity = new HttpEntity<>(body, headers);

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
