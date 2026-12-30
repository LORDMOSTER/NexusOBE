package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.dto.StructureProposal;
import com.nandhatech.nexusobe.model.ArchiveJob;
import com.nandhatech.nexusobe.model.HistoricalExam;
import com.nandhatech.nexusobe.model.HistoricalQuestion;
import com.nandhatech.nexusobe.repository.HistoricalQuestionRepository;
import com.nandhatech.nexusobe.service.ArchiveJobService;
import com.nandhatech.nexusobe.service.ChromaService;
import com.nandhatech.nexusobe.service.HistoricalExamService;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@CrossOrigin(origins = "*")
@RestController
@RequestMapping("/api/historical-exams")
public class HistoricalExamController {

    private static final Logger logger = LoggerFactory.getLogger(HistoricalExamController.class);

    private final HistoricalExamService historicalExamService;
    private final ArchiveJobService archiveJobService;
    private final ChromaService chromaService;
    private final HistoricalQuestionRepository historicalQuestionRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.nandhatech.nexusobe.service.ActivityLogger activityLogger;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.nandhatech.nexusobe.service.CallerIdentityService callerIdentityService;

    @org.springframework.beans.factory.annotation.Autowired
    public HistoricalExamController(HistoricalExamService historicalExamService,
                                    ArchiveJobService archiveJobService,
                                    ChromaService chromaService,
                                    HistoricalQuestionRepository historicalQuestionRepository) {
        this.historicalExamService = historicalExamService;
        this.archiveJobService = archiveJobService;
        this.chromaService = chromaService;
        this.historicalQuestionRepository = historicalQuestionRepository;
    }

    public HistoricalExamController(HistoricalExamService historicalExamService,
                                    ArchiveJobService archiveJobService,
                                    ChromaService chromaService) {
        this(historicalExamService, archiveJobService, chromaService, null);
    }

