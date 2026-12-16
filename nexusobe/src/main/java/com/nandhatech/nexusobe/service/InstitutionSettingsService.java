package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.InstitutionSettings;
import com.nandhatech.nexusobe.repository.InstitutionSettingsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Base64;

@Service
public class InstitutionSettingsService {

    private static final Logger logger = LoggerFactory.getLogger(InstitutionSettingsService.class);

    @Autowired
    private InstitutionSettingsRepository repository;

    public InstitutionSettings getSettings() {
        return repository.findAll().stream().findFirst().orElseGet(() -> {
            InstitutionSettings defaultSettings = new InstitutionSettings();
            defaultSettings.setInstitutionName("NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)");
            defaultSettings.setAffiliationText("(Approved by AICTE, New Delhi | Affiliated to Anna University)");
            defaultSettings.setLogoUrl("");
            defaultSettings.setRollNoBoxes(13);
            defaultSettings.setQpCodeBoxes(5);
            return repository.save(defaultSettings);
        });
    }

    public InstitutionSettings updateSettings(String institutionName, String affiliationText, Integer rollNoBoxes, Integer qpCodeBoxes, MultipartFile logoFile, String existingLogoUrl) throws IOException {
        InstitutionSettings settings = repository.findAll().stream().findFirst().orElseGet(InstitutionSettings::new);
        if (institutionName != null && !institutionName.trim().isEmpty()) {
            settings.setInstitutionName(institutionName.trim());
        }
        if (affiliationText != null && !affiliationText.trim().isEmpty()) {
            settings.setAffiliationText(affiliationText.trim());
        }
        if (rollNoBoxes != null) {
            settings.setRollNoBoxes(Math.max(1, Math.min(15, rollNoBoxes)));
        } else if (settings.getRollNoBoxes() == null) {
            settings.setRollNoBoxes(13);
        }
        if (qpCodeBoxes != null) {
            settings.setQpCodeBoxes(Math.max(1, Math.min(7, qpCodeBoxes)));
        } else if (settings.getQpCodeBoxes() == null) {
            settings.setQpCodeBoxes(5);
        }

        if (logoFile != null && !logoFile.isEmpty()) {
            byte[] bytes = logoFile.getBytes();
            String contentType = logoFile.getContentType();
            if (contentType == null || contentType.trim().isEmpty()) {
                contentType = "image/png";
            }
            String base64Image = "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(bytes);
            settings.setLogoUrl(base64Image);
            logger.info("Updated institution logo as Base64 image ({} bytes, type={})", bytes.length, contentType);
        } else if (existingLogoUrl != null) {
            settings.setLogoUrl(existingLogoUrl.trim());
        }

        return repository.save(settings);
    }

    public InstitutionSettings updateSettings(String institutionName, String affiliationText, MultipartFile logoFile, String existingLogoUrl) throws IOException {
        return updateSettings(institutionName, affiliationText, null, null, logoFile, existingLogoUrl);
    }
}
