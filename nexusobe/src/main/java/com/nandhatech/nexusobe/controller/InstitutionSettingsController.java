package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.InstitutionSettings;
import com.nandhatech.nexusobe.repository.InstitutionSettingsRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/settings")
@CrossOrigin(origins = "*")
public class InstitutionSettingsController {

    @Autowired
    private InstitutionSettingsRepository repository;

    @GetMapping
    public ResponseEntity<InstitutionSettings> getSettings() {
        return repository.findById(1L)
                .map(ResponseEntity::ok)
                .orElseGet(() -> {
                    InstitutionSettings defaultSettings = new InstitutionSettings();
                    defaultSettings.setInstitutionName("NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)");
                    defaultSettings.setAffiliationText("(Approved by AICTE, New Delhi | Affiliated to Anna University)");
                    defaultSettings.setLogoUrl("");
                    return ResponseEntity.ok(defaultSettings);
                });
    }

    @PutMapping
    public ResponseEntity<InstitutionSettings> updateSettings(@RequestBody InstitutionSettings settings) {
        settings.setId(1L);
        InstitutionSettings saved = repository.save(settings);
        return ResponseEntity.ok(saved);
    }
}
