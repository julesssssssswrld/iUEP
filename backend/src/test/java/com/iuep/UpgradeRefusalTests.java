package com.iuep;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Rows the new rules would reject stop the upgrade before anything is changed. */
class UpgradeRefusalTests {

    private static void start() {
        new SpringApplicationBuilder(IuepApplication.class)
                .run("--server.port=0", "--spring.datasource.url=" + LegacyDatabase.url())
                .close();
    }

    private static int count(JdbcTemplate db, String sql) {
        return db.queryForObject(sql, Integer.class);
    }

    @Test
    void badRowsAreListedAndLeftAloneUntilTheyAreFixed() {
        JdbcTemplate db = LegacyDatabase.create("legacy/bad-data.sql");

        assertThatThrownBy(UpgradeRefusalTests::start)
                .hasStackTraceContaining("student_grades 1: student 999999 does not exist")
                .hasStackTraceContaining("id_applications 1: student 999999 does not exist")
                .hasStackTraceContaining("users 881001: course NOPE does not exist")
                .hasStackTraceContaining("users: username twin_name is used by 881001, 881002")
                .hasStackTraceContaining("student_grades 2, 3: same student, subject and term")
                .hasStackTraceContaining("users 881002: birthday '2004-02-30' is not a YYYY-MM-DD date")
                .hasStackTraceContaining("users 881002: year level 'senior' is not 1 to 5")
                .hasStackTraceContaining("student_grades 4: grade '4.00' is not on the grading scale")
                .hasStackTraceContaining("student_grades 4: semester 'Summer' is not one of the two semesters")
                .hasStackTraceContaining("student_grades 4: year level 9 is not 1 to 5")
                .hasStackTraceContaining("id_applications 2: unknown status 'ready'")
                .hasStackTraceContaining("id_applications 3: holds an image that was never saved as a file")
                .hasStackTraceContaining("fb_posts 1: post date 'yesterday' cannot be read");

        assertThat(count(db, "SELECT COUNT(*) FROM student_grades")).isEqualTo(4);
        assertThat(count(db, "SELECT COUNT(*) FROM id_applications WHERE photo_base64 IS NOT NULL")).isEqualTo(1);
        assertThat(count(db, "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 0")).isZero();

        db.update("DELETE FROM student_grades WHERE id IN (1, 3, 4)");
        db.update("DELETE FROM id_applications");
        db.update("DELETE FROM fb_posts");
        db.update("UPDATE users SET course = 'BSIT', year_level = '4', birthday = '2004-02-28' WHERE id = 2");
        db.update("UPDATE users SET course = 'BSIT', username = 'other_name' WHERE id = 1");

        start();

        assertThat(count(db, "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '2' AND success = 1"))
                .isEqualTo(1);
    }
}
