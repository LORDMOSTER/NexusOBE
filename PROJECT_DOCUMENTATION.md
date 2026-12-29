# Nexus OBE — Software Requirements Specification (SRS) & Technical Architecture

| Metadata Field | Value |
| :--- | :--- |
| **Document ID** | `NEXUS-OBE-SRS-3.0` |
| **Version** | `3.0.0` (Baseline: December 2026) |
| **Project / Repository** | `Nexus` (Full-Stack Outcome-Based Education & AI Exam Synthesis Platform) |
| **Target Standards** | IEEE Std 830-1998 Structure · Anna University & AICTE OBE Norms |
| **Primary Stack** | React 19 · Vite 8 · TipTap 3 · Spring Boot 4.1.1 (Java 17) · PostgreSQL · Ollama (`phi3:mini`) · ChromaDB · Tess4J 5.10 |

---

## Table of Contents

1. [Introduction](#1-introduction)
   - [1.1 Purpose](#11-purpose)
   - [1.2 Scope & Product Vision](#12-scope--product-vision)
   - [1.3 Definitions, Acronyms & Abbreviations](#13-definitions-acronyms--abbreviations)
   - [1.4 References & Baseline Artifacts](#14-references--baseline-artifacts)
2. [Overall Description](#2-overall-description)
   - [2.1 System Architecture & Context](#21-system-architecture--context)
   - [2.2 Product Functions Summary](#22-product-functions-summary)
   - [2.3 User Classes & Role Hierarchy](#23-user-classes--role-hierarchy)
   - [2.4 Operating Environment & Fixed Stack Constraints](#24-operating-environment--fixed-stack-constraints)
   - [2.5 Design & Operational Constraints](#25-design--operational-constraints)
3. [Specific Requirements](#3-specific-requirements)
   - [3.1 External Interface Requirements](#31-external-interface-requirements)
   - [3.2 Functional Requirements (`FR-*`)](#32-functional-requirements)
   - [3.3 Data Requirements & Schema Dictionary (`DR-*`)](#33-data-requirements--schema-dictionary)
   - [3.4 Non-Functional Requirements (`NFR-*`)](#34-non-functional-requirements)
4. [Codebase Architecture & Module Inventory](#4-codebase-architecture--module-inventory)
   - [4.1 Repository Structure](#41-repository-structure)
   - [4.2 Backend Subsystem Breakdown (`nexusobe/`)](#42-backend-subsystem-breakdown-nexusobe)
   - [4.3 Frontend Subsystem Breakdown (`frontend/`)](#43-frontend-subsystem-breakdown-frontend)
5. [Configuration, Infrastructure & Verification](#5-configuration-infrastructure--verification)
   - [5.1 Configuration Files](#51-configuration-files)
   - [5.2 Windows Launch Scripts & Local Services](#52-windows-launch-scripts--local-services)
   - [5.3 Pre-Seeded Test Data](#53-pre-seeded-test-data)
   - [5.4 Automated Test Suites & Build Verification](#54-automated-test-suites--build-verification)
6. [Requirements Traceability Matrix & Roadmap](#6-requirements-traceability-matrix--roadmap)

---

## 1. Introduction

### 1.1 Purpose
This document serves as the formal **Software Requirements Specification (SRS)** and authoritative **Technical Architecture Reference** for **Nexus OBE**. It specifies functional, non-functional, interface, validation, and persistence requirements alongside the exact implemented backend and frontend architecture, enabling engineering leads, developers, academic administrators, and evaluators to audit, maintain, and extend the platform without ambiguity.

### 1.2 Scope & Product Vision
**Nexus OBE** automates **Outcome-Based Education (OBE)** curriculum governance, historical question paper digitization, and compliant question paper synthesis for autonomous engineering institutions following Anna University and AICTE examination formats (`CAT-1`, `CAT-2`, and `END_SEM`, Patterns `1` and `2`).

The system solves five core operational problems:
1. **Manual Syllabus Ingestion:** Converts scanned syllabus images into structured 5-unit course outlines using Tess4J OCR (`OcrController`).
2. **Lossless Archiving of Previous Question Papers:** Preprocesses, deskews, crops per-question PNG regions (preserving diagrams, math, and tables), extracts OCR text, auto-tags Bloom taxonomy (`K1–K6`) and Course Outcomes (`CO1–CO5`), indexes vectors in ChromaDB, and provides an interactive Crop Review editor (`HistoricalPapersArchive`, `CropReviewModal`).
3. **Rule-Enforced Exam Planning & AI Drafting:** Replaces ad-hoc LLM prompting with a deterministic blueprint planner (`ExamPlannerService`), constrained JSON slot generator (`ExamSlotGeneratorService` via local Ollama), pure-Java multi-rule quality validator (`ExamSlotValidatorService`), and real-time OBE audit reporting (`ComplianceReportService`).
4. **Canonical Paper Coding & Scheduling:** Enforces timezone-aware exam date validation (`Asia/Kolkata`), session tracking (`FN`/`AN`), and unique audit codes (`{COURSE}-{CAT1|CAT2|ESE}-{MON}{YY}-{NN}`).
5. **Single-Source WYSIWYG Editing, AI Refinement & Paginated Export:** Pairs a full-height TipTap A4 paginated editor (black-on-white `paper.css` + ProseMirror decoration page breaks) with a targeted AI chat copilot (`ExamChatPanel`), self-checked slot instructions (`InstructionParser`), and identical browser-print PDF export (`examPdf.js`).

### 1.3 Definitions, Acronyms & Abbreviations

| Term | Definition |
| :--- | :--- |
| **OBE** | Outcome-Based Education; curriculum and assessment aligned to Course Outcomes (COs). |
| **CO / PO** | Course Outcome (`CO1`–`CO5`) and Program Outcome (`PO`). |
| **Bloom's Taxonomy (`K1–K6`)** | Cognitive rigor tiers: `K1` Remember, `K2` Understand, `K3` Apply, `K4` Analyze, `K5` Evaluate, `K6` Create. |
| **CAT-1 / CAT-2** | Continuous Assessment Tests covering Units I–III (`FIRST` half) and Units III (`SECOND` half)–V respectively. |
| **ESE (`END_SEM`)** | End Semester Examination covering all five syllabus units. |
| **Pattern 1 / Pattern 2** | `Pattern 1`: Part A (`10 x 2 = 20`) + Part B (`5 x 16 = 80`). `Pattern 2`: Part A (`10 x 2 = 20`) + Part B (`5 x 13 = 65`) + Part C (`1 x 15 = 15`). |
| **PSM 4** | Tesseract Page Segmentation Mode 4 (assumes a single column of text of variable sizes). |
| **WYSIWYG** | What You See Is What You Get; TipTap editor styled identically to PDF output via [paper.css](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/paper.css). |

### 1.4 References & Baseline Artifacts
- [build.gradle](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/build.gradle) — Backend dependencies and Java 17 toolchain configuration.
- [application.properties](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/application.properties) — Runtime database, Ollama, ChromaDB, timezone, and upload thresholds.
- [blueprints.json](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/blueprints.json) — Externalized blueprint definitions and validator quality thresholds.
- [bloom-verbs.properties](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/bloom-verbs.properties) — Rule-based Bloom cognitive taxonomy verb lists.
- [package.json](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/package.json) — Frontend Vite 8, React 19, TipTap 3, KaTeX, and GSAP manifest.

---

## 2. Overall Description

### 2.1 System Architecture & Context

```mermaid
flowchart LR
    subgraph Client ["Client Layer (React 19 + Vite 8)"]
        UI["Ink & Cobalt TopNavShell\nAuth / Admin / Faculty Portals"]
        Editor["ExamWizard Step 3\nTipTap + paperPagination.js\n+ paper.css + KaTeX"]
        PDF["examPdf.js\nUnified Print / PDF Pipeline"]
    end

    subgraph Backend ["Spring Boot 4.1.1 Backend (:8080)"]
        Controllers["REST Controllers\n/api/faculty, /api/courses, /api/exams,\n/api/exam, /api/historical-exams, /api/settings, /api/ocr"]
        Planning["Exam Pipeline\nBlueprintConfigService -> ExamPlannerService\n-> ExamSlotGeneratorService <-> InstructionParser\n-> ExamSlotValidatorService -> ComplianceReportService"]
        Archive["Historical Archive Pipeline\nImagePreprocessorService -> QuestionCropperService\n-> QuestionTaggingService -> ExamCodeService"]
    end

    subgraph External ["Local Data & AI Infrastructure"]
        PG[("PostgreSQL\nlocalhost:5432/nexusobe_db")]
        Ollama["Ollama LLM (:11434)\nphi3:mini (/api/chat)"]
        Chroma[("ChromaDB (:8000)\nnexus_historical_questions")]
        FS[("File Store\n./uploads/historical-exams")]
        Tess["Tess4J 5.10 + PDFBox\nsrc/main/resources/tessdata"]
    end

    UI -->|JSON / Multipart| Controllers
    Editor -->|Slot Edits / Saves| Controllers
    Editor -->|Clone Page Cards| PDF
    Controllers --> Planning
    Controllers --> Archive
    Controllers --> PG
    Planning --> Ollama
    Planning --> Chroma
    Archive --> Tess
    Archive --> FS
    Archive --> Chroma
    Archive --> Ollama
```

### 2.2 Product Functions Summary

| Subsystem | Core Capabilities |
| :--- | :--- |
| **Authentication & Multi-College Onboarding** | Multi-college Sign In (`/`), Register Institution (`/signup`), Role-based Admin/Faculty Portal Switcher (`/selector`), `AuthBrandPanel` shared animated cobalt hero. |
| **Admin Portal** | KPI Overview, Master-Detail Faculty Directory (gap-filling ID generation, role promotion, dept transfers, password resets), 5-Unit Curriculum Builder + OCR, Exam Header Config (custom logo, affiliation, Roll No. 1–15 / QP boxes 1–7), College & Department Settings. |
| **Historical Paper Archive** | Scanned PDF/Image normalization (Gaussian division + deskew), left-margin anchor detection & PNG cropping, manual interactive Crop Review Editor (drag/resize/add/delete/merge/renumber/re-tag/confirm-all), printable full-paper replica. |
| **AI Exam Generation Engine** | Deterministic blueprint planning from `blueprints.json`, last-3-year confirmed archive avoidance, async job execution (`POST /api/exam/generate-paper`), pure-Java quality validators, per-slot AI chat edits with self-check. |
| **Paper Coding, Editor & Export** | Canonical paper code generation (`ExamCodeService`), TipTap custom `SubPart`/`InlineMath`/`SlotDataTable` nodes, unsplittable `(a)/Or/(b)` block pagination, PDF preview tab, single-pipeline PDF download, Exit with unsaved-changes guard. |

### 2.3 User Classes & Role Hierarchy

| Role (`Faculty.role`) | Permitted Portals | Primary Responsibilities & Privileges |
| :--- | :--- | :--- |
| **`ROLE_ADMIN`** | Portal Selector, Admin Portal, Faculty Portal | Manages colleges, departments, faculty lifecycle, roles, exam header branding, courses/syllabi, historical paper uploads/crop reviews, and full exam authoring. |
| **`ROLE_HOD`** | Faculty Portal | Reviews department courses, drafts and completes question papers, exports PDFs. |
| **`ROLE_FACULTY`** | Faculty Portal | Configures and generates AI question papers, edits slots via TipTap or AI chat, audits CO/Bloom compliance, saves drafts, exports PDFs. |

### 2.4 Operating Environment & Fixed Stack Constraints
Nexus OBE operates on a fixed local-first architecture (no cloud LLM API keys or extra external Python/graph databases required):
- **Backend Runtime:** Java 17 LTS, Spring Boot `4.1.1`, Gradle Wrapper, Embedded Tomcat on port `8080`.
- **Database:** PostgreSQL listening on `localhost:5432` (`nexusobe_db`).
- **Local AI Inference:** Ollama listening on `localhost:11434` serving `phi3:mini` via `/api/chat` structured JSON output (`nemotronService`).
- **Vector Database (Optional/Recommended):** ChromaDB HTTP server on `localhost:8000` (collection `nexus_historical_questions`; falls back gracefully to Java cosine text similarity when offline).
- **OCR Engine:** Tess4J `5.10.0` + bundled `eng.traineddata` under `nexusobe/src/main/resources/tessdata`.
- **Frontend Client:** React `19.2.8`, Vite `8.2.2`, TipTap `3.31.3`, KaTeX `0.19.1`, GSAP `3.15.0`, Oxlint `1.79.0`.

### 2.5 Design & Operational Constraints
1. **Strict Black-on-White Exam Paper Invariant:** Regardless of the application UI theme (`Ink and Cobalt`), rendered exam papers, historical replicas, header previews, PDF previews, and PDF exports MUST render strictly `#000000` on `#FFFFFF` using `'Times New Roman', Times, serif` (`paper.css`).
2. **Timezone Correctness:** Exam date validation and paper code month/year formatting operate in configured zone `app.timezone=Asia/Kolkata` (`ExamCodeService`) on the backend and local `getFullYear()`/`getMonth()`/`getDate()` calendar formatting on the frontend (never UTC `toISOString()`).
3. **Zero Horizontal Scroll & Auth Viewport Fit:** Authentication routes fit within `100dvh` with no page scrollbar across `1920x928`, `1536x730`, and `1366x650`. Workspace views support `1920px`, `1366px`, and `1024px` without horizontal overflow.
4. **Pagination Integrity:** A question group `(a) + Or + (b)` or PART heading + first question must never be sliced across A4 page boundaries unless a single group exceeds one full A4 printable page.

---

## 3. Specific Requirements

### 3.1 External Interface Requirements

#### 3.1.1 User Interfaces & Design System (`Ink and Cobalt`)
Defined centrally as CSS custom properties in [index.css](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/index.css):
- **Palette Tokens:**
  - Surfaces & Text: `--canvas: #F4F6FA`, `--surface: #FFFFFF`, `--tint: #E8EDF7`, `--border: #DCE2EC`, `--text: #0B1324`, `--text-muted: #526079`.
  - Brand & Semantic: `--primary: #1D4ED8`, `--primary-edge: #142766`, `--accent: #F59E0B` (markers/highlights only), `--danger: #B42318`, `--success: #2F6B35`, `--warning-bg: #FFF0C2`, `--warning-text: #6A4600`.
  - Course Outcome Chips (white text): `--co1: #1D4ED8`, `--co2: #0F766E`, `--co3: #92600A`, `--co4: #9F1239`, `--co5: #475569`.
  - Bloom Level Scale: `--bloom-k1: #E3ECFD`, `--bloom-k2: #C2D3FA`, `--bloom-k3: #94B0F3`, `--bloom-k4: #1D4ED8`, `--bloom-k5: #1E3A9E`, `--bloom-k6: #142766`.
- **Typography:**
  - Display Headings & Greetings: `Fraunces` (`--font-serif`).
  - UI Body & Controls: `Inter` (`--font-body`).
  - Paper/Faculty Codes & Badges: `JetBrains Mono` (`--font-mono`).
- **Navigation Shell (`TopNavShell.jsx` & `CommandPalette.jsx`):**
  - Top floating pill navigation bar (`max-width: 1360px`) with geometric folded-`N` `NexusLogo`, centered portal navigation tabs with a sliding indicator, global search trigger (`Ctrl+K` / `Cmd+K` Command Palette), notifications slot, and profile menu containing portal switch and Sign Out.
  - Responsive drawer navigation below `1100px`.

#### 3.1.2 Software & AI Interfaces
- **Ollama Chat API (`NemotronService`):** Sends `POST` requests to `ollama.chat.url` (`http://localhost:11434/api/chat`) passing system/user messages, JSON Schema `"format"` objects for structured responses, `temperature` (`0.3` for generation, `0.1` for self-check), and part-specific token budgets (`partANumPredict: 200`, `partBNumPredict: 300`, `partCNumPredict: 400`).
- **ChromaDB API (`ChromaService`):** Connects to `chroma.api.url` (`http://localhost:8000`) maintaining collection `nexus_historical_questions` for cosine similarity deduplication and style retrieval. Uses Java character/token cosine similarity fallback seamlessly if ChromaDB is unavailable.

#### 3.1.3 REST API Interface Catalog

##### Faculty & Authentication (`/api/faculty`) — [FacultyController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/FacultyController.java)
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/faculty/login` | Authenticate `facultyId` + `password`; returns user profile + `role`. |
| `POST` | `/api/faculty/add` | Create faculty with auto-generated gap-filling `facultyId`. |
| `GET` | `/api/faculty/all` | Fetch complete faculty directory. |
| `PUT` | `/api/faculty/updateRole/{id}` | Promote/demote between `ROLE_ADMIN`, `ROLE_HOD`, `ROLE_FACULTY`. |
| `PUT` | `/api/faculty/update/{id}` | Update faculty `fullName` and `email`. |
| `PUT` | `/api/faculty/resetPassword/{id}` | Reset password to institutional default (`DeptCode + FacultyId`). |
| `PUT` | `/api/faculty/{id}/transfer` | Transfer to target department and compute new sequential ID. |
| `DELETE` | `/api/faculty/delete/{id}` | Delete faculty record. |
| `GET` | `/api/faculty/{id}/stats` | Return `FacultyStatsDTO` (`coursesAssigned`, `questionsContributed`, `examsDrafted`). |

##### Institution, Departments & Courses — [CollegeController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/CollegeController.java), [DepartmentController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/DepartmentController.java), [CourseController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/CourseController.java), [InstitutionSettingsController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/InstitutionSettingsController.java), [OcrController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/OcrController.java)
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `GET` / `POST` | `/api/college/register`, `/api/college/all` | Onboard new college + initial Admin user; list colleges. |
| `PUT` | `/api/college/update/{code}` | Update college legal name/metadata. |
| `GET` / `POST` / `PUT` / `DELETE` | `/api/department/{all,add,update/{code},delete/{code}}` | Manage academic departments. |
| `GET` / `POST` / `PUT` | `/api/courses/{all,{courseId},add,update/{courseId}}` | Manage courses enforcing strictly 5 `SyllabusUnit` entries and `partAMaxBloomLevel`. |
| `GET` / `PUT` / `POST` | `/api/settings` | Read/update institutional name, affiliation, logo file/URL, `rollNoBoxes` (1–15), `qpCodeBoxes` (1–7). |
| `POST` | `/api/ocr/extract` | Extract raw syllabus text from uploaded image using Tess4J (`eng.traineddata`). |

##### Historical Exam Archive & Crop Review (`/api/historical-exams`) — [HistoricalExamController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/HistoricalExamController.java)
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/historical-exams/upload` | Ingest PDF/Image, preprocess, crop questions, OCR per crop, auto-tag CO/Bloom, index in ChromaDB. |
| `GET` | `/api/historical-exams/course/{courseId}` | List all historical papers for a course ordered by year. |
| `GET` | `/api/historical-exams/{id}` | Retrieve single historical exam with questions and review metadata. |
| `GET` | `/api/historical-exams/questions/{id}/images/{index}` | Stream PNG crop (`image/png`) with path-traversal protection. |
| `GET` | `/api/historical-exams/{id}/pages/{n}` | Stream cleaned 1-based page image PNG (`image/png`). |
| `PUT` | `/api/historical-exams/questions/{id}/crops` | Replace crop bounding boxes, regenerate PNGs from cleaned pages, and re-OCR text. |
| `PUT` | `/api/historical-exams/questions/{id}` | Update `questionNumber`, `part`, `subChoice`, `marks`, `co`, `bloomLevel`, `tagStatus`, or `needsReview`. |
| `POST` | `/api/historical-exams/{examId}/questions` | Manually add a new cropped/un-cropped question box to an archived paper. |
| `DELETE` | `/api/historical-exams/questions/{id}` | Delete an erroneous historical question record. |
| `POST` | `/api/historical-exams/questions/{targetId}/merge/{sourceId}` | Merge multi-part / split question boxes into one question record. |
| `POST` | `/api/historical-exams/{examId}/retag` | Re-run CO/Bloom tagging without overwriting `CONFIRMED` tags. |
| `POST` | `/api/historical-exams/{examId}/confirm-all` | Bulk transition all `SUGGESTED` questions to `CONFIRMED`. |
| `PUT` | `/api/historical-exams/{examId}/review` | Toggle exam-level `needsReview` flag and reason. |
| `DELETE` | `/api/historical-exams/{id}` | Delete historical exam, its uploaded page/crop PNG directory, and ChromaDB vectors. |
| `GET` | `/api/historical-exams/similar` | Query top-K semantically similar historical questions for a topic. |

##### Exam Drafting, Planning & Persistence (`/api/exam` & `/api/exams`) — [ExamGenerationController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/ExamGenerationController.java), [ExamController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/ExamController.java)
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/exam/generate` | Single-part AI generation (`A`, `B`, or `C`); optionally assigns `Exam` ID & returns `X-Exam-Id` and `X-Paper-Code` headers. |
| `POST` | `/api/exam/generate-paper` | Validates `examDate >= today`, assigns canonical `paperCode`, builds plan, launches async full-paper generation job. |
| `GET` | `/api/exam/jobs/{id}` | Poll async job progress (`completedSlots`, `totalSlots`, `finishedSlots`, `complianceReport`, `html`, `paperCode`). |
| `POST` | `/api/exam/slot/edit` | Parse chat instruction via `InstructionParser`, regenerate target slot (or inspect if `checkOnly=true`), run validators + AI self-check, return Before/After & shape metadata. |
| `GET` | `/api/exam/{id}/plan` | Return persisted `ExamPlan` JSON. |
| `GET` | `/api/exam/{id}/compliance` | Return persisted `ComplianceReport` JSON. |
| `POST` | `/api/exams/add` | Save/update draft or `COMPLETED` exam (`saveAsCopy=true` forks new `paperCode`), storing HTML, plan, and compliance JSON. |
| `GET` | `/api/exams` & `/api/exams/teacher/{facultyId}` | List exams with optional `?q=` / `?paperCode=` search filtering. |
| `GET` / `DELETE` | `/api/exams/{id}` | Retrieve or delete saved exam. |

---

### 3.2 Functional Requirements

#### `FR-AUTH` Authentication & Multi-College Onboarding
- **`FR-AUTH-01` Shared Auth Workspace (`AuthBrandPanel`):** Both [Login.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/Login.jsx) and [SignUp.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/SignUp.jsx) share a persistent left brand panel featuring a layered cobalt gradient, static 4% inline-SVG noise texture, top-positioned white `NexusLogo`, `TechText` `"Nexus OBE"` wordmark assembly animation, and `StrokeText` cycling `"Intelligent"`, `"Effortless"`, `"Measurable"` (pausing cleanly when hidden or reduced-motion).
- **`FR-AUTH-02` Multi-College Isolation Pre-Login:** Login and Register pages MUST NOT fetch `/api/settings` or render any institution name/emblem before authentication succeeds.
- **`FR-AUTH-03` Portal Routing & UX Guards:** Supports autofocus on primary input, `Enter` submit, inline validation errors, password visibility toggle, Caps Lock warning, and automatic admin routing to `/selector` ([PortalSelector.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/PortalSelector.jsx)).

#### `FR-ADM` Administrative Governance
- **`FR-ADM-01` Dynamic ID Allocation:** `FacultyIdGeneratorService` scans existing IDs within `(collegeCode, departmentCode)` and assigns the lowest unused 3-digit integer suffix (`001`, `002`, ...) so deleted slots are cleanly reclaimed.
- **`FR-ADM-02` Department Transfer Re-Numbering:** Transferring a faculty member across departments automatically assigns a new `facultyId` in the destination department's sequence.
- **`FR-ADM-03` Exam Header Branding:** Admins configure Institution Name, Affiliation Tagline, custom emblem logo (warning if shorter side `< 300px` in [HeaderConfig.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/admin/HeaderConfig.jsx)), `rollNoBoxes` (1–15), and `qpCodeBoxes` (1–7) with a scaled A4 live preview (`ResizeObserver`).
- **`FR-ADM-04` 5-Unit Course Management:** Courses require strictly 5 `SyllabusUnit` objects and expose a configurable `partAMaxBloomLevel` (`K2` default or `K3` override) in [CourseBuilder.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/CourseBuilder.jsx).

#### `FR-HIST` Historical Question Paper Digitization & Review
- **`FR-HIST-01` Normalization & Deskewing:** [ImagePreprocessorService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ImagePreprocessorService.java) renders each PDF page at 200 DPI grayscale, divides pixel intensities by a Gaussian-blurred background (`sigma = 25`), and searches deskew angles `-3.0°` to `+3.0°` in `0.1°` increments via horizontal projection profile variance.
- **`FR-HIST-02` Structure-Aware Question Cropping:** [QuestionCropperService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/QuestionCropperService.java) invokes Tess4J at `RIL_TEXTLINE` (`PSM 4`), locates left-margin main numbers (`x < 0.17 * width`), `(b)` markers (`x < 0.21 * width`), centered `Or`, `PART A/B/C` headings (extracting marks e.g. `(5 x 13 = 65 marks)`), and page footers. Crops split cleanly along lowest-ink whitespace rows and combine multi-page continuations into one question's `cropsJson` image array.
- **`FR-HIST-03` Structural Anomaly Flagging:** Automatically sets `needsReview = true` with descriptive `reviewReason` if Part A does not contain 10 items, a `(a)` option lacks a matching `(b)`, sequence digits skip/misalign beyond a single OCR misread, `PART A` is missing, or a crop box violates min/max pixel bounds (`24px` height, `0.55` page ratio, `40` ink pixels).
- **`FR-HIST-04` Rule + AI Auto-Tagging:** [QuestionTaggingService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/QuestionTaggingService.java) determines Bloom level by matching verbs in [bloom-verbs.properties](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/bloom-verbs.properties) (selecting highest matching tier across sub-parts; calling Ollama only if no verb matches). Determines CO by prompting Ollama with all 5 unit titles/contents requiring strict JSON `{"unit": 1..5, "confidence": 0..1}` cross-checked against keyword overlap, flagging questions if confidence `< 0.7` or the two methods disagree. Tags default to `SUGGESTED` and preserve `CONFIRMED` values during `/retag`.
- **`FR-HIST-05` Crop Review UI & Persistent Uploads:** [CropReviewModal.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/CropReviewModal.jsx) allows admins to drag/resize crop overlays on cleaned page PNGs, add/delete/merge boxes, edit question number/CO/Bloom/marks, confirm all tags, and close strictly via explicit Close (`X`) controls. Active uploads persist per course across tab switches via `historicalUploadStore.js`.

#### `FR-PLAN` Deterministic Exam Blueprint Planner
- **`FR-PLAN-01` Configurable Blueprints (`blueprints.json`):** Supports `CAT-1`, `CAT-2`, and `END_SEM` across Pattern `1` (`10x2 + 5x16`) and Pattern `2` (`10x2 + 5x13 + 1x15`) with allowed sub-mark splits (`13 -> [13]|[7,6]|[8,5]`, `16 -> [16]|[8,8]|[10,6]`, `15 -> [15]|[8,7]`).
- **`FR-PLAN-02` Topic Selection & Historical Avoidance:** Splits syllabus units into clean topic phrases, filters archived questions to the last `historicalLookbackYears` (`3` years) with `tagStatus = CONFIRMED` only (ignoring `SUGGESTED`), ranks topics by ascending coverage, guarantees zero repeated topic phrases within one paper, ensures `(a)` and `(b)` get different topics from the same unit, and assigns two distinct `subtopics` (`PlannedSlot.subtopics`) whenever a slot is split.
- **`FR-PLAN-03` Cognitive Distribution Solver:** Assigns Bloom K-levels matching `(a)` and `(b)` identically and satisfying `K1+K2 <= 40%` and `K3+ >= 60%`. If blueprint constraints make exact targets infeasible, relaxes limits in deterministic `5%` increments and logs explanations in `ExamPlan.ruleRelaxations`.

#### `FR-GEN` Constrained Slot Generation, Validation & Chat Self-Check
- **`FR-GEN-01` Dynamic JSON Schema Prompts:** Uses [ExamSlotGeneratorService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ExamSlotGeneratorService.java) with separate strict Ollama JSON Schemas for single stems (`{stem, table}`) vs multi-subpart questions (`{subparts: [{text, marks}], table}`). Injects the 3 shortest `CONFIRMED` style examples from top-8 ChromaDB matches (or built-in Anna University seeds) and top-5 nearest past questions to avoid.
- **`FR-GEN-02` Pure-Java Quality Validator Chain:** [ExamSlotValidatorService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ExamSlotValidatorService.java) enforces:
  1. **Sanitization:** Strips accidental leading numbering (`(i)`, `a)`, `Q1.`) and inline mark annotations (`(8)`, `[7 marks]`).
  2. **Structural Integrity & Hygiene:** Rejects raw HTML tags, ASCII art tables, mixed alphanumeric garbage tokens, and non-empty `stem` alongside `subparts`.
  3. **Brevity & Sentence Discipline:** Enforces word limits (`Part A <= 15` soft / `20` hard, `1` sentence; `Part B single <= 30`, `subpart <= 18`; `Part C <= 25` single / `60` case) and no answer/definition leaks (`"is defined as"`, `"also known as"`, etc.).
  4. **Depth by Marks:** Rejects `13`/`15`/`16`-mark single questions under `14` words or opening with short-answer verbs (`Find`, `State`, `List`, `Define`, `Name`, `What`) unless a populated data table accompanies `Calculate`/`Find`/`Determine`/`Solve`.
  5. **No Pasted Headings:** Rejects colons outside `$...$` LaTeX, trailing heading nouns (`Overview`, `Introduction`, `Basics`, `Concepts`, `Fundamentals`), and cosine similarity `> 0.80` against unit/topic titles.
  6. **No Phantom Data & Numerical K3 Tables:** Rejects references like `"given data"`, `"table below"`, `"as shown"` when `table` is null; requires numerical `K3` prompts to supply a real table with `>= 3` rows (`numericalK3MinTableRows`).
  7. **Sub-part & Paper Variety:** Rejects split `(i)`/`(ii)` items sharing the same opening verb, `> 60%` stemmed word overlap, or `> 0.75` cosine similarity; limits Part B opening verb reuse to at most `3` occurrences across a paper.
  8. **De-duplication:** Flags cosine similarity `>= 0.82` against confirmed/recent archives and previously accepted slots in the same draft.
  Retries up to `3` times feeding exact failure reasons back to Ollama.
- **`FR-GEN-03` Deterministic Chat Instruction Parsing & AI Self-Check:**
  - [InstructionParser.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/InstructionParser.java) translates natural language requests (e.g., `"change 13 a to a single 16 mark question"`, `"make this a two part 8+8 in K4 with a table"`) into a `ParsedInstruction` (`shape: SINGLE | SPLIT | KEEP`, `marks`, `subMarks`, `kLevel`, flags).
  - Enforces `validateInstructionSatisfied` inside the retry loop AND performs one follow-up Ollama self-check (`{ok, reason}`) on chat edits after validators pass (retrying once if rejected).

#### `FR-CODE` Canonical Paper Coding & Date Validation
- **`FR-CODE-01` Paper Code Generation:** [ExamCodeService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ExamCodeService.java) formats unique codes as `{COURSECODE}-{CAT1|CAT2|ESE}-{MON}{YY}-{NN}` (e.g. `CS3352-CAT1-DEC26-01`, widening to 3 digits after `99`), querying existing prefix sequence inside a transaction with up to `3` unique-constraint retries.
- **`FR-CODE-02` Lifecycle Policy & Backfill:** `DRAFT` exams recompute prefix/sequence if `examDate` moves to another month/year; `COMPLETED` exams freeze their code. `ApplicationReadyEvent` backfills legacy exams missing compliant codes ordered chronologically.
- **`FR-CODE-03` Date Scheduling Policy:** Rejects past dates relative to `Asia/Kolkata`. Wizard Step 1 defaults to the next working day (skipping Sunday), offers `Today`, `Tomorrow`, and `Next Monday` chips, softens Sunday selection with a non-blocking notice, and requires `FN`/`AN` session selection.

#### `FR-EDIT` Exam Wizard, Unified Pagination & Export
- **`FR-EDIT-01` Top-Left Logo & Paper Header Layout:** Renders the stored original emblem (`26mm` height, aligned top-left flush with the table border) alongside top-right `Reg. No.` char boxes and single bordered `Question Paper Code : [ <paperCode> ]` row, full-width horizontally centered college block with symmetric `30mm` padding, three-column `Date / Time / Maximum` bar, and `spellcheck="false"` across both header and table `<th>` column headers.
- **`FR-EDIT-02` Live TipTap A4 Pagination:** [paperPagination.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/paperPagination.js) and [tiptapSlotExtensions.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/tiptapSlotExtensions.js) pack unsplittable `data-slot-group` blocks (`header`, `part-heading` keep-with-next, `(a) + Or + (b)`) into `210mm x 297mm` cards (`18mm` margins), injecting ProseMirror widget spacer decorations displaying page gap pills without mutating saved HTML.
- **`FR-EDIT-03` Custom TipTap Nodes:**
  - `SubPart`: Renders `(i)`/`(ii)` non-editable label, independently left/center/right-aligned inline content, and fixed right-aligned `(marks)` badge.
  - `InlineMath`: Atomic KaTeX node for `$...$` equations.
  - `SlotDataTable`: Structured nested table node serializing cleanly to bordered `<table>` HTML.
  - `SlotTableRow`: Locks `-or` rows via `lockOrRows` plugin so `"Or"` separators (with 1px top/bottom borders across `Q.No + Question` columns and `rowspan="3"` CO/K/Marks cells) stay intact.
- **`FR-EDIT-04` Interactive AI Proposal & Symmetry Sync:** [ExamChatPanel.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/ExamChatPanel.jsx) renders Before/After previews via `.nx-proposal-paper-preview`, displays `Instruction`, `Verb`, `Marks`, `Unique`, and `Topic` badges, provides an **"Apply the same shape to (b)"** checkbox (default ON on shape changes; flags mismatch if unchecked), and applies accepted updates + K/Marks cell updates atomically in TipTap history (`Ctrl+Z` undoable).
- **`FR-EDIT-05` PDF Preview, Export & Safe Exit:** The `PDF preview` tab and `Download PDF` ([examPdf.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/utils/examPdf.js)) clone paginated stage cards verbatim (naming prints using `paperCode`). Step 1–2 (`Exit to Dashboard`) and Step 3 (`Exit`) trigger `useConfirm` when `hasUnsavedChanges` is active.

---

### 3.3 Data Requirements & Schema Dictionary

```mermaid
erDiagram
    COLLEGES ||--o{ DEPARTMENTS : "contains"
    COLLEGES ||--o{ FACULTIES : "employs"
    COLLEGES ||--o{ COURSES : "offers"
    DEPARTMENTS ||--o{ FACULTIES : "assigns"
    FACULTIES ||--o{ EXAMS : "authors"
    FACULTIES ||--o{ QUESTIONS : "contributes"
    COURSES ||--o{ SYLLABUS_UNITS : "has 5 units"
    COURSES ||--o{ HISTORICAL_EXAMS : "archives"
    HISTORICAL_EXAMS ||--o{ HISTORICAL_QUESTIONS : "contains"

    EXAMS {
        bigint id PK
        varchar paper_code UK
        date exam_date
        varchar session
        varchar title
        varchar status
        varchar course_id
        text html_content
        text plan_json
        text generation_report_json
        boolean needs_review
        text review_reason
        timestamp created_at
        timestamp updated_at
        bigint faculty_ref_id FK
    }

    HISTORICAL_QUESTIONS {
        bigint id PK
        bigint historical_exam_id FK
        varchar question_number
        text text
        varchar part
        varchar co
        varchar bloom_level
        int marks
        varchar sub_choice
        text crops_json
        boolean needs_review
        text review_reason
        varchar tag_status
    }
```

| Table (`@Table`) | Entity Class | Key Columns & Constraints |
| :--- | :--- | :--- |
| `colleges` | [College.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/College.java) | `college_code` (PK), `college_name`. |
| `departments` | [Department.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Department.java) | `department_code` (PK), `department_name`, `college_code` (FK). |
| `faculties` | [Faculty.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Faculty.java) | `id` (PK), `faculty_id` (UK), `full_name`, `email` (UK), `password_hash`, `role`, `is_active`, `college` (FK), `department` (FK). |
| `courses` | [Course.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Course.java) | `course_id` (PK, 20), `course_name`, `part_a_max_bloom_level` (default `K2`), `college_code` (FK). |
| `syllabus_units` | [SyllabusUnit.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/SyllabusUnit.java) | `id` (PK), `unit_number` (1–5), `unit_title`, `content` (5000 chars), `course` (FK). |
| `exams` | [Exam.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Exam.java) | `id` (PK), `paper_code` (UK, indexed `idx_exams_paper_code`), `exam_date`, `session`, `title`, `status` (`DRAFT`/`COMPLETED`), `course_id`, `html_content` (TEXT), `plan_json` (TEXT), `generation_report_json` (TEXT), `needs_review`, `review_reason` (TEXT), `faculty_ref_id` (FK). |
| `historical_exams` | [HistoricalExam.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/HistoricalExam.java) | `id` (PK), `exam_year`, `exam_month`, `exam_date`, `qp_code`, `paper_code`, `title`, `pattern_type`, `raw_ocr_text` (TEXT), `page_count`, `needs_review`, `review_reason` (TEXT), `course_id` (FK). |
| `historical_questions` | [HistoricalQuestion.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/HistoricalQuestion.java) | `id` (PK), `historical_exam_id` (FK), `question_number`, `text` (TEXT), `part`, `co`, `bloom_level`, `marks`, `sub_choice`, `crops_json` (TEXT JSON array), `needs_review`, `review_reason` (TEXT), `tag_status` (`SUGGESTED`/`CONFIRMED`). |
| `institution_settings` | [InstitutionSettings.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/InstitutionSettings.java) | `id` (PK), `institution_name`, `affiliation_text`, `logo_url` (TEXT), `roll_no_boxes` (default `13`), `qp_code_boxes` (default `5`). |
| `questions` | [Question.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Question.java) | `id` (PK), `text`, `co`, `bloom_level`, `marks`, `faculty` (FK). |

---

### 3.4 Non-Functional Requirements

| ID | Category | Requirement |
| :--- | :--- | :--- |
| **`NFR-SEC-01`** | Security & Storage | File endpoints (`/images/{index}`, `/pages/{n}`, re-crop writes) normalize and assert resolved paths stay strictly under `app.uploads.dir`, returning HTTP `403 Forbidden` on path traversal attempts. |
| **`NFR-CON-01`** | Concurrency & Atomicity | `ExamCodeService.generate(...)` wraps sequence increment in Spring transaction boundaries retrying up to 3 times on `DataIntegrityViolationException`. Async generation runs via `CompletableFuture` on a bounded 2-thread executor pool (`ExamGenerationJobService`). |
| **`NFR-PERF-01`** | Rendering & Motion | Respects `prefers-reduced-motion`; `AuthBrandPanel` and animations pause/clear intervals when `document.hidden === true`. Scrollable Stage scaling uses debounced `ResizeObserver`. |
| **`NFR-ACC-01`** | Accessibility & Contrast | Light/dark token pairings enforce WCAG AA `>= 4.5:1` text contrast. Focus rings visible (`--primary`), drawers/dialogs close with `Esc`, exam headers/table columns set `spellcheck="false"`. |
| **`NFR-REL-01`** | Fault Tolerance | Absence of ChromaDB degrades gracefully to built-in Java TF-IDF/cosine similarity (`ChromaService.computeTextSimilarity`). Exam regeneration keeps failed validation slots editable and surfaced in `ExamCompliancePanel` rather than crashing the paper. |

---

## 4. Codebase Architecture & Module Inventory

### 4.1 Repository Structure

```text
Nexus/
├── nexusobe/                                   # Spring Boot 4.1.1 / Java 17 Backend
│   ├── src/main/java/com/nandhatech/nexusobe/
│   │   ├── config/                             # DatabaseSeeder
│   │   ├── controller/                         # College, Course, Department, Exam, ExamGeneration,
│   │   │                                       # Faculty, HistoricalExam, InstitutionSettings, Ocr
│   │   ├── dto/                                # FacultyStatsDTO, exam/ExamPlanModels
│   │   ├── model/                              # College, Course, Department, Exam, Faculty,
│   │   │                                       # HistoricalExam, HistoricalQuestion, InstitutionSettings,
│   │   │                                       # Question, SyllabusUnit
│   │   ├── repository/                         # Spring Data JPA repositories for all entities
│   │   └── service/                            # BlueprintConfigService, ChromaService, CollegeService,
│   │                                           # ComplianceReportService, DepartmentService, ExamCodeService,
│   │                                           # ExamGenerationJobService, ExamPlannerService,
│   │                                           # ExamSlotGeneratorService, ExamSlotValidatorService,
│   │                                           # ExamTemplateBuilder, FacultyIdGeneratorService, FacultyService,
│   │                                           # HistoricalExamService, ImagePreprocessorService,
│   │                                           # InstitutionSettingsService, InstructionParser,
│   │                                           # NemotronService, QuestionCropperService, QuestionTaggingService
│   ├── src/main/resources/
│   │   ├── application.properties              # Postgres, Ollama, Chroma, Upload & Timezone settings
│   │   ├── blueprints.json                     # CAT-1, CAT-2, END_SEM blueprints & validator thresholds
│   │   ├── bloom-verbs.properties              # K1–K6 rule verb definitions
│   │   └── tessdata/                           # Tesseract OCR language traineddata
│   └── src/test/java/com/nandhatech/nexusobe/
│       ├── ExamPlannerAndValidatorUnitTest.java
│       ├── ExamCodeAndDateUnitTest.java
│       └── FacultySeederTest.java
├── frontend/                                   # React 19 + Vite 8 Frontend
│   ├── public/                                 # Static assets & Cobalt N favicon
│   └── src/
│       ├── components/
│       │   ├── exam/                           # ExamChatPanel, ExamCompliancePanel, paper.css,
│       │   │                                   # paperPagination.js, slotHelpers.js, tiptapSlotExtensions.js
│       │   ├── AdminLayout.jsx
│       │   ├── AuthBrandPanel.jsx
│       │   ├── BlurText.jsx / BlurText.css
│       │   ├── CommandPalette.jsx
│       │   ├── CountUp.jsx
│       │   ├── CropReviewModal.jsx
│       │   ├── FacultyLayout.jsx
│       │   ├── HistoricalPapersArchive.jsx
│       │   ├── NexusLogo.jsx
│       │   ├── Notifications.jsx
│       │   ├── PageHeader.jsx
│       │   ├── ProtectedRoute.jsx
│       │   ├── Skeleton.jsx
│       │   ├── SpotlightCard.jsx / SpotlightCard.css
│       │   ├── StatePanel.jsx
│       │   ├── StrokeText.jsx / StrokeText.css
│       │   ├── TechText.jsx / TechText.css
│       │   └── TopNavShell.jsx
│       ├── context/SettingsContext.jsx
│       ├── pages/
│       │   ├── admin/HeaderConfig.jsx
│       │   ├── faculty/ (ExamGenerator.jsx, ExamWizard.jsx, FacultyDashboard.jsx)
│       │   └── (CollegeSettings.jsx, CourseBuilder.jsx, Dashboard.jsx,
│       │        Login.jsx, PortalSelector.jsx, SignUp.jsx, UserManagement.jsx)
│       └── utils/ (examPdf.js, historicalUploadStore.js)
├── docs/parser/                                # Sample exam PDFs & cropping reference prototype
├── start_all.bat                               # Starts Postgres/Ollama/Chroma check + Backend + Frontend
├── start_backend.bat                           # Terminates stale :8080 PIDs and executes gradlew.bat bootRun
└── start_frontend.bat                          # Ensures npm packages and runs Vite dev server (:5173)
```

### 4.2 Backend Subsystem Breakdown (`nexusobe/`)
1. **Plan & Rule Engine (`BlueprintConfigService`, `ExamPlannerService`, `ExamPlanModels`):**
   - Deserializes [blueprints.json](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/blueprints.json) into `BlueprintRules` and `BlueprintDef`.
   - Deterministically slices syllabus units, respects CAT-1 (`FIRST`) / CAT-2 (`SECOND`) Unit III halves, pairs COs and subMarks symmetrically, selects distinct `subtopics` per split slot, and solves the 40%/60% Bloom constraint.
2. **Slot Generation & Verification (`ExamSlotGeneratorService`, `ExamSlotValidatorService`, `InstructionParser`, `NemotronService`):**
   - Generates per-slot JSON payloads via structured `/api/chat` schemas, runs rule validation (`Depth by marks`, `No pasted headings`, `No phantom data`, `Numerical K3 table >= 3 rows`, `Split subtopic overlap`, `Part B verb cap`, `Duplicate threshold`), retries up to 3 times with structured failure feedback, and runs chat self-check verification.
3. **Paper Lifecycle & Template Engine (`ExamTemplateBuilder`, `ExamCodeService`, `ExamGenerationJobService`, `ComplianceReportService`):**
   - Builds HTML paper header (top-left `26mm` logo, top-right Reg. No. + single QP code box) and question table (`colspan="2"` `"Or"` rows, `rowspan="3"` CO/K/Marks, `spellcheck="false"` headers).
   - Manages asynchronous multi-slot job execution and computes per-slot / paper-wide `ComplianceReport` metrics.
4. **Historical Archiving (`HistoricalExamService`, `ImagePreprocessorService`, `QuestionCropperService`, `QuestionTaggingService`, `ChromaService`):**
   - Stores cleaned page images and question PNGs under `app.uploads.dir` (`./uploads/historical-exams/exam_{id}/`), links crop JSON metadata on `HistoricalQuestion`, tags Bloom & CO with `SUGGESTED`/`CONFIRMED` state, and synchronizes embeddings with ChromaDB.

### 4.3 Frontend Subsystem Breakdown (`frontend/`)
1. **Paper Layout & Pagination Engine:**
   - [paper.css](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/paper.css) defines shared `@page`, A4 card geometry (`210mm x 297mm`, `18mm` padding), header layout, `9%/64%/9%/9%/9%` fixed table grid, `SubPart` flex rows, nested `nx-slot-subtable`, and print media isolation.
   - [paperPagination.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/paperPagination.js) computes block heights (`header`, `part-heading`, `data-slot-group`) and emits ProseMirror spacing decorations matching exported A4 breaks 1-to-1.
   - [examPdf.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/utils/examPdf.js) renders KaTeX math (`renderLatexInHtml`) and opens clean print/PDF views from cloned page cards (`downloadExamPdfFromStage`, `exportPaginatedPagesToPdf`).
2. **Exam Wizard & AI Workspace:**
   - [ExamWizard.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/faculty/ExamWizard.jsx) orchestrates Step 1 (Configure + local non-past Date/Session validation), Step 2 (Per-Part & Async Full-Paper Generation), and Step 3 (Full-height Two-Pane Editor/PDF Preview + `ExamChatPanel` + `ExamCompliancePanel` + `Exit` confirmation workflow).
   - [slotHelpers.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/slotHelpers.js) extracts slot JSON/text from TipTap rows, dispatches single-transaction row + K/Marks updates (`replaceSlotInEditor`), and computes live client-side compliance (`computeLiveCompliance`).

---

## 5. Configuration, Infrastructure & Verification

### 5.1 Configuration Files
- **[application.properties](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/application.properties):**
  - Database: `jdbc:postgresql://localhost:5432/nexusobe_db` (Hibernate `ddl-auto=update`), `app.timezone=Asia/Kolkata`.
  - AI & Vector DB: `ollama.chat.url=http://localhost:11434/api/chat`, `ollama.model=phi3:mini`, `chroma.api.url=http://localhost:8000`.
  - Generation limits: `exam.generation.temperature=0.3`, `exam.generation.max-retries=3`, `exam.duplicate.threshold=0.82`, `exam.parta.max-words=15`, `exam.parta.max-sentences=1`.
  - Storage: `app.uploads.dir=./uploads/historical-exams`, multipart max `10MB` file / `15MB` request.
- **[blueprints.json](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/blueprints.json):** Stores `rules` (`partBLongAnswerMinWords: 14`, `maxHeadingSimilarity: 0.80`, `numericalK3MinTableRows: 3`, `maxSubpartSimilarity: 0.75`, `partBMaxSameVerbCount: 3`, etc.), `seedStyleExamples`, `subMarksOptions`, and full `CAT-1`/`CAT-2`/`END_SEM` slot maps.

### 5.2 Windows Launch Scripts & Local Services
- **[start_all.bat](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/start_all.bat):**
  1. Checks/starts Windows PostgreSQL service on port `5432`.
  2. Checks/launches `ollama serve` on port `11434`.
  3. Checks/launches `chroma run --path "%~dp0chroma_db" --port 8000` (if `chroma` CLI is installed).
  4. Launches [start_backend.bat](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/start_backend.bat) and polls port `8080` up to 90 seconds.
  5. Launches [start_frontend.bat](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/start_frontend.bat) on port `5173`.

### 5.3 Pre-Seeded Test Data
Populated automatically when college `7321` is absent via `DatabaseSeeder` (password format `DepartmentCode + FacultyId`):

| Role | Faculty ID | Department | Default Password |
| :--- | :--- | :--- | :--- |
| **Admin** | `7321CSE001` | CSE (`104`) | `1047321CSE001` |
| **Faculty** | `7321CSE002` | CSE (`104`) | `1047321CSE002` |
| **Admin** | `7321EEE001` | EEE (`103`) | `1037321EEE001` |
| **Admin** | `7321ECE001` | ECE (`106`) | `1067321ECE001` |
| **Admin** | `7321IT001` | IT (`107`) | `1077321IT001` |
| **Admin** | `7321AID001` | AI & DS (`105`) | `1057321AID001` |

### 5.4 Automated Test Suites & Build Verification
- **Backend Unit Tests:**
  - `ExamPlannerAndValidatorUnitTest`: Verifies all 6 blueprint combinations, confirmed-vs-suggested 3-year lookback, 5% Bloom relaxation steps, duplicate similarity calibration, brevity/answer-leak/sanitizer rules, `InstructionParser`, depth-by-marks, no-pasted-headings, phantom-data/numerical-K3 table rules, split subtopics, and top-left logo header HTML.
  - `ExamCodeAndDateUnitTest`: Verifies `{COURSE}-{TYPE}-{MON}{YY}-{NN}` sequence generation, 3-digit widening, draft vs completed code policy, legacy backfill, and `Asia/Kolkata` date validation.
  - `FacultySeederTest`: Verifies institutional seeding integrity.
- **Verification Commands:**
  - Backend: `.\gradlew.bat test` (in `nexusobe/`)
  - Frontend: `npm run build` & `npm run lint` (in `frontend/`)

---

## 6. Requirements Traceability Matrix & Roadmap

### 6.1 Traceability Matrix

| SRS Requirement | Primary Backend Components | Primary Frontend Components | API Endpoints |
| :--- | :--- | :--- | :--- |
| **`FR-AUTH-*`** | `FacultyService`, `CollegeController` | `Login.jsx`, `SignUp.jsx`, `AuthBrandPanel.jsx`, `PortalSelector.jsx` | `/api/faculty/login`, `/api/college/register` |
| **`FR-ADM-*`** | `FacultyIdGeneratorService`, `CourseController`, `InstitutionSettingsService`, `OcrController` | `UserManagement.jsx`, `CourseBuilder.jsx`, `HeaderConfig.jsx`, `CollegeSettings.jsx` | `/api/faculty/*`, `/api/courses/*`, `/api/settings`, `/api/ocr/extract` |
| **`FR-HIST-*`** | `HistoricalExamService`, `ImagePreprocessorService`, `QuestionCropperService`, `QuestionTaggingService`, `ChromaService` | `HistoricalPapersArchive.jsx`, `CropReviewModal.jsx`, `historicalUploadStore.js` | `/api/historical-exams/*` |
| **`FR-PLAN-*`** | `BlueprintConfigService`, `ExamPlannerService`, `ExamPlanModels` | `ExamWizard.jsx` (Steps 1–2) | `/api/exam/generate-paper`, `/api/exam/{id}/plan` |
| **`FR-GEN-*`** | `ExamSlotGeneratorService`, `ExamSlotValidatorService`, `InstructionParser`, `NemotronService`, `ComplianceReportService` | `ExamChatPanel.jsx`, `ExamCompliancePanel.jsx`, `ExamWizard.jsx` (Step 3) | `/api/exam/slot/edit`, `/api/exam/generate`, `/api/exam/{id}/compliance` |
| **`FR-CODE-*`** | `ExamCodeService`, `ExamController`, `ExamGenerationController` | `ExamWizard.jsx`, `FacultyDashboard.jsx` | `/api/exams/add`, `/api/exams`, `/api/exam/generate-paper` |
| **`FR-EDIT-*`** | `ExamTemplateBuilder` | `paper.css`, `paperPagination.js`, `tiptapSlotExtensions.js`, `slotHelpers.js`, `examPdf.js`, `ExamWizard.jsx` | `/api/exams/{id}` |

### 6.2 Future Engineering Roadmap
1. **Curated Question Bank Publishing:** Promote validated historical crops and faculty-edited exam slots directly into the searchable `Question Bank` tab (`questions` entity) with click-to-insert into `ExamWizard`.
2. **CO–PO Direct Attainment Analytics:** Compute cohort CO and PO attainment matrices from student assessment marks mapped to persisted `plan_json` and `paper_code`.
3. **Spring Security & Token Authentication:** Upgrade credential validation in `FacultyService` with salted BCrypt hashes and stateless JWT bearer authentication.
4. **Native Server-Side DOCX/PDF Export:** Add direct Apache POI `.docx` and headless server-side PDF rendering alongside the unified browser print-card exporter.
