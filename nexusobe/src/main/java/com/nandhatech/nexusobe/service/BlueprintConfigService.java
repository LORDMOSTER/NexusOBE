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
        return getBlueprint(examType, String.valueOf(pattern));
    }

    public BlueprintDef getBlueprint(String examType, String patternKey) {
        String key = normalizeExamType(examType);
        Map<String, BlueprintDef> byPattern = blueprintFile.blueprints.get(key);
        if (byPattern == null) {
            throw new IllegalArgumentException("Unsupported examType in blueprints.json: " + examType);
        }
        String lookup = patternKey != null ? patternKey.trim() : "1";
        BlueprintDef def = byPattern.get(lookup);
        if (def == null && ("3".equals(lookup) || "EG_5x20_EITHER_OR".equalsIgnoreCase(lookup))) {
            def = byPattern.get("EG_5x20_EITHER_OR");
        }
        if (def == null && byPattern != null) {
            for (BlueprintDef candidate : byPattern.values()) {
                if (candidate != null && lookup.equalsIgnoreCase(candidate.patternCode)) {
                    def = candidate;
                    break;
                }
            }
        }
        if (def == null) {
            throw new IllegalArgumentException("Unsupported pattern " + patternKey + " for examType " + key);
        }
        expandGroupsIfNeeded(def);
        return def;
    }

    private void expandGroupsIfNeeded(BlueprintDef def) {
        if (def == null || (def.slots != null && !def.slots.isEmpty())) return;
        if (def.groups == null || def.groups.isEmpty()) return;
        def.slots = new java.util.ArrayList<>();
        for (com.nandhatech.nexusobe.dto.exam.ExamPlanModels.BlueprintGroup g : def.groups) {
            int alts = Math.max(1, g.alternatives);
            String co = (g.co != null && !g.co.isBlank()) ? g.co : ("CO" + g.unit);
            for (int a = 0; a < alts; a++) {
                String ch = alts == 1 ? null : String.valueOf((char) ('a' + a));
                com.nandhatech.nexusobe.dto.exam.ExamPlanModels.BlueprintSlot s =
                        new com.nandhatech.nexusobe.dto.exam.ExamPlanModels.BlueprintSlot();
                s.id = "M" + g.number + (ch != null ? ch : "");
                s.part = "MAIN";
                s.qNo = ch != null ? (g.number + ". (" + ch + ")") : String.valueOf(g.number);
                s.marks = g.marks;
                s.unit = g.unit;
                s.unitHalf = "FULL";
                s.co = co;
                s.pairId = alts > 1 ? ("M" + g.number) : null;
                s.choice = ch;
                s.allowedKLevels = g.allowedKLevels != null && !g.allowedKLevels.isEmpty()
                        ? g.allowedKLevels : java.util.List.of("K3");
                s.subMarksOptions = java.util.List.of(java.util.List.of(g.marks));
                def.slots.add(s);
            }
        }
    }

    public String normalizeExamType(String examType) {
        if (examType == null || examType.isBlank()) return "CAT-1";
        String upper = examType.trim().toUpperCase(Locale.ROOT).replace('_', '-').replace(' ', '-');
        if (upper.contains("CAT-1") || upper.equals("CAT1")) return "CAT-1";
        if (upper.contains("CAT-2") || upper.equals("CAT2")) return "CAT-2";
        if (upper.contains("QUIZ")) return "QUIZ";
        if (upper.contains("END") || upper.contains("SEM")) return "END_SEM";
        return examType.trim().toUpperCase(Locale.ROOT);
    }
}
