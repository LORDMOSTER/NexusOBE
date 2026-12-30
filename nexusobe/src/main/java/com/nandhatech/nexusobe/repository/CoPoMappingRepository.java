package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.CoPoMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CoPoMappingRepository extends JpaRepository<CoPoMapping, Long> {

    List<CoPoMapping> findByCourseIdOrderByCoCodeAscPoCodeAsc(String courseId);

    Optional<CoPoMapping> findByCourseIdAndCoCodeAndPoCode(String courseId, String coCode, String poCode);

    long countByCourseIdAndLevelGreaterThan(String courseId, int level);
}
