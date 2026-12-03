package com.iuep.service;

import com.iuep.entity.Admin;
import com.iuep.entity.Faculty;
import com.iuep.entity.User;
import com.iuep.exception.GlobalExceptionHandler.ApiException;
import com.iuep.repository.AdminRepository;
import com.iuep.repository.FacultyRepository;
import com.iuep.repository.UserRepository;
import com.iuep.security.JwtUtil;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Service
public class AuthService {

    private final UserRepository userRepo;
    private final AdminRepository adminRepo;
    private final FacultyRepository facultyRepo;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final SignupSessionService signups;
    private final OtpService otpService;
    private final ResetTokenService resetTokens;

    public AuthService(UserRepository userRepo, AdminRepository adminRepo, FacultyRepository facultyRepo,
                       PasswordEncoder passwordEncoder, JwtUtil jwtUtil,
                       SignupSessionService signups, OtpService otpService,
                       ResetTokenService resetTokens) {
        this.userRepo = userRepo;
        this.adminRepo = adminRepo;
        this.facultyRepo = facultyRepo;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.signups = signups;
        this.otpService = otpService;
        this.resetTokens = resetTokens;
    }

    /** Step 1: Check if student ID exists in the system */
    public Map<String, Object> checkStudent(String stuId) {
        if (stuId == null || !stuId.matches("^\\d{6}$")) {
            throw ApiException.badRequest("Student ID must be exactly 6 digits.");
        }

        var user = userRepo.findByStuId(stuId);
        if (user.isEmpty()) {
            return Map.of("exists", false);
        }

        User u = user.get();
        if (u.getUsername() != null) {
            throw ApiException.conflict("This student ID already has a registered account.");
        }

        String maskedEmail = null;
        if (u.getEmail() != null) {
            String[] parts = u.getEmail().split("@");
            maskedEmail = parts[0].charAt(0) + "***@" + parts[1];
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("exists", true);
        result.put("maskedEmail", maskedEmail);
        return result;
    }

    /** Step 2: Verify student's birthday. Success starts a signup and returns its token. */
    public Map<String, Object> verifyBirthday(String stuId, String birthday) {
        if (stuId == null || birthday == null) {
            throw ApiException.badRequest("Student ID and birthday are required.");
        }

        User user = userRepo.findByStuId(stuId)
                .orElseThrow(() -> ApiException.notFound("Student not found."));

        if (user.getUsername() != null) {
            throw ApiException.conflict("This student ID already has a registered account.");
        }

        // Keyed by the stored ID: the database also matches variants such as a trailing space.
        signups.countBirthdayAttempt(user.getStuId());
        if (!birthday.equals(user.getBirthday())) {
            return Map.of("verified", false);
        }
        signups.clearBirthdayAttempts(user.getStuId());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("verified", true);
        result.put("firstName", user.getFirstName());
        result.put("middleName", user.getMiddleName());
        result.put("lastName", user.getLastName());
        result.put("course", user.getCourse());
        result.put("yearLevel", user.getYearLevel());
        result.put("section", user.getSection());
        result.put("signupToken", signups.start(user.getStuId()));
        return result;
    }

    /** Step 3a: Mail a code to the address the student wants on the account. */
    public Map<String, Object> sendSignupCode(String signupToken, String email) {
        signups.requireActive(signupToken);
        String address = normalizeEmail(email);
        if (address == null || !address.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw ApiException.badRequest("Please enter a valid email address.");
        }
        signups.awaitCode(signupToken, address);
        return otpService.sendOtp(address, "signup");
    }

    /** Step 3b: Check the mailed code and remember on the server that this address is verified. */
    public Map<String, Object> verifySignupCode(String signupToken, String email, String code) {
        signups.requireActive(signupToken);
        String address = normalizeEmail(email);
        if (address == null) {
            throw ApiException.badRequest("Email and code are required.");
        }
        signups.requireCodeSentTo(signupToken, address);
        Map<String, Object> result = otpService.verifyOtp(address, code, "signup");
        signups.confirmEmail(signupToken, address);
        return result;
    }

    /**
     * Step 4: Create account. Refused unless steps 2 and 3 succeeded under {@code signupToken}.
     * Synchronized so two requests cannot both claim the same student or username.
     */
    public synchronized Map<String, Object> register(String stuId, String username, String password,
                                                     String email, String signupToken) {
        if (stuId == null || username == null || password == null) {
            throw ApiException.badRequest("All fields are required.");
        }

        // Username validation: 3-20 chars, alphanumeric + underscores only
        String trimmedUsername = username.trim();
        if (trimmedUsername.length() < 3 || trimmedUsername.length() > 20) {
            throw ApiException.badRequest("Username must be 3-20 characters.");
        }
        if (!trimmedUsername.matches("^[a-zA-Z0-9_]+$")) {
            throw ApiException.badRequest("Username may only contain letters, numbers, and underscores.");
        }

        // Password strength
        if (password.length() < 8) {
            throw ApiException.badRequest("Password must be at least 8 characters.");
        }

        String trimmedStuId = stuId.trim();
        String address = normalizeEmail(email);
        signups.requireVerified(signupToken, trimmedStuId, address);

        User user = userRepo.findByStuId(trimmedStuId)
                .orElseThrow(() -> ApiException.notFound("Student not found."));

        if (user.getUsername() != null) {
            throw ApiException.conflict("This student already has an account.");
        }

        if (userRepo.findByUsername(trimmedUsername).isPresent()) {
            throw ApiException.conflict("Username already taken.");
        }

        // Spent only now, so a taken username does not make the student verify all over again.
        signups.consume(signupToken, trimmedStuId, address);

        user.setUsername(trimmedUsername);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setEmail(address);
        userRepo.save(user);

        return Map.of("success", true, "message", "Account created successfully.");
    }

    /** Student login — returns JWT cookie + user data */
    public Map<String, Object> login(String stuId, String password, HttpServletResponse response) {
        if (stuId == null || password == null) {
            throw ApiException.badRequest("Student ID and password are required.");
        }

        String trimmedStuId = stuId.trim();
        User user = userRepo.findByStuId(trimmedStuId)
                .orElseThrow(() -> ApiException.unauthorized("Invalid credentials."));

        if (user.getUsername() == null) {
            throw ApiException.unauthorized("Invalid credentials.");
        }

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw ApiException.unauthorized("Invalid credentials.");
        }

        // Generate JWT and set cookie
        String token = jwtUtil.generateStudentToken(user.getStuId(), user.getUsername());
        setJwtCookie(response, token);

        Map<String, Object> userData = new LinkedHashMap<>();
        userData.put("stuId", user.getStuId());
        userData.put("username", user.getUsername());
        userData.put("firstName", user.getFirstName());
        userData.put("middleName", user.getMiddleName());
        userData.put("lastName", user.getLastName());
        userData.put("course", user.getCourse());
        userData.put("yearLevel", user.getYearLevel());
        userData.put("section", user.getSection());
        userData.put("profilePic", user.getProfilePic());

        return Map.of("success", true, "user", userData);
    }

