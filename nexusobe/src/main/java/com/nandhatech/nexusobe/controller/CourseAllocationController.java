package com.nandhatech.nexusobe.controller;

import com.nandhatech.nexusobe.service.CourseAllocationService;
import com.nandhatech.nexusobe.service.CourseAllocationService.AllocationDto;
import com.nandhatech.nexusobe.service.CourseAllocationService.AssignAllocationRequest;
import com.nandhatech.nexusobe.service.CourseAllocationService.MyCourseDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
public class CourseAllocationController {

    private final CourseAllocationService allocationService;

    public CourseAllocationController(CourseAllocationService allocationService) {
        this.allocationService = allocationService;
    }

    @GetMapping("/api/courses/{id}/allocations")
    public ResponseEntity<?> getCourseAllocations(
            @PathVariable("id") String courseId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            List<AllocationDto> list = allocationService.getCourseAllocations(courseId, callerUserId, callerFacultyId);
            return ResponseEntity.ok(list);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/api/courses/{id}/allocations")
    public ResponseEntity<?> assignCourseAllocations(
            @PathVariable("id") String courseId,
            @RequestBody AssignAllocationRequest request,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            List<AllocationDto> saved = allocationService.assignAllocations(
                    courseId, request, callerUserId, callerFacultyId);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @DeleteMapping("/api/courses/{id}/allocations")
    public ResponseEntity<?> removeCourseAllocation(
            @PathVariable("id") String courseId,
            @RequestParam(value = "allocationId", required = false) Long allocationId,
            @RequestParam(value = "facultyId", required = false) String facultyId,
            @RequestParam(value = "academicYear", required = false) String academicYear,
            @RequestParam(value = "semester", required = false) String semester,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            allocationService.deactivateAllocation(
                    courseId, allocationId, facultyId, academicYear, semester, callerUserId, callerFacultyId);
            return ResponseEntity.ok(Map.of("removed", true));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @DeleteMapping("/api/courses/{id}/allocations/{allocationId}")
    public ResponseEntity<?> removeCourseAllocationById(
            @PathVariable("id") String courseId,
            @PathVariable("allocationId") Long allocationId,
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId) {
        try {
            allocationService.deactivateAllocation(
                    courseId, allocationId, null, null, null, callerUserId, callerFacultyId);
            return ResponseEntity.ok(Map.of("removed", true));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/api/me/courses")
    public ResponseEntity<?> getMyCourses(
            @RequestHeader(value = "X-User-Id", required = false) Long callerUserId,
            @RequestHeader(value = "X-Faculty-Id", required = false) String callerFacultyId,
            @RequestParam(value = "facultyId", required = false) String paramFacultyId,
            @RequestParam(value = "userId", required = false) Long paramUserId) {
        Long effectiveUserId = callerUserId != null ? callerUserId : paramUserId;
        String effectiveFacId = (callerFacultyId != null && !callerFacultyId.isBlank()) ? callerFacultyId : paramFacultyId;
        List<MyCourseDto> list = allocationService.getMyCourses(effectiveUserId, effectiveFacId);
        return ResponseEntity.ok(list);
    }
}
