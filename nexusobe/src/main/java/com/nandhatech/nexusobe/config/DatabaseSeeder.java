package com.nandhatech.nexusobe.config;

import com.nandhatech.nexusobe.model.College;
import com.nandhatech.nexusobe.model.Department;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.CollegeRepository;
import com.nandhatech.nexusobe.repository.DepartmentRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.Arrays;
import java.util.List;

@Configuration
public class DatabaseSeeder {

    @Bean
    CommandLineRunner initDatabase(CollegeRepository collegeRepo, DepartmentRepository deptRepo, FacultyRepository facultyRepo) {
        return args -> {
            if (!collegeRepo.existsById("7321")) {
                College nct = new College("7321", "Nandha College of Technology");
                collegeRepo.save(nct);
                
                Department cse = new Department("104", "Computer Science and Engineering", nct);
                Department eee = new Department("103", "Electrical and Electronics Engineering", nct);
                Department ece = new Department("106", "Electronics and Communication Engineering", nct);
                Department it = new Department("107", "Information Technology", nct);
                Department aids = new Department("105", "Artificial Intelligence and Data Science", nct);
                deptRepo.saveAll(Arrays.asList(cse, eee, ece, it, aids));

                // Helper to format passwords: DeptCode + FacultyID
                List<Faculty> initialFaculty = Arrays.asList(
                    // CSE (Top 8)
                    new Faculty("7321CSE001", "Dr. S. Nandagopal", "nandagopal.cse@nandha.edu.in", nct, cse, "1047321CSE001", "ROLE_ADMIN"),
                    new Faculty("7321CSE002", "Dr. C. Chandrasekar", "chandrasekar.cse@nandha.edu.in", nct, cse, "1047321CSE002", "ROLE_FACULTY"),
                    new Faculty("7321CSE003", "Dr. V. Vinodhini", "vinodhini.cse@nandha.edu.in", nct, cse, "1047321CSE003", "ROLE_FACULTY"),
                    new Faculty("7321CSE004", "Dr. R. Sudhakar", "sudhakar.cse@nandha.edu.in", nct, cse, "1047321CSE004", "ROLE_FACULTY"),
                    new Faculty("7321CSE005", "Mrs. D. Bhuvanapriya", "bhuvanapriya.cse@nandha.edu.in", nct, cse, "1047321CSE005", "ROLE_FACULTY"),
                    new Faculty("7321CSE006", "Mr. V. Sureshkumar", "sureshkumar.cse@nandha.edu.in", nct, cse, "1047321CSE006", "ROLE_FACULTY"),
                    new Faculty("7321CSE007", "Mr. S. Prabhakar", "prabhakar.cse@nandha.edu.in", nct, cse, "1047321CSE007", "ROLE_FACULTY"),
                    new Faculty("7321CSE008", "Mr. A. Ahamed", "ahamed.cse@nandha.edu.in", nct, cse, "1047321CSE008", "ROLE_FACULTY"),

                    // EEE (Top 8)
                    new Faculty("7321EEE001", "Dr. G. R. Mohankann", "mohankann.eee@nandha.edu.in", nct, eee, "1037321EEE001", "ROLE_ADMIN"),
                    new Faculty("7321EEE002", "Dr. Kumaranan", "kumaranan.eee@nandha.edu.in", nct, eee, "1037321EEE002", "ROLE_FACULTY"),
                    new Faculty("7321EEE003", "Mr. Palani", "palani.eee@nandha.edu.in", nct, eee, "1037321EEE003", "ROLE_FACULTY"),
                    new Faculty("7321EEE004", "Mr. C. G. Sankar", "sankar.eee@nandha.edu.in", nct, eee, "1037321EEE004", "ROLE_FACULTY"),
                    new Faculty("7321EEE005", "Mrs. S. Hemanilviacinthini", "hema.eee@nandha.edu.in", nct, eee, "1037321EEE005", "ROLE_FACULTY"),
                    new Faculty("7321EEE006", "Mrs. P. Puangrati", "puangrati.eee@nandha.edu.in", nct, eee, "1037321EEE006", "ROLE_FACULTY"),
                    new Faculty("7321EEE007", "Mr. N. Prasad", "prasad.eee@nandha.edu.in", nct, eee, "1037321EEE007", "ROLE_FACULTY"),
                    new Faculty("7321EEE008", "Mr. S. Saravan", "saravan.eee@nandha.edu.in", nct, eee, "1037321EEE008", "ROLE_FACULTY"),

                    // ECE (Top 8)
                    new Faculty("7321ECE001", "Dr. N. Nandhagopal", "nandhagopal.ece@nandha.edu.in", nct, ece, "1067321ECE001", "ROLE_ADMIN"),
                    new Faculty("7321ECE002", "Dr. Jayanthi", "jayanthi.ece@nandha.edu.in", nct, ece, "1067321ECE002", "ROLE_FACULTY"),
                    new Faculty("7321ECE003", "Dr. S. Parthiban", "parthiban.ece@nandha.edu.in", nct, ece, "1067321ECE003", "ROLE_FACULTY"),
                    new Faculty("7321ECE004", "Dr. P. Vinoth Kumar", "vinoth.ece@nandha.edu.in", nct, ece, "1067321ECE004", "ROLE_FACULTY"),
                    new Faculty("7321ECE005", "Dr. D. Baskaran", "baskaran.ece@nandha.edu.in", nct, ece, "1067321ECE005", "ROLE_FACULTY"),
                    new Faculty("7321ECE006", "Mr. V. S. Sathishkumar", "sathish.ece@nandha.edu.in", nct, ece, "1067321ECE006", "ROLE_FACULTY"),
                    new Faculty("7321ECE007", "Mrs. S. Amsavani", "amsavani.ece@nandha.edu.in", nct, ece, "1067321ECE007", "ROLE_FACULTY"),
                    new Faculty("7321ECE008", "Mrs. K. Gayathri Devi", "gayathri.ece@nandha.edu.in", nct, ece, "1067321ECE008", "ROLE_FACULTY"),

                    // IT (Top 8)
                    new Faculty("7321ITT001", "Dr. M. Karmak", "karmak.it@nandha.edu.in", nct, it, "1077321ITT001", "ROLE_ADMIN"),
                    new Faculty("7321ITT002", "Dr. C. Anam", "anam.it@nandha.edu.in", nct, it, "1077321ITT002", "ROLE_FACULTY"),
                    new Faculty("7321ITT003", "Dr. C. S. Thiruva", "thiruva.it@nandha.edu.in", nct, it, "1077321ITT003", "ROLE_FACULTY"),
                    new Faculty("7321ITT004", "Mr. Rajkumar", "rajkumar.it@nandha.edu.in", nct, it, "1077321ITT004", "ROLE_FACULTY"),
                    new Faculty("7321ITT005", "Mr. T. Kainakaarthik", "kainakaarthik.it@nandha.edu.in", nct, it, "1077321ITT005", "ROLE_FACULTY"),
                    new Faculty("7321ITT006", "Mr. C. Rajaveewwwan", "rajaveewwwan.it@nandha.edu.in", nct, it, "1077321ITT006", "ROLE_FACULTY"),
                    new Faculty("7321ITT007", "Mr. Mohankumar", "mohankumar.it@nandha.edu.in", nct, it, "1077321ITT007", "ROLE_FACULTY"),
                    new Faculty("7321ITT008", "Mr. N. Senthilumur", "senthilumur.it@nandha.edu.in", nct, it, "1077321ITT008", "ROLE_FACULTY"),

                    // AI & DS (Top 4)
                    new Faculty("7321AID001", "Dr. A. P. Gopu", "gopu.aids@nandha.edu.in", nct, aids, "1057321AID001", "ROLE_ADMIN"),
                    new Faculty("7321AID002", "Mr. T. Anand", "anand.aids@nandha.edu.in", nct, aids, "1057321AID002", "ROLE_FACULTY"),
                    new Faculty("7321AID003", "Mrs. S. Samnea", "samnea.aids@nandha.edu.in", nct, aids, "1057321AID003", "ROLE_FACULTY"),
                    new Faculty("7321AID004", "Mr. K. Prabhakar", "prabhakar.aids@nandha.edu.in", nct, aids, "1057321AID004", "ROLE_FACULTY")
                );
                
                facultyRepo.saveAll(initialFaculty);
                System.out.println("✅ SUCCESS: Seeded College, Departments, and " + initialFaculty.size() + " Teaching Faculty!");
            }
        };
    }
}
