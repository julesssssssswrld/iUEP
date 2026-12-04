package com.iuep;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Rules the database enforces by itself, whatever the application code does. */
@SpringBootTest
@Transactional
class SchemaIntegrityTests {

    private static final String STUDENT = "990401";
    private static final String OTHER = "990402";

    @Autowired JdbcTemplate db;

    @BeforeEach
    void students() {
        insertStudent(STUDENT);
        insertStudent(OTHER);
    }

    private void insertStudent(String stuId) {
        db.update("INSERT INTO users (stu_id, first_name, last_name) VALUES (?, 'Schema', 'Student')", stuId);
    }

    private long subjectId() {
        return db.queryForObject("SELECT MIN(id) FROM subjects", Long.class);
    }

    private void insertGrade(String stuId, String grade, String semester, int yearLevel) {
        db.update("INSERT INTO student_grades (stu_id, subject_id, grade, semester, academic_year, year_level) "
                + "VALUES (?, ?, ?, ?, '2025-2026', ?)", stuId, subjectId(), grade, semester, yearLevel);
    }

    private void insertApplication(String stuId, String status) {
        db.update("INSERT INTO id_applications (student_id, status) VALUES (?, ?)", stuId, status);
    }

    private void assertRejected(Runnable write) {
        assertThatThrownBy(write::run).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aGradeNeedsAnExistingStudent() {
        assertRejected(() -> insertGrade("000000", "1.00", "1st Semester", 1));
    }

    @Test
    void anApplicationNeedsAnExistingStudent() {
        assertRejected(() -> insertApplication("000000", "uploaded"));
    }

    @Test
    void aStudentsCourseMustExist() {
        assertRejected(() -> db.update("UPDATE users SET course = 'NOPE' WHERE stu_id = ?", STUDENT));
    }

    @Test
    void twoStudentsCannotShareAUsername() {
        db.update("UPDATE users SET username = 'taken_name' WHERE stu_id = ?", STUDENT);

        assertRejected(() -> db.update("UPDATE users SET username = 'taken_name' WHERE stu_id = ?", OTHER));
    }

    @Test
    void aStudentHasOneGradePerSubjectAndTerm() {
        insertGrade(STUDENT, "1.00", "1st Semester", 1);
        insertGrade(STUDENT, "1.00", "2nd Semester", 1);
        insertGrade(OTHER, "1.00", "1st Semester", 1);

        assertRejected(() -> insertGrade(STUDENT, "2.00", "1st Semester", 1));
    }

    @Test
    void applicationStatusIsLimitedToTheWorkflow() {
        for (String status : new String[]{"uploaded", "received", "processing", "completed", "claimed",
                "rejected", "lost_requested", "lost", "lost_declined"}) {
            insertApplication(STUDENT, status);
        }

        assertRejected(() -> insertApplication(STUDENT, "ready"));
    }

    @Test
    void gradesStayOnTheGradingScale() {
        assertRejected(() -> insertGrade(STUDENT, "4.00", "1st Semester", 1));
    }

    @Test
    void gradesBelongToOneOfTheTwoSemesters() {
        assertRejected(() -> insertGrade(STUDENT, "1.00", "Summer", 1));
    }

    @Test
    void yearLevelsRunFromOneToFive() {
        assertRejected(() -> insertGrade(STUDENT, "1.00", "1st Semester", 6));
        assertRejected(() -> db.update("UPDATE users SET year_level = 0 WHERE stu_id = ?", STUDENT));
    }

    private String columnType(String table, String column) {
        return db.query("SELECT data_type FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?",
                rs -> rs.next() ? rs.getString(1) : null, table, column);
    }

    @Test
    void datesAndYearLevelsHaveDateAndNumberColumns() {
        assertThat(columnType("users", "birthday")).isEqualTo("date");
        assertThat(columnType("users", "year_level")).isEqualTo("int");
        assertThat(columnType("fb_posts", "post_date")).isEqualTo("datetime");
    }

    @Test
    void derivedAndUnusedColumnsAreGone() {
        assertThat(columnType("fb_posts", "dept_label")).isNull();
        assertThat(columnType("id_applications", "photo_base64")).isNull();
        assertThat(columnType("id_applications", "cor_base64")).isNull();
    }
}
