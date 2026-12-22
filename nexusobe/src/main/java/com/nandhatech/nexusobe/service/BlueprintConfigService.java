package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.BlueprintDef;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.BlueprintFile;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.BlueprintRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class BlueprintConfigService {

    private static final Logger logger = LoggerFactory.getLogger(BlueprintConfigService.class);
    private final BlueprintFile blueprintFile;

    public BlueprintConfigService() {
        this.blueprintFile = loadFromClasspath("blueprints.json");
    }

    public BlueprintConfigService(InputStream stream) {
        try {
            this.blueprintFile = new ObjectMapper().readValue(stream, BlueprintFile.class);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load blueprints.json from stream", e);
        }
    }

    private BlueprintFile loadFromClasspath(String path) {
        try (InputStream is = new ClassPathResource(path).getInputStream()) {
            BlueprintFile loaded = new ObjectMapper().readValue(is, BlueprintFile.class);
            logger.info("Loaded blueprints.json with {} exam types", loaded.blueprints != null ? loaded.blueprints.size() : 0);
            return loaded;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load " + path, e);
        }
    }

    public BlueprintRules getRules() {
        return blueprintFile.rules != null ? blueprintFile.rules : new BlueprintRules();
    }

    public List<String> getSeedStyleExamples(String key) {
        if (blueprintFile.seedStyleExamples == null || key == null) return Collections.emptyList();
        return blueprintFile.seedStyleExamples.getOrDefault(key, Collections.emptyList());
    }

    public BlueprintDef getBlueprint(String examType, int pattern) {
        String key = normalizeExamType(examType);
        Map<String, BlueprintDef> byPattern = blueprintFile.blueprints.get(key);
        if (byPattern == null) {
            throw new IllegalArgumentException("Unsupported examType in blueprints.json: " + examType);
        }
        BlueprintDef def = byPattern.get(String.valueOf(pattern));
        if (def == null) {
            throw new IllegalArgumentException("Unsupported pattern " + pattern + " for examType " + key);
        }
        return def;
    }

    public String normalizeExamType(String examType) {
        if (examType == null || examType.isBlank()) return "CAT-1";
        String upper = examType.trim().toUpperCase(Locale.ROOT).replace('_', '-').replace(' ', '-');
        if (upper.contains("CAT-1") || upper.equals("CAT1")) return "CAT-1";
        if (upper.contains("CAT-2") || upper.equals("CAT2")) return "CAT-2";
        if (upper.contains("END") || upper.contains("SEM")) return "END_SEM";
        return examType.trim().toUpperCase(Locale.ROOT);
    }
}
