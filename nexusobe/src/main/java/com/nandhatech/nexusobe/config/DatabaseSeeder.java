package com.nandhatech.nexusobe.config;

import com.nandhatech.nexusobe.model.College;
import com.nandhatech.nexusobe.model.Department;
import com.nandhatech.nexusobe.repository.CollegeRepository;
import com.nandhatech.nexusobe.repository.DepartmentRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DatabaseSeeder {

    @Bean
    CommandLineRunner initDatabase(CollegeRepository collegeRepo, DepartmentRepository deptRepo) {
        return args -> {
            // Check if Nandha College of Technology already exists in the database
            if (!collegeRepo.existsById("7321")) {
                
                // 1. Create and save the College
                College nct = new College("7321", "Nandha College of Technology");
                collegeRepo.save(nct);
                
                // 2. Create and save the Departments linked to this College
                deptRepo.save(new Department("104", "Computer Science and Engineering", nct));
                deptRepo.save(new Department("105", "Artificial Intelligence and Data Science", nct));
                
                // Print a success message to the terminal!
                System.out.println("✅ SUCCESS: Database seeded with Nandha College (7321) and Departments!");
            } else {
                System.out.println("⚡ Core institutional data is already loaded.");
            }
        };
    }
}
