package com.nandhatech.nexusobe.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class NemotronService {

    private static final Logger logger = LoggerFactory.getLogger(NemotronService.class);

    @Value("${nvidia.api.key:}")
    private String apiKey;

    @Value("${ollama.api.url:http://localhost:11434/v1/chat/completions}")
    private String ollamaApiUrl;

    @Value("${ollama.chat.url:http://localhost:11434/api/chat}")
    private String ollamaChatUrl;

    @Value("${ollama.model:phi3:mini}")
    private String ollamaModel;

    @Value("${exam.generation.temperature:0.3}")
    private double defaultTemperature;

    private volatile Boolean schemaFormatSupported = null;

    public String getActiveModelName() {
        return ollamaModel;
    }

    public double getDefaultTemperature() {
        return defaultTemperature;
    }

    private RestTemplate createRestTemplate(int connectTimeoutMs, int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        return new RestTemplate(factory);
    }

    public String generateExamContent(String prompt) {
        RestTemplate restTemplate = createRestTemplate(4000, 45000);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", ollamaModel);
        requestBody.put("messages", List.of(
                Map.of("role", "user", "content", prompt)
        ));
        requestBody.put("temperature", 0.1);
        requestBody.put("max_tokens", 2500);

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(requestBody, headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(ollamaApiUrl, request, Map.class);
            if (response.getBody() != null && response.getBody().containsKey("choices")) {
                List<Map<String, Object>> choices = (List<Map<String, Object>>) response.getBody().get("choices");
                if (!choices.isEmpty()) {
                    Map<String, Object> message = (Map<String, Object>) choices.get(0).get("message");
                    return (String) message.get("content");
                }
            }
        } catch (Exception e) {
            logger.warn("Ollama OpenAI-compatible chat call failed: {}", e.getMessage());
            return "Error generating exam: " + e.getMessage();
        }

        return "Failed to generate exam content.";
    }

    public String generateStructuredJson(String systemPrompt,
                                         String userPrompt,
                                         Map<String, Object> jsonSchema,
                                         String modelOverride,
                                         Double temperatureOverride) {
        return generateStructuredJson(systemPrompt, userPrompt, jsonSchema, modelOverride, temperatureOverride, null);
    }

    /**
     * Calls Ollama /api/chat with structured JSON schema in "format" when supported,
     * falling back cleanly to format:"json" + strict JSON prompt if schema format is rejected.
     */
    @SuppressWarnings("unchecked")
    public String generateStructuredJson(String systemPrompt,
                                         String userPrompt,
                                         Map<String, Object> jsonSchema,
                                         String modelOverride,
                                         Double temperatureOverride,
                                         Integer numPredictOverride) {
        String model = (modelOverride != null && !modelOverride.isBlank()) ? modelOverride.trim() : ollamaModel;
        double temp = (temperatureOverride != null) ? temperatureOverride : defaultTemperature;
        int numPredict = (numPredictOverride != null && numPredictOverride > 0) ? numPredictOverride : 400;

        Object formatPayload = (schemaFormatSupported == null || Boolean.TRUE.equals(schemaFormatSupported))
                && jsonSchema != null
                ? jsonSchema
                : "json";

        try {
            String content = invokeOllamaChat(model, systemPrompt, userPrompt, formatPayload, temp, numPredict);
            if (jsonSchema != null && schemaFormatSupported == null && !(formatPayload instanceof String)) {
                schemaFormatSupported = true;
            }
            return content;
        } catch (HttpClientErrorException e) {
            // If installed Ollama rejects JSON schema object in "format", fall back to format:"json"
            if (!(formatPayload instanceof String)) {
                logger.info("Ollama rejected JSON schema in 'format' ({}); falling back to strict JSON prompt mode.", e.getStatusCode());
                schemaFormatSupported = false;
                try {
                    return invokeOllamaChat(model, systemPrompt, userPrompt, "json", temp, numPredict);
                } catch (Exception ex) {
                    logger.warn("Ollama fallback chat failed: {}", ex.getMessage());
                    return "{\"error\":\"" + escapeJson(ex.getMessage()) + "\"}";
                }
            }
            logger.warn("Ollama /api/chat error: {}", e.getMessage());
            return "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}";
        } catch (Exception e) {
            logger.warn("Ollama /api/chat call failed: {}", e.getMessage());
            return "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}";
        }
    }

    @SuppressWarnings("unchecked")
    private String invokeOllamaChat(String model,
                                    String systemPrompt,
                                    String userPrompt,
                                    Object formatPayload,
                                    double temperature,
                                    int numPredict) {
        RestTemplate restTemplate = createRestTemplate(5000, 90000);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> body = new HashMap<>();
        body.put("model", model);
        body.put("stream", false);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        if (formatPayload != null) {
            body.put("format", formatPayload);
        }
        body.put("options", Map.of(
                "temperature", temperature,
                "num_predict", numPredict
        ));

        HttpEntity<Map<String, Object>> req = new HttpEntity<>(body, headers);
        ResponseEntity<Map> resp = restTemplate.postForEntity(ollamaChatUrl, req, Map.class);
        if (resp.getBody() != null && resp.getBody().containsKey("message")) {
            Map<String, Object> msg = (Map<String, Object>) resp.getBody().get("message");
            if (msg != null && msg.get("content") != null) {
                return String.valueOf(msg.get("content"));
            }
        }
        return "";
    }

    private String escapeJson(String s) {
        if (s == null) return "unknown error";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }
}
