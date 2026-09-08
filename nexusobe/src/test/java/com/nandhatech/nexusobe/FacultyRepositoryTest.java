package com.nandhatech.nexusobe;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import com.nandhatech.nexusobe.repository.FacultyRepository;

@SpringBootTest
class FacultyRepositoryTest {
    @Autowired
    FacultyRepository facultyRepository;

    @Test
    void testFindAll() {
        try {
            System.out.println(facultyRepository.findAll());
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
