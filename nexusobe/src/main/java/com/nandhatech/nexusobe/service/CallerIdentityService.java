package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.FacultyRepository;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;

@Service
public class CallerIdentityService {

    private final FacultyRepository facultyRepository;

    public CallerIdentityService(FacultyRepository facultyRepository) {
        this.facultyRepository = facultyRepository;
    }

    public Faculty resolveRequiredCaller(Long userId, String facultyId) {
        Faculty found = resolveOptionalCaller(userId, facultyId);
        if (found == null) {
            throw new ForbiddenException("Valid signed-in user identity is required.");
        }
        if (!found.isActive()) {
            throw new ForbiddenException("Your account is deactivated.");
        }
        return found;
    }

    public Faculty resolveOptionalCaller(Long userId, String facultyId) {
        if (facultyId != null && !facultyId.isBlank()) {
            Optional<Faculty> byFacId = facultyRepository.findByFacultyId(facultyId.trim());
            if (byFacId.isPresent()) {
                return byFacId.get();
            }
        }
        if (userId != null) {
            Optional<Faculty> byId = facultyRepository.findById(userId);
            if (byId.isPresent()) {
                return byId.get();
            }
        }
        return null;
    }

    public boolean isAdmin(Faculty f) {
        return f != null && f.getRole() != null && "ROLE_ADMIN".equalsIgnoreCase(f.getRole().trim());
    }

    public boolean isHod(Faculty f) {
        return f != null && f.getRole() != null && "ROLE_HOD".equalsIgnoreCase(f.getRole().trim());
    }

    public boolean isAdminOrHod(Faculty f) {
        return isAdmin(f) || isHod(f);
    }

    public String normalizedRole(Faculty f) {
        if (f == null || f.getRole() == null) return "";
        return f.getRole().trim().toUpperCase(Locale.ROOT);
    }

    public String departmentCode(Faculty f) {
        if (f == null || f.getDepartment() == null || f.getDepartment().getDepartmentCode() == null) return "";
        return f.getDepartment().getDepartmentCode().trim().toUpperCase(Locale.ROOT);
    }

    public String collegeCode(Faculty f) {
        if (f == null || f.getCollege() == null || f.getCollege().getCollegeCode() == null) return "";
        return f.getCollege().getCollegeCode().trim().toUpperCase(Locale.ROOT);
    }

    public boolean sameDepartment(Faculty a, Faculty b) {
        String da = departmentCode(a);
        String db = departmentCode(b);
        return !da.isEmpty() && da.equalsIgnoreCase(db) && sameCollege(a, b);
    }

    public boolean sameCollege(Faculty a, Faculty b) {
        String ca = collegeCode(a);
        String cb = collegeCode(b);
        return !ca.isEmpty() && ca.equalsIgnoreCase(cb);
    }
}
