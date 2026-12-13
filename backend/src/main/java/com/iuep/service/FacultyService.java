package com.iuep.service;

import com.iuep.logging.Mask;
import com.iuep.entity.IdApplication;
import com.iuep.entity.StudentGrade;
import com.iuep.entity.Subject;
import com.iuep.entity.User;
import com.iuep.exception.GlobalExceptionHandler.ApiException;
import com.iuep.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * Student and grade CRUD for the faculty dashboard.
 * Validation is done by hand (same style as the rest of the services) and every write is audited.
 */
@Service
public class FacultyService {

    private static final Logger log = LoggerFactory.getLogger(FacultyService.class);

    public static final int MAX_IMPORT_ROWS = 500;

    static final List<String> VALID_GRADES = List.of(
            "1.00", "1.25", "1.50", "1.75", "2.00", "2.25", "2.50", "2.75", "3.00", "5.00", "INC", "DRP");
    static final List<String> VALID_SEMESTERS = List.of("1st Semester", "2nd Semester");

    private static final String NAME_PATTERN = "^[\\p{L} .'-]+$";
    private static final String EMAIL_PATTERN = "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$";

    private final UserRepository userRepo;
    private final GradeRepository gradeRepo;
    private final SubjectRepository subjectRepo;
    private final CourseRepository courseRepo;
    private final IdApplicationRepository appRepo;
    private final UploadCleanupService uploadCleanup;
    private final NotificationService notificationService;
    private final AuditService audit;

    public FacultyService(UserRepository userRepo, GradeRepository gradeRepo, SubjectRepository subjectRepo,
                          CourseRepository courseRepo, IdApplicationRepository appRepo,
                          UploadCleanupService uploadCleanup, NotificationService notificationService,
                          AuditService audit) {
        this.userRepo = userRepo;
        this.gradeRepo = gradeRepo;
        this.subjectRepo = subjectRepo;
        this.courseRepo = courseRepo;
        this.appRepo = appRepo;
        this.uploadCleanup = uploadCleanup;
        this.notificationService = notificationService;
        this.audit = audit;
    }

    // ══════════════════════════════════════════════
    //  Students
    // ══════════════════════════════════════════════

    public List<Map<String, Object>> listStudents(String course, String yearLevel, String section) {
        String c = blankToNull(course);
        String y = blankToNull(yearLevel);
        String s = blankToNull(section);
        return userRepo.findAll().stream()
                .filter(u -> c == null || c.equalsIgnoreCase(u.getCourse()))
                .filter(u -> y == null || y.equals(u.yearLevelText()))
                .filter(u -> s == null || s.equalsIgnoreCase(u.getSection()))
                .sorted(Comparator.comparing((User u) -> nz(u.getLastName()), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(u -> nz(u.getFirstName()), String.CASE_INSENSITIVE_ORDER))
                .map(this::toStudentMap)
                .toList();
    }

    public Map<String, Object> getStudent(String stuId) {
        Map<String, Object> m = toStudentMap(findStudent(stuId));
        m.put("gradeCount", gradeRepo.countByStuId(stuId));
        return m;
    }

    public Map<String, Object> createStudent(Map<String, ?> body) {
        StudentInput in = validateStudent(body, true);
        if (userRepo.existsByStuId(in.stuId)) {
            throw ApiException.conflict("A student with ID " + in.stuId + " already exists.");
        }
        User u = new User();
        u.setStuId(in.stuId);
        apply(in, u);
        userRepo.save(u);
        audit.record("CREATE_STUDENT", "student:" + in.stuId, in.describe());
        return toStudentMap(u);
    }

    public Map<String, Object> updateStudent(String stuId, Map<String, ?> body) {
        User u = findStudent(stuId);
        StudentInput in = validateStudent(body, false);
        String before = describe(u);
        // A registered student's address was verified by the student and receives their reset codes
        String verifiedEmail = u.getUsername() != null ? u.getEmail() : null;
        if (verifiedEmail != null && in.email != null && !in.email.equalsIgnoreCase(verifiedEmail)) {
            throw ApiException.badRequest("This student has registered, so their email can't be changed here.");
        }
        apply(in, u);
        if (verifiedEmail != null) u.setEmail(verifiedEmail);
        userRepo.save(u);
        audit.record("UPDATE_STUDENT", "student:" + stuId, "before: " + before + " | after: " + in.describe());
        return toStudentMap(u);
    }

    /**
     * Hard-deletes a student with their grades and ID applications. Uploaded files (ID photo,
     * COR, profile picture) are removed only after the transaction commits, so a rollback never leaves
     * DB rows pointing at missing files.
     */
    @Transactional
    public Map<String, Object> deleteStudent(String stuId) {
        User u = findStudent(stuId);

        List<IdApplication> apps = appRepo.findByStudentId(stuId);
        List<String> uploadPaths = new ArrayList<>();
        if (u.getProfilePic() != null) uploadPaths.add(u.getProfilePic());
        for (IdApplication app : apps) {
            if (app.getPhotoPath() != null) uploadPaths.add(app.getPhotoPath());
            if (app.getCorPath() != null) uploadPaths.add(app.getCorPath());
        }

        long grades = gradeRepo.countByStuId(stuId);
        gradeRepo.deleteAllByStuId(stuId);
        appRepo.deleteAll(apps);
        userRepo.delete(u);

        audit.record("DELETE_STUDENT", "student:" + stuId,
                describe(u) + " | grades=" + grades + ", idApplications=" + apps.size());

        Runnable afterCommit = () -> {
            int deleted = uploadCleanup.deleteUploads(uploadPaths);
            if (deleted > 0) log.info("[Faculty] Removed {} uploaded file(s) of deleted student {}", deleted, Mask.ids(stuId));
            if (!apps.isEmpty()) {
                notificationService.notifyAdmins("student_deleted", Map.of("studentId", stuId));
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    afterCommit.run();
                }
            });
        } else {
            afterCommit.run();
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("deletedGrades", grades);
        result.put("deletedIdApplications", apps.size());
        return result;
    }

