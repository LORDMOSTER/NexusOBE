# Question Paper Parser — In-Depth Architecture, Flow & Method Reference

This document explains how the **Historical Question Paper Parser** works in Nexus OBE from the moment a user uploads a PDF/image in the admin UI all the way through watermark eradication, OCR, local LLM extraction, deterministic regex reconciliation, PostgreSQL persistence, ChromaDB vector indexing, and structural replica rendering.

---

## 1. End-to-End Pipeline Overview

The parser uses a **hybrid OCR + Local LLM + Deterministic Regex** pipeline. Instead of relying solely on an LLM (which can hallucinate or drop questions on noisy scans) or solely on regex (which cannot classify Course Outcomes or Bloom's levels), it combines both:

1. **Image Preprocessing (PDFBox + Luminance Binarization)** strips light/translucent watermarks so OCR sees clean black ink on pure white.
2. **Tess4J OCR** converts each cleaned page into raw text.
3. **Local LLM (Ollama `phi4-mini:latest`)** parses the OCR text into structured JSON with `CO` and `Bloom` classifications.
4. **Deterministic Regex Extractor** splits the raw OCR text into `Part A`, `Part B`, and `Part C` (including `(a)`/`(b)` `OR` choices) and acts as the **canonical source** whenever it finds **≥ 10 questions**, enriching those canonical entries with the LLM's `CO` and `Bloom` labels.
5. **PostgreSQL** stores the exam metadata, raw OCR text, and parsed questions (`OneToMany` cascade).
6. **ChromaDB** stores question text + metadata embeddings in `nexus_historical_questions` for semantic anti-duplication lookup during new exam generation.

### Architecture Flowchart

```mermaid
flowchart TD
    A["Admin uploads PDF/Image<br/>HistoricalPapersArchive.jsx"] --> B["POST /api/historical-exams/upload<br/>HistoricalExamController"]
    B --> C["Course lookup & temp file creation<br/>HistoricalExamService"]
    C --> D["Document Rendering (200 DPI RGB)<br/>ImagePreprocessorService.processDocument"]
    D --> E["Watermark Eradication (Luminance &lt; 140)<br/>cleanAndEradicateWatermark"]
    E --> F["Tess4J OCR (eng)<br/>page-by-page text aggregation"]
    F --> G["Local LLM Call (phi4-mini:latest, temp=0.1)<br/>NemotronService.generateExamContent"]
    F --> H["Header Regex Extraction<br/>extractHeaderFromOcr"]
    F --> I["Canonical Question Regex Extraction<br/>extractAllQuestionsFromOcr"]
    G --> J["JSON Sanitization &amp; Parsing<br/>parseLlmResponse + mapNodeToQuestion"]
    H --> K["Reconciliation &amp; Enrichment<br/>(Regex canonical if &gt;= 10 Qs)"]
    I --> K
    J --> K
    K --> L["Merge Form Overrides<br/>(year, month, qpCode)"]
    L --> M["Persist HistoricalExam + HistoricalQuestion<br/>PostgreSQL (JPA/Hibernate)"]
    M --> N["Upsert Question Vectors (Non-fatal)<br/>ChromaService.upsertQuestions"]
    M --> O["Return HistoricalExam JSON"]
    O --> P["Card list &amp; Read-Only TipTap Replica<br/>HistoricalPapersArchive.jsx"]
```

---

## 2. Files & Components Involved

| Layer | File | Responsibility |
|---|---|---|
| **Frontend UI** | [HistoricalPapersArchive.jsx](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/frontend/src/components/HistoricalPapersArchive.jsx) | Drag-and-drop upload form, simulated progress indicator, archive card list, delete confirmation, TipTap read-only structural replica modal. |
| **REST Controller** | [HistoricalExamController.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/controller/HistoricalExamController.java) | Exposes `/api/historical-exams/*` endpoints (`upload`, `course/{courseId}`, `{id}`, `DELETE {id}`, `similar`). |
| **Core Orchestrator** | [HistoricalExamService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/HistoricalExamService.java) | Runs the end-to-end ingestion transaction, Tess4J OCR, LLM prompting, JSON parsing, regex extraction, reconciliation, and DB saving. |
| **Image Preprocessor** | [ImagePreprocessorService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ImagePreprocessorService.java) | Renders PDFs to RGB images with Apache PDFBox and removes watermarks via perceptual luminance thresholding. |
| **LLM Client** | [NemotronService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/NemotronService.java) | Calls local Ollama OpenAI-compatible chat completions API (`http://localhost:11434/v1/chat/completions`) using `phi4-mini:latest`. |
| **Vector DB Client** | [ChromaService.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/service/ChromaService.java) | Creates/fetches ChromaDB collection `nexus_historical_questions`, upserts questions, and queries similar questions for anti-duplication. |
| **Entity (Parent)** | [HistoricalExam.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/HistoricalExam.java) | Maps to table `historical_exams`. Owns `OneToMany` list of `HistoricalQuestion`. |
| **Entity (Child)** | [HistoricalQuestion.java](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/model/HistoricalQuestion.java) | Maps to table `historical_questions`. Holds `questionNumber`, `text`, `part`, `co`, `bloomLevel`, `marks`, `subChoice`. |

---

## 3. Sequence Diagram (Upload Flow)

```mermaid
sequenceDiagram
    actor Admin
    participant UI as HistoricalPapersArchive.jsx
    participant Ctrl as HistoricalExamController
    participant Svc as HistoricalExamService
    participant Img as ImagePreprocessorService
    participant OCR as Tess4J (Tesseract)
    participant LLM as NemotronService (Ollama)
    participant DB as PostgreSQL
    participant VDB as ChromaDB

    Admin->>UI: Drop PDF/image & click "Ingest & Parse"
    UI->>Ctrl: POST /api/historical-exams/upload (multipart/form-data)
    Ctrl->>Svc: processAndSaveHistoricalExam(file, courseId, year, month, qpCode)
    Svc->>DB: courseRepository.findById(courseId)
    Svc->>Svc: Write upload to temp file
    Svc->>Img: processDocument(tempFile)
    Img->>Img: PDFBox render (200 DPI RGB) or ImageIO.read()
    Img->>Img: cleanAndEradicateWatermark() per page (luminance < 140)
    Img-->>Svc: List<BufferedImage> cleanedPages
    loop Each cleaned page
        Svc->>OCR: tesseract.doOCR(page)
        OCR-->>Svc: pageText
    end
    Svc->>Svc: Delete temp file (finally block)
    Svc->>LLM: generateExamContent(systemPrompt + rawOcr)
    LLM-->>Svc: Raw JSON / text response
    Svc->>Svc: parseLlmResponse(llmResponse, rawOcr)
    Svc->>Svc: Merge user form overrides
    Svc->>DB: historicalExamRepository.save(exam) (cascades questions)
    DB-->>Svc: savedExam (with generated IDs)
    Svc->>VDB: upsertQuestions(courseId, finalYear, questions) (non-fatal)
    Svc-->>Ctrl: savedExam
    Ctrl-->>UI: 200 OK (HistoricalExam JSON)
    UI->>UI: Reset form & fetchPapers()
```

---

## 4. Stage-by-Stage Technical Breakdown

### Stage 0 — Frontend Upload & Validation (`HistoricalPapersArchive.jsx`)

- **`validateAndSetFile(file)`** accepts a file only if `file.name.endsWith('.pdf') || file.type.startsWith('image/')`.
- **`handleUpload(e)`** builds a `FormData` payload:
  - `file` (required)
  - `courseId` (required — from the currently selected course)
  - `examYear` (optional, defaults to current year)
  - `examMonth` (optional: `April/May`, `Nov/Dec`, `Jan/Feb`)
  - `qpCode` (optional)
- Sends `POST http://localhost:8080/api/historical-exams/upload`.
- Displays timed status messages while waiting (purely UI progress hints, not server-sent events):
  - `0s`: *"1/4: Preprocessing & Eradicating Watermarks..."*
  - `3s`: *"2/4: Running Tess4J OCR Engine on cleaned pages..."*
  - `7s`: *"3/4: Ollama Local LLM synthesizing OBE JSON structure..."*
  - `15s`: *"4/4: Persisting to PostgreSQL & ChromaDB vector index..."*
- On success, clears the file input and `qpCode`, shows a success toast, and calls `fetchPapers()` (`GET /api/historical-exams/course/{courseId}`).

---

### Stage 1 — REST Controller (`HistoricalExamController.java`)

Method: `uploadHistoricalExam(...)`

- Validates multipart request parameters (`file`, `courseId`, optional `examYear`, `examMonth`, `qpCode`).
- Delegates to `historicalExamService.processAndSaveHistoricalExam(...)`.
- Error mapping:
  - `IllegalArgumentException` → `400 Bad Request` with `{"error": message}` (e.g., course not found or empty file).
  - Any other `Exception` → `500 Internal Server Error` with `{"error": "Error processing question paper: ..."}`.

---

### Stage 2 — Validation & Temp File Handling (`HistoricalExamService.java`)

Method: `processAndSaveHistoricalExam(...)` (annotated `@Transactional`)

1. Looks up the `Course` via `courseRepository.findById(courseId)`. Throws `IllegalArgumentException` if missing.
2. Checks `file == null || file.isEmpty()`.
3. Creates a temporary file via `File.createTempFile("exam_upload_", "_" + file.getOriginalFilename())` and writes `file.getBytes()`.
4. Inside a `try { ... } finally { ... }` block, guarantees `tempFile.delete()` runs after preprocessing and OCR complete (even if an exception occurs).

---

### Stage 3 — Document Rendering & Watermark Eradication (`ImagePreprocessorService.java`)

#### Method: `processDocument(File inputFile)`
- **If `.pdf`:**
  - Loads PDF with **Apache PDFBox 3.x** (`Loader.loadPDF(inputFile)`).
  - Uses `PDFRenderer.renderImageWithDPI(p, 200, ImageType.RGB)` for each page.
  - **Why 200 DPI?** Balances OCR sharpness against memory usage and processing time.
- **If image (PNG/JPG/etc.):**
  - Reads the single image with `ImageIO.read(inputFile)`.
- Passes every rendered `BufferedImage` through `cleanAndEradicateWatermark(...)`.

#### Method: `cleanAndEradicateWatermark(BufferedImage original)`
Academic question papers (e.g., STUCOR / Anna University scans) frequently contain diagonal translucent watermarks in light gray or faint pastel colors.

- Creates a binary output image: `new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY)`.
- Iterates over every pixel `(x, y)`, extracts `R`, `G`, `B`, and computes **ITU-R BT.601 perceptual luminance**:

$$\text{luminance} = 0.299 \cdot R + 0.587 \cdot G + 0.114 \cdot B$$

- Applies a global hard threshold at **140**:
  - `luminance < 140` → Pure black ink (`0x000000`) — keeps dark printed characters.
  - `luminance >= 140` → Pure white background (`0xFFFFFF`) — removes light watermarks, paper grain, and shadows.

*(Note: Although the comment mentions morphological ink boosting, the current code only performs the luminance thresholding step above.)*

---

### Stage 4 — Optical Character Recognition (`Tess4J` inside `HistoricalExamService.java`)

- Instantiates `new Tesseract()`.
- Configures:
  - `tesseract.setDatapath("src/main/resources/tessdata")`
  - `tesseract.setLanguage("eng")`
- Runs `tesseract.doOCR(cleanedPages.get(p))` for each page `p`.
- Appends each page's output to `aggregateOcrText` separated by:
  ```text
  --- PAGE 1 ---
  <extracted text>
  --- PAGE 2 ---
  <extracted text>
  ```
- **Error resilience:** Per-page OCR exceptions are caught and logged as warnings (`OCR failed on page X`), so one corrupt page does not abort the whole document.
- If the final trimmed `rawOcr` is empty, throws `RuntimeException("OCR extraction yielded empty text...")`.

---

### Stage 5 — Local LLM Structured Extraction (`NemotronService.java`)

Despite the class name `NemotronService` (and the injected `nvidia.api.key` property), it currently calls a **local Ollama instance** using the OpenAI-compatible endpoint:

- **URL:** `http://localhost:11434/v1/chat/completions`
- **Model:** `phi4-mini:latest`
- **Temperature:** `0.1` (low randomness for deterministic extraction)
- **Max tokens:** `4000`
- **Auth header:** Commented out (not needed for local Ollama).

The prompt built in `HistoricalExamService` instructs the LLM to:
1. Extract **every single question** present (typically 10 in Part A, 10 `(a)/(b)` choices in Part B, 1–2 in Part C).
2. Never invent or hallucinate questions.
3. Map each question to `part` (`A`, `B`, or `C`).
4. Return **only** a valid JSON array with schema:
   ```json
   [
     {
       "qNo": "1",
       "text": "Define Time Complexity of an algorithm.",
       "part": "A",
       "co": "CO1",
       "bloomLevel": "K1",
       "marks": 2
     }
   ]
   ```
5. Appends the full `rawOcr` text.

If Ollama is unreachable or throws an exception, `generateExamContent` catches it and returns `"Error generating exam: <message>"`. That does **not** crash ingestion — the pipeline falls back to regex extraction in Stage 6.

---

### Stage 6 — Sanitization, JSON Parsing & Hybrid Regex Reconciliation

This is the core parsing intelligence inside `HistoricalExamService.java`.

#### 6.1 Header Extraction: `extractHeaderFromOcr(String rawOcr, ParsedExamData data)`
Runs three lightweight heuristics against `rawOcr`:

| Field | Rule / Regex | Notes |
|---|---|---|
| `examYear` | `\b(20\d{2})\b` | First 4-digit year starting with `20`. |
| `examMonth` | Contains `NOV` or `DEC` → `"Nov/Dec"`; else contains `APR` or `MAY` → `"April/May"` | Case-insensitive substring check. |
| `qpCode` | `(?:QP\s*CODE\|Q\.P\.\|CODE)\s*[:\-]?\s*(\d{4,6})` | Captures 4–6 digit code following label. |

#### 6.2 LLM JSON Parsing: `parseLlmResponse(String rawResponse, String rawOcr)`
1. Strips markdown code fences:
   - ```` ```json ... ``` ```` → inner content
   - ```` ``` ... ``` ```` → inner content
2. Locates indices of `{`, `}`, `[`, `]`:
   - **JSON Array path** (`firstArr != -1 && lastArr > firstArr && (firstObj == -1 || firstArr < firstObj)`): Parses directly as `List<JsonNode>` and maps each node via `mapNodeToQuestion`.
   - **JSON Object path** (`firstObj != -1 && lastObj > firstObj`): Parses as `JsonNode` root, reads optional `examYear`, `examMonth`, `qpCode`, and iterates `root.get("questions")`.
3. Any JSON syntax error is caught and logged, letting the regex fallback take over cleanly.

#### 6.3 Field Mapping & Normalization: `mapNodeToQuestion(JsonNode node, int fallbackIndex)`

| Field | Accepted JSON Keys | Validation / Fallback |
|---|---|---|
| `questionNumber` | `qNo`, `questionNumber` | Fallback: `String.valueOf(fallbackIndex)` |
| `text` | `text` | Fallback: `"Question text unavailable"` |
| `part` | `part` | Uppercased. Fallback: `<=10 → "A"`, `<=20 → "B"`, else `"C"` |
| `co` | `co` | Must match `CO[1-5]`. Fallback: round-robin `CO1`..`CO5` via `((fallbackIndex - 1) % 5) + 1` |
| `bloomLevel` | `bloomLevel`, `bloom` | Must match `K[1-6]`. Fallback: `"K1"` for Part A, `"K3"` otherwise |
| `marks` | `marks` | Must be `> 0`. Fallback: `A → 2`, `B → 13`, `C → 15` |
| `subChoice` | `subChoice` | Else inferred: contains `(b)` or ends with `b` → `"b"`; contains `(a)` or ends with `a` → `"a"` |

#### 6.4 Deterministic Regex Extractor: `extractAllQuestionsFromOcr(String text)`
Splits the OCR text into three sections using case-insensitive markers:
- `PART\s*A\b`
- `PART\s*B\b`
- `PART\s*C\b`

Section slicing:
- **Part A:** from `startA` to `startB` (requires both markers found).
- **Part B:** from `startB` to `startC` (or end of text if no Part C).
- **Part C:** from `startC` to end of text.

Question extraction per section:

1. **Part A (`1.` to `10.`):**
   - Regex: `(?m)^\s*([1-9]|10)\.\s+(.+?)(?=(?:^\s*(?:[1-9]|10)\.|\Z|PART))` with `Pattern.DOTALL`
   - Normalizes whitespace (`\s+` → single space).
   - Defaults: `part = "A"`, `marks = 2`, `co = CO1..CO5` (round-robin), `bloomLevel = "K1"`.

2. **Part B (`11.` to `15.`, with `(a)` and `(b)` `OR` choices):**
   - Splits `partBText` on `(?m)(?=^\s*(?:1[1-5])\.\s*)`.
   - **Option (a):** `^\s*(1[1-5])\.\s*(?:\(a\))?\s*(.+?)(?=(?:^\s*(?:Or|\(b\)|(?:\([1lI]\))))|\Z)`
     - Sets `questionNumber = qNum + "(a)"`, `subChoice = "a"`, `marks = 13`, `bloomLevel = "K3"`.
   - **Option (b):** `(?:Or|\bOR\b)[\s\S]*?(?:\([b1lI]\)\s*)?([A-Z].+)`
     - Notice `[b1lI]` handles common Tesseract misreads of `(b)` as `(1)`, `(l)`, or `(I)`.
     - Strips trailing page/code numbers via `\d+\s+\d{4,6}$`.
     - Added only if `qTextB.length() > 10`.
     - Sets `questionNumber = qNum + "(b)"`, `subChoice = "b"`, `marks = 13`, `bloomLevel = "K3"`.

3. **Part C (`16.` to `19.`, with `(a)` and `(b)` `OR` choices):**
   - Same split/capture pattern as Part B for `1[6-9]`.
   - Option (b) character class is `[by1lI]` (also tolerating `(y)` OCR misread).
   - Defaults: `part = "C"`, `marks = 15`, `co = "CO5"`, `bloomLevel = "K4"`.

#### 6.5 Canonical Reconciliation Rule (Crucial!)
In `parseLlmResponse`:

```java
List<ParsedQuestion> ocrExtracted = extractAllQuestionsFromOcr(rawOcr);
if (ocrExtracted.size() >= 10) {
    // Use regex-extracted questions as canonical (cleanly split (a)/(b), no duplicates/hallucinations)
    // Enrich each regex question's CO and BloomLevel from the LLM output matched by leading question number
    ...
    result.questions = ocrExtracted;
} else if (result.questions.isEmpty()) {
    result.questions = ocrExtracted;
}
```

- **Why this works well:**
  - If the regex extractor successfully recovers a complete/near-complete paper (`>= 10` questions), **it wins for question text and structure** — preventing LLM hallucinations, skipped sub-questions, or duplicated `(a)/(b)` blocks.
  - The LLM still contributes its semantic intelligence (`CO1`–`CO5` and `K1`–`K6`), matched by the leading integer question number (`parseLeadingInt`).
  - If the scan format doesn't match the Anna University regexes (`< 10` regex matches), the **LLM JSON output** is kept.
  - If the LLM also fails or returns invalid JSON (`result.questions.isEmpty()`), whatever regex managed to extract is used as a last-resort fallback.

---

### Stage 7 — Metadata Precedence

When building the `HistoricalExam` entity, metadata is resolved with this strict priority order:

| Field | 1st Priority | 2nd Priority | 3rd Priority (Default) |
|---|---|---|---|
| `examYear` | User form `inputYear` (`> 1900`) | OCR/LLM `parsedData.examYear` (`> 1900`) | `LocalDate.now().getYear()` |
| `examMonth` | User form `inputMonth` (non-empty) | OCR/LLM `parsedData.examMonth` | `"April/May"` |
| `qpCode` | User form `inputQpCode` (uppercased) | OCR/LLM `parsedData.qpCode` (uppercased) | `courseId + "-" + finalYear` |
| `title` | Generated as `finalMonth + " " + finalYear + " (" + courseId + ")"` | — | — |

---

### Stage 8 — PostgreSQL Persistence

#### Entity Relationship Diagram

```mermaid
erDiagram
    COURSES ||--o{ HISTORICAL_EXAMS : "has many"
    HISTORICAL_EXAMS ||--o{ HISTORICAL_QUESTIONS : "contains"

    HISTORICAL_EXAMS {
        bigint id PK
        varchar course_id FK
        int exam_year
        varchar exam_month
        varchar exam_date
        varchar qp_code
        varchar title
        int pattern_type
        timestamp created_at
        text raw_ocr_text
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
    }
```

- `HistoricalExam.questions` uses:
  - `cascade = CascadeType.ALL`
  - `orphanRemoval = true`
  - `fetch = FetchType.EAGER`
  - `@JsonManagedReference` (paired with `@JsonBackReference` on `HistoricalQuestion.historicalExam` to prevent infinite JSON recursion).
- Calling `historicalExamRepository.save(exam)` inserts the parent exam and all child questions in a single transaction, populating auto-generated `id` values needed for ChromaDB document IDs.

---

### Stage 9 — ChromaDB Vector Indexing (`ChromaService.java`)

After PostgreSQL saves the exam (so each `HistoricalQuestion` has a database `id`), the service calls:

```java
chromaService.upsertQuestions(courseId, finalYear, savedExam.getQuestions());
```

- **Non-fatal design:** Wrapped in a `try/catch` — if ChromaDB (`http://localhost:8000` by default, configurable via `chroma.api.url`) is not running, a warning is logged and the upload **still succeeds**.
- **`getOrCreateCollection("nexus_historical_questions")`:**
  - Tries `POST {chromaUrl}/api/v1/collections` with `{"name": "nexus_historical_questions"}`.
  - If that throws (e.g., collection already exists), falls back to `GET {chromaUrl}/api/v1/collections/nexus_historical_questions`.
- **Upsert payload (`POST /api/v1/collections/{collectionId}/upsert`):**
  - `ids`: `"hq_" + q.getId()` (falls back to random UUID if null)
  - `documents`: raw question text strings
  - `metadatas`: `{ courseId, examYear, part, co, bloomLevel, marks }`
- **Anti-duplication query (`querySimilarHistoricalQuestions(courseId, topic, topK)`):**
  - Sends `POST /api/v1/collections/{collectionId}/query` with:
    - `query_texts`: `[topic]`
    - `n_results`: `topK` (default `3`)
    - `where`: `{ "courseId": courseId }`
  - Returns the top-K semantically similar past questions.

---

### Stage 10 — Viewing & Deleting Papers (`HistoricalPapersArchive.jsx`)

- **Archive Card List:** Computes `Total`, `Part A`, `Part B`, and `Part C` counts client-side from `p.questions`.
- **Structural Replica Modal (`generateReplicaHtml` + `ReplicaModal`):**
  - Groups questions by `part` (`A`, `B`, `C`).
  - Infers Part B total marks: if Part C exists → `5 x 13 = 65 Marks`, otherwise → `5 x 16 = 80 Marks`.
  - Renders `(OR)` divider badges for `subChoice === 'b'`, `questionNumber` containing `(b)` or ending in `b`, or text starting with `(OR)`.
  - Loads the generated HTML into a read-only **TipTap** editor (`editable: false`) inside a modal with a **Print** button (`window.print()`).
- **Delete (`DELETE /api/historical-exams/{id}`):**
  - Opens a centered confirmation modal (`useConfirm()`).
  - Calls `historicalExamRepository.deleteById(id)` which cascades deletion to all child `historical_questions` rows.

---

## 5. REST API Reference

| Method | Endpoint | Purpose |
|---|---|---|
| `POST` | `/api/historical-exams/upload` | Multipart upload (`file`, `courseId`, optional `examYear`, `examMonth`, `qpCode`). Runs full parser pipeline and returns saved `HistoricalExam`. |
| `GET` | `/api/historical-exams/course/{courseId}` | Lists all archived papers for a course, ordered by `examYear DESC, examMonth DESC`. |
| `GET` | `/api/historical-exams/{id}` | Fetches a single `HistoricalExam` with all parsed `questions`. |
| `DELETE` | `/api/historical-exams/{id}` | Deletes a historical exam and cascades deletion to its `HistoricalQuestion` rows. |
| `GET` | `/api/historical-exams/similar?courseId=&topic=&topK=3` | Queries ChromaDB for top-K semantically similar historical questions. |

---

## 6. Current Limitations & Quirks to Know

1. **Hardcoded Tesseract datapath:** `tesseract.setDatapath("src/main/resources/tessdata")` is a relative path, so the backend must be launched from the `nexusobe/` working directory for OCR to locate `eng.traineddata`.
2. **Global luminance threshold (`140`):** Works well on white backgrounds with light watermarks, but very dark scanned pages or colored shading can either bleed through as black noise or erase thin text strokes.
3. **LLM enrichment key collision on `(a)/(b)`:** In `parseLlmResponse`, `llmByNum` stores only the first LLM entry per integer question number (`11`, `12`, ...), so `11(a)` and `11(b)` inherit the same LLM `CO` and `Bloom` label.
4. **Hardcoded Anna University pattern assumptions:**
   - Regex expects `PART A`, `PART B`, optional `PART C`, with Part A numbered `1.–10.`, Part B `11.–15.`, Part C `16.–19.`.
   - Part B marks are defaulted to `13` in the regex extractor (even for 16-mark non-Part-C papers).
5. **ChromaDB delete not wired:** Deleting a historical exam removes it from PostgreSQL (`historical_exams` + `historical_questions`), but does **not** currently delete its `hq_<id>` vectors from ChromaDB.
6. **Frontend progress bar is time-based:** The `1/4`..`4/4` step labels advance using `setTimeout` (3s, 7s, 15s) rather than real backend progress events.
7. **`NemotronService` points to Ollama:** Despite the class name and `@Value("${nvidia.api.key}")`, it calls local Ollama (`phi4-mini:latest`) on `http://localhost:11434/v1/chat/completions`.