    /** Admin login */
    public Map<String, Object> adminLogin(String username, String password, HttpServletResponse response) {
        if (username == null || password == null) {
            throw ApiException.badRequest("Username and password are required.");
        }

        Admin admin = adminRepo.findByUsername(username)
                .orElseThrow(() -> ApiException.unauthorized("Invalid admin credentials."));

        if (admin.getPasswordHash() == null || !passwordEncoder.matches(password, admin.getPasswordHash())) {
            throw ApiException.unauthorized("Invalid admin credentials.");
        }

        String token = jwtUtil.generateAdminToken(admin.getId(), admin.getUsername());
        setJwtCookie(response, token);

        Map<String, Object> adminData = new LinkedHashMap<>();
        adminData.put("id", admin.getId());
        adminData.put("username", admin.getUsername());
        adminData.put("displayName", admin.getDisplayName());
        adminData.put("role", admin.getRole());

        return Map.of("success", true, "admin", adminData);
    }

    /** Faculty (professor) login */
    public Map<String, Object> facultyLogin(String username, String password, HttpServletResponse response) {
        if (username == null || password == null || username.isBlank()) {
            throw ApiException.badRequest("Username and password are required.");
        }

        Faculty faculty = facultyRepo.findByUsername(username.trim())
                .orElseThrow(() -> ApiException.unauthorized("Invalid faculty credentials."));

        if (!verifyPassword(password, faculty.getPasswordHash())) {
            throw ApiException.unauthorized("Invalid faculty credentials.");
        }

        String token = jwtUtil.generateFacultyToken(faculty.getId(), faculty.getUsername());
        setJwtCookie(response, token);

        Map<String, Object> facultyData = new LinkedHashMap<>();
        facultyData.put("id", faculty.getId());
        facultyData.put("username", faculty.getUsername());
        facultyData.put("displayName", faculty.getDisplayName());
        facultyData.put("department", faculty.getDepartment());

        return Map.of("success", true, "faculty", facultyData);
    }