    /**
     * Creates students from rows parsed client-side. Invalid rows are reported, rows whose
     * student ID already exists (in the DB or earlier in the file) are skipped.
     */
    @Transactional
    public Map<String, Object> importStudents(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            throw ApiException.badRequest("No rows to import.");
        }
        if (rows.size() > MAX_IMPORT_ROWS) {
            throw ApiException.badRequest("At most " + MAX_IMPORT_ROWS + " rows can be imported at once.");
        }

        List<Map<String, Object>> created = new ArrayList<>();
        List<Map<String, Object>> skipped = new ArrayList<>();
        List<Map<String, Object>> errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (int i = 0; i < rows.size(); i++) {
            int rowNumber = i + 1;
            Map<String, Object> row = rows.get(i) != null ? rows.get(i) : Map.of();
            String rawId = row.get("stuId") != null ? String.valueOf(row.get("stuId")).trim() : "";
            try {
                StudentInput in = validateStudent(row, true);
                if (!seen.add(in.stuId)) {
                    skipped.add(rowResult(rowNumber, in.stuId, "Duplicate student ID in file."));
                    continue;
                }
                if (userRepo.existsByStuId(in.stuId)) {
                    skipped.add(rowResult(rowNumber, in.stuId, "Student already exists."));
                    continue;
                }
                User u = new User();
                u.setStuId(in.stuId);
                apply(in, u);
                userRepo.save(u);
                created.add(rowResult(rowNumber, in.stuId, null));
            } catch (ApiException e) {
                errors.add(rowResult(rowNumber, rawId, e.getMessage()));
            }
        }

