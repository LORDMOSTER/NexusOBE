# Nexus OBE — Software Requirements Specification (SRS) & Technical Architecture

| Metadata Field | Value |
| :--- | :--- |
| **Document ID** | `NEXUS-OBE-SRS-4.0` |
| **Version** | `4.0.0` (Updated: December 2026) |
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
2. **Lossless Async Archiving of Previous Question Papers:** Queues multi-PDF uploads onto a bounded background executor (`ArchiveJobService`), runs a fast low-DPI structural preview (`PaperStructureParser` + `StructureCheckModal`), normalizes/deskews pages (`ImagePreprocessorService`), crops per-question PNG regions (`QuestionCropperService`), OCRs and batch-tags Bloom taxonomy (`K1–K6`) and Course Outcomes (`CO1–CO5`) in a single Ollama request (`QuestionTaggingService`), indexes vectors in ChromaDB, and supports interactive crop/tag editing plus safe batch confirmation (`CropReviewModal`, `ConfirmAllResult`).
3. **Config-Gated Exam Planning & AI Synthesis:** Validates every configuration field deterministically before any LLM invocation (`ExamConfigValidator` + `examConfigRules.js`), builds deterministic exam blueprints (`ExamPlannerService`), generates constrained JSON per part (`A`, `B`, and `C` when Pattern 2) via local Ollama (`ExamSlotGeneratorService`), enforces pure-Java quality validators (`ExamSlotValidatorService`), and tracks compliance (`ComplianceReportService`).
4. **Canonical Paper Coding, Scheduling & Safe Draft Sessions:** Enforces `Asia/Kolkata` non-past scheduling and unique audit codes (`{COURSE}-{CAT1|CAT2|ESE}-{MON}{YY}-{NN}` via `ExamCodeService`), prevents empty `"Untitled Subject"` drafts (`DraftCleanupService`), protects concurrent review edits with a 90-second heartbeat lock + JPA `@Version` optimistic autosave, and isolates AI chat histories per paper (`ExamChatMessage`).
5. **Single-Source WYSIWYG Editing, Copilot Refinement & Paginated Export:** Pairs a locked focus-mode TipTap A4 paginated editor (black-on-white `paper.css` + ProseMirror decoration page breaks) with a targeted AI chat copilot (`ExamChatPanel`), self-checked slot instructions (`InstructionParser`), a single-query Faculty Dashboard (`DashboardController`), and identical browser-print PDF export (`examPdf.js`).

### 1.3 Definitions, Acronyms & Abbreviations

| Term | Definition |
| :--- | :--- |
| **OBE** | Outcome-Based Education; curriculum and assessment aligned to Course Outcomes (COs). |
| **CO / PO** | Course Outcome (`CO1`–`CO5`) and Program Outcome (`PO`). |
| **Bloom's Taxonomy (`K1–K6`)** | Cognitive rigor tiers: `K1` Remember, `K2` Understand, `K3` Apply, `K4` Analyze, `K5` Evaluate, `K6` Create. |
| **CAT-1 / CAT-2** | Continuous Assessment Tests covering Units I–III (`FIRST` half) and Units III (`SECOND` half)–V respectively. |
| **ESE (`END_SEM`)** | End Semester Examination covering all five syllabus units. |
| **Pattern 1 / Pattern 2** | `Pattern 1`: Part A (`10 x 2 = 20`) + Part B (`5 x 16 = 80`). `Pattern 2`: Part A (`10 x 2 = 20`) + Part B (`5 x 13 = 65`) + Part C (`1 x 15 = 15`). |
| **PSM 4 / PSM 6** | Tesseract Page Segmentation Modes: `4` for single-column line detection during cropping, `6` for cropped region OCR. |
| **WYSIWYG** | What You See Is What You Get; TipTap editor styled identically to PDF output via [paper.css](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/paper.css). |

### 1.4 References & Baseline Artifacts
- [build.gradle](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/build.gradle) — Backend dependencies (`spring-boot-starter-validation`, JPA, PostgreSQL, PDFBox, Tess4J) and Java 17 toolchain configuration.
- [application.properties](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/application.properties) — Database, Ollama, ChromaDB, archive worker pool, draft cleanup, feature flag, timezone, and upload thresholds.
- [blueprints.json](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/blueprints.json) — Externalized blueprint definitions and validator quality thresholds.
- [bloom-verbs.properties](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/bloom-verbs.properties) — Rule-based Bloom cognitive taxonomy verb lists (`K1–K6`).
- [package.json](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/package.json) — Frontend Vite 8, React 19, TipTap 3, KaTeX, and GSAP manifest.

---

## 2. Overall Description

### 2.1 System Architecture & Context

