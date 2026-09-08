package com.nandhatech.nexusobe;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import jakarta.persistence.EntityManager;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
class FixDatabaseTest {
    @Autowired
    EntityManager em;

    @Test
    @Transactional
    void fixDatabase() {
        try {
            em.createNativeQuery("ALTER TABLE faculties ADD COLUMN is_active boolean DEFAULT true NOT NULL").executeUpdate();
            System.out.println("Database fixed successfully!");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
