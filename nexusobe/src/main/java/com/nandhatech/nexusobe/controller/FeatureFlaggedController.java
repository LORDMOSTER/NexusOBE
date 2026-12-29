package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.config.FeatureFlagsProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Guards unfinished Question Bank & Course Allocation feature endpoints with 404 when flagged off.
 */
@RestController
@CrossOrigin(origins = "*")
public class FeatureFlaggedController {

    private final FeatureFlagsProperties featureFlags;

    public FeatureFlaggedController(FeatureFlagsProperties featureFlags) {
        this.featureFlags = featureFlags;
    }

    @RequestMapping({"/api/questions", "/api/questions/**"})
    public ResponseEntity<?> questionBankGate() {
        if (!featureFlags.isQuestionBank()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "This feature is not available yet."));
        }
        return ResponseEntity.ok(Map.of("enabled", true));
    }

    @RequestMapping({"/api/course-allocations", "/api/course-allocations/**"})
    public ResponseEntity<?> courseAllocationGate() {
        if (!featureFlags.isCourseAllocation()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "This feature is not available yet."));
        }
        return ResponseEntity.ok(Map.of("enabled", true));
    }
}
