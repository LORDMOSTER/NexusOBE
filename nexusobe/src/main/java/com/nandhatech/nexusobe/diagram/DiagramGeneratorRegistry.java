package com.nandhatech.nexusobe.diagram;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.*;

@Component
public class DiagramGeneratorRegistry {

    private static final Logger logger = LoggerFactory.getLogger(DiagramGeneratorRegistry.class);

    private final Map<DiagramType, DiagramGenerator> byType = new EnumMap<>(DiagramType.class);
    private final Map<DiagramType, List<String>> keywordsByType = new EnumMap<>(DiagramType.class);

    @Autowired
    public DiagramGeneratorRegistry(List<DiagramGenerator> generators) {
        if (generators != null) {
            for (DiagramGenerator gen : generators) {
                if (gen != null && gen.type() != null) {
                    byType.put(gen.type(), gen);
                }
            }
        }
        loadKeywords();
    }

    private void loadKeywords() {
        Properties props = new Properties();
        try (InputStream is = new ClassPathResource("diagram-type-keywords.properties").getInputStream()) {
            props.load(is);
            for (DiagramType type : DiagramType.values()) {
                String raw = props.getProperty(type.name(), "");
                List<String> kws = new ArrayList<>();
                for (String token : raw.split(",")) {
                    String clean = token.trim().toLowerCase(Locale.ROOT);
                    if (!clean.isEmpty()) kws.add(clean);
                }
                keywordsByType.put(type, kws);
            }
        } catch (Exception e) {
            logger.warn("Could not load diagram-type-keywords.properties: {}", e.getMessage());
        }
    }

    public DiagramGenerator getRequired(DiagramType type) {
        DiagramGenerator gen = byType.get(type);
        if (gen == null) {
            throw new IllegalArgumentException("Unsupported diagram generator type: " + type);
        }
        return gen;
    }

    public Optional<DiagramType> inferTypeFromText(String topicText) {
        if (topicText == null || topicText.isBlank()) {
            return Optional.empty();
        }
        String lower = topicText.toLowerCase(Locale.ROOT);
        DiagramType bestType = null;
        int bestScore = 0;
        for (DiagramType type : DiagramType.values()) {
            int score = 0;
            for (String kw : keywordsByType.getOrDefault(type, Collections.emptyList())) {
                if (lower.contains(kw)) {
                    score += kw.contains(" ") ? 2 : 1;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestType = type;
            }
        }
        return bestScore > 0 ? Optional.ofNullable(bestType) : Optional.empty();
    }
}
