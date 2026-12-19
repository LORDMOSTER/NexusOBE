# 🌐 Nexus OBE — Comprehensive Project Architecture & Code Documentation

> **Document Version:** 2.0.0  
> **Repository:** `Nexus`  
> **Last Updated:** December 2026  
> **Target Audience:** Engineering Leads, Full-Stack Developers, Academic Administrators, and Evaluators  

---

## 📑 Table of Contents

1. [Executive Summary & Project Purpose](#1-executive-summary--project-purpose)
2. [High-Level Architecture & Technology Stack](#2-high-level-architecture--technology-stack)
3. [End-to-End System Workflows & Progress Till Now](#3-end-to-end-system-workflows--progress-till-now)
4. [Complete Workspace Directory Tree](#4-complete-workspace-directory-tree)
5. [In-Depth Codebase Walkthrough: Backend (`nexusobe`)](#5-in-depth-codebase-walkthrough-backend-nexusobe)
   - [5.1 Configuration & Startup](#51-configuration--startup)
   - [5.2 Domain Models & Persistence Layer (`model`)](#52-domain-models--persistence-layer-model)
   - [5.3 Repositories (`repository`)](#53-repositories-repository)
   - [5.4 Business Logic & Services (`service`)](#54-business-logic--services-service)
   - [5.5 REST API Controllers (`controller`)](#55-rest-api-controllers-controller)
   - [5.6 Data Transfer Objects (`dto`)](#56-data-transfer-objects-dto)
   - [5.7 Build & Configuration Files](#57-build--configuration-files)
6. [In-Depth Codebase Walkthrough: Frontend (`frontend`)](#6-in-depth-codebase-walkthrough-frontend-frontend)
   - [6.1 Application Entry & Routing](#61-application-entry--routing)
   - [6.2 Global Context & State](#62-global-context--state)
   - [6.3 Reusable UI Components & Visual FX (`components`)](#63-reusable-ui-components--visual-fx-components)
   - [6.4 Pages: Authentication & Portals](#64-pages-authentication--portals)
   - [6.5 Pages: Administration Suite (`pages` & `pages/admin`)](#65-pages-administration-suite-pages--pagesadmin)
   - [6.6 Pages: Faculty Suite (`pages/faculty`)](#66-pages-faculty-suite-pagesfaculty)
7. [Operational Scripts & Local Runtime Infrastructure](#7-operational-scripts--local-runtime-infrastructure)
8. [Database Schema & Seeded Test Data](#8-database-schema--seeded-test-data)
9. [Future Roadmap & Next Steps](#9-future-roadmap--next-steps)

---

## 1. Executive Summary & Project Purpose

**Nexus OBE** is an automated, enterprise-grade **Outcome-Based Education (OBE)** management and question paper synthesis platform. Engineered primarily for engineering institutions and autonomous universities (specifically structured around Anna University and AICTE norms), Nexus OBE eliminates the manual overhead involved in curriculum structuring, course outcome (CO) / program outcome (PO) mapping, Bloom's cognitive taxonomy tracking (K1 through K6 levels), faculty roster governance, and examination creation.

### Key Problem Statements Addressed:
1. **Manual Syllabus Entry:** Faculty typically transcribe paper/PDF syllabi by hand. Nexus integrates an automated **OCR Engine (Tesseract / Tess4J)** to extract syllabus units directly from scanned course documents.
2. **Standardized Exam Synthesis:** Drafting question papers compliant with strict Bloom’s Taxonomy criteria (K1–K6), dynamic Course Outcome (CO) distributions, and alternating pattern choices (CAT-1, CAT-2, End Semester) is tedious. Nexus provides an **AI Exam Engine (Ollama / Phi-4-mini / NVIDIA Nemotron)** that automatically drafts Part A (short recall), Part B (analytical either/or), and Part C (comprehensive application) questions into an embedded **WYSIWYG TipTap editor**.
3. **Institutional Governance & RBAC:** Multi-tenant college hierarchy with structured faculty ID formats (e.g. `7321CSE001`), role assignments (Admin, HOD, Faculty), departmental transfers with automatic ID re-generation, and centralized exam header styling.

---

## 2. High-Level Architecture & Technology Stack

The application utilizes a decoupled, modern multi-tier architecture:

```
┌────────────────────────────────────────────────────────────────────────┐
│                        CLIENT LAYER (Browser)                         │
│  React 19 + Vite 8 + TipTap WYSIWYG + OGL WebGL + Neumorphic Soft UI   │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │ REST APIs (JSON / Multipart)
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│                   BACKEND SERVICE LAYER (Spring Boot)                  │
│       Spring MVC + Spring Data JPA + Hibernate (DDL Auto-update)      │
│                                                                        │
│   ├── Auth & Faculty ID Generator                                      │
│   ├── Syllabus & Curriculum Management                                │
│   ├── Exam Template Engine (Anna University Patterns 1 & 2)           │
│   ├── Tess4J OCR Service (Tesseract OCR Engine)                        │
│   └── Local LLM Integration (Ollama phi-4-mini / NVIDIA Nemotron)      │
└──────────────────┬─────────────────────────────────┬───────────────────┘
                   │                                 │
                   ▼                                 ▼
   ┌───────────────────────────────┐ ┌───────────────────────────────────┐
   │    PostgreSQL Database        │ │  Local Ollama / AI Inference Engine│
   │    (localhost:5432)           │ │  (localhost:11434 - phi-4-mini)   │
   └───────────────────────────────┘ └───────────────────────────────────┘
```

### Technology Breakdown

| Domain | Technology / Library | Purpose |
| :--- | :--- | :--- |
| **Frontend Core** | React 19, Vite 8, JavaScript (ESM) | Single-page application rendering and dev tooling |
| **Frontend Styling** | Vanilla CSS + Neumorphism White System | High-end soft shadows, zero borders, frosted glass |
| **Visual FX** | OGL (WebGL), Motion, GSAP | Animated CO-PO lattices, light rays, gradient waves |
| **Document Editor** | `@tiptap/react` + Table Extensions | Live in-browser editing of formal examination papers |
| **Backend Core** | Java 17, Spring Boot 4.1.x / 3.x, Spring MVC | REST API endpoints, routing, and business logic |
| **Persistence** | Spring Data JPA, Hibernate, PostgreSQL | ORM, relational mapping, schema evolution |
| **OCR Pipeline** | Tess4J 5.10.0 (Tesseract wrapper) | Image-to-text extraction from syllabus book scans |
| **AI LLM Engine** | Ollama (`phi-4-mini`) / NVIDIA AI API | Automatic Bloom's taxonomy question synthesis |
| **Build & Scripts** | Gradle Wrapper (`gradlew.bat`), Windows CMD | One-click build and dual-server runtime orchestration |

---

## 3. End-to-End System Workflows & Progress Till Now

The following core modules and workflows have been designed, coded, and verified:

### 3.1 Authentication & Role-Based Access Control (RBAC)
- **Login Workflow:** Users sign in with their unique `facultyId` (e.g. `7321CSE001`) and password (default: `DepartmentCode + FacultyId`, e.g. `1047321CSE001`).
- **Role Permissions:**
  - `ROLE_ADMIN`: Complete access to Admin Portal (Dashboard, User Management, Curriculum Builder, Exam Header Config, College Settings) and Faculty Portal via the **Portal Selector**.
  - `ROLE_HOD`: Departmental management and exam generation.
  - `ROLE_FACULTY`: Access to Faculty Dashboard and AI Exam Generation Wizard.
- **Protected Routing:** [ProtectedRoute.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/ProtectedRoute.jsx) intercepts unauthorized requests and safely redirects unauthenticated visitors.

### 3.2 Administrative Governance
- **Overview & Dashboard:** Live metrics querying backend endpoints for total staff count, registered departments, and configured courses.
- **User Management (`UserManagement.jsx`):**
  - Search, filter by department, and sort staff.
  - Promote or demote user roles (`ROLE_ADMIN`, `ROLE_HOD`, `ROLE_FACULTY`).
  - Transfer faculty across departments: The backend [FacultyService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/FacultyService.java) and [FacultyIdGeneratorService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/FacultyIdGeneratorService.java) dynamically allocate the next available sequential ID (e.g. finding gaps in `7321EEE001` through `008`).
  - Reset passwords to standard institutional defaults.
  - Edit personal details (name, email) or delete faculty.
- **Curriculum Builder (`CourseBuilder.jsx`):**
  - Defines 5-unit syllabus structures for each subject.
  - Integrated **OCR upload button**: faculty can upload a snapshot of a syllabus page; [OcrController.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/OcrController.java) parses the text and fills the unit outline.
  - **Historical Papers Archive Integration:** Faculty can upload past year question paper PDFs/images. The pipeline eradicates watermarks, performs Tess4J OCR scanning, prompts the local LLM into structured questions, persists to PostgreSQL and ChromaDB, and renders instant Anna University structural replicas via read-only TipTap instances.
- **Institution Settings & Exam Header Config (`HeaderConfig.jsx` & `CollegeSettings.jsx`):**
  - Set autonomous college name, AICTE/Anna University affiliation tagline, and institutional emblem/logo.
  - Add and modify college departments.

### 3.3 Faculty Suite & Exam Generation Engine
- **Faculty Dashboard (`FacultyDashboard.jsx`):** Summarizes drafted exams, assigned courses, and contributed questions.
- **AI Exam Generation Wizard (`ExamWizard.jsx`):**
  - **Configuration:** Select course, exam type (CAT-1, CAT-2, End Semester), pattern selection (Pattern 1: 5x16 marks; Pattern 2: 5x13 marks + 1x15 marks Part C), target departments, max marks, date, and duration.
  - **Live QP Code Generation:** Auto-computes standard university codes like `C1CS24`.
  - **Part-by-Part AI Synthesis:** Calls [ExamGenerationController.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/ExamGenerationController.java) and [ExamTemplateBuilder.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ExamTemplateBuilder.java) to construct the prompt and invoke [NemotronService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/NemotronService.java) (pointing to local Ollama running `phi-4-mini`).
  - **Interactive Rich Text WYSIWYG:** Rendered directly into TipTap editor with table formatting, customizable cells, rows, and columns.
  - **Save & Draft:** Allows faculty to persist the completed exam paper back to the database.

---

## 4. Complete Workspace Directory Tree

```
Nexus/
├── frontend/                                   # Vite + React 19 Frontend
│   ├── public/                                 # Static public assets
│   ├── src/
│   │   ├── assets/                             # Image assets and logos
│   │   ├── components/                         # Shared UI, layouts, and animations
│   │   │   ├── AdminLayout.jsx                 # Admin navigation sidebar & header wrapper
│   │   │   ├── FacultyLayout.jsx               # Faculty navigation sidebar & header wrapper
│   │   │   ├── GradientWaves.css               # WebGL canvas styling for GradientWaves
│   │   │   ├── GradientWaves.jsx               # OGL-powered animated background wave shader
│   │   │   ├── HistoricalPapersArchive.jsx     # Past papers drag-drop, OCR/LLM ingest & TipTap replica
│   │   │   ├── LightRays.css                   # Dynamic ray animation CSS
│   │   │   ├── LightRays.jsx                   # WebGL animated light-ray background
│   │   │   ├── Notifications.jsx               # Custom Toast and Confirmation modal system
│   │   │   ├── ProtectedRoute.jsx              # RBAC route protection guard
│   │   │   ├── RotatingText.css                # Text flip animation keyframes
│   │   │   ├── RotatingText.jsx                # Rotating headline banner component
│   │   │   ├── StrokeText.css                  # SVG text stroke animation styles
│   │   │   └── StrokeText.jsx                  # Animated outline text renderer
│   │   ├── context/
│   │   │   └── SettingsContext.jsx             # React Context for global institution settings
│   │   ├── pages/                              # Core application screens
│   │   │   ├── admin/
│   │   │   │   └── HeaderConfig.jsx            # Exam header & institution branding editor
│   │   │   ├── faculty/
│   │   │   │   ├── ExamGenerator.jsx           # Standalone generation preview component
│   │   │   │   ├── ExamWizard.jsx              # Full-featured TipTap AI Exam Synthesis Suite
│   │   │   │   └── FacultyDashboard.jsx        # Faculty KPIs & recent drafted papers
│   │   │   ├── CollegeSettings.jsx             # Department CRUD & institution config
│   │   │   ├── CourseBuilder.jsx               # 5-Unit course & syllabus builder with OCR
│   │   │   ├── Dashboard.jsx                   # Admin overview & system metrics
│   │   │   ├── Login.jsx                       # Split-screen Neumorphic authentication page
│   │   │   ├── PortalSelector.jsx              # Dual-portal gateway for admin users
│   │   │   ├── SignUp.jsx                      # Institution registration onboarding form
│   │   │   └── UserManagement.jsx              # Faculty roster, role edits, ID gap generator
│   │   ├── services/                           # Client-side API service helpers
│   │   │   └── .keep                           # Placeholder
│   │   ├── App.css                             # Global layout rules
│   │   ├── App.jsx                             # Root router, global theme CSS, view switcher
│   │   ├── index.css                           # CSS variables & typography tokens
│   │   └── main.jsx                            # React 19 application mount point
│   ├── .gitignore                              # Frontend git exclusions
│   ├── .oxlintrc.json                          # Oxlint linter configuration
│   ├── index.html                              # Root HTML5 template
│   ├── package.json                            # NPM project manifest & scripts
│   └── vite.config.js                          # Vite bundler configuration
│
├── nexusobe/                                   # Spring Boot 4.x / Java 17 Backend
│   ├── gradle/wrapper/                         # Gradle wrapper executable binaries
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/nandhatech/nexusobe/
│   │   │   │   ├── config/
│   │   │   │   │   └── DatabaseSeeder.java     # Seeds NCT college, 5 departments & 32 faculty
│   │   │   │   ├── controller/
│   │   │   │   │   ├── CollegeController.java  # College entity REST endpoints
│   │   │   │   │   ├── CourseController.java   # 5-unit course syllabus CRUD endpoints
│   │   │   │   │   ├── DepartmentController.java # Department CRUD & transfer endpoints
│   │   │   │   │   ├── ExamGenerationController.java # AI prompt orchestration & sanitization
│   │   │   │   │   ├── FacultyController.java  # Faculty auth, CRUD, role & transfer APIs
│   │   │   │   │   ├── InstitutionSettingsController.java # Header & institution branding APIs
│   │   │   │   │   └── OcrController.java      # Tess4J syllabus image OCR extraction endpoint
│   │   │   │   ├── dto/
│   │   │   │   │   └── FacultyStatsDTO.java    # Faculty metric response container
│   │   │   │   ├── model/                      # JPA Hibernate Entities
│   │   │   │   │   ├── College.java            # College entity (Code, Name)
│   │   │   │   │   ├── Course.java             # Course entity (ID, Name, College, Units)
│   │   │   │   │   ├── Department.java         # Department entity (Code, Name, College)
│   │   │   │   │   ├── Exam.java               # Exam entity (Title, Status, Faculty, Content)
│   │   │   │   │   ├── Faculty.java            # Faculty entity (ID, Name, Role, Password, Dept)
│   │   │   │   │   ├── InstitutionSettings.java# Header config (Name, Affiliation, Logo)
│   │   │   │   │   ├── Question.java           # Question bank entity (CO, Bloom level, text)
│   │   │   │   │   └── SyllabusUnit.java       # Unit entity (Unit number 1-5, Title, Content)
│   │   │   │   ├── repository/                 # Spring Data JPA Repositories
│   │   │   │   │   ├── CollegeRepository.java
│   │   │   │   │   ├── CourseRepository.java
│   │   │   │   │   ├── DepartmentRepository.java
│   │   │   │   │   ├── ExamRepository.java
│   │   │   │   │   ├── FacultyRepository.java
│   │   │   │   │   ├── InstitutionSettingsRepository.java
│   │   │   │   │   ├── QuestionRepository.java
│   │   │   │   │   └── SyllabusUnitRepository.java
│   │   │   │   ├── service/                    # Business Service Layer
│   │   │   │   │   ├── CollegeService.java     # College updates and retrieval
│   │   │   │   │   ├── DepartmentService.java  # Department creation, deletion & renaming
│   │   │   │   │   ├── ExamTemplateBuilder.java# Builds HTML exam grid for Part A, B, and C
│   │   │   │   │   ├── FacultyIdGeneratorService.java # Gap-filling sequential ID algorithm
│   │   │   │   │   ├── FacultyService.java     # Faculty auth, creation, reset & transfers
│   │   │   │   │   └── NemotronService.java    # Ollama / AI inference client bridge
│   │   │   │   └── NexusobeApplication.java    # Spring Boot entry point (`main`)
│   │   │   └── resources/
│   │   │       ├── application.properties      # PostgreSQL, JPA, upload & LLM configs
│   │   │       └── tessdata/                   # Tesseract OCR language training data
│   │   └── test/java/com/nandhatech/nexusobe/
│   │       └── FacultySeederTest.java          # Unit & seeding verification tests
│   ├── build.gradle                            # Gradle dependencies & plugins
│   ├── gradlew / gradlew.bat                   # Gradle wrapper script for Windows/Linux
│   └── settings.gradle                         # Project name declaration (`nexusobe`)
│
├── start_all.bat                               # Double-click script: launches backend & frontend
├── start_backend.bat                           # Runs Gradle `bootRun` on port 8080
├── start_frontend.bat                          # Installs dependencies & runs Vite on port 5173
├── README.md                                   # Quick reference readme
├── START_BACKEND.md                            # Comprehensive backend troubleshooting guide
└── START_FRONTEND.md                           # Comprehensive frontend troubleshooting guide
```

---

## 5. In-Depth Codebase Walkthrough: Backend (`nexusobe`)

The backend is built with **Spring Boot** and communicates with PostgreSQL via Spring Data JPA. Below is an exhaustive breakdown of every package and file.

### 5.1 Configuration & Startup

#### 1. [NexusobeApplication.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/NexusobeApplication.java)
- **Role:** Main application bootstrap.
- **Key Details:** Annotated with `@SpringBootApplication`. Launches the embedded Tomcat server on port `8080` via `SpringApplication.run(NexusobeApplication.class, args)`.

#### 2. [DatabaseSeeder.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/config/DatabaseSeeder.java)
- **Role:** Automatic database initialization on startup.
- **Functionality:**
  - Implements a `CommandLineRunner` bean.
  - Checks if college `7321` (Nandha College of Technology) exists.
  - If missing, seeds:
    - 1 College: `7321` — Nandha College of Technology.
    - 5 Departments: `104` (CSE), `103` (EEE), `106` (ECE), `107` (IT), `105` (AIDS).
    - 32 Faculty members across these departments with default passwords matching `DeptCode + FacultyID` (e.g., `1047321CSE001`).
    - Designates department heads / principal as `ROLE_ADMIN` and others as `ROLE_FACULTY`.

---

### 5.2 Domain Models & Persistence Layer (`model`)

All models reside in `com.nandhatech.nexusobe.model` and map directly to PostgreSQL tables via JPA:

#### 1. [College.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/College.java)
- **Table:** `colleges`
- **Fields:**
  - `collegeCode` (String, PK): Unique institutional code (e.g., `"7321"`).
  - `collegeName` (String): Institutional title (e.g., `"Nandha College of Technology"`).

#### 2. [Department.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Department.java)
- **Table:** `departments`
- **Fields:**
  - `departmentCode` (String, PK): Unique numeric code (e.g., `"104"`).
  - `departmentName` (String): Full name (e.g., `"Computer Science and Engineering"`).
  - `college` (`@ManyToOne` -> `College`): Foreign key link `college_code`.

#### 3. [Faculty.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Faculty.java)
- **Table:** `faculties`
- **Fields:**
  - `id` (Long, PK, Auto-increment).
  - `facultyId` (String, Unique): Institution-wide human-readable identifier (e.g., `"7321CSE001"`).
  - `fullName` (String), `email` (String, Unique).
  - `college` (`@ManyToOne` -> `College`).
  - `department` (`@ManyToOne` -> `Department`).
  - `passwordHash` (String): Stored password credential.
  - `role` (String): Role string (`ROLE_ADMIN`, `ROLE_HOD`, `ROLE_FACULTY`).
  - `isActive` (boolean): Account state.

#### 4. [Course.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Course.java)
- **Table:** `courses`
- **Fields:**
  - `courseId` (String, PK): Official curriculum code (e.g., `"CS3301"`).
  - `courseName` (String): Descriptive name (e.g., `"Data Structures"`).
  - `college` (`@ManyToOne` -> `College`).
  - `syllabusUnits` (`@OneToMany` -> `SyllabusUnit`, `cascade = ALL`, `orphanRemoval = true`, `EAGER` fetch).

#### 5. [SyllabusUnit.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/SyllabusUnit.java)
- **Table:** `syllabus_units`
- **Fields:**
  - `id` (Long, PK, Auto-increment).
  - `unitNumber` (Integer): Exactly 1 to 5.
  - `unitTitle` (String): Unit name (e.g., `"Linear Data Structures"`).
  - `content` (String, max 5000 characters): Detailed topic breakdown.
  - `course` (`@ManyToOne` -> `Course`).

#### 6. [Exam.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Exam.java)
- **Table:** `exams`
- **Fields:**
  - `id` (Long, PK, Auto-increment).
  - `title` (String): Exam paper title (e.g., `"CAT-1 - CS3351 Digital Principles and Computer Organization"`).
  - `status` (String): `"DRAFT"` or `"COMPLETED"`.
  - `courseId` (String, optional): Associated course code.
  - `htmlContent` (TEXT): Full persisted header + TipTap table HTML for PDF export and resuming.
  - `createdAt`, `updatedAt` (LocalDateTime): Lifecycle timestamps.
  - `faculty` (`@ManyToOne` -> `Faculty`): Associated author (`faculty_ref_id`).

#### 7. [HistoricalExam.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/HistoricalExam.java) & [HistoricalQuestion.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/HistoricalQuestion.java)
- **Tables:** `historical_exams`, `historical_questions`
- **Key Fields:**
  - `HistoricalExam`: `course`, `examYear`, `examMonth`, `fileName`, `needsReview`, `reviewReason`, `questions`.
  - `HistoricalQuestion`: `part`, `questionNumber`, `subChoice`, `text` (OCR text), `cropsJson` (PNG crop coordinates & filenames), `co`, `bloomLevel`, `marks`, `tagStatus` (`SUGGESTED` / `CONFIRMED`), `needsReview`, `reviewReason`.

#### 8. [Question.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Question.java)
- **Table:** `questions`
- **Fields:**
  - `id` (Long, PK, Auto-increment).
  - `text` (String): Question body.
  - `co` (String): Course outcome mapping (e.g., `"CO1"`).
  - `bloomLevel` (String): Cognitive taxonomy (`"K1"` to `"K6"`).
  - `marks` (int): Weightage (e.g. 2, 13, 15, 16).
  - `faculty` (`@ManyToOne` -> `Faculty`).

#### 9. [InstitutionSettings.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/InstitutionSettings.java)
- **Table:** `institution_settings`
- **Fields:**
  - `id` (Long, PK): Singleton row `1L`.
  - `institutionName` (String): e.g., `"NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)"`.
  - `affiliationText` (String): e.g., `"(Approved by AICTE, New Delhi | Affiliated to Anna University)"`.
  - `logoUrl` (String): Base64 or URL string of the institutional seal.
  - `rollNoBoxes` (Integer): Configurable Register No. box count (1–15).
  - `qpCodeBoxes` (Integer): Configurable Question Paper Code box count (1–7).

---

### 5.3 Repositories (`repository`)

All interfaces extend `JpaRepository<Entity, ID>`:
- **`CollegeRepository.java`**: CRUD operations on `College`.
- **`DepartmentRepository.java`**: Department queries.
- **`CourseRepository.java`**: Course queries with eager syllabus unit loading.
- **`SyllabusUnitRepository.java`**: Direct unit access.
- **`ExamRepository.java`**: Contains `countByFaculty_Id(Long id)` for dashboard stats.
- **`QuestionRepository.java`**: Contains `countByFaculty_Id(Long id)` for question metric aggregation.
- **`InstitutionSettingsRepository.java`**: Persists branding properties.
- **`FacultyRepository.java`**: Specialized JPQL queries:
  - `findByFacultyId(String facultyId)`
  - `@Query("SELECT f.facultyId FROM Faculty f WHERE f.college.collegeCode = :collegeCode AND f.department.departmentCode = :deptCode")`

---

### 5.4 Business Logic & Services (`service`)

#### 1. [FacultyIdGeneratorService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/FacultyIdGeneratorService.java)
- **Algorithm:** Dynamic Gap-Filling ID Allocator.
- **Working:**
  1. Retrieves all existing IDs in the target college & department.
  2. Extracts the numeric 3-digit suffix (e.g. `001`, `002`, `005`).
  3. Sorts suffixes and iterates from `1` upwards.
  4. Detects the first unoccupied integer (if `003` was deleted, re-uses `003`).
  5. Formats as zero-padded 3-digit string and prefixes with `CollegeCode + DeptAbbrev` (e.g. `7321` + `CSE` + `003` -> `7321CSE003`).

#### 2. [FacultyService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/FacultyService.java)
- **Responsibilities:**
  - `createFaculty`: Maps department code to abbreviation (e.g. `104` -> `CSE`), calls generator, sets default password hash.
  - `authenticate`: Checks credentials against stored hash.
  - `updateRole`: Switches roles between Admin, HOD, and Faculty.
  - `resetPassword`: Re-generates standard institutional password (`DeptCode + FacultyId`).
  - `transferDepartment`: Re-assigns department and re-calculates a brand new `facultyId` under the destination department's sequence.

#### 3. [ExamTemplateBuilder.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ExamTemplateBuilder.java)
- **Responsibilities:** Assembles the HTML header and table boilerplate for Anna University examination patterns:
  - **Part A:** 10 questions x 2 marks = 20 Marks. Table columns: `Q.No`, `Questions`, `CO`, `K1 - K6`, `Marks`.
  - **Part B:** 5 questions x 16 marks (Pattern 1) OR 5 questions x 13 marks (Pattern 2). Each question renders 3 separate rows: `(a)`, centered `(OR)` box, and `(b)`, with `CO`, `K1 - K6`, and `Marks` spanning `rowspan="3"`.
  - **Part C:** 1 question x 15 marks (Pattern 2 only) with the same 3-row `(a)` / `(OR)` / `(b)` structure.
  - Dynamically injects `[QUESTION_X_Y]` placeholders and extracts Course Outcomes (`CO1`–`CO5`) from provided syllabus strings.

#### 4. [NemotronService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/NemotronService.java)
- **Responsibilities:** Local/Remote AI Generation Bridge.
- **Working:** Communicates with Ollama running locally at `http://localhost:11434/v1/chat/completions` using Spring `RestTemplate` (`ollama.model` configurable in `application.properties`, default `phi3:mini`, temperature `0.1`, max tokens `4000`).

#### 5. [ImagePreprocessorService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ImagePreprocessorService.java), [QuestionCropperService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/QuestionCropperService.java), [QuestionTaggingService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/QuestionTaggingService.java) & [ChromaService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ChromaService.java)
- **Historical Paper Pipeline:**
  - `ImagePreprocessorService`: Renders PDFs at 200 DPI grayscale, divides by Gaussian-blurred background (`sigma = 25`), and deskews (`-3°` to `+3°`).
  - `QuestionCropperService`: Uses Tess4J line-level word boxes (`PSM 4`) to locate question anchors, crops per-question PNGs (supporting multi-page continuation), and flags `needsReview` for numbering/structure anomalies.
  - `QuestionTaggingService`: Assigns Bloom levels from `bloom-verbs.properties` (highest verb match, LLM fallback) and COs via Ollama JSON unit matching + keyword overlap scoring.
  - `ChromaService`: Upserts, queries, and deletes historical question embeddings in ChromaDB (`http://localhost:8000`).

#### 5. [CollegeService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/CollegeService.java) & [DepartmentService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/DepartmentService.java)
- Handle entity mutations, validation, and retrieval for institutional structure.

---

### 5.5 REST API Controllers (`controller`)

| Controller | Base Route | Key Endpoints & Purpose |
| :--- | :--- | :--- |
| **`FacultyController`** | `/api/faculty` | `POST /login` — Authenticate faculty<br>`POST /add` — Create faculty with auto-ID<br>`GET /all` — Retrieve all faculty<br>`PUT /updateRole/{id}` — Change user role<br>`PUT /update/{id}` — Update name/email<br>`PUT /resetPassword/{id}` — Reset password<br>`DELETE /delete/{id}` — Remove staff member<br>`PUT /{id}/transfer` — Departmental transfer<br>`GET /{id}/stats` — Return authored exams and questions count |
| **`CourseController`** | `/api/courses` | `POST /add` — Add course with strictly 5 units<br>`GET /all` — Retrieve all courses & syllabus<br>`GET /{courseId}` — Fetch single course<br>`PUT /update/{courseId}` — Modify 5-unit syllabus |
| **`ExamController`** | `/api/exams` | `POST /add` — Save or update draft/completed exam (`htmlContent`, `status`, `courseId`)<br>`GET /teacher/{facultyId}` — List faculty's saved exams<br>`GET /{id}` — Fetch exam by ID<br>`DELETE /{id}` — Delete exam |
| **`ExamGenerationController`** | `/api/exam` | `POST /generate` — Takes `examType`, `pattern`, `units`, `subject`, `courseId`, and `part` (`A`, `B`, or `C`). Resolves syllabus units + stored previous-year questions, calls AI service, and sanitizes HTML output. |
| **`HistoricalExamController`** | `/api/historical-exams` | `POST /upload` — Upload & crop historical QP<br>`GET /course/{courseId}` — List archived papers<br>`GET /questions/{id}/images/{index}` & `GET /{id}/pages/{n}` — Serve PNG crops & cleaned pages<br>`PUT /questions/{id}/crops` — Update crop boxes & re-OCR<br>`POST /{examId}/retag` & `POST /{examId}/confirm-all` — Re-tag or confirm CO/Bloom tags<br>`DELETE /{id}` — Delete exam, PNGs, and ChromaDB vectors |
| **`OcrController`** | `/api/ocr` | `POST /extract` — Receives `MultipartFile`, initializes Tess4J Tesseract OCR with `eng.traineddata`, extracts textual content from image, cleans up temporary files. |
| **`InstitutionSettingsController`**| `/api/settings` | `GET /` — Fetch branding details<br>`PUT /` — Update institution name, affiliation, and logo |
| **`DepartmentController`** | `/api/department` | `GET /all`, `POST /add`, `DELETE /delete/{code}`, `PUT /update/{code}` |
| **`CollegeController`** | `/api/college` | `GET /all`, `PUT /update/{code}` |

---

### 5.6 Data Transfer Objects (`dto`)

- **[FacultyStatsDTO.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/dto/FacultyStatsDTO.java):** Encapsulates `coursesAssigned`, `questionsContributed`, and `examsDrafted` counts for the faculty dashboard.

---

### 5.7 Build & Configuration Files

- **[application.properties](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/resources/application.properties):**
  - Database URL: `jdbc:postgresql://localhost:5432/nexusobe_db`
  - Credentials: username `postgres`, password `tiger`
  - Hibernate DDL: `spring.jpa.hibernate.ddl-auto=update`
  - Upload file limits: Max 10MB per file, 15MB per request (for OCR uploads)
- **[build.gradle](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/build.gradle):**
  - Configures Java 17 toolchain.
  - Dependencies: `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `postgresql`, `tess4j:5.10.0`.

---

## 6. In-Depth Codebase Walkthrough: Frontend (`frontend`)

The frontend is a reactive Single Page Application (SPA) designed with a custom **Neumorphic Soft White UI Design System** (`#E8EDF3` background, dual-direction soft shadows, zero borders, frosted glass cards, Space Grotesk / Inter typography).

### 6.1 Application Entry & Routing

#### 1. [main.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/main.jsx)
- React 19 entry point. Mounts the root `<App />` component into `#root` with `React.StrictMode`.

#### 2. [App.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/App.jsx)
- **State & Router Engine:** Uses browser `window.history.pushState` and popstate listeners to handle client-side view switching (`login`, `signup`, `selector`, `admin`, `faculty`).
- **Global Design System CSS:** Injects the entire Neumorphic CSS design system, typography imports, button styles (`neo-button`, `neo-button-primary`), cards (`neo-card`), tables, and animation keyframes.
- **Provider Wrapper:** Wraps application in `SettingsProvider`, `ToastProvider`, and `ConfirmProvider`.

---

### 6.2 Global Context & State

#### 1. [SettingsContext.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/context/SettingsContext.jsx)
- Houses global institutional branding state (`headerText`, `logoUrl`, etc.) accessible across both administrative and faculty layouts.

#### 2. [Notifications.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/Notifications.jsx)
- **`ToastProvider` / `useToast()`:** Non-intrusive floating toast notifications with slide-in animations for success, error, and info events.
- **`ConfirmProvider` / `useConfirm()`:** Promise-based modal confirmation dialog with neumorphic card styling, eliminating native browser `confirm()` calls.

---

### 6.3 Reusable UI Components & Visual FX (`components`)

#### 1. [AdminLayout.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/AdminLayout.jsx)
- Admin portal master frame.
- **Sidebar Navigation:** Tabs for `Overview`, `Manage Users`, `Curriculum`, `Exam Header`, `College Settings`.
- **Top Bar:** Institution badge, active user profile pill, and portal switch button (`Switch to Faculty View`).

#### 2. [FacultyLayout.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/FacultyLayout.jsx)
- Faculty portal master frame.
- **Sidebar Navigation:** Tabs for `Dashboard`, `Question Bank`, `Generate Exam`, `My Courses`.
- Provides logout and role-based portal switching back to Admin view for administrative users.

#### 3. [ProtectedRoute.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/ProtectedRoute.jsx)
- Checks `currentUser` and `allowedRoles` (e.g. `['ROLE_ADMIN']`).
- Seamlessly redirects unauthorized attempts back to the login portal.

#### 4. Visual Animation FX Components:
- **[GradientWaves.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/GradientWaves.jsx) & `.css`:** Interactive WebGL animated shader waves created via `OGL`.
- **[LightRays.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/LightRays.jsx) & `.css`:** High-performance dynamic light ray rays cast across background cards.
- **[StrokeText.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/StrokeText.jsx) & `.css`:** Animated SVG text outline paths used on login hero sections.
- **[RotatingText.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/RotatingText.jsx) & `.css`:** Dynamic word-flipping carousel for landing displays.

---

### 6.4 Pages: Authentication & Portals

#### 1. [Login.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/Login.jsx)
- **Design:** Split-screen layout. Left side features an animated **Course Outcome (CO) to Program Outcome (PO) mapping lattice** SVG animation. Right side features an inset-shadow neumorphic login form.
- **Logic:** Calls `POST http://localhost:8080/api/faculty/login`. Upon success:
  - If `ROLE_ADMIN`: redirects to `PortalSelector`.
  - If `ROLE_FACULTY` or `ROLE_HOD`: redirects directly to `FacultyLayout`.

#### 2. [PortalSelector.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/PortalSelector.jsx)
- Presented to administrators on login. Displays dual high-relief neumorphic cards:
  - **Admin Workspace:** Access institution management, user rosters, curriculum.
  - **Faculty Workspace:** Access exam synthesis, question generation, paper drafting.

#### 3. [SignUp.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/SignUp.jsx)
- Intuitive onboarding portal for new institutions registering their college and initial administrator credentials.

---

### 6.5 Pages: Administration Suite (`pages` & `pages/admin`)

#### 1. [Dashboard.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/Dashboard.jsx)
- High-level overview displaying 3 key metric cards: Total Faculty, Active Departments, and Configured Courses.
- Highlights primary system capabilities with quick action links.

#### 2. [UserManagement.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/UserManagement.jsx)
- Full-featured faculty governance interface.
- Real-time search by name, email, or faculty ID.
- Department filter pill bar (`ALL`, `CSE`, `EEE`, `ECE`, `IT`, `AIDS`).
- Interactive modal dialogs for:
  - **Add Faculty:** Selects college and department, calls `/api/faculty/add` which auto-computes the next sequential ID.
  - **Change Role:** Toggle between Faculty, HOD, and Admin.
  - **Departmental Transfer:** Reassigns staff to another department and displays their newly assigned ID.
  - **Password Reset:** Prompts confirmation and resets password to institutional default.
  - **Edit Details:** Update full name and email address.

#### 3. [CourseBuilder.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/CourseBuilder.jsx)
- Allows administrators and course coordinators to construct curriculum courses.
- Enforces strict 5-unit syllabus architectures.
- Includes an **OCR Upload Button**: Upload an image of a syllabus page; Tesseract OCR processes the image and auto-populates the unit content.
- Accordion-based unit editor with expandable views.

#### 4. [HeaderConfig.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/admin/HeaderConfig.jsx)
- Live preview editor for standard examination headers.
- Allows live changes to Institution Name, Affiliation Tagline, and Emblem/Logo URL, with an immediate paper-view rendering on the right.

#### 5. [CollegeSettings.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/CollegeSettings.jsx)
- Edit college legal names and codes.
- Add, update, or remove academic departments with immediate backend synchronization.

---

### 6.6 Pages: Faculty Suite (`pages/faculty`)

#### 1. [FacultyDashboard.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/faculty/FacultyDashboard.jsx)
- Individualized faculty landing view.
- Displays bento-grid metric cards for: Exams Drafted, Questions Contributed, and Courses Assigned.
- Includes a primary action button to trigger the **Exam Wizard**.

#### 2. [ExamWizard.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/faculty/ExamWizard.jsx)
- The pinnacle exam creation workspace:
  - **Left Configuration Panel:**
    - Autocomplete Course Search: Type course ID or name with dropdown suggestions.
    - Department Multi-Select: Toggle target engineering departments (CSE, EEE, ECE, IT, AIDS) or "Common to All".
    - Exam Pattern: Pattern 1 (5 x 16 marks) or Pattern 2 (5 x 13 marks + 1 x 15 marks Part C).
    - Metadata: Exam date, max marks, duration, and automatic QP code calculation.
  - **Part-by-Part AI Generation:**
    - Dedicated buttons to trigger AI synthesis for **Part A**, **Part B**, or **Part C**.
    - Displays a glowing **Aurora AI Orb Animation** during inference.
  - **Step 3 — Full-Width WYSIWYG TipTap Editor:**
    - Renders the institutional header above a full-width TipTap editor with wide `Questions` column defaults (`data-colwidth`), draggable column-resize borders, and separate `(OR)` row boxes in Part B & Part C.
    - Floating toolbar with Bold, Italic, Alignment, and full table manipulation (`Add/Delete Row`, `Add/Delete Col`, `Insert/Delete Table`).
  - **Save as Draft, Complete & Save, & PDF Download:** Persists drafts and completed papers to `/api/exams/add` (updating existing drafts by `examId`), and exports clean black-on-white A4 PDFs via [examPdf.js](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/utils/examPdf.js).

#### 3. [ExamGenerator.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/pages/faculty/ExamGenerator.jsx)
- Lightweight generation preview component for quick verification.

---

## 7. Operational Scripts & Local Runtime Infrastructure

The repository provides zero-configuration batch scripts for Windows environments:

### 1. [start_all.bat](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/start_all.bat)
- **Action:** Verifies PostgreSQL (port `5432`), Ollama (port `11434`), and ChromaDB (port `8000`), then launches:
  1. `Nexus OBE - Backend` (executes `start_backend.bat`).
  2. `Nexus - Frontend` (executes `start_frontend.bat`).

### 2. [start_backend.bat](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/start_backend.bat)
- Validates the existence of `nexusobe\gradlew.bat`.
- Runs `.\gradlew.bat bootRun`.
- Starts the Spring Boot server on `http://localhost:8080`.

### 3. [start_frontend.bat](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/start_frontend.bat)
- Navigates to `frontend\`.
- Checks for `node_modules` and automatically runs `npm install` if missing.
- Launches the Vite dev server via `npm run dev` on `http://localhost:5173`.

---

## 8. Database Schema & Seeded Test Data

When the backend starts, Hibernate verifies and creates/updates tables in PostgreSQL (`nexusobe_db`).

### Schema Relationships
```
[colleges] ──1:N──> [departments] ──1:N──> [faculties] ──1:N──> [exams]
    │                                           │
    └──1:N──> [courses] ──1:N──> [syllabus_units]
```

### Pre-Seeded Accounts (for Immediate Testing)
All accounts are seeded via [DatabaseSeeder.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/config/DatabaseSeeder.java):

| Role | Faculty ID | Department | Default Password | Access Level |
| :--- | :--- | :--- | :--- | :--- |
| **Admin** | `7321CSE001` | CSE | `1047321CSE001` | Full Admin + Faculty Portal |
| **Faculty** | `7321CSE002` | CSE | `1047321CSE002` | Faculty Portal |
| **Admin** | `7321EEE001` | EEE | `1037321EEE001` | Full Admin + Faculty Portal |
| **Faculty** | `7321EEE002` | EEE | `1037321EEE002` | Faculty Portal |
| **Admin** | `7321ECE001` | ECE | `1067321ECE001` | Full Admin + Faculty Portal |
| **Admin** | `7321IT001` | IT | `1077321IT001` | Full Admin + Faculty Portal |
| **Admin** | `7321AID001` | AI & DS | `1057321AID001` | Full Admin + Faculty Portal |

---

## 9. Future Roadmap & Next Steps

1. **Question Bank Management:** Enable faculty to save individual questions with Bloom tags and drag-and-drop them into exams.
2. **CO-PO Attainment Calculator:** Calculate attainment matrices based on student marks entered against specific question numbers.
3. **PDF & DOCX Export:** Native server-side conversion of TipTap HTML documents into printable university-formatted `.docx` and `.pdf` files.
4. **Spring Security & JWT Integration:** Enhance the current credential check with standard JWT tokens, refresh tokens, and encrypted BCrypt passwords.

---

*Authored for the Nexus OBE Engineering Team.*