    /**
     * Backward-compatible single-file upload endpoint: creates ONE ArchiveJob, queues it on archiveExecutor,
     * and returns 202 Accepted with its job id.
     */
    @PostMapping("/upload")
    public ResponseEntity<?> uploadHistoricalExam(
            @RequestParam("file") MultipartFile file,
            @RequestParam("courseId") String courseId,
            @RequestParam(value = "examYear", required = false) Integer examYear,
            @RequestParam(value = "examMonth", required = false) String examMonth,
            @RequestParam(value = "qpCode", required = false) String qpCode,
            @RequestParam(value = "paperCode", required = false) String paperCode,
            @RequestParam(value = "createdBy", required = false) String createdBy,
            @RequestHeader(value = "X-Faculty-Id", required = false) String headerUser,
            @RequestHeader(value = "X-User-Role", required = false) String userRole) {

        requireAdminOrHod(userRole);
        try {
            String effectiveCode = (paperCode != null && !paperCode.isBlank()) ? paperCode : qpCode;
            String owner = resolveOwner(createdBy, headerUser);
            List<ArchiveJob> jobs = archiveJobService.enqueueUploads(
                    List.of(file), courseId, examYear, examMonth, effectiveCode, owner);
            ArchiveJob job = jobs.get(0);
            logArchiveActivity(owner, com.nandhatech.nexusobe.model.ActivityAction.ARCHIVE_UPLOADED,
                    String.valueOf(job.getId()), courseId,
                    "Uploaded historical paper " + job.getFileName() + " for " + courseId);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("jobId", job.getId());
            out.put("id", job.getId());
            out.put("status", job.getStatus());
            out.put("fileName", job.getFileName());
            out.put("courseId", job.getCourseId());
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(out);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Could not queue the uploaded question paper due to invalid metadata."));
        } catch (Exception e) {
            logger.error("Failed to queue historical exam", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    /**
     * Queue one or many PDF/image uploads into the background archiveExecutor pipeline.
     * Returns HTTP 202 with the list of created job IDs.
     */
    @PostMapping("/jobs")
    public ResponseEntity<?> enqueueJobs(
            @RequestParam(value = "files", required = false) List<MultipartFile> files,
            @RequestParam(value = "file", required = false) MultipartFile singleFile,
            @RequestParam("courseId") String courseId,
            @RequestParam(value = "examYear", required = false) Integer examYear,
            @RequestParam(value = "examMonth", required = false) String examMonth,
            @RequestParam(value = "qpCode", required = false) String qpCode,
            @RequestParam(value = "paperCode", required = false) String paperCode,
            @RequestParam(value = "createdBy", required = false) String createdBy,
            @RequestHeader(value = "X-Faculty-Id", required = false) String headerUser,
            @RequestHeader(value = "X-User-Role", required = false) String userRole) throws Exception {

        requireAdminOrHod(userRole);
        List<MultipartFile> batch = new ArrayList<>();
        if (files != null) batch.addAll(files);
        if (singleFile != null && !singleFile.isEmpty()) batch.add(singleFile);

        String effectiveCode = (paperCode != null && !paperCode.isBlank()) ? paperCode : qpCode;
        String owner = resolveOwner(createdBy, headerUser);
        List<ArchiveJob> jobs = archiveJobService.enqueueUploads(
                batch, courseId, examYear, examMonth, effectiveCode, owner);
        for (ArchiveJob j : jobs) {
            logArchiveActivity(owner, com.nandhatech.nexusobe.model.ActivityAction.ARCHIVE_UPLOADED,
                    String.valueOf(j.getId()), courseId,
                    "Queued historical paper " + j.getFileName() + " for " + courseId);
        }
        List<Long> ids = jobs.stream().map(ArchiveJob::getId).toList();
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "jobIds", ids,
                "jobs", jobs
        ));
    }

    @GetMapping("/jobs")
    public ResponseEntity<Page<ArchiveJob>> listJobs(
            @RequestParam(value = "createdBy", required = false) String createdBy,
            @RequestParam(value = "activeOnly", defaultValue = "false") boolean activeOnly,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            @RequestHeader(value = "X-Faculty-Id", required = false) String headerUser,
            @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAdminOrHod(userRole);
        String ownerFilter = (createdBy != null && !createdBy.isBlank()) ? createdBy : headerUser;
        return ResponseEntity.ok(archiveJobService.listJobs(ownerFilter, page, size, activeOnly));
    }

    @GetMapping("/jobs/{id}")
    public ResponseEntity<ArchiveJob> getJob(@PathVariable Long id,
                                             @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAdminOrHod(userRole);
        return ResponseEntity.ok(archiveJobService.getJob(id));
    }

    @PostMapping("/jobs/{id}/confirm-structure")
    public ResponseEntity<ArchiveJob> confirmStructure(@PathVariable Long id,
                                                       @RequestBody StructureProposal edited,
                                                       @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAdminOrHod(userRole);
        return ResponseEntity.ok(archiveJobService.confirmStructure(id, edited));
    }

    @PostMapping("/jobs/{id}/skip-confirmation")
    public ResponseEntity<ArchiveJob> skipConfirmation(@PathVariable Long id,
                                                       @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAdminOrHod(userRole);
        return ResponseEntity.ok(archiveJobService.skipConfirmation(id));
    }

    @PostMapping("/jobs/{id}/cancel")
    public ResponseEntity<ArchiveJob> cancelJob(@PathVariable Long id,
                                                @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAdminOrHod(userRole);
        return ResponseEntity.ok(archiveJobService.cancelJob(id));
    }

    @PostMapping("/jobs/{id}/retry")
    public ResponseEntity<ArchiveJob> retryJob(@PathVariable Long id,
                                               @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAdminOrHod(userRole);
        return ResponseEntity.ok(archiveJobService.retryJob(id));
    }

    @DeleteMapping("/jobs/{id}")
    public ResponseEntity<?> dismissJob(@PathVariable Long id,
                                        @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAdminOrHod(userRole);
        archiveJobService.dismissJob(id);
        return ResponseEntity.ok(Map.of("deleted", true, "id", id));
    }

    @DeleteMapping("/jobs/finished")
    public ResponseEntity<?> clearFinishedJobs(@RequestParam(value = "createdBy", required = false) String createdBy,
                                               @RequestHeader(value = "X-Faculty-Id", required = false) String headerUser,
                                               @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAdminOrHod(userRole);
        String ownerFilter = (createdBy != null && !createdBy.isBlank()) ? createdBy : headerUser;
        int cleared = archiveJobService.clearFinishedJobs(ownerFilter);
        return ResponseEntity.ok(Map.of("cleared", cleared));
    }

    private void logArchiveActivity(String facultyId,
                                    com.nandhatech.nexusobe.model.ActivityAction action,
                                    String entityId,
                                    String courseId,
                                    String summary) {
        if (activityLogger == null) return;
        com.nandhatech.nexusobe.model.Faculty actor = callerIdentityService != null
                ? callerIdentityService.resolveOptionalCaller(null, facultyId)
                : null;
        if (actor != null) {
            activityLogger.log(actor, action, "HISTORICAL_EXAM", entityId, courseId, summary,
                    Map.of("entityId", entityId));
        } else {
            activityLogger.log(facultyId != null ? facultyId : "ADMIN",
                    facultyId != null ? facultyId : "Admin",
                    "ROLE_ADMIN", null, action, "HISTORICAL_EXAM", entityId, courseId, summary,
                    Map.of("entityId", entityId));
        }
    }

    private void requireAdminOrHod(String userRole) {
        if (userRole != null && !userRole.isBlank()) {
            String upper = userRole.trim().toUpperCase(Locale.ROOT);
            if (!"ROLE_ADMIN".equals(upper) && !"ROLE_HOD".equals(upper)) {
                throw new SecurityException("Admin or HOD permission required for archive management.");
            }
        }
    }

    private String resolveOwner(String paramUser, String headerUser) {
        if (paramUser != null && !paramUser.isBlank()) return paramUser.trim();
        if (headerUser != null && !headerUser.isBlank()) return headerUser.trim();
        return "admin";
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> handleNotFound(NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Not found."));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, String>> handleForbidden(SecurityException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Access denied."));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> handleDataIntegrity(DataIntegrityViolationException e) {
        logger.warn("Data integrity error in HistoricalExamController", e);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", "Could not save archive record due to incomplete or invalid data."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleGenericError(Exception e) {
        logger.error("Error in HistoricalExamController", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
    }

    @GetMapping("/upload-progress/{uploadId}")
    public ResponseEntity<HistoricalExamService.UploadProgress> getUploadProgress(@PathVariable String uploadId) {
        return ResponseEntity.ok(historicalExamService.getUploadProgress(uploadId));
    }

    @GetMapping("/course/{courseId}")
    public ResponseEntity<List<Map<String, Object>>> getExamsByCourse(
            @PathVariable String courseId,
            @RequestHeader(value = "X-User-Id", required = false) Long viewerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String viewerFacultyId,
            @RequestHeader(value = "X-Department-Code", required = false) String viewerDeptCode,
            @RequestHeader(value = "X-User-Role", required = false) String viewerRole) {
        List<Map<String, Object>> exams = historicalExamService.getCourseArchiveListing(
                courseId, viewerUserId, viewerFacultyId, viewerDeptCode, viewerRole);
        return ResponseEntity.ok(exams);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getExamById(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long viewerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String viewerFacultyId) {
        HistoricalExam exam = historicalExamService.getHistoricalExamById(id);
        if (exam == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Historical exam not found"));
        }
        if (!historicalExamService.isVisibleOrAuthor(exam, viewerUserId, viewerFacultyId)) {
            Map<String, Object> locked = new LinkedHashMap<>();
            locked.put("id", exam.getId());
            locked.put("locked", true);
            locked.put("paperCode", exam.getPaperCode());
            locked.put("visibleFrom", exam.getVisibleFrom());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(locked);
        }
        return ResponseEntity.ok(exam);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteExam(@PathVariable Long id) {
        try {
            historicalExamService.deleteHistoricalExam(id);
            return ResponseEntity.ok(Map.of("message", "Historical exam deleted successfully"));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Could not delete historical exam: " + e.getMessage()));
        }
    }

    /**
     * Serve a question's cropped PNG image at the given 0-based index.
     */
    @GetMapping(value = "/questions/{id}/images/{index}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<?> getQuestionCropImage(@PathVariable Long id, @PathVariable int index) {
        try {
            byte[] png = historicalExamService.loadQuestionCropImage(id, index);
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(png);
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Could not save question metadata due to invalid values."));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    @GetMapping(value = "/questions/{id}/group-images/{index}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<?> getQuestionGroupImage(@PathVariable Long id, @PathVariable int index) {
        try {
            byte[] png = historicalExamService.loadQuestionGroupImage(id, index);
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(png);
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    /**
     * Serve a cleaned full page PNG (1-based page number) for the admin review screen.
     */
    @GetMapping(value = "/{id}/pages/{n}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<?> getCleanedPage(@PathVariable Long id, @PathVariable int n) {
        try {
            byte[] png = historicalExamService.loadCleanedPageImage(id, n);
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(png);
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    /**
     * Replace a question's crop boxes, regenerate PNGs from saved cleaned pages, and re-run OCR.
     */
    @PutMapping("/questions/{id}/crops")
    public ResponseEntity<?> updateQuestionCrops(@PathVariable Long id, @RequestBody List<CropBox> boxes) {
        try {
            HistoricalQuestion updated = historicalExamService.updateQuestionCrops(id, boxes);
            return ResponseEntity.ok(updated);
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Could not update question metadata due to invalid input values."));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    public static class QuestionMetaRequest {
        public String questionNumber;
        public String part;
        public String subChoice;
        public Integer marks;
        public String co;
        public String bloomLevel;
        public Boolean needsReview;
        public String reviewReason;
        public String tagStatus;
        public Integer unitNumber;
        public String problemType;
    }

    @PutMapping("/questions/{id}")
    public ResponseEntity<?> updateQuestionMeta(@PathVariable Long id,
                                                @RequestBody QuestionMetaRequest req,
                                                @RequestHeader(value = "X-Faculty-Id", required = false) String headerUser) {
        try {
            HistoricalQuestion updated = historicalExamService.updateQuestionMeta(
                    id, req.questionNumber, req.part, req.subChoice, req.marks,
                    req.co, req.bloomLevel, req.needsReview, req.reviewReason, req.tagStatus,
                    req.unitNumber, req.problemType
            );
            if ("CONFIRMED".equalsIgnoreCase(updated.getTagStatus())) {
                String cId = (updated.getHistoricalExam() != null && updated.getHistoricalExam().getCourse() != null)
                        ? updated.getHistoricalExam().getCourse().getCourseId() : null;
                logArchiveActivity(headerUser, com.nandhatech.nexusobe.model.ActivityAction.ARCHIVE_TAGS_CONFIRMED,
                        String.valueOf(updated.getId()), cId,
                        "Confirmed tag for archive question " + updated.getQuestionNumber());
            }
            return ResponseEntity.ok(updated);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Could not save question metadata due to invalid values."));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    @PostMapping("/{examId}/retag")
    public ResponseEntity<?> retagExam(@PathVariable Long examId) {
        try {
            HistoricalExam updated = historicalExamService.retagExam(examId);
            return ResponseEntity.ok(updated);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            logger.error("Failed to re-tag exam {}: ", examId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    public static class ConfirmAllRequest {
        public Boolean onlyHighConfidence = true;
    }

    @PostMapping("/{examId}/confirm-all")
    public ResponseEntity<?> confirmAllTags(@PathVariable Long examId,
                                            @RequestBody(required = false) ConfirmAllRequest req,
                                            @RequestHeader(value = "X-Faculty-Id", required = false) String headerUser,
                                            @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        requireAdminOrHod(userRole);
        boolean onlyHigh = req == null || req.onlyHighConfidence == null || req.onlyHighConfidence;
        try {
            HistoricalExamService.ConfirmAllResult res = historicalExamService.confirmAllSuggested(examId, onlyHigh);
            String cId = (res.exam != null && res.exam.getCourse() != null) ? res.exam.getCourse().getCourseId() : null;
            logArchiveActivity(headerUser, com.nandhatech.nexusobe.model.ActivityAction.ARCHIVE_TAGS_CONFIRMED,
                    String.valueOf(examId), cId,
                    "Confirmed " + res.confirmed + " historical question tags for exam #" + examId);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("confirmed", res.confirmed);
            out.put("skipped", res.skipped);
            out.put("exam", res.exam);
            return ResponseEntity.ok(out);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Could not save question metadata due to invalid values."));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    public static class AddQuestionRequest {
        public String questionNumber;
        public String part;
        public String subChoice;
        public Integer marks;
        public String co;
        public String bloomLevel;
        public List<CropBox> crops;
    }

    @PostMapping("/{examId}/questions")
    public ResponseEntity<?> addQuestion(@PathVariable Long examId, @RequestBody AddQuestionRequest req) {
        try {
            HistoricalQuestion created = historicalExamService.addQuestion(
                    examId, req.questionNumber, req.part, req.subChoice,
                    req.marks, req.co, req.bloomLevel, req.crops
            );
            return ResponseEntity.ok(created);
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Could not save question metadata due to invalid values."));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    @DeleteMapping("/questions/{id}")
    public ResponseEntity<?> deleteQuestion(@PathVariable Long id) {
        try {
            historicalExamService.deleteQuestion(id);
            return ResponseEntity.ok(Map.of("message", "Question deleted successfully"));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Could not save question metadata due to invalid values."));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    @PostMapping("/questions/{targetId}/merge/{sourceId}")
    public ResponseEntity<?> mergeQuestions(@PathVariable Long targetId, @PathVariable Long sourceId) {
        try {
            HistoricalQuestion merged = historicalExamService.mergeQuestions(targetId, sourceId);
            return ResponseEntity.ok(merged);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Could not update question metadata due to invalid input values."));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    private String sanitizeErrorMessage(Throwable t) {
        if (t == null || t.getMessage() == null || t.getMessage().isBlank()) {
            return "Unable to process request. Please check the uploaded file or input and try again.";
        }
        String msg = t.getMessage();
        String lower = msg.toLowerCase();
        if (lower.contains("constraint") || lower.contains("sql") || lower.contains("hibernate")
                || lower.contains("jdbc") || lower.contains("column") || lower.contains("violates")) {
            return "Some extracted fields could not be saved automatically. Please review and update them manually.";
        }
        return msg;
    }

    public static class ExamReviewRequest {
        public boolean needsReview;
        public String reviewReason;
    }

    @PutMapping("/{examId}/review")
    public ResponseEntity<?> updateExamReview(@PathVariable Long examId, @RequestBody ExamReviewRequest req) {
        try {
            HistoricalExam updated = historicalExamService.updateExamReviewStatus(examId, req.needsReview, req.reviewReason);
            return ResponseEntity.ok(updated);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", sanitizeErrorMessage(e)));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Could not save question metadata due to invalid values."));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", sanitizeErrorMessage(e)));
        }
    }

    @GetMapping("/similar")
    public ResponseEntity<List<String>> getSimilarQuestions(
            @RequestParam("courseId") String courseId,
            @RequestParam("topic") String topic,
            @RequestParam(value = "topK", defaultValue = "3") int topK) {

        List<HistoricalQuestion> humanArchive = historicalQuestionRepository != null
                ? historicalQuestionRepository.findForHuman(courseId)
                : Collections.emptyList();
        List<String> similar = chromaService.querySimilarHistoricalQuestions(courseId, topic, topK, humanArchive);
        return ResponseEntity.ok(similar);
    }
}
