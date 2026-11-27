package com.iuep.service;

import com.iuep.entity.Faculty;
import com.iuep.exception.GlobalExceptionHandler.ApiException;
import com.iuep.repository.FacultyRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/** The signed-in faculty member's own account: profile and password change. Accounts are seeded, not created in the app. */
@Service
public class FacultyAccountService {

    static final int MIN_PASSWORD_LENGTH = 8;

    private final FacultyRepository facultyRepo;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;

    public FacultyAccountService(FacultyRepository facultyRepo, PasswordEncoder passwordEncoder, AuditService audit) {
        this.facultyRepo = facultyRepo;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
    }

    public Map<String, Object> getFaculty(Long id) {
        return toMap(find(id));
    }

    /** Faculty changing their own password — current password required. */
    public Map<String, Object> changeOwnPassword(Long id, String currentPassword, String newPassword) {
        if (currentPassword == null || currentPassword.isEmpty()) {
            throw ApiException.badRequest("Current password is required.");
        }
        validatePassword(newPassword);
        Faculty f = find(id);
        if (!passwordEncoder.matches(currentPassword, f.getPasswordHash())) {
            throw ApiException.unauthorized("Current password is incorrect.");
        }
        f.setPasswordHash(passwordEncoder.encode(newPassword));
        facultyRepo.save(f);
        audit.record("CHANGE_OWN_PASSWORD", "faculty:" + f.getUsername(), null);
        return Map.of("success", true);
    }

    private Faculty find(Long id) {
        return facultyRepo.findById(id).orElseThrow(() -> ApiException.notFound("Faculty account not found."));
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw ApiException.badRequest("Password must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        if (password.length() > 72) {
            throw ApiException.badRequest("Password must be at most 72 characters.");
        }
    }

    private Map<String, Object> toMap(Faculty f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", f.getId());
        m.put("username", f.getUsername());
        m.put("firstName", f.getFirstName());
        m.put("lastName", f.getLastName());
        m.put("displayName", f.getDisplayName());
        m.put("email", f.getEmail());
        m.put("department", f.getDepartment());
        m.put("createdAt", f.getCreatedAt());
        return m;
    }
}
