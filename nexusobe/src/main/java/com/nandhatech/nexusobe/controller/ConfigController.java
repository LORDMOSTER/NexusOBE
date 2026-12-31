package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.config.FeatureFlagsProperties;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/config")
@CrossOrigin(origins = "*")
public class ConfigController {

    private final FeatureFlagsProperties featureFlags;

    public ConfigController(FeatureFlagsProperties featureFlags) {
        this.featureFlags = featureFlags;
    }

    @GetMapping("/features")
    public ResponseEntity<?> getFeatures(@RequestHeader(value = "X-User-Role", required = false) String userRole) {
        if (userRole != null && !userRole.isBlank()) {
            String upper = userRole.trim().toUpperCase(Locale.ROOT);
            if (!"ROLE_ADMIN".equals(upper) && !"ROLE_HOD".equals(upper) && !"ROLE_FACULTY".equals(upper)) {
                return ResponseEntity.status(403).body(Map.of("error", "Forbidden"));
            }
        }
        Map<String, Boolean> out = new LinkedHashMap<>();
        out.put("questionBank", featureFlags.isQuestionBank());
        out.put("courseAllocation", featureFlags.isCourseAllocation());
        out.put("figures", featureFlags.isFigures());
        return ResponseEntity.ok(out);
    }
}
