package com.nandhatech.nexusobe.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "institution_settings")
public class InstitutionSettings {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String institutionName;
    private String affiliationText;
    @jakarta.persistence.Column(columnDefinition = "TEXT")
    private String logoUrl;

    private Integer rollNoBoxes = 13;
    private Integer qpCodeBoxes = 5;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getInstitutionName() { return institutionName; }
    public void setInstitutionName(String institutionName) { this.institutionName = institutionName; }
    public String getAffiliationText() { return affiliationText; }
    public void setAffiliationText(String affiliationText) { this.affiliationText = affiliationText; }
    public String getLogoUrl() { return logoUrl; }
    public void setLogoUrl(String logoUrl) { this.logoUrl = logoUrl; }

    public Integer getRollNoBoxes() {
        return rollNoBoxes != null ? rollNoBoxes : 13;
    }
    public void setRollNoBoxes(Integer rollNoBoxes) {
        this.rollNoBoxes = rollNoBoxes;
    }

    public Integer getQpCodeBoxes() {
        return qpCodeBoxes != null ? qpCodeBoxes : 5;
    }
    public void setQpCodeBoxes(Integer qpCodeBoxes) {
        this.qpCodeBoxes = qpCodeBoxes;
    }
}
