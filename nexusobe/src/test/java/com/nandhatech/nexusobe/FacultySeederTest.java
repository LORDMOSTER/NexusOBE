package com.nandhatech.nexusobe;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@SpringBootTest
class FacultySeederTest {

    @Autowired CollegeRepository collegeRepo;
    @Autowired DepartmentRepository deptRepo;
    @Autowired FacultyRepository facultyRepo;

    @Test
    void seedFaculties() {
        // Remove all existing faculties
        System.out.println("Deleting all existing faculties...");
        facultyRepo.deleteAll();
        System.out.println("All faculties deleted.");

        College nct = collegeRepo.findById("7321").orElseThrow();

        Department cse = deptRepo.findById("104").orElseThrow();
        Department eee = deptRepo.findById("103").orElseThrow();
        Department ece = deptRepo.findById("106").orElseThrow();
        Department it = deptRepo.findById("107").orElseThrow();
        Department aids = deptRepo.findById("105").orElseThrow();
        
        // Check if S&H exists, create if not
        Department snh = deptRepo.findById("108").orElseGet(() -> {
            Department newDept = new Department("108", "Science and Humanities", nct);
            return deptRepo.save(newDept);
        });

        List<Faculty> newFaculties = new ArrayList<>();

        // Helper variables
        String currentDeptStr;
        Department currentDept;
        String currentDeptCode;
        
        // ================= CSE =================
        currentDeptStr = "CSE";
        currentDeptCode = "104";
        currentDept = cse;
        newFaculties.add(createFaculty("001", "Dr.S.Nandagopal", "principal@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_ADMIN"));
        newFaculties.add(createFaculty("002", "Dr.A.Chandrasekar", "academiccoordinator@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("003", "Dr.T.Vijayakumar", "vijayakumar.t@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("004", "Dr.V.Vennila", "vennila.v@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("005", "Dr.R.Sudhakar", "sudhakar.r@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("006", "Mrs.D.Mohanapriya", "mohanapriya.d@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("007", "Mr.V.S.Sureshkumar", "sureshkumar@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("008", "Mr.E.Prabhakar", "prabhakar.e@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));

        // ================= EEE =================
        currentDeptStr = "EEE";
        currentDeptCode = "103";
        currentDept = eee;
        newFaculties.add(createFaculty("001", "Dr.G.B.Mohankumar", "gbmohankumar@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_ADMIN"));
        newFaculties.add(createFaculty("002", "Dr.J.Kumaresan", "rajkumaresan@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("003", "Mr.P.Balamurugan", "balamuruganp@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("004", "Mr.C.Gokul kumar", "engrgokulkumar@gmail.com", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("005", "Mrs.S.Hemasilviavinothini", "hema.s@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("006", "Mrs.P.Poongodi", "ppoonga17@gmail.com", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("007", "Mr.N.Prasad", "prasad.n@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("008", "Mr.S.Saravanan", "saravanansme@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));

        // ================= ECE =================
        currentDeptStr = "ECE";
        currentDeptCode = "106";
        currentDept = ece;
        newFaculties.add(createFaculty("001", "Dr.N.Nandhagopal", "hodece@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_ADMIN"));
        newFaculties.add(createFaculty("002", "Dr.R.Jayanthi", "jayanthi.r@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("003", "Dr.S.Parthiban", "parthiban@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("004", "Dr.P.Vinoth Kumar", "vinothkumar.palanisamy@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("005", "Dr.D.Baskaran", "baskaran.d@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("006", "Mr.V.S.Sathishkumar", "sathishkumar.v@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("007", "Mrs.S.Amsaveni", "amsavani.s@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("008", "Mrs.K.Gayathri Devi", "gayathridevi.k@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));

        // ================= IT =================
        currentDeptStr = "IT";
        currentDeptCode = "107";
        currentDept = it;
        newFaculties.add(createFaculty("001", "Dr.M.Karthick", "magukarthik@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_ADMIN"));
        newFaculties.add(createFaculty("002", "Dr.C.Anand", "anandchenniappan@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("003", "Dr.S.Thiruvenkatasamy", "thiruvenkatasamy.s@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("004", "Dr.T.Rajkumar", "rajkumar.t@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("005", "Mr.T.Krishnakaarthik", "krishnakaarthik.t@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("006", "Mr.K .C .Rajavenkatesswaran", "rajavenkateswaran.c@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("007", "Mr.D.Mohankumar", "mohankumar.d@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("008", "Mr.N.Senthilkumar", "senthilkumarmecse@gmail.com", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));

        // ================= AI & DS =================
        currentDeptStr = "AID";
        currentDeptCode = "105";
        currentDept = aids;
        newFaculties.add(createFaculty("001", "Dr.A.P.Gopu", "gopu.ap@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_ADMIN"));
        newFaculties.add(createFaculty("002", "Mr.T.Anand", "anand.t@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("003", "Mrs.S.Saranya", "saranyasundarraj@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("004", "Mr.K.Prabakar", "prabakar.k@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));

        // ================= S & H =================
        currentDeptStr = "SNH";
        currentDeptCode = "108";
        currentDept = snh;
        newFaculties.add(createFaculty("001", "Dr.N.Vijayakumar", "vijayakumarnallasamy@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_ADMIN"));
        newFaculties.add(createFaculty("002", "Dr.E. Dhanasekaran", "dhanasekaran.e@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("003", "Mrs.S.Jannathulfirthouse", "jannathulfirthouse.syedmohammed@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("004", "Dr. P. Balasubramaniam", "balasubramaniam.p@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("005", "Dr.S.Ananthi", "kotteeananthi09@gmail.com", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("006", "Dr.A. Kiruthiga", "kiruthiga.a@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("007", "Dr Sowmiya K C", "sowmiya.kc@nandhatech.org", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));
        newFaculties.add(createFaculty("008", "Mrs.P.Sathya", "sathi.phy@gmail.com", nct, currentDept, currentDeptCode, currentDeptStr, "ROLE_FACULTY"));

        facultyRepo.saveAll(newFaculties);
        System.out.println("✅ All departments faculty seeded successfully!");
    }

    private Faculty createFaculty(String num, String name, String email, College nct, Department dept, String deptCode, String deptStr, String role) {
        String facultyId = "7321" + deptStr + num;
        String password = deptCode + facultyId; // This matches the DatabaseSeeder format for BCrypt
        return new Faculty(facultyId, name, email, nct, dept, password, role);
    }
}
