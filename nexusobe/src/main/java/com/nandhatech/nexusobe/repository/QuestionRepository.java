package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface QuestionRepository extends JpaRepository<Question, Long> {
    long countByFaculty_Id(Long facultyId);
}
