package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.service.CourseFileService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/courses/{courseId}/course-file")
@CrossOrigin(origins = "*")
public class CourseFileController {

    private final CourseFileService courseFileService;

    public CourseFileController(CourseFileService courseFileService) {
        this.courseFileService = courseFileService;
    }

    @GetMapping("/manifest")
    public ResponseEntity<?> getManifest(
            @PathVariable String courseId,
            @RequestParam(value = "semester", required = false) String semester,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        return ResponseEntity.ok(courseFileService.buildManifest(courseId, semester, callerUserId, callerFacultyId));
    }

    @PostMapping(value = "/merge", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> mergeCourseFile(
            @PathVariable String courseId,
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "sectionTitles", required = false) List<String> sectionTitles,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            byte[] pdfBytes = courseFileService.mergeSectionPdfs(
                    courseId, files, sectionTitles, callerUserId, callerFacultyId);
            String filename = courseId.trim().replaceAll("[^A-Za-z0-9_-]", "") + "-NBA-Course-File.pdf";
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(pdfBytes);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.internalServerError().body(Map.of("error", "Could not merge course file PDF."));
        }
    }
}
