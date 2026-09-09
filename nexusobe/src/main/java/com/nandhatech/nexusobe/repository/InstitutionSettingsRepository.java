package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.InstitutionSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface InstitutionSettingsRepository extends JpaRepository<InstitutionSettings, Long> {
}
