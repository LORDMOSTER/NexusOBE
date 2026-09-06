package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.SyllabusUnit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SyllabusUnitRepository extends JpaRepository<SyllabusUnit, Long> {
}