    /** Logout — clear JWT cookie */
    public void logout(HttpServletResponse response) {
        response.addHeader("Set-Cookie",
                "iUEP_token=; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age=0");
    }

    /** Password recovery — check the code mailed to the account. Success returns a reset token. */
    public Map<String, Object> verifyRecoveryCode(String stuId, String code) {
        String email = getEmailForStudent(stuId);
        User user = userRepo.findByStuId(stuId)
                .orElseThrow(() -> ApiException.notFound("No student found with this ID."));
        if (user.getUsername() == null) {
            throw ApiException.badRequest("This student does not have an account.");
        }

        Map<String, Object> result = new LinkedHashMap<>(otpService.verifyOtp(email, code, "password_reset"));
        result.put("resetToken", resetTokens.issue(user.getStuId(), email));
        return result;
    }

    /** Password recovery — set a new password. Refused without the token from {@link #verifyRecoveryCode}. */
    public Map<String, Object> resetPassword(String stuId, String newPassword, String resetToken) {
        if (stuId == null) {
            throw ApiException.badRequest("Student ID is required.");
        }
        if (newPassword == null || newPassword.length() < 8) {
            throw ApiException.badRequest("New password must be at least 8 characters.");
        }
        // Before looking the student up, so a caller without a token learns nothing about the ID.
        resetTokens.require(resetToken, stuId);

        User user = userRepo.findByStuId(stuId)
                .orElseThrow(() -> ApiException.notFound("Student not found."));

        if (user.getUsername() == null) {
            throw ApiException.badRequest("This student does not have an account.");
        }

        String passwordHash = passwordEncoder.encode(newPassword);
        resetTokens.consume(resetToken, stuId, user.getEmail());
        user.setPasswordHash(passwordHash);
        userRepo.save(user);

        return Map.of("success", true, "message", "Password has been reset successfully.");
    }

    /** Look up masked email for a student ID (password recovery) */
    public Map<String, Object> lookupEmail(String stuId) {
        if (stuId == null || !stuId.matches("^\\d{6}$")) {
            throw ApiException.badRequest("Student ID must be exactly 6 digits.");
        }

        User user = userRepo.findByStuId(stuId)
                .orElseThrow(() -> ApiException.notFound("No student found with this ID."));

        if (user.getUsername() == null) {
            throw ApiException.badRequest("This student does not have an account.");
        }

        if (user.getEmail() == null || user.getEmail().isBlank()) {
            throw ApiException.badRequest("No email on file for this student. Contact the registrar.");
        }

        String[] parts = user.getEmail().split("@");
        String masked = parts[0].charAt(0) + "***@" + parts[1];

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("found", true);
        result.put("maskedEmail", masked);
        return result;
    }

    private static String normalizeEmail(String email) {
        return email == null || email.isBlank() ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    /** Verify password — BCrypt only (plain-text migration removed) */
    private boolean verifyPassword(String rawPassword, String storedHash) {
        if (storedHash == null) return false;
        return passwordEncoder.matches(rawPassword, storedHash);
    }

    /** Look up the real email for a student ID (server-side only, not exposed to client) */
    public String getEmailForStudent(String stuId) {
        if (stuId == null || !stuId.matches("^\\d{6}$")) {
            throw ApiException.badRequest("Student ID must be exactly 6 digits.");
        }
        User user = userRepo.findByStuId(stuId)
                .orElseThrow(() -> ApiException.notFound("No student found with this ID."));
        if (user.getEmail() == null || user.getEmail().isBlank()) {
            throw ApiException.badRequest("No email on file for this student.");
        }
        return user.getEmail();
    }

    private void setJwtCookie(HttpServletResponse response, String token) {
        String cookieHeader = String.format(
                "iUEP_token=%s; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age=86400",
                token
        );
        response.addHeader("Set-Cookie", cookieHeader);
    }
}