```mermaid
flowchart LR
    subgraph Client ["Client Layer (React 19 + Vite 8)"]
        UI["Ink & Cobalt TopNavShell\nAuth / Admin / FacultyDashboard"]
        ArchiveUI["HistoricalPapersArchive + StructureCheckModal\n+ CropReviewModal + Compact Round UploadQueueTray"]
        Editor["ExamWizard (4-Step Focus Flow)\nTipTap + paperPagination.js + paper.css + KaTeX"]
        PDF["examPdf.js\nUnified Print / PDF Pipeline"]
    end

    subgraph Backend ["Spring Boot 4.1.1 Backend (:8080)"]
        Controllers["REST Controllers\n/api/faculty, /api/courses, /api/exams, /api/exam,\n/api/historical-exams, /api/dashboard, /api/config, /api/settings"]
        Planning["Exam Pipeline\nExamConfigValidator -> BlueprintConfigService -> ExamPlannerService\n-> ExamSlotGeneratorService <-> InstructionParser\n-> ExamSlotValidatorService -> ComplianceReportService"]
        Archive["Historical Archive Pipeline\nArchiveJobService (archiveExecutor) -> PaperStructureParser\n-> ImagePreprocessorService -> QuestionCropperService\n-> QuestionTaggingService -> ExamCodeService"]
    end

    subgraph External ["Local Data & AI Infrastructure"]
        PG[("PostgreSQL\nlocalhost:5432/nexusobe_db")]
        Ollama["Ollama LLM (:11434)\nphi3:mini (/api/chat)"]
        Chroma[("ChromaDB (:8000)\nnexus_historical_questions")]
        FS[("File Store\n./uploads/historical-exams")]
        Tess["Tess4J 5.10 + PDFBox\nsrc/main/resources/tessdata"]
    end

    UI -->|JSON / Feature Flags / Projection| Controllers
    ArchiveUI -->|Multipart Jobs / Structure Check / Crop Review| Controllers
    Editor -->|Config Check / Part Gen / Autosave / Lock / Chat| Controllers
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
| **Async Historical Paper Archive** | Multi-PDF background `ArchiveJob` queue with live progress, pre-crop `StructureCheckModal` confirmation, normalized/deskewed page & question PNG cropping, batch Ollama CO/Bloom tagging, interactive `CropReviewModal` (drag/resize/draw/add/delete/merge/re-tag/`Confirm all`/`Mark Reviewed`), compact floating round `UploadQueueTray` (only visible outside the active upload area), printable full-paper replica. |
| **Faculty Dashboard & Feature Flags** | Single-query dashboard projection (`/api/dashboard/faculty`) with KPI strip, Due Soon / Stale Draft attention banner, filter bar, draft/completed paper cards with Duplicate/Download/Delete actions, and runtime feature flags hiding unfinished `Question Bank` and `My Courses` modules behind `404` gates. |
| **AI Exam Generation & Locked Review Studio** | Shared client/server config gating (`HTTP 422`), session-stored configuration avoiding empty drafts, daily `02:00 IST` stale-draft cleanup, per-part AI generation (`A`, `B`, `C` with rotating status phrases & percentage bar in `AuroraOrb`), deterministic blueprint planner, pure-Java quality validators, 4-step locked Review Studio with 90s edit lock, 30s optimistic autosave (`HTTP 409`/`423`), per-paper DB chat history (`ExamChatPanel`), unified pagination (`paperPagination.js`), and identical PDF export (`examPdf.js`). |

### 2.3 User Classes & Role Hierarchy

| Role (`Faculty.role`) | Permitted Portals | Primary Responsibilities & Privileges |
| :--- | :--- | :--- |
| **`ROLE_ADMIN`** | Portal Selector, Admin Portal, Faculty Portal | Manages colleges, departments, faculty lifecycle, roles, exam header branding, courses/syllabi, async historical paper archive jobs, crop/tag review, and full exam authoring. |
| **`ROLE_HOD`** | Faculty Portal (plus archive job permissions) | Reviews department courses, queues/reviews historical papers (when permitted), drafts and completes question papers, exports PDFs. |
| **`ROLE_FACULTY`** | Faculty Portal | Configures and generates AI question papers, edits slots inside the locked Review Studio via TipTap or per-paper AI chat, audits CO/Bloom compliance, saves drafts, duplicates configs, exports PDFs. |

### 2.4 Operating Environment & Fixed Stack Constraints
Nexus OBE operates on a fixed local-first architecture (no cloud LLM API keys or extra external Python/graph databases required):
- **Backend Runtime:** Java 17 LTS, Spring Boot `4.1.1`, Gradle Wrapper, Embedded Tomcat on port `8080`, `@EnableAsync` + `@EnableScheduling`.
- **Database:** PostgreSQL listening on `localhost:5432` (`nexusobe_db`).
- **Local AI Inference:** Ollama listening on `localhost:11434` serving `phi3:mini` via `/api/chat` structured JSON output (`NemotronService`).
- **Vector Database (Optional/Recommended):** ChromaDB HTTP server on `localhost:8000` (collection `nexus_historical_questions`; degrades gracefully to Java cosine text similarity when offline).
- **OCR Engine:** Tess4J `5.10.0` + bundled `eng.traineddata` under `nexusobe/src/main/resources/tessdata`.
- **Frontend Client:** React `19.2.8`, Vite `8.2.2`, TipTap `3.31.3`, KaTeX `0.19.1`, GSAP `3.15.0`, Oxlint `1.79.0`.

### 2.5 Design & Operational Constraints
1. **Strict Black-on-White Exam Paper Invariant:** Regardless of the application UI theme (`Ink and Cobalt`), rendered exam papers, historical replicas, header previews, PDF previews, and PDF exports MUST render strictly `#000000` on `#FFFFFF` using `'Times New Roman', Times, serif` (`paper.css`).
2. **Timezone Correctness:** Exam date validation, `DraftCleanupService`, `DashboardController` countdowns, and paper code month/year formatting operate in configured zone `app.timezone=Asia/Kolkata` (`ExamCodeService`) on the backend and local calendar formatting on the frontend.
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
- **Typography:** Display Headings & Greetings in `Fraunces` (`--font-serif`), UI Body & Controls in `Inter` (`--font-body`), Paper/Faculty Codes & Badges in `JetBrains Mono` (`--font-mono`).
- **Navigation Shell (`TopNavShell.jsx` & `CommandPalette.jsx`):**
  - Floating white pill top bar (`max-width: 1360px`) with geometric folded-`N` `NexusLogo`, centered portal navigation tabs with a sliding indicator (Faculty portal renders clean `Dashboard` and `Generate Exam` tabs without amber badge clutter, hiding feature-flagged tabs), `Ctrl+K` / `Cmd+K` Command Palette, notifications slot, and profile menu.
  - When Step 3 Review Focus Mode is active (`reviewFocusMode === true`), `TopNavShell` dims (`opacity: 0.35`, `pointerEvents: none`, `aria-disabled="true"`), disabling tab switching and `Ctrl+K`.

