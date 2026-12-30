package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.AttainmentSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AttainmentSettingsRepository extends JpaRepository<AttainmentSettings, Long> {

    Optional<AttainmentSettings> findByCourseId(String courseId);
}
