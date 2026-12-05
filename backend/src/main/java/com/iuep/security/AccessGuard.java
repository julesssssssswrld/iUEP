package com.iuep.security;

import com.iuep.exception.GlobalExceptionHandler.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Per-record ownership checks for endpoints keyed by a student ID.
 * URL rules in SecurityConfig only say "logged in"; this makes sure a student
 * can only reach their own records while staff (ADMIN / FACULTY) can reach any.
 */
@Component
public class AccessGuard {

    public static final String ROLE_STUDENT = "ROLE_STUDENT";
    public static final String ROLE_ADMIN = "ROLE_ADMIN";
    public static final String ROLE_FACULTY = "ROLE_FACULTY";

    /** Allows ADMIN, FACULTY, or the student whose ID is {@code stuId}. */
    public void requireSelfOrStaff(String stuId) {
        if (isStaff()) return;
        requireSelf(stuId);
    }

    /** Allows only the student whose ID is {@code stuId}. */
    public void requireSelf(String stuId) {
        Authentication auth = current();
        if (hasRole(auth, ROLE_STUDENT) && stuId != null && stuId.equals(auth.getName())) return;
        throw ApiException.forbidden("You do not have access to this student's records.");
    }

    public boolean isStaff() {
        Authentication auth = current();
        return hasRole(auth, ROLE_ADMIN) || hasRole(auth, ROLE_FACULTY);
    }

    /** The student ID of the logged-in student. */
    public String currentStudentId() {
        Authentication auth = current();
        if (!hasRole(auth, ROLE_STUDENT)) {
            throw ApiException.forbidden("Student access required.");
        }
        return auth.getName();
    }

    /** The numeric id of the logged-in faculty member. */
    public Long currentFacultyId() {
        return currentStaffId(ROLE_FACULTY);
    }

    /** The numeric id of the logged-in staff member, who must hold {@code role} (admin or faculty). */
    public Long currentStaffId(String role) {
        Authentication auth = current();
        String label = ROLE_ADMIN.equals(role) ? "Admin" : "Faculty";
        if (!hasRole(auth, role)) {
            throw ApiException.forbidden(label + " access required.");
        }
        try {
            return Long.parseLong(auth.getName());
        } catch (NumberFormatException e) {
            throw ApiException.forbidden(label + " access required.");
        }
    }

    private Authentication current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null) {
            throw ApiException.unauthorized("Authentication required.");
        }
        return auth;
    }

    private static boolean hasRole(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }
}
