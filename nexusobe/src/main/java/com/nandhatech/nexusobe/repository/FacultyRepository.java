package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.Faculty;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

@Repository
public interface FacultyRepository extends JpaRepository<Faculty, Long> {

    @Query("SELECT f.facultyId FROM Faculty f WHERE f.college.collegeCode = :collegeCode AND f.department.departmentCode = :deptCode")
    List<String> findFacultyIdsByCollegeAndDept(@Param("collegeCode") String collegeCode, @Param("deptCode") String deptCode);

    java.util.Optional<Faculty> findByFacultyId(String facultyId);
}
