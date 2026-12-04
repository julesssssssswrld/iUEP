package com.iuep.db;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Runs the migrations, but first makes sure an existing database holds nothing that version 2
 * would reject. MariaDB cannot roll back a half-applied schema change, and no row is ever
 * removed or rewritten to make it fit: startup stops and lists what has to be corrected.
 */
@Component
public class CheckedMigration implements FlywayMigrationStrategy {

    private static final String RULES_VERSION = "2";

    private static final Pattern YEAR_LEVEL = Pattern.compile("(?i) *[1-5](st|nd|rd|th)?( *year)? *");
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern UTC_TIMESTAMP =
            Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2}(\\.\\d{1,9})?)?Z?");

    @Override
    public void migrate(Flyway flyway) {
        boolean rulesPending = Arrays.stream(flyway.info().pending())
                .map(MigrationInfo::getVersion)
                .anyMatch(version -> version != null && RULES_VERSION.equals(version.getVersion()));
        if (rulesPending) {
            // Version 1 creates whatever is missing, so every table the check reads exists.
            Flyway.configure(flyway.getConfiguration().getClassLoader())
                    .configuration(flyway.getConfiguration())
                    .target("1")
                    .load()
                    .migrate();
            List<String> problems = findProblems(new JdbcTemplate(flyway.getConfiguration().getDataSource()));
            if (!problems.isEmpty()) {
                throw new IllegalStateException("The database cannot be upgraded until these rows are corrected "
                        + "(nothing was removed):\n  " + String.join("\n  ", problems));
            }
        }
        flyway.migrate();
    }

    private List<String> findProblems(JdbcTemplate db) {
        List<String> problems = new ArrayList<>();

        report(db, problems, """
                SELECT CONCAT('student_grades ', g.id, ': student ', g.stu_id, ' does not exist')
                FROM student_grades g LEFT JOIN users u ON u.stu_id = g.stu_id
                WHERE u.id IS NULL ORDER BY g.id""");
        report(db, problems, """
                SELECT CONCAT('id_applications ', a.id, ': student ', a.student_id, ' does not exist')
                FROM id_applications a LEFT JOIN users u ON u.stu_id = a.student_id
                WHERE u.id IS NULL ORDER BY a.id""");
        report(db, problems, """
                SELECT CONCAT('users ', u.stu_id, ': course ', u.course, ' does not exist')
                FROM users u LEFT JOIN courses c ON c.course_code = u.course
                WHERE TRIM(u.course) <> '' AND c.course_code IS NULL ORDER BY u.stu_id""");
        report(db, problems, """
                SELECT CONCAT('users: username ', username, ' is used by ',
                              GROUP_CONCAT(stu_id ORDER BY stu_id SEPARATOR ', '))
                FROM users WHERE TRIM(username) <> ''
                GROUP BY username HAVING COUNT(*) > 1""");
        report(db, problems, """
                SELECT CONCAT('student_grades ', GROUP_CONCAT(id ORDER BY id SEPARATOR ', '),
                              ': same student, subject and term')
                FROM student_grades
                GROUP BY stu_id, subject_id, semester, academic_year HAVING COUNT(*) > 1""");
        report(db, problems, """
                SELECT CONCAT('student_grades ', id, ': grade ''', grade, ''' is not on the grading scale')
                FROM student_grades WHERE grade NOT IN
                    ('1.00', '1.25', '1.50', '1.75', '2.00', '2.25', '2.50', '2.75', '3.00', '5.00', 'INC', 'DRP')
                ORDER BY id""");
        report(db, problems, """
                SELECT CONCAT('student_grades ', id, ': semester ''', semester, ''' is not one of the two semesters')
                FROM student_grades WHERE semester NOT IN ('1st Semester', '2nd Semester') ORDER BY id""");
        report(db, problems, """
                SELECT CONCAT('student_grades ', id, ': year level ', year_level, ' is not 1 to 5')
                FROM student_grades WHERE year_level NOT BETWEEN 1 AND 5 ORDER BY id""");
        report(db, problems, """
                SELECT CONCAT('id_applications ', id, ': unknown status ''', status, '''')
                FROM id_applications WHERE status NOT IN
                    ('uploaded', 'received', 'processing', 'completed', 'claimed', 'rejected',
                     'lost_requested', 'lost', 'lost_declined')
                ORDER BY id""");
        report(db, problems, """
                SELECT CONCAT('id_applications ', id, ': holds an image that was never saved as a file')
                FROM id_applications
                WHERE COALESCE(photo_base64, '') <> '' OR COALESCE(cor_base64, '') <> ''
                ORDER BY id""");

        reportValues(db, problems, "SELECT stu_id AS id, birthday AS value FROM users ORDER BY stu_id",
                CheckedMigration::isDate, "users %s: birthday '%s' is not a YYYY-MM-DD date");
        reportValues(db, problems, "SELECT stu_id AS id, year_level AS value FROM users ORDER BY stu_id",
                value -> YEAR_LEVEL.matcher(value).matches(), "users %s: year level '%s' is not 1 to 5");
        reportValues(db, problems, "SELECT id, post_date AS value FROM fb_posts ORDER BY id",
                CheckedMigration::isUtcTimestamp, "fb_posts %s: post date '%s' cannot be read");

        return problems;
    }

    /** Adds every line the query returns. */
    private static void report(JdbcTemplate db, List<String> problems, String sql) {
        problems.addAll(db.queryForList(sql, String.class));
    }

    /** Adds a line for each filled-in text value that does not fit its new column type. */
    private static void reportValues(JdbcTemplate db, List<String> problems, String sql,
                                     Predicate<String> fits, String message) {
        for (Map<String, Object> row : db.queryForList(sql)) {
            String value = (String) row.get("value");
            if (value != null && !value.isBlank() && !fits.test(value)) {
                problems.add(String.format(message, row.get("id"), value));
            }
        }
    }

    private static boolean isDate(String value) {
        if (!DATE.matcher(value).matches()) return false;
        try {
            LocalDate.parse(value);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private static boolean isUtcTimestamp(String value) {
        if (!UTC_TIMESTAMP.matcher(value).matches()) return false;
        try {
            LocalDateTime.parse(value.replace("Z", ""));
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }
}