#### 3.1.2 Software & AI Interfaces
- **Ollama Chat API (`NemotronService`):** Sends `POST` requests to `ollama.chat.url` (`http://localhost:11434/api/chat`) passing system/user messages, JSON Schema `"format"` objects for structured responses, `temperature` (`0.3` for generation, `0.1` for self-check), and part-specific token budgets (`partANumPredict: 200`, `partBNumPredict: 300`, `partCNumPredict: 400`). Also serves batched whole-paper historical question tagging.
- **ChromaDB API (`ChromaService`):** Connects to `chroma.api.url` (`http://localhost:8000`) maintaining collection `nexus_historical_questions` for cosine similarity deduplication and style retrieval. Degrades gracefully to Java cosine similarity when offline.

#### 3.1.3 REST API Interface Catalog

##### Faculty, Config & Dashboard (`/api/faculty`, `/api/config`, `/api/dashboard`) — [FacultyController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/FacultyController.java), [ConfigController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/ConfigController.java), [FeatureFlaggedController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/FeatureFlaggedController.java), [DashboardController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/DashboardController.java)
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/faculty/login` | Authenticate `facultyId` + `password`; returns user profile + `role`. |
| `POST` / `GET` / `PUT` / `DELETE` | `/api/faculty/{add,all,updateRole/{id},update/{id},resetPassword/{id},{id}/transfer,delete/{id},{id}/stats}` | Full faculty CRUD, gap-filling ID allocation, role updates, transfers, and statistics. |
| `GET` | `/api/config/features` | Return `{ questionBank, courseAllocation }` boolean feature flags (`nexus.features.*`). |
| `GET` | `/api/question-bank/**`, `/api/course-allocation/**` | Feature-flagged endpoints returning HTTP `404` when disabled in configuration. |
| `GET` | `/api/dashboard/faculty` | Single-query projection returning `{ kpis, attention, papers: { items, page, size, total } }` scoped to signed-in faculty with status/course/examType/`q` filters. |

##### Institution, Departments & Courses — [CollegeController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/CollegeController.java), [DepartmentController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/DepartmentController.java), [CourseController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/CourseController.java), [InstitutionSettingsController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/InstitutionSettingsController.java), [OcrController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/OcrController.java)
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `GET` / `POST` / `PUT` | `/api/college/{register,all,update/{code}}` | Multi-college onboarding and updates. |
| `GET` / `POST` / `PUT` / `DELETE` | `/api/department/{all,add,update/{code},delete/{code}}` | Manage academic departments. |
| `GET` / `POST` / `PUT` | `/api/courses/{all,{courseId},add,update/{courseId}}` | Manage courses enforcing strictly 5 `SyllabusUnit` entries and `partAMaxBloomLevel`. |
| `GET` / `PUT` / `POST` | `/api/settings` | Read/update institutional name, affiliation, logo file/URL, `rollNoBoxes` (1–15), `qpCodeBoxes` (1–7). |
| `POST` | `/api/ocr/extract` | Extract raw syllabus text from uploaded image using Tess4J (`eng.traineddata`). |

##### Historical Exam Archive, Async Queue & Crop Review (`/api/historical-exams`) — [HistoricalExamController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/HistoricalExamController.java)
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/historical-exams/jobs` & `/upload` | Enqueue one or multiple PDFs/scans onto `archiveExecutor`; returns HTTP `202` with `jobIds`. |
| `GET` | `/api/historical-exams/jobs` & `/jobs/{id}` | List user jobs (newest first, supports `?activeOnly=true` so old terminal history never auto-loads) or inspect single job progress. |
| `POST` | `/api/historical-exams/jobs/{id}/confirm-structure`, `/skip-confirmation`, `/cancel`, `/retry` | Confirm/edit detected sections before high-DPI cropping, skip confirmation, cancel active jobs, or retry failed jobs. |
| `DELETE` | `/api/historical-exams/jobs/{id}` & `/jobs/finished` | Permanently dismiss a finished/failed job or clear all terminal jobs for the user (cleaning temporary job directories). |
| `GET` | `/api/historical-exams/course/{courseId}` & `/{id}` | List archived papers for a course or retrieve a single paper with sorted questions. |
| `GET` | `/api/historical-exams/questions/{id}/images/{index}` & `/{id}/pages/{n}` | Stream cropped question PNG or cleaned 1-based page PNG (`image/png`) with path-traversal protection. |
| `PUT` / `POST` / `DELETE` | `/api/historical-exams/questions/{id}/crops`, `/questions/{id}`, `/{examId}/questions`, `/questions/{targetId}/merge/{sourceId}` | Edit crop boxes + re-OCR, edit question metadata (`marks`, `co`, `bloomLevel`, `tagStatus`, `needsReview`), add/delete/merge questions. |
| `POST` | `/api/historical-exams/{examId}/retag` & `/{examId}/confirm-all` | Re-tag non-`CONFIRMED` items; batch-confirm `SUGGESTED` questions (honoring `onlyHighConfidence`, returning `{ confirmed, skipped, exam }`). |
| `PUT` / `DELETE` | `/api/historical-exams/{examId}/review` & `/{id}` | Toggle/clear exam & question review flags (`Mark Reviewed`) or delete an archived paper + linked queue jobs + upload dir + ChromaDB vectors. |
| `GET` | `/api/historical-exams/similar` | Query top-K semantically similar historical questions for a topic. |

##### Exam Drafting, Validation, Session Locks, Chat & Persistence (`/api/exam` & `/api/exams`) — [ExamGenerationController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/ExamGenerationController.java), [ExamController.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/ExamController.java)
| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `GET` | `/api/exam/course-readiness/{courseId}` | Inspect unit completeness and count of `CONFIRMED` historical archive examples for a course. |
| `POST` | `/api/exam/generate` | Config-gated (`HTTP 422 CONFIG_INVALID`) single-part generation (`A`, `B`, or `C`); exposes `X-Exam-Id`, `X-Paper-Code`, and `X-Exam-Version` headers. |
| `POST` / `GET` | `/api/exam/generate-paper`, `/jobs/{id}`, `/jobs/{id}/slots/{slotId}/manual-fallback` | Config-gated (`422`) async full-paper job endpoints and manual-slot fallback trigger. |
| `POST` | `/api/exam/slot/edit` | Parse chat instruction via `InstructionParser`, regenerate target slot (or inspect if `checkOnly=true`), run validators + AI self-check, return Before/After & shape metadata. |
| `GET` | `/api/exam/{id}/plan` & `/{id}/compliance` | Return persisted `ExamPlan` and `ComplianceReport` JSON. |
| `POST` / `PUT` / `DELETE` | `/api/exams/add`, `/{id}/duplicate`, `/{id}/autosave`, `/{id}/lock` | Save draft/completed exam, duplicate config into fresh `CONFIGURE` draft, 30s optimistic autosave (`HTTP 409`/`423`), and 90s edit lock acquire/heartbeat/release. |
| `GET` / `POST` / `PUT` / `DELETE` | `/api/exams/{id}/chat`, `/{id}/chat/{msgId}` | Persist, update proposals, and clear per-exam AI chat messages (`ExamChatMessage`) with ownership/role authorization. |
| `GET` / `DELETE` | `/api/exams`, `/api/exams/teacher/{facultyId}`, `/api/exams/{id}` | Search/list (`?q=`, `?paperCode=`), retrieve, or delete exams. |

---

### 3.2 Functional Requirements

#### `FR-AUTH` Authentication & Multi-College Onboarding
- **`FR-AUTH-01` Shared Auth Workspace (`AuthBrandPanel`):** Both [Login.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/Login.jsx) and [SignUp.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/SignUp.jsx) share a persistent left brand panel featuring a layered cobalt gradient, static 4% inline-SVG noise texture, top-positioned white `NexusLogo`, `TechText` `"Nexus OBE"` wordmark assembly animation, and `StrokeText` cycling `"Intelligent"`, `"Effortless"`, `"Measurable"` (pausing cleanly when hidden or reduced-motion).
- **`FR-AUTH-02` Multi-College Isolation Pre-Login:** Login and Register pages MUST NOT fetch `/api/settings` or render any institution name/emblem before authentication succeeds.
- **`FR-AUTH-03` Portal Routing & UX Guards:** Supports autofocus on primary input, `Enter` submit, inline validation errors, password visibility toggle, Caps Lock warning, and automatic admin routing to `/selector` ([PortalSelector.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/PortalSelector.jsx)).

#### `FR-ADM` Administrative Governance & Faculty Dashboard
- **`FR-ADM-01` Dynamic ID Allocation & Transfers:** `FacultyIdGeneratorService` assigns the lowest unused 3-digit suffix within `(collegeCode, departmentCode)` and re-numbers transferred faculty in the destination department.
- **`FR-ADM-02` Exam Header & 5-Unit Curriculum:** Admins configure Institution Name, Affiliation, logo (`< 300px` short-side warning in [HeaderConfig.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/admin/HeaderConfig.jsx)), box counts, 5-unit course syllabi, and `partAMaxBloomLevel` (`K2` default or `K3`) in [CourseBuilder.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/CourseBuilder.jsx).
- **`FR-ADM-03` Faculty Dashboard & Feature Flags:** [FacultyDashboard.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/faculty/FacultyDashboard.jsx) renders a single-query KPI strip (`Drafts`, `Completed`, `Due Soon <= 3d`, `Needs Review`), actionable attention banner (`DUE_SOON`, `STALE_DRAFT`), search/status/type/course filters, grouped exam cards with countdown chips, progress steps (`Config`, `Part A`, `Part B`, `Part C`, `Review`), and Duplicate/Download/Delete menu. `Question Bank` and `My Courses` remain hidden cleanly unless enabled via `nexus.features.*`.

#### `FR-HIST` Historical Question Paper Digitization & Background Queue
- **`FR-HIST-01` Two-Phase Background Queue (`ArchiveJobService`):** Multi-PDF uploads create `ArchiveJob` records on a bounded `archiveExecutor` (default `2` workers, queue `20`). Phase 1 (`ANALYZING` @ `110 DPI`) runs `PaperStructureParser` and pauses in `AWAITING_CONFIRMATION` so admins can inspect/edit detected sections in [StructureCheckModal.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/StructureCheckModal.jsx). Startup (`ApplicationReadyEvent`) marks interrupted in-flight jobs `FAILED` ("Interrupted by restart - retry") and prunes orphan terminal rows.
- **`FR-HIST-02` Normalization, Deskew & Cropping (`PROCESSING`):** [ImagePreprocessorService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ImagePreprocessorService.java) renders pages at `200 DPI` grayscale, divides by a Gaussian-blurred background (`sigma = 25`), and deskews `-3.0°` to `+3.0°` in `0.1°` steps. [QuestionCropperService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/QuestionCropperService.java) detects left-margin numbers (`x < 0.17`), `(b)` choices (`x < 0.21`), centered `Or`, `PART A/B/C` headings, and footers, saving per-question `cropsJson` PNGs and cleaned page images.
- **`FR-HIST-03` Per-Question Transaction Isolation & Nullable Marks:** Persists each `HistoricalQuestion` in an independent `REQUIRES_NEW` transaction so one malformed question never fails an upload, supports nullable `marks` with `MarksSource` (`HEADING`, `TOTAL_LINE`, `INLINE`, `MANUAL`, `MISSING`), and maps constraint violations to user-safe messages.
- **`FR-HIST-04` Rule + Single-Batch Ollama Tagging:** [QuestionTaggingService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/bloom-verbs.properties) matches Bloom verbs in [bloom-verbs.properties](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/bloom-verbs.properties) across the first 25 words of each stem and uses one batched Ollama JSON-array call (falling back deterministically on transport failure) to map syllabus units `CO1–CO5` with confidence scores (`< 0.70` or keyword disagreement flagged `LOW_CONFIDENCE`).
- **`FR-HIST-05` Crop Review, Confirm All & Floating Queue Tray:**
  - [CropReviewModal.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/CropReviewModal.jsx) supports dragging/resizing/drawing crop rectangles, editing Q.No/Part/Sub-choice/Marks/CO/Bloom, keyboard shortcuts (`Arrow` navigation, `Enter` confirm, `Esc` close), `Save Changes` auto-confirming complete edited questions, `Mark Reviewed` clearing both exam- and question-level warnings, and explicit `X` closing.
  - [HistoricalPapersArchive.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/HistoricalPapersArchive.jsx) offers course-wide and per-paper `Confirm all` (respecting `onlyHighConfidence: true` by default while providing `Review & Confirm` when complete questions have `< 0.70` AI confidence and preventing `Confirm all` from re-flagging already reviewed papers).
  - [UploadQueueTray.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/UploadQueueTray.jsx) and [historicalUploadStore.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/utils/historicalUploadStore.js) render a compact `52px` circular progress FAB (hidden whenever the user is viewing that course's active upload area, popping open only on click, showing only active or current-session jobs via `?activeOnly=true`, and persisting `✕`/`Clear` dismissals to `DELETE /api/historical-exams/jobs/*`).

#### `FR-PLAN` Deterministic Exam Blueprint Planner & Config Gating
- **`FR-PLAN-01` Client + Server Config Gating:** [ExamConfigValidator.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ExamConfigValidator.java) and [examConfigRules.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/utils/examConfigRules.js) enforce course selection, non-blank content on all 5 syllabus units, valid `examType`/`pattern`/`maxMarks` match, non-past `examDate` (`Asia/Kolkata`), and valid `session` (`FN`/`AN`). Invalid requests return HTTP `422 CONFIG_INVALID` before any AI invocation. Wizard Step 1 holds configuration in `sessionStorage` until first generation or explicit `Save draft`, preventing `"Untitled Subject"` drafts.
- **`FR-PLAN-02` Configurable Blueprints, Topic Selection & Bloom Solver:** [ExamPlannerService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ExamPlannerService.java) reads [blueprints.json](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/blueprints.json), filters archive history strictly to the last `3` years with `tagStatus = CONFIRMED`, prevents intra-paper topic repetition, assigns paired `(a)`/`(b)` topics & distinct split `subtopics`, and satisfies `K1+K2 <= 40%` / `K3+ >= 60%` (logging any 5% step relaxations in `ExamPlan.ruleRelaxations`).

#### `FR-GEN` Constrained Slot Generation, Validation & Chat Self-Check
- **`FR-GEN-01` Per-Part Generation & `AuroraOrb` Progress:** Step 2 of [ExamWizard.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/faculty/ExamWizard.jsx) generates **Part A**, **Part B**, and (for Pattern 2) **Part C** cleanly via `POST /api/exam/generate`, displaying the rotating `AuroraOrb` animation with cycling dynamic status messages and a live percentage progress bar. Once all active parts populate their `data-slot` rows, Step 3 (`Open Review Studio ->`) unlocks automatically.
- **`FR-GEN-02` Pure-Java Quality Validator Chain:** [ExamSlotValidatorService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ExamSlotValidatorService.java) enforces leading-number/mark sanitization, HTML hygiene, brevity/no-answer-leak limits, depth-by-marks (`>= 14` words for long-answer stems), no pasted headings (`<= 0.80` heading similarity), no phantom table references, numerical `K3` tables (`>= 3` rows), split sub-part non-overlap, Part B opening-verb caps (`<= 3`), and duplicate similarity checks (`< 0.82`), retrying up to `3` times.
- **`FR-GEN-03` Chat Instruction Parsing & AI Self-Check:** [InstructionParser.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/InstructionParser.java) parses natural-language slot edits into deterministic shape/K-level/table directives, validates compliance inside retries, and executes an Ollama self-check on chat proposals before presenting them in [ExamChatPanel.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/ExamChatPanel.jsx).

#### `FR-CODE` Canonical Paper Coding, Stale Draft Cleanup & Date Scheduling
- **`FR-CODE-01` Paper Code Policy & Backfill:** [ExamCodeService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ExamCodeService.java) formats codes as `{COURSECODE}-{CAT1|CAT2|ESE}-{MON}{YY}-{NN}` (widening after `99`) with up to 3 retry attempts on unique constraint collision. Draft codes update if `examDate` moves month/year; `COMPLETED` codes freeze permanently.
- **`FR-CODE-02` Scheduled Empty-Draft Cleanup:** [DraftCleanupService.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/DraftCleanupService.java) executes daily at `02:00 Asia/Kolkata` (`@Scheduled`) removing unconfigured empty drafts (`courseId == null` and empty `htmlContent`) older than `nexus.drafts.cleanup-days` (`1`).

#### `FR-EDIT` Locked Review Studio, Unified Pagination & Export
- **`FR-EDIT-01` Focus-Mode Locked Review Session:** Entering Step 3 locks `TopNavShell`, acquires a 90-second edit lock renewed every 30s (`POST /api/exams/{id}/lock`, returning HTTP `423` read-only banner to competing editors), runs 30s optimistic autosave (`PUT /api/exams/{id}/autosave`, syncing `@Version` via `X-Exam-Version` and `/lock` responses), persists per-paper AI chat history (`GET`/`POST`/`DELETE /api/exams/{id}/chat`), and guards tab close / browser back with `beforeunload` + `popstate` prompts.
- **`FR-EDIT-02` Header Layout & Live A4 Pagination:** Renders top-left institution logo (`26mm`), top-right `Reg. No.` boxes + single bordered `Question Paper Code` box, horizontally centered college header, and `spellcheck="false"` headers. [paperPagination.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/paperPagination.js) and [tiptapSlotExtensions.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/tiptapSlotExtensions.js) pack unsplittable `(a) + Or + (b)` groups across `210mm x 297mm` sheets matching [examPdf.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/utils/examPdf.js) export 1-to-1.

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
    EXAMS ||--o{ EXAM_CHAT_MESSAGE : "persists chat"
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
        varchar stage
        bigint version
        timestamp last_autosave_at
        bigint locked_by_user_id
        varchar locked_by_name
        timestamp lock_expires_at
        varchar course_id
        varchar created_by
        text html_content
        text plan_json
        text generation_report_json
        boolean needs_review
        text review_reason
        bigint faculty_ref_id FK
    }

    ARCHIVE_JOBS {
        bigint id PK
        varchar course_id
        varchar file_name
        varchar stored_file_ref
        varchar status
        int progress_percent
        varchar current_step
        int pages_total
        int pages_done
        text structure_proposal
        text confirmed_structure
        bigint exam_id
        varchar created_by
        timestamp updated_at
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
        varchar marks_source
        double precision confidence
        text review_reasons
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
| `exams` | [Exam.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Exam.java) | `id` (PK), `paper_code` (UK, `idx_exams_paper_code`), `exam_date`, `session`, `title`, `status`, `stage` (`CONFIGURE`/`GENERATING`/`REVIEW`/`FINISHED`), `@Version version` (default `0`), `last_autosave_at`, `locked_by_user_id`, `locked_by_name`, `lock_expires_at`, `created_by`, composite indexes `(created_by, status, updated_at)` & `(faculty_ref_id, status, updated_at)`. |
| `exam_chat_message` | [ExamChatMessage.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/ExamChatMessage.java) | `id` (PK), `exam_id` (FK), `role` (`USER`/`ASSISTANT`), `slot_label`, `content` (TEXT), `proposal_json` (TEXT), `created_at` (`idx_exam_chat_exam_created`). |
| `archive_jobs` | [ArchiveJob.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/ArchiveJob.java) | `id` (PK), `course_id`, `file_name`, `stored_file_ref`, `status`, `progress_percent`, `current_step`, `pages_total`, `pages_done`, `structure_proposal` (TEXT), `confirmed_structure` (TEXT), `exam_id`, `created_by`, `stage_timings_ms` (TEXT), `idx_archive_jobs_user_status_upd`. |
| `historical_exams` | [HistoricalExam.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/HistoricalExam.java) | `id` (PK), `exam_year`, `exam_month`, `exam_date`, `qp_code`, `paper_code`, `title`, `pattern_type`, `raw_ocr_text` (TEXT), `page_count`, `needs_review`, `review_reason` (TEXT), `course_id` (FK). |
| `historical_questions` | [HistoricalQuestion.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/HistoricalQuestion.java) | `id` (PK), `historical_exam_id` (FK), `question_number`, `text` (TEXT), `part`, `co`, `bloom_level`, nullable `marks`, `marks_source`, `confidence`, `review_reasons`, `sub_choice`, `crops_json` (TEXT JSON array), `needs_review`, `review_reason` (TEXT), `tag_status` (`SUGGESTED`/`CONFIRMED`). |
| `institution_settings` | [InstitutionSettings.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/InstitutionSettings.java) | `id` (PK), `institution_name`, `affiliation_text`, `logo_url` (TEXT), `roll_no_boxes` (default `13`), `qp_code_boxes` (default `5`). |
| `questions` | [Question.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/Question.java) | `id` (PK), `text`, `co`, `bloom_level`, `marks`, `faculty` (FK). |

---

### 3.4 Non-Functional Requirements

| ID | Category | Requirement |
| :--- | :--- | :--- |
| **`NFR-SEC-01`** | Security & Storage | File endpoints (`/images/{index}`, `/pages/{n}`, job files, re-crop writes) normalize and assert resolved paths stay strictly under `app.uploads.dir`, returning HTTP `403 Forbidden` on path traversal attempts. Exam lock/autosave/chat endpoints enforce faculty ownership or `ROLE_ADMIN`/`ROLE_HOD` privileges. |
| **`NFR-CON-01`** | Concurrency & Atomicity | `ExamCodeService.generate(...)` retries up to 3 times on `DataIntegrityViolationException`. `ArchiveJobService` uses a bounded `ThreadPoolTaskExecutor` (`archiveExecutor`, default 2 workers, queue 20) plus bounded page parallelism (`2`). Review edits enforce JPA `@Version` optimistic locking (`409`) and 90-second lease locks (`423`). |
| **`NFR-PERF-01`** | Rendering & Motion | Respects `prefers-reduced-motion`; `AuthBrandPanel` and animations pause/clear intervals when `document.hidden === true`. `DashboardController` fetches faculty KPIs, attention alerts, and paginated cards via one single-query projection (`findFacultyDashboardRows`). |
| **`NFR-ACC-01`** | Accessibility & Contrast | Light/dark token pairings enforce WCAG AA `>= 4.5:1` text contrast. Focus rings visible (`--primary`), drawers/dialogs close with `Esc`, exam headers/table columns set `spellcheck="false"`. |
| **`NFR-REL-01`** | Fault Tolerance | Absence of ChromaDB degrades gracefully to built-in Java similarity. Interrupted archive jobs auto-recover to `FAILED` ("Interrupted by restart - retry") on boot. Per-question `REQUIRES_NEW` persistence prevents partial question failures from aborting paper uploads. |

---

## 4. Codebase Architecture & Module Inventory

### 4.1 Repository Structure

```text
Nexus/
├── nexusobe/                                   # Spring Boot 4.1.1 / Java 17 Backend
│   ├── src/main/java/com/nandhatech/nexusobe/
│   │   ├── config/                             # ArchiveProperties, DatabaseSeeder, FeatureFlagsProperties
│   │   ├── controller/                         # College, Config, Course, Dashboard, Department, Exam,
│   │   │                                       # ExamGeneration, Faculty, FeatureFlagged, HistoricalExam,
│   │   │                                       # InstitutionSettings, Ocr
│   │   ├── dto/                                # FacultyStatsDTO, HistoricalUploadResponse, StructureProposal,
│   │   │                                       # exam/{ConfigValidationError, ExamPlanModels, ExamSessionDtos}
│   │   ├── model/                              # ArchiveJob, College, Course, Department, Exam, ExamChatMessage,
│   │   │                                       # Faculty, HistoricalExam, HistoricalQuestion, InstitutionSettings,
│   │   │                                       # Question, SyllabusUnit
│   │   ├── repository/                         # ArchiveJobRepository, ExamChatMessageRepository & entity repos
│   │   └── service/                            # ArchiveJobService, BlueprintConfigService, ChromaService,
│   │                                           # CollegeService, ComplianceReportService, DepartmentService,
│   │                                           # DraftCleanupService, ExamCodeService, ExamConfigValidator,
│   │                                           # ExamGenerationJobService, ExamPlannerService,
│   │                                           # ExamSlotGeneratorService, ExamSlotValidatorService,
│   │                                           # ExamTemplateBuilder, FacultyIdGeneratorService, FacultyService,
│   │                                           # HistoricalExamService, ImagePreprocessorService,
│   │                                           # InstitutionSettingsService, InstructionParser,
│   │                                           # NemotronService, PaperStructureParser,
│   │                                           # QuestionCropperService, QuestionTaggingService
│   ├── src/main/resources/
│   │   ├── application.properties              # Postgres, Ollama, Chroma, Archive, Feature Flags & Timezone
│   │   ├── blueprints.json                     # CAT-1, CAT-2, END_SEM blueprints & validator thresholds
│   │   ├── bloom-verbs.properties              # K1–K6 rule verb definitions
│   │   └── tessdata/                           # Tesseract OCR language traineddata
│   └── src/test/java/com/nandhatech/nexusobe/
│       ├── DashboardFlagsConfirmAllUnitTest.java
│       ├── ExamCodeAndDateUnitTest.java
│       ├── ExamPlannerAndValidatorUnitTest.java
│       ├── ExamSafetyAndSessionUnitTest.java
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
│       │   ├── StructureCheckModal.jsx
│       │   ├── TechText.jsx / TechText.css
│       │   ├── TopNavShell.jsx
│       │   └── UploadQueueTray.jsx
│       ├── context/SettingsContext.jsx
│       ├── pages/
│       │   ├── admin/HeaderConfig.jsx
│       │   ├── faculty/ (ExamGenerator.jsx, ExamWizard.jsx, FacultyDashboard.jsx)
│       │   └── (CollegeSettings.jsx, CourseBuilder.jsx, Dashboard.jsx,
│       │        Login.jsx, PortalSelector.jsx, SignUp.jsx, UserManagement.jsx)
│       └── utils/ (examConfigRules.js, examPdf.js, historicalUploadStore.js)
├── docs/parser/                                # Sample exam PDFs & cropping reference prototype
├── start_all.bat                               # Starts Postgres/Ollama/Chroma check + Backend + Frontend
├── start_backend.bat                           # Terminates stale :8080 PIDs and executes gradlew.bat bootRun
└── start_frontend.bat                          # Ensures npm packages and runs Vite dev server (:5173)
```

### 4.2 Backend Subsystem Breakdown (`nexusobe/`)
1. **Plan, Config Gating & Rule Engine (`ExamConfigValidator`, `BlueprintConfigService`, `ExamPlannerService`, `ExamPlanModels`):**
   - Validates course, 5 non-empty units, exam type/pattern/marks, `Asia/Kolkata` date, and session (`422 CONFIG_INVALID` on error).
   - Deserializes [blueprints.json](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/blueprints.json), slices units deterministically, assigns distinct `subtopics`, and solves the 40%/60% Bloom distribution.
2. **Slot Generation, Validation & Session Control (`ExamSlotGeneratorService`, `ExamSlotValidatorService`, `InstructionParser`, `DraftCleanupService`, `ExamController`):**
   - Generates per-slot JSON payloads via structured `/api/chat` schemas, validates depth/clarity/tables/overlap/deduplication, and self-checks chat edits.
   - Manages 90s edit locks, `@Version` optimistic autosaves, per-paper chat history, config duplication, and scheduled `02:00 IST` empty-draft cleanup.
3. **Paper Lifecycle & Template Engine (`ExamTemplateBuilder`, `ExamCodeService`, `ExamGenerationJobService`, `ComplianceReportService`, `DashboardController`):**
   - Renders black-on-white HTML paper headers and fixed-layout tables (`data-slot="<id>"`) and exposes `X-Exam-Id`, `X-Paper-Code`, and `X-Exam-Version` headers on generation.
   - Powers single-query faculty dashboard KPIs, attention alerts, and search/filter cards.
4. **Async Historical Archiving (`ArchiveJobService`, `PaperStructureParser`, `HistoricalExamService`, `ImagePreprocessorService`, `QuestionCropperService`, `QuestionTaggingService`, `ChromaService`):**
   - Manages bounded two-phase job execution (`analyze` -> `AWAITING_CONFIRMATION` -> parallel `PROCESSING`), cleans up linked queue rows on paper deletion or dismissal, batches Ollama unit/Bloom classification, persists cropped PNGs, and syncs confirmed vectors to ChromaDB.

### 4.3 Frontend Subsystem Breakdown (`frontend/`)
1. **Paper Layout & Pagination Engine:**
   - [paper.css](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/paper.css) defines shared `@page`, A4 card geometry (`210mm x 297mm`, `18mm` padding), header layout, `9%/64%/9%/9%/9%` fixed table grid, `SubPart` flex rows, nested `nx-slot-subtable`, and print media isolation.
   - [paperPagination.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/paperPagination.js) computes block heights (`header`, `part-heading`, `data-slot-group`) and emits ProseMirror spacing decorations matching exported A4 breaks 1-to-1.
   - [examPdf.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/utils/examPdf.js) renders KaTeX math (`renderLatexInHtml`) and opens clean print/PDF views from cloned page cards.
2. **Exam Wizard & Locked AI Review Studio:**
   - [ExamWizard.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/pages/faculty/ExamWizard.jsx) orchestrates Step 1 (client-validated configuration persisted in `sessionStorage`), Step 2 (Part A, B, and C generation with rotating `AuroraOrb` phrases + percentage progress bar and `data-slot` readiness unlock), Step 3 (Focus-mode Two-Pane Editor/PDF Preview + `ExamChatPanel` + `ExamCompliancePanel` + 30s autosave/lock heartbeat synced via `examVersionRef`), and Step 4 (Finish & Download summary).
   - [examConfigRules.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/utils/examConfigRules.js) and [slotHelpers.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/exam/slotHelpers.js) keep client configuration validation and TipTap slot extraction/compliance parity in sync with the backend.
3. **Archive Queue & Review Tooling:**
   - [historicalUploadStore.js](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/utils/historicalUploadStore.js), [UploadQueueTray.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/UploadQueueTray.jsx), [StructureCheckModal.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/StructureCheckModal.jsx), and [CropReviewModal.jsx](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/frontend/src/components/CropReviewModal.jsx) provide non-intrusive background queue monitoring (round FAB visible only outside the active upload area, session-scoped jobs with backend dismiss/clear persistence), pre-crop section confirmation, interactive box editing, and `Confirm all` / `Mark Reviewed` flows.

---

## 5. Configuration, Infrastructure & Verification

### 5.1 Configuration Files
- **[application.properties](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/main/resources/application.properties):**
  - Database & Schedule: `jdbc:postgresql://localhost:5432/nexusobe_db` (Hibernate `ddl-auto=update`), `app.timezone=Asia/Kolkata`, `nexus.drafts.cleanup-days=1`.
  - Feature Flags: `nexus.features.question-bank=false`, `nexus.features.course-allocation=false`.
  - Archive Queue: `nexus.archive.workers=2`, `nexus.archive.queue-capacity=20`, `nexus.archive.page-parallelism=2`, `nexus.archive.low-dpi=110`, multipart max `25MB` file / `100MB` request.
  - AI & Vector DB: `ollama.chat.url=http://localhost:11434/api/chat`, `ollama.model=phi3:mini`, `chroma.api.url=http://localhost:8000`.
  - Generation limits: `exam.generation.temperature=0.3`, `exam.generation.max-retries=3`, `exam.duplicate.threshold=0.82`, `exam.parta.max-words=15`, `exam.parta.max-sentences=1`.
  - Storage: `app.uploads.dir=./uploads/historical-exams`.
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
  - [ExamSafetyAndSessionUnitTest.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/test/java/com/nandhatech/nexusobe/ExamSafetyAndSessionUnitTest.java): Verifies `ExamConfigValidator` 422 gating, optimistic lock (`409`), 90s edit lock acquire/expire/release (`423`), and per-paper chat authorization/clear.
  - [DashboardFlagsConfirmAllUnitTest.java](file:///C:/Users/hsri5/OneDrive/Desktop/Projects/Nexus/nexusobe/src/test/java/com/nandhatech/nexusobe/DashboardFlagsConfirmAllUnitTest.java): Verifies `DraftCleanupService` idempotency, single-query dashboard projection, config duplication, feature flag 404 gating, and `confirmAllSuggested` confidence/marks skips.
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
| **`FR-ADM-*`** | `FacultyIdGeneratorService`, `CourseController`, `InstitutionSettingsService`, `DashboardController`, `ConfigController`, `FeatureFlaggedController` | `UserManagement.jsx`, `CourseBuilder.jsx`, `HeaderConfig.jsx`, `CollegeSettings.jsx`, `FacultyDashboard.jsx`, `FacultyLayout.jsx` | `/api/faculty/*`, `/api/courses/*`, `/api/settings`, `/api/dashboard/faculty`, `/api/config/features` |
| **`FR-HIST-*`** | `ArchiveJobService`, `PaperStructureParser`, `HistoricalExamService`, `ImagePreprocessorService`, `QuestionCropperService`, `QuestionTaggingService`, `ChromaService` | `HistoricalPapersArchive.jsx`, `StructureCheckModal.jsx`, `CropReviewModal.jsx`, `UploadQueueTray.jsx`, `historicalUploadStore.js` | `/api/historical-exams/*`, `/api/historical-exams/jobs/*` |
| **`FR-PLAN-*`** | `ExamConfigValidator`, `BlueprintConfigService`, `ExamPlannerService`, `ExamPlanModels` | `examConfigRules.js`, `ExamWizard.jsx` (Steps 1–2) | `/api/exam/course-readiness/{courseId}`, `/api/exam/generate`, `/api/exam/{id}/plan` |
| **`FR-GEN-*`** | `ExamSlotGeneratorService`, `ExamSlotValidatorService`, `InstructionParser`, `NemotronService`, `ComplianceReportService` | `ExamChatPanel.jsx`, `ExamCompliancePanel.jsx`, `ExamWizard.jsx` (Steps 2–3) | `/api/exam/slot/edit`, `/api/exam/generate`, `/api/exam/{id}/compliance` |
| **`FR-CODE-*`** | `ExamCodeService`, `DraftCleanupService`, `ExamController`, `ExamGenerationController` | `ExamWizard.jsx`, `FacultyDashboard.jsx` | `/api/exams/add`, `/api/exams/{id}/duplicate`, `/api/exam/generate` |
| **`FR-EDIT-*`** | `ExamTemplateBuilder`, `ExamController` | `paper.css`, `paperPagination.js`, `tiptapSlotExtensions.js`, `slotHelpers.js`, `examPdf.js`, `ExamWizard.jsx`, `TopNavShell.jsx` | `/api/exams/{id}`, `/api/exams/{id}/autosave`, `/api/exams/{id}/lock`, `/api/exams/{id}/chat` |

### 6.2 Future Engineering Roadmap
1. **Curated Question Bank Publishing:** Promote validated historical crops and faculty-edited exam slots directly into the searchable `Question Bank` tab (`questions` entity) once `nexus.features.question-bank` is enabled.
2. **CO–PO Direct Attainment Analytics:** Compute cohort CO and PO attainment matrices from student assessment marks mapped to persisted `plan_json` and `paper_code`.
3. **Spring Security & Token Authentication:** Upgrade credential validation in `FacultyService` with salted BCrypt hashes and stateless JWT bearer authentication.
4. **Native Server-Side DOCX/PDF Export:** Add direct Apache POI `.docx` and headless server-side PDF rendering alongside the unified browser print-card exporter.
