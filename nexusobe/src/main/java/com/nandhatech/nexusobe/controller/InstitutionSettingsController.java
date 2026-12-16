package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.model.InstitutionSettings;
import com.nandhatech.nexusobe.service.InstitutionSettingsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/api/settings")
@CrossOrigin(origins = "*")
public class InstitutionSettingsController {

    @Autowired
    private InstitutionSettingsService service;

    @GetMapping
    public ResponseEntity<InstitutionSettings> getSettings() {
        return ResponseEntity.ok(service.getSettings());
    }

    @RequestMapping(method = {RequestMethod.PUT, RequestMethod.POST}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<InstitutionSettings> updateSettings(
            @RequestParam(value = "institutionName", required = false) String institutionName,
            @RequestParam(value = "affiliationText", required = false) String affiliationText,
            @RequestParam(value = "rollNoBoxes", required = false) Integer rollNoBoxes,
            @RequestParam(value = "qpCodeBoxes", required = false) Integer qpCodeBoxes,
            @RequestParam(value = "logoFile", required = false) MultipartFile logoFile,
            @RequestParam(value = "logoUrl", required = false) String logoUrl) throws IOException {
        InstitutionSettings saved = service.updateSettings(institutionName, affiliationText, rollNoBoxes, qpCodeBoxes, logoFile, logoUrl);
        return ResponseEntity.ok(saved);
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<InstitutionSettings> updateSettingsJson(@RequestBody InstitutionSettings settings) throws IOException {
        InstitutionSettings saved = service.updateSettings(
                settings.getInstitutionName(),
                settings.getAffiliationText(),
                settings.getRollNoBoxes(),
                settings.getQpCodeBoxes(),
                null,
                settings.getLogoUrl()
        );
        return ResponseEntity.ok(saved);
    }
}