        audit.record("IMPORT_STUDENTS", "students",
                "rows=" + rows.size() + ", created=" + created.size()
                        + ", skipped=" + skipped.size() + ", errors=" + errors.size());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", created);
        result.put("skipped", skipped);
        result.put("errors", errors);
        return result;
    }

    // ══════════════════════════════════════════════
    //  Grades
    // ══════════════════════════════════════════════

    public List<Map<String, Object>> listGrades(String stuId) {
        findStudent(stuId);
        return gradeRepo.findByStuIdOrderByYearLevelAscSemesterAsc(stuId).stream()
                .sorted(Comparator.comparingInt(StudentGrade::getYearLevel)
                        .thenComparing(StudentGrade::getSemester)
                        .thenComparing(g -> g.getSubject().getSubjectCode()))
                .map(this::toGradeMap)
                .toList();
    }

    public Map<String, Object> addGrade(String stuId, Map<String, ?> body) {
        findStudent(stuId);
        GradeInput in = validateGrade(body);
        ensureNoDuplicateGrade(stuId, in, null);

        StudentGrade g = new StudentGrade();
        g.setStuId(stuId);
        apply(in, g);
        gradeRepo.save(g);
        audit.record("CREATE_GRADE", "student:" + stuId, in.describe());
        return toGradeMap(g);
    }

    public Map<String, Object> updateGrade(Long gradeId, Map<String, ?> body) {
        StudentGrade g = findGrade(gradeId);
        GradeInput in = validateGrade(body);
        ensureNoDuplicateGrade(g.getStuId(), in, g.getId());

        String before = describe(g);
        apply(in, g);
        gradeRepo.save(g);
        audit.record("UPDATE_GRADE", "student:" + g.getStuId(),
                "gradeId=" + gradeId + " | before: " + before + " | after: " + in.describe());
        return toGradeMap(g);
    }

    public Map<String, Object> deleteGrade(Long gradeId) {
        StudentGrade g = findGrade(gradeId);
        gradeRepo.delete(g);
        audit.record("DELETE_GRADE", "student:" + g.getStuId(), "gradeId=" + gradeId + " | " + describe(g));
        return Map.of("success", true);
    }

    public List<Map<String, Object>> listSubjects() {
        return subjectRepo.findAll().stream()
                .sorted(Comparator.comparing(Subject::getSubjectCode, String.CASE_INSENSITIVE_ORDER))
                .map(this::toSubjectMap)
                .toList();
    }

    /** The subjects a student takes in one term, in curriculum order. Empty for courses without a curriculum. */
    public List<Map<String, Object>> listCurriculum(String stuId, int yearLevel, String semester) {
        if (!"BSIT".equals(findStudent(stuId).getCourse())) return List.of();
        return Curriculum.bsit(yearLevel, semester).stream()
                .map(subjectRepo::findBySubjectCode)
                .flatMap(Optional::stream)
                .map(this::toSubjectMap)
                .toList();
    }

    /**
     * Saves the grades of one term together: new subjects are added and changed grades updated.
     * Every row is checked before anything is written.
     */
    @Transactional
    public Map<String, Object> saveTermGrades(String stuId, Map<String, ?> body) {
        User student = findStudent(stuId);
        if (body == null || !(body.get("grades") instanceof List<?> rows) || rows.isEmpty()) {
            throw ApiException.badRequest("Choose at least one grade.");
        }

        List<GradeInput> inputs = new ArrayList<>();
        Set<String> codes = new HashSet<>();
        for (Object row : rows) {
            Map<String, Object> merged = new HashMap<>(body);
            if (row instanceof Map<?, ?> values) values.forEach((k, v) -> merged.put(String.valueOf(k), v));
            GradeInput in = validateGrade(merged);
            if (!codes.add(in.subject.getSubjectCode())) {
                throw ApiException.badRequest(in.subject.getSubjectCode() + " is listed twice.");
            }
            inputs.add(in);
        }
        if (student.getYearLevel() != null && inputs.get(0).yearLevel > student.getYearLevel()) {
            throw ApiException.badRequest("This student has not reached that year level.");
        }

        int created = 0;
        int updated = 0;
        List<String> changes = new ArrayList<>();
        for (GradeInput in : inputs) {
            StudentGrade g = gradeRepo.findByStuIdAndSubject_IdAndSemesterAndAcademicYear(
                    stuId, in.subject.getId(), in.semester, in.academicYear).stream().findFirst().orElse(null);
            if (g == null) {
                g = new StudentGrade();
                g.setStuId(stuId);
                created++;
                changes.add(in.describe());
            } else if (!g.getGrade().equals(in.grade) || g.getYearLevel() != in.yearLevel) {
                updated++;
                changes.add(describe(g) + " -> " + in.describe());
            } else {
                continue;
            }
            apply(in, g);
            gradeRepo.save(g);
        }
        if (!changes.isEmpty()) {
            audit.record("SAVE_TERM_GRADES", "student:" + stuId, String.join("; ", changes));
        }
        return Map.of("created", created, "updated", updated);
    }

    // ══════════════════════════════════════════════
    //  Validation
    // ══════════════════════════════════════════════

    private record StudentInput(String stuId, String firstName, String middleName, String lastName,
                                String course, int yearLevel, String section, LocalDate birthday, String email) {
        String describe() {
            return String.format("%s, %s %s | %s %s-%s | bday=%s | email=%s",
                    lastName, firstName, middleName != null ? middleName : "",
                    course, yearLevel, section, maskedBirthday(birthday), email != null ? Mask.emails(email) : "");
        }
    }

    private StudentInput validateStudent(Map<String, ?> body, boolean requireStuId) {
        if (body == null) throw ApiException.badRequest("Request body is required.");

        String stuId = str(body, "stuId");
        if (requireStuId && (stuId == null || !stuId.matches("^\\d{6}$"))) {
            throw ApiException.badRequest("Student ID must be exactly 6 digits.");
        }

        String firstName = requireName(str(body, "firstName"), "First name");
        String lastName = requireName(str(body, "lastName"), "Last name");
        String middleName = str(body, "middleName");
        if (middleName != null) middleName = requireName(middleName, "Middle name");

        String course = str(body, "course");
        if (course == null) throw ApiException.badRequest("Course is required.");
        course = course.toUpperCase(Locale.ROOT);
        if (!courseRepo.existsById(course)) {
            throw ApiException.badRequest("Unknown course code: " + course + ".");
        }

        String yearLevel = str(body, "yearLevel");
        if (yearLevel == null || !yearLevel.matches("^[1-5]$")) {
            throw ApiException.badRequest("Year level must be a number from 1 to 5.");
        }

        String section = str(body, "section");
        if (section == null || !section.matches("^[A-Za-z]{1,2}$")) {
            throw ApiException.badRequest("Section must be 1-2 letters (e.g. E).");
        }
        section = section.toUpperCase(Locale.ROOT);

        String birthdayText = str(body, "birthday");
        if (birthdayText == null) throw ApiException.badRequest("Birthday is required (YYYY-MM-DD).");
        LocalDate birthday;
        try {
            birthday = LocalDate.parse(birthdayText);
            if (birthday.isAfter(LocalDate.now()) || birthday.getYear() < 1900) {
                throw ApiException.badRequest("Birthday is out of range.");
            }
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("Birthday must be a valid date in YYYY-MM-DD format.");
        }

        String email = str(body, "email");
        if (email != null) {
            if (email.length() > 254 || !email.matches(EMAIL_PATTERN)) {
                throw ApiException.badRequest("Email address is not valid.");
            }
            email = email.toLowerCase(Locale.ROOT);
        }

        return new StudentInput(stuId, firstName, middleName, lastName, course, Integer.parseInt(yearLevel),
                section, birthday, email);
    }

    private String requireName(String value, String label) {
        if (value == null) throw ApiException.badRequest(label + " is required.");
        if (value.length() > 50) throw ApiException.badRequest(label + " must be at most 50 characters.");
        if (!value.matches(NAME_PATTERN)) throw ApiException.badRequest(label + " contains invalid characters.");
        return value;
    }

    private record GradeInput(Subject subject, String grade, String semester, String academicYear, int yearLevel) {
        String describe() {
            return String.format("%s=%s | %s %s | year %d",
                    subject.getSubjectCode(), grade, semester, academicYear, yearLevel);
        }
    }

    private GradeInput validateGrade(Map<String, ?> body) {
        if (body == null) throw ApiException.badRequest("Request body is required.");

        String code = str(body, "subjectCode");
        if (code == null) throw ApiException.badRequest("Subject is required.");
        Subject subject = subjectRepo.findBySubjectCode(code)
                .orElseThrow(() -> ApiException.badRequest("Unknown subject code: " + code + "."));

        String grade = normalizeGrade(str(body, "grade"));

        String semester = str(body, "semester");
        if (semester == null || !VALID_SEMESTERS.contains(semester)) {
            throw ApiException.badRequest("Semester must be one of: " + String.join(", ", VALID_SEMESTERS) + ".");
        }

        String ay = str(body, "academicYear");
        if (ay == null || !ay.matches("^\\d{4}-\\d{4}$")
                || Integer.parseInt(ay.substring(5)) != Integer.parseInt(ay.substring(0, 4)) + 1) {
            throw ApiException.badRequest("Academic year must look like 2025-2026.");
        }

        String yl = str(body, "yearLevel");
        if (yl == null || !yl.matches("^[1-5]$")) {
            throw ApiException.badRequest("Grade year level must be a number from 1 to 5.");
        }

        return new GradeInput(subject, grade, semester, ay, Integer.parseInt(yl));
    }

    /** Accepts "1.5", "1.50", "inc" etc. and returns the canonical stored form. */
    private String normalizeGrade(String raw) {
        if (raw == null) throw ApiException.badRequest("Grade is required.");
        String g = raw.toUpperCase(Locale.ROOT);
        if (g.matches("^\\d(\\.\\d{1,2})?$")) {
            g = String.format(Locale.ROOT, "%.2f", Double.parseDouble(g));
        }
        if (!VALID_GRADES.contains(g)) {
            throw ApiException.badRequest("Grade must be one of: " + String.join(", ", VALID_GRADES) + ".");
        }
        return g;
    }

    private void ensureNoDuplicateGrade(String stuId, GradeInput in, Long excludeId) {
        boolean dup = gradeRepo.findByStuIdAndSubject_IdAndSemesterAndAcademicYear(
                        stuId, in.subject.getId(), in.semester, in.academicYear).stream()
                .anyMatch(g -> !g.getId().equals(excludeId));
        if (dup) {
            throw ApiException.conflict("This student already has a grade for "
                    + in.subject.getSubjectCode() + " in " + in.semester + " " + in.academicYear + ".");
        }
    }

    // ══════════════════════════════════════════════
    //  Helpers
    // ══════════════════════════════════════════════

    private User findStudent(String stuId) {
        if (stuId == null || !stuId.matches("^\\d{6}$")) {
            throw ApiException.badRequest("Student ID must be exactly 6 digits.");
        }
        return userRepo.findByStuId(stuId).orElseThrow(() -> ApiException.notFound("Student not found."));
    }

    private StudentGrade findGrade(Long id) {
        return gradeRepo.findById(id).orElseThrow(() -> ApiException.notFound("Grade not found."));
    }

    private static void apply(StudentInput in, User u) {
        u.setFirstName(in.firstName);
        u.setMiddleName(in.middleName);
        u.setLastName(in.lastName);
        u.setCourse(in.course);
        u.setYearLevel(in.yearLevel);
        u.setSection(in.section);
        u.setBirthday(in.birthday);
        u.setEmail(in.email);
    }

    private static void apply(GradeInput in, StudentGrade g) {
        g.setSubject(in.subject);
        g.setGrade(in.grade);
        g.setSemester(in.semester);
        g.setAcademicYear(in.academicYear);
        g.setYearLevel(in.yearLevel);
    }

    private Map<String, Object> toStudentMap(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stuId", u.getStuId());
        m.put("firstName", u.getFirstName());
        m.put("middleName", u.getMiddleName());
        m.put("lastName", u.getLastName());
        m.put("course", u.getCourse());
        m.put("yearLevel", u.yearLevelText());
        m.put("section", u.getSection());
        m.put("birthday", u.birthdayText());
        m.put("email", u.getEmail());
        m.put("registered", u.getUsername() != null);
        m.put("createdAt", u.getCreatedAt());
        return m;
    }

    private Map<String, Object> toSubjectMap(Subject s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("subjectCode", s.getSubjectCode());
        m.put("description", s.getDescription());
        return m;
    }

    private Map<String, Object> toGradeMap(StudentGrade g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", g.getId());
        m.put("subjectCode", g.getSubject().getSubjectCode());
        m.put("description", g.getSubject().getDescription());
        m.put("grade", g.getGrade());
        m.put("semester", g.getSemester());
        m.put("academicYear", g.getAcademicYear());
        m.put("yearLevel", g.getYearLevel());
        return m;
    }

    private static String describe(User u) {
        return String.format("%s, %s %s | %s %s-%s | bday=%s | email=%s",
                u.getLastName(), u.getFirstName(), nz(u.getMiddleName()),
                u.getCourse(), u.getYearLevel(), u.getSection(), maskedBirthday(u.getBirthday()), nz(Mask.emails(u.getEmail())));
    }

    /** The audit trail records that a birthday is set, not what it is. */
    private static String maskedBirthday(LocalDate birthday) {
        return birthday == null ? null : "****-**-**";
    }

    private static String describe(StudentGrade g) {
        return String.format("%s=%s | %s %s | year %d", g.getSubject().getSubjectCode(), g.getGrade(),
                g.getSemester(), g.getAcademicYear(), g.getYearLevel());
    }

    private static Map<String, Object> rowResult(int row, String stuId, String message) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("row", row);
        m.put("stuId", stuId);
        if (message != null) m.put("message", message);
        return m;
    }

    /** Reads a body value as a trimmed string; numbers from spreadsheets are accepted too. */
    private static String str(Map<String, ?> body, String key) {
        Object v = body.get(key);
        if (v == null) return null;
        String s;
        if (v instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())) {
            s = String.valueOf(n.longValue());
        } else {
            s = String.valueOf(v);
        }
        s = s.trim();
        return s.isEmpty() ? null : s;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
