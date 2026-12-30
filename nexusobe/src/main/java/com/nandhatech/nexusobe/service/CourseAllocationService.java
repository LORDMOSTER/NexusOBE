package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.config.FeatureFlagsProperties;
import com.nandhatech.nexusobe.exception.ConflictException;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.CourseAllocation;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.CourseAllocationRepository;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CourseAllocationService {

    public static class AllocationDto {
        public Long id;
        public String courseId;
        public String facultyId;
        public String facultyName;
        public String facultyEmail;
        public String departmentCode;
        public String academicYear;
        public String semester;
        public String assignedBy;
        public boolean active;
        public String createdAt;
    }

    public static class AssignAllocationRequest {
        public String facultyId;
        public List<String> facultyIds;
        public String academicYear;
        public String semester;
        public Boolean replaceSemester;
    }

    public static class MyCourseDto {
        public Long allocationId;
        public String courseId;
        public String courseName;
        public String collegeCode;
        public String academicYear;
        public String semester;
        public String assignedBy;
        public boolean active;
        public String createdAt;
        public int unitCount;
        public ArchiveReadinessService.ReadinessSummary readiness;
    }

    private final CourseAllocationRepository allocationRepository;
    private final CourseRepository courseRepository;
    private final FacultyRepository facultyRepository;
    private final CallerIdentityService callerIdentityService;
    private final FeatureFlagsProperties featureFlags;
    private final ArchiveReadinessService archiveReadinessService;

    @Value("${nexus.allocation.enforce:false}")
    private boolean allocationEnforced = false;

    @Autowired
    public CourseAllocationService(CourseAllocationRepository allocationRepository,
                                   CourseRepository courseRepository,
                                   FacultyRepository facultyRepository,
                                   CallerIdentityService callerIdentityService,
                                   FeatureFlagsProperties featureFlags,
                                   @Autowired(required = false) ArchiveReadinessService archiveReadinessService) {
        this.allocationRepository = allocationRepository;
        this.courseRepository = courseRepository;
        this.facultyRepository = facultyRepository;
        this.callerIdentityService = callerIdentityService;
        this.featureFlags = featureFlags != null ? featureFlags : new FeatureFlagsProperties();
        this.archiveReadinessService = archiveReadinessService;
    }

    public boolean isAllocationEnforced() {
        return allocationEnforced;
    }

    public void setAllocationEnforced(boolean allocationEnforced) {
        this.allocationEnforced = allocationEnforced;
    }

    public void requireFeatureEnabled() {
        if (!featureFlags.isCourseAllocation()) {
            throw new ResourceNotFoundException("Course allocation feature is disabled.");
        }
    }

    /**
     * Optional enforcement (nexus.allocation.enforce): when true, ROLE_FACULTY can create/generate papers
     * only for courses actively allocated to them; HOD and Admin are exempt.
     */
    public void assertFacultyAllowedForCourse(String courseId, Faculty caller) {
        if (!allocationEnforced || caller == null) {
            return;
        }
        if (callerIdentityService.isAdminOrHod(caller)) {
            return;
        }
        if (courseId == null || courseId.isBlank()) {
            return;
        }
        boolean allocated = allocationRepository.existsByCourseIdAndFacultyIdAndActiveTrue(
                courseId.trim(), caller.getFacultyId());
        if (!allocated) {
            throw new ForbiddenException("Course " + courseId.trim() + " is not allocated to you.");
        }
    }

    public boolean isActivelyAllocated(String courseId, String facultyId) {
        if (courseId == null || facultyId == null) return false;
        return allocationRepository.existsByCourseIdAndFacultyIdAndActiveTrue(courseId.trim(), facultyId.trim());
    }

    @Transactional(readOnly = true)
    public List<AllocationDto> getCourseAllocations(String courseId, Long callerUserId, String callerFacultyId) {
        requireFeatureEnabled();
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        if (!callerIdentityService.isAdminOrHod(caller)) {
            throw new ForbiddenException("Only Admin or HOD can view course allocations.");
        }
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found: " + courseId));
        enforceCourseCollegeAccess(caller, course);

        List<CourseAllocation> rows = allocationRepository
                .findByCourseIdAndActiveTrueOrderByAcademicYearDescSemesterDescFacultyIdAsc(course.getCourseId());
        Map<String, Faculty> facultyMap = loadFacultyMapByFacultyIds(rows.stream()
                .map(CourseAllocation::getFacultyId)
                .collect(Collectors.toSet()));

        List<AllocationDto> out = new ArrayList<>();
        for (CourseAllocation row : rows) {
            Faculty target = facultyMap.get(row.getFacultyId());
            if (callerIdentityService.isHod(caller) && target != null
                    && !callerIdentityService.sameDepartment(caller, target)) {
                continue;
            }
            out.add(toAllocationDto(row, target));
        }
        return out;
    }

    @Transactional
    public List<AllocationDto> assignAllocations(String courseId,
                                                 AssignAllocationRequest req,
                                                 Long callerUserId,
                                                 String callerFacultyId) {
        requireFeatureEnabled();
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        if (!callerIdentityService.isAdminOrHod(caller)) {
            throw new ForbiddenException("Only Admin or HOD can assign courses.");
        }
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found: " + courseId));
        enforceCourseCollegeAccess(caller, course);

        if (req == null) {
            throw new IllegalArgumentException("Allocation payload is required.");
        }
        String semester = req.semester != null ? req.semester.trim() : "";
        String academicYear = req.academicYear != null ? req.academicYear.trim() : "";
        if (semester.isEmpty()) {
            throw new IllegalArgumentException("Semester is required (for example, 2026-27 ODD).");
        }
        if (academicYear.isEmpty()) {
            academicYear = extractAcademicYear(semester);
        }

        Set<String> requestedIdentifiers = new LinkedHashSet<>();
        if (req.facultyId != null && !req.facultyId.isBlank()) {
            requestedIdentifiers.add(req.facultyId.trim());
        }
        if (req.facultyIds != null) {
            for (String fId : req.facultyIds) {
                if (fId != null && !fId.isBlank()) {
                    requestedIdentifiers.add(fId.trim());
                }
            }
        }
        if (requestedIdentifiers.isEmpty() && !Boolean.TRUE.equals(req.replaceSemester)) {
            throw new IllegalArgumentException("At least one faculty member must be selected.");
        }

        List<Faculty> targets = new ArrayList<>();
        Set<String> normalizedFacultyIds = new LinkedHashSet<>();
        for (String identifier : requestedIdentifiers) {
            Faculty target = resolveFacultyTarget(identifier);
            if (!target.isActive()) {
                throw new IllegalArgumentException("Faculty account is inactive: " + target.getFacultyId());
            }
            if (!callerIdentityService.sameCollege(caller, target)) {
                throw new ForbiddenException("Cannot allocate faculty from another college: " + target.getFacultyId());
            }
            if (callerIdentityService.isHod(caller) && !callerIdentityService.sameDepartment(caller, target)) {
                throw new ForbiddenException("HOD can allocate only faculty within their department: " + target.getFacultyId());
            }
            if (normalizedFacultyIds.add(target.getFacultyId())) {
                targets.add(target);
            }
        }

        if (Boolean.TRUE.equals(req.replaceSemester)) {
            List<CourseAllocation> existingActive = allocationRepository
                    .findByCourseIdAndActiveTrueOrderByAcademicYearDescSemesterDescFacultyIdAsc(course.getCourseId());
            for (CourseAllocation existing : existingActive) {
                if (academicYear.equalsIgnoreCase(existing.getAcademicYear())
                        && semester.equalsIgnoreCase(existing.getSemester())
                        && !normalizedFacultyIds.contains(existing.getFacultyId())) {
                    if (callerIdentityService.isHod(caller)) {
                        Faculty existingFac = facultyRepository.findByFacultyId(existing.getFacultyId()).orElse(null);
                        if (existingFac != null && !callerIdentityService.sameDepartment(caller, existingFac)) {
                            continue;
                        }
                    }
                    existing.setActive(false);
                    allocationRepository.save(existing);
                }
            }
        }

        Map<String, Faculty> targetByFacId = targets.stream()
                .collect(Collectors.toMap(Faculty::getFacultyId, Function.identity(), (a, b) -> a));
        List<AllocationDto> savedDtos = new ArrayList<>();

        for (Faculty target : targets) {
            Optional<CourseAllocation> existingOpt = allocationRepository
                    .findByCourseIdAndFacultyIdAndAcademicYearAndSemester(
                            course.getCourseId(), target.getFacultyId(), academicYear, semester);
            if (existingOpt.isPresent()) {
                CourseAllocation existing = existingOpt.get();
                if (!existing.isActive()) {
                    existing.setActive(true);
                    existing.setAssignedBy(caller.getFacultyId());
                    existing = allocationRepository.save(existing);
                } else if (!Boolean.TRUE.equals(req.replaceSemester) && requestedIdentifiers.size() == 1) {
                    throw new ConflictException("Faculty " + target.getFacultyId()
                            + " is already allocated to " + course.getCourseId() + " for " + semester + ".");
                }
                savedDtos.add(toAllocationDto(existing, targetByFacId.get(existing.getFacultyId())));
                continue;
            }

            CourseAllocation alloc = new CourseAllocation();
            alloc.setCourseId(course.getCourseId());
            alloc.setFacultyId(target.getFacultyId());
            alloc.setAcademicYear(academicYear);
            alloc.setSemester(semester);
            alloc.setAssignedBy(caller.getFacultyId());
            alloc.setActive(true);
            alloc.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
            try {
                CourseAllocation saved = allocationRepository.save(alloc);
                savedDtos.add(toAllocationDto(saved, target));
            } catch (DataIntegrityViolationException ex) {
                throw new ConflictException("Duplicate allocation for " + target.getFacultyId()
                        + " on " + course.getCourseId() + " (" + semester + ").");
            }
        }
        return savedDtos;
    }

    @Transactional
    public void deactivateAllocation(String courseId,
                                     Long allocationId,
                                     String facultyId,
                                     String academicYear,
                                     String semester,
                                     Long callerUserId,
                                     String callerFacultyId) {
        requireFeatureEnabled();
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        if (!callerIdentityService.isAdminOrHod(caller)) {
            throw new ForbiddenException("Only Admin or HOD can remove course allocations.");
        }
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found: " + courseId));
        enforceCourseCollegeAccess(caller, course);

        CourseAllocation target;
        if (allocationId != null) {
            target = allocationRepository.findById(allocationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Allocation not found: " + allocationId));
            if (!course.getCourseId().equals(target.getCourseId())) {
                throw new ResourceNotFoundException("Allocation does not belong to course " + courseId);
            }
        } else if (facultyId != null && !facultyId.isBlank() && semester != null && !semester.isBlank()) {
            String yr = (academicYear != null && !academicYear.isBlank())
                    ? academicYear.trim() : extractAcademicYear(semester.trim());
            target = allocationRepository.findByCourseIdAndFacultyIdAndAcademicYearAndSemester(
                            course.getCourseId(), facultyId.trim(), yr, semester.trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Matching course allocation not found."));
        } else {
            throw new IllegalArgumentException("Specify allocationId or facultyId and semester to remove.");
        }

        if (callerIdentityService.isHod(caller)) {
            Faculty allocatedFac = facultyRepository.findByFacultyId(target.getFacultyId()).orElse(null);
            if (allocatedFac != null && !callerIdentityService.sameDepartment(caller, allocatedFac)) {
                throw new ForbiddenException("HOD cannot modify allocations outside their department.");
            }
        }

        target.setActive(false);
        allocationRepository.save(target);
    }

    @Transactional(readOnly = true)
    public List<MyCourseDto> getMyCourses(Long callerUserId, String callerFacultyId) {
        requireFeatureEnabled();
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);

        List<CourseAllocation> allocations = allocationRepository
                .findByFacultyIdAndActiveTrueOrderByAcademicYearDescSemesterDescCourseIdAsc(caller.getFacultyId());
        if (allocations.isEmpty()) {
            return Collections.emptyList();
        }

        Set<String> courseIds = allocations.stream()
                .map(CourseAllocation::getCourseId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, Course> courseMap = courseRepository.findAllById(courseIds).stream()
                .collect(Collectors.toMap(Course::getCourseId, Function.identity(), (a, b) -> a));

        Map<String, ArchiveReadinessService.ReadinessSummary> readinessMap = Collections.emptyMap();
        if (archiveReadinessService != null) {
            try {
                readinessMap = archiveReadinessService.getReadinessAllCourses();
            } catch (Exception ignored) {}
        }

        List<MyCourseDto> out = new ArrayList<>(allocations.size());
        for (CourseAllocation alloc : allocations) {
            Course c = courseMap.get(alloc.getCourseId());
            if (c == null) continue;
            MyCourseDto dto = new MyCourseDto();
            dto.allocationId = alloc.getId();
            dto.courseId = c.getCourseId();
            dto.courseName = c.getCourseName();
            dto.collegeCode = c.getCollege() != null ? c.getCollege().getCollegeCode() : null;
            dto.academicYear = alloc.getAcademicYear();
            dto.semester = alloc.getSemester();
            dto.assignedBy = alloc.getAssignedBy();
            dto.active = alloc.isActive();
            dto.createdAt = alloc.getCreatedAt() != null ? alloc.getCreatedAt().toString() : null;
            dto.unitCount = c.getSyllabusUnits() != null ? c.getSyllabusUnits().size() : 0;
            dto.readiness = readinessMap.get(c.getCourseId());
            out.add(dto);
        }
        return out;
    }

    private void enforceCourseCollegeAccess(Faculty caller, Course course) {
        if (course.getCollege() != null && caller.getCollege() != null
                && !course.getCollege().getCollegeCode().equalsIgnoreCase(caller.getCollege().getCollegeCode())) {
            throw new ForbiddenException("Access denied for course outside your institution.");
        }
    }

    private Faculty resolveFacultyTarget(String identifier) {
        Optional<Faculty> byFacId = facultyRepository.findByFacultyId(identifier);
        if (byFacId.isPresent()) {
            return byFacId.get();
        }
        try {
            long numericId = Long.parseLong(identifier);
            Optional<Faculty> byId = facultyRepository.findById(numericId);
            if (byId.isPresent()) {
                return byId.get();
            }
        } catch (NumberFormatException ignored) {}
        throw new ResourceNotFoundException("Faculty user not found: " + identifier);
    }

    private Map<String, Faculty> loadFacultyMapByFacultyIds(Collection<String> facultyIds) {
        if (facultyIds == null || facultyIds.isEmpty()) return Collections.emptyMap();
        Set<String> wanted = new HashSet<>(facultyIds);
        Map<String, Faculty> map = new HashMap<>();
        for (Faculty f : facultyRepository.findAll()) {
            if (f.getFacultyId() != null && wanted.contains(f.getFacultyId())) {
                map.put(f.getFacultyId(), f);
            }
        }
        return map;
    }

    private AllocationDto toAllocationDto(CourseAllocation row, Faculty faculty) {
        AllocationDto dto = new AllocationDto();
        dto.id = row.getId();
        dto.courseId = row.getCourseId();
        dto.facultyId = row.getFacultyId();
        dto.facultyName = faculty != null ? faculty.getFullName() : row.getFacultyId();
        dto.facultyEmail = faculty != null ? faculty.getEmail() : null;
        dto.departmentCode = faculty != null && faculty.getDepartment() != null
                ? faculty.getDepartment().getDepartmentCode() : null;
        dto.academicYear = row.getAcademicYear();
        dto.semester = row.getSemester();
        dto.assignedBy = row.getAssignedBy();
        dto.active = row.isActive();
        dto.createdAt = row.getCreatedAt() != null ? row.getCreatedAt().toString() : null;
        return dto;
    }

    static String extractAcademicYear(String semester) {
        if (semester == null || semester.isBlank()) return "CURRENT";
        String[] parts = semester.trim().split("\\s+");
        return parts.length > 0 ? parts[0] : semester.trim();
    }
}
