package com.iuep;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iuep.entity.IdApplication;
import com.iuep.repository.GradeRepository;
import com.iuep.repository.IdApplicationRepository;
import com.iuep.repository.SubjectRepository;
import com.iuep.repository.UserRepository;
import com.iuep.service.UploadCleanupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Faculty CRUD, role separation and per-student ownership checks.
 * Runs against the temporary *_test database and a throwaway upload folder so real data is untouched.
 * Needs the database server running and set up (powershell -File scripts/db.ps1 setup).
 */
@SpringBootTest
@AutoConfigureMockMvc
class FacultyAccessTests {

    private static final Path TEMP_DIR = createTempDir();
    private static final Path UPLOAD_DIR = TEMP_DIR.resolve("uploads");

    @DynamicPropertySource
    static void isolatedStorage(DynamicPropertyRegistry registry) {
        registry.add("app.upload-dir", () -> UPLOAD_DIR.toString());
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("iuep-faculty-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository userRepo;
    @Autowired GradeRepository gradeRepo;
    @Autowired SubjectRepository subjectRepo;
    @Autowired IdApplicationRepository appRepo;
    @Autowired UploadCleanupService uploadCleanup;

    private String subjectCode;

    private static RequestPostProcessor faculty() {
        return user("1").roles("FACULTY");
    }

    private static RequestPostProcessor admin() {
        return user("1").roles("ADMIN");
    }

    private static RequestPostProcessor student(String stuId) {
        return user(stuId).roles("STUDENT");
    }

    private static Map<String, Object> studentBody(String stuId) {
        return Map.of(
                "stuId", stuId,
                "firstName", "Test",
                "middleName", "Q",
                "lastName", "Student",
                "course", "BSIT",
                "yearLevel", "3",
                "section", "e",
                "birthday", "2004-05-12",
                "email", "Test.Student@Example.com");
    }

    private String body(Object o) throws Exception {
        return json.writeValueAsString(o);
    }

    private void createStudent(String stuId) throws Exception {
        mvc.perform(post("/api/faculty/students").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(studentBody(stuId))))
                .andExpect(status().isCreated());
    }

    @BeforeEach
    void setUp() {
        subjectCode = subjectRepo.findAll().get(0).getSubjectCode();
    }

    /* ── Student CRUD ── */

    @Test
    void facultyCanCreateUpdateAndDeleteStudent() throws Exception {
        mvc.perform(post("/api/faculty/students").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(studentBody("990001"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.stuId").value("990001"))
                .andExpect(jsonPath("$.section").value("E"))
                .andExpect(jsonPath("$.email").value("test.student@example.com"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.registered").value(false));

        mvc.perform(get("/api/faculty/students").with(faculty()).param("course", "BSIT").param("section", "E"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.stuId == '990001')]").exists());

        mvc.perform(put("/api/faculty/students/990001").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("firstName", "Renamed", "lastName", "Student", "course", "BSIT",
                                "yearLevel", "4", "section", "A", "birthday", "2004-05-12"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Renamed"))
                .andExpect(jsonPath("$.yearLevel").value("4"));

        mvc.perform(delete("/api/faculty/students/990001").with(faculty()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        assertThat(userRepo.existsByStuId("990001")).isFalse();

        mvc.perform(get("/api/faculty/students/990001").with(faculty()))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidOrDuplicateStudentIsRejected() throws Exception {
        createStudent("990002");

        mvc.perform(post("/api/faculty/students").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(studentBody("990002"))))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/faculty/students").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(studentBody("12"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        Map<String, Object> badCourse = new java.util.HashMap<>(studentBody("990003"));
        badCourse.put("course", "NOPE");
        mvc.perform(post("/api/faculty/students").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(badCourse)))
                .andExpect(status().isBadRequest());

        Map<String, Object> futureBirthday = new java.util.HashMap<>(studentBody("990004"));
        futureBirthday.put("birthday", "2999-01-01");
        mvc.perform(post("/api/faculty/students").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(futureBirthday)))
                .andExpect(status().isBadRequest());
    }

    /* ── Grade CRUD ── */

    @Test
    void facultyCanManageGrades() throws Exception {
        createStudent("990010");
        Map<String, Object> grade = Map.of("subjectCode", subjectCode, "grade", "1.5",
                "semester", "1st Semester", "academicYear", "2025-2026", "yearLevel", "3");

        String created = mvc.perform(post("/api/faculty/students/990010/grades").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(grade)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grade").value("1.50"))
                .andReturn().getResponse().getContentAsString();
        long gradeId = json.readTree(created).get("id").asLong();

        // Same subject, semester and A.Y. again
        mvc.perform(post("/api/faculty/students/990010/grades").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(grade)))
                .andExpect(status().isConflict());

        Map<String, Object> badGrade = new java.util.HashMap<>(grade);
        badGrade.put("grade", "4.00");
        mvc.perform(post("/api/faculty/students/990010/grades").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(badGrade)))
                .andExpect(status().isBadRequest());

        Map<String, Object> badYear = new java.util.HashMap<>(grade);
        badYear.put("academicYear", "2025-2027");
        mvc.perform(post("/api/faculty/students/990010/grades").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(badYear)))
                .andExpect(status().isBadRequest());

        Map<String, Object> updated = new java.util.HashMap<>(grade);
        updated.put("grade", "inc");
        mvc.perform(put("/api/faculty/grades/" + gradeId).with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(updated)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").value("INC"));

        mvc.perform(get("/api/faculty/students/990010/grades").with(faculty()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mvc.perform(delete("/api/faculty/grades/" + gradeId).with(faculty()))
                .andExpect(status().isOk());
        assertThat(gradeRepo.countByStuId("990010")).isZero();
    }

    /* ── Term grades ── */

    private static Map<String, Object> term(String yearLevel, List<Map<String, String>> grades) {
        return Map.of("yearLevel", yearLevel, "semester", "1st Semester", "academicYear", "2025-2026",
                "grades", grades);
    }

    private org.springframework.test.web.servlet.ResultActions saveTerm(String stuId, Object term) throws Exception {
        return mvc.perform(put("/api/faculty/students/" + stuId + "/grades/term").with(faculty())
                .contentType(MediaType.APPLICATION_JSON).content(body(term)));
    }

    @Test
    void curriculumListsTermSubjectsForBsitOnly() throws Exception {
        createStudent("990140");
        mvc.perform(get("/api/faculty/students/990140/curriculum").with(faculty())
                        .param("yearLevel", "3").param("semester", "1st Semester"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[1].subjectCode").value("IM101"))
                .andExpect(jsonPath("$[1].description").value("Fundamentals of Database"));

        Map<String, Object> nursing = new java.util.HashMap<>(studentBody("990141"));
        nursing.put("course", "BSN");
        mvc.perform(post("/api/faculty/students").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(nursing)))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/faculty/students/990141/curriculum").with(faculty())
                        .param("yearLevel", "1").param("semester", "1st Semester"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void termGradesAreSavedTogether() throws Exception {
        createStudent("990142");

        saveTerm("990142", term("3", List.of(
                Map.of("subjectCode", "IM101", "grade", "1.5"),
                Map.of("subjectCode", "NET102", "grade", "2.00"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.updated").value(0));

        // One changed, one unchanged, one new
        saveTerm("990142", term("3", List.of(
                Map.of("subjectCode", "IM101", "grade", "1.00"),
                Map.of("subjectCode", "NET102", "grade", "2.00"),
                Map.of("subjectCode", "SIA101", "grade", "inc"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.updated").value(1));

        mvc.perform(get("/api/faculty/students/990142/grades").with(faculty()))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.subjectCode == 'IM101')].grade").value("1.00"))
                .andExpect(jsonPath("$[?(@.subjectCode == 'SIA101')].grade").value("INC"));
    }

    @Test
    void termSaveWithABadRowSavesNothing() throws Exception {
        createStudent("990143");

        saveTerm("990143", term("3", List.of(
                Map.of("subjectCode", "IM101", "grade", "1.5"),
                Map.of("subjectCode", "NET102", "grade", "4.00"))))
                .andExpect(status().isBadRequest());
        saveTerm("990143", term("3", List.of(
                Map.of("subjectCode", "IM101", "grade", "1.5"),
                Map.of("subjectCode", "IM101", "grade", "2.00"))))
                .andExpect(status().isBadRequest());
        saveTerm("990143", term("3", List.of()))
                .andExpect(status().isBadRequest());

        assertThat(gradeRepo.countByStuId("990143")).isZero();
    }

    @Test
    void termAboveTheStudentsYearIsRejected() throws Exception {
        createStudent("990144"); // 3rd year

        saveTerm("990144", term("4", List.of(Map.of("subjectCode", "CAP102", "grade", "1.5"))))
                .andExpect(status().isBadRequest());

        assertThat(gradeRepo.countByStuId("990144")).isZero();
    }

    /* ── Registered email ── */

    @Test
    void registeredStudentsEmailCannotBeReplaced() throws Exception {
        createStudent("990145");
        var student = userRepo.findByStuId("990145").orElseThrow();
        student.setUsername("registered990145");
        userRepo.save(student);

        Map<String, Object> edit = new java.util.HashMap<>(studentBody("990145"));
        edit.put("email", "someone.else@example.com");
        mvc.perform(put("/api/faculty/students/990145").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(edit)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        // The same address, or none, keeps it while other details change
        edit.put("email", "test.student@example.com");
        edit.put("section", "A");
        mvc.perform(put("/api/faculty/students/990145").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(edit)))
                .andExpect(status().isOk());
        edit.remove("email");
        mvc.perform(put("/api/faculty/students/990145").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(edit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("test.student@example.com"))
                .andExpect(jsonPath("$.section").value("A"));
    }

    /* ── Import ── */

    @Test
    void importReportsCreatedSkippedAndErrors() throws Exception {
        createStudent("990020"); // already exists → skipped

        List<Map<String, Object>> rows = List.of(
                studentBody("990021"),
                studentBody("990020"),
                studentBody("990021"),                    // repeated in file → skipped
                Map.of("stuId", "abc", "firstName", "X"), // invalid → error
                Map.of("stuId", 990022, "firstName", "Num", "lastName", "Id", "course", "bsit",
                        "yearLevel", 2, "section", "B", "birthday", "2005-01-31")); // numbers from a spreadsheet

        String res = mvc.perform(post("/api/faculty/students/import").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(Map.of("rows", rows))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode result = json.readTree(res);

        assertThat(result.get("created")).hasSize(2);
        assertThat(result.get("skipped")).hasSize(2);
        assertThat(result.get("errors")).hasSize(1);
        assertThat(result.get("errors").get(0).get("row").asInt()).isEqualTo(4);
        assertThat(userRepo.existsByStuId("990021")).isTrue();
        assertThat(userRepo.existsByStuId("990022")).isTrue();

        mvc.perform(post("/api/faculty/students/import").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(Map.of("rows", "nope"))))
                .andExpect(status().isBadRequest());
    }

    /* ── Deleting a student removes their uploads ── */

    @Test
    void deletingStudentRemovesIdApplicationFiles() throws Exception {
        createStudent("990030");
        Path appDir = Files.createDirectories(UPLOAD_DIR.resolve("id-applications"));
        Path photo = Files.writeString(appDir.resolve("990030-photo.jpg"), "photo");
        Path cor = Files.writeString(appDir.resolve("990030-cor.pdf"), "cor");
        Path outside = Files.writeString(UPLOAD_DIR.resolve("keep-me.txt"), "outside");

        IdApplication app = new IdApplication();
        app.setStudentId("990030");
        app.setPhotoPath("/uploads/id-applications/990030-photo.jpg");
        app.setCorPath("/uploads/id-applications/990030-cor.pdf");
        appRepo.save(app);

        mvc.perform(delete("/api/faculty/students/990030").with(faculty()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedIdApplications").value(1));

        assertThat(appRepo.findByStudentId("990030")).isEmpty();
        assertThat(photo).doesNotExist();
        assertThat(cor).doesNotExist();

        // Only file names inside id-applications are ever deleted
        uploadCleanup.deleteUploads(List.of("/uploads/id-applications/../keep-me.txt", "../keep-me.txt", "../../keep-me.txt"));
        assertThat(outside).exists();
    }

    /* ── Roles ── */

    @Test
    void studentsAndAnonymousCannotUseFacultyApi() throws Exception {
        mvc.perform(get("/api/faculty/students").with(student("240001")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/faculty/students"))
                .andExpect(status().is4xxClientError());
        mvc.perform(get("/api/faculty/students").with(admin()))
                .andExpect(status().isForbidden());
    }

    @Test
    void facultyCannotUseAdminApi() throws Exception {
        mvc.perform(get("/api/admin/stats").with(faculty()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/me").with(faculty()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/stats").with(admin()))
                .andExpect(status().isOk());
    }

    @Test
    void sessionCheckEndpointsNeedTheMatchingRole() throws Exception {
        mvc.perform(get("/api/faculty/me").with(faculty()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/faculty/me").with(admin()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/me").with(student("240001")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/me"))
                .andExpect(status().is4xxClientError());
    }

    /* ── Ownership ── */

    @Test
    void studentsOnlyReachTheirOwnRecords() throws Exception {
        createStudent("990040");
        createStudent("990041");

        mvc.perform(get("/api/grades/990041").with(student("990040")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/users/990041").with(student("990040")))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/users/990041/username").with(student("990040"))
                        .contentType(MediaType.APPLICATION_JSON).content(body(Map.of("username", "hijack"))))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/grades/990040").with(student("990040")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/users/990040").with(student("990040")))
                .andExpect(status().isOk());

        // Staff can read any student; faculty cannot change a student's login
        mvc.perform(get("/api/grades/990041").with(faculty()))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/users/990041/username").with(faculty())
                        .contentType(MediaType.APPLICATION_JSON).content(body(Map.of("username", "hijack"))))
                .andExpect(status().isForbidden());
    }
}
