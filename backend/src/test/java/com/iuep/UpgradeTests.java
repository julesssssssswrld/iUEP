package com.iuep;

import com.iuep.repository.IdApplicationRepository;
import com.iuep.service.IdApplicationMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Starting the application on a database from before migrations keeps its data. */
@SpringBootTest
@DirtiesContext
class UpgradeTests {

    @DynamicPropertySource
    static void legacyDatabase(DynamicPropertyRegistry registry) {
        LegacyDatabase.create("legacy/data.sql");
        registry.add("spring.datasource.url", LegacyDatabase::url);
    }

    @Autowired JdbcTemplate db;
    @Autowired IdApplicationRepository applications;
    @Autowired IdApplicationMapper mapper;

    private String text(String sql, Object... args) {
        return db.queryForObject(sql, String.class, args);
    }

    private String application(long id) {
        return text("SELECT CONCAT_WS('|', status, IFNULL(claim_id, '-'), IFNULL(photo_path, '-'), "
                + "IFNULL(cor_path, '-'), IFNULL(library_id, '-')) FROM id_applications WHERE id = ?", id);
    }

    private String student(String stuId) {
        return text("SELECT CONCAT_WS('|', IFNULL(course, '-'), IFNULL(year_level, '-'), IFNULL(birthday, '-'), "
                + "IFNULL(username, '-')) FROM users WHERE stu_id = ?", stuId);
    }

    @Test
    void studentsKeepTheirDetails() {
        assertThat(student("880001")).isEqualTo("BSIT|3|2004-05-12|legacy_one");
        assertThat(student("880002")).isEqualTo("BSIT|3|2000-11-21|-");
        assertThat(student("880003")).isEqualTo("-|-|-|-");
    }

    @Test
    @Transactional(readOnly = true)
    void lossReportsPointAtTheCardTheyWereAbout() {
        assertThat(application(1)).isEqualTo(
                "claimed|-|/uploads/id-applications/a_photo.jpg|/uploads/id-applications/a_cor.jpg|LIB-1");
        assertThat(application(2)).isEqualTo("lost|1|-|-|-");
        assertThat(application(5)).isEqualTo("lost_declined|4|-|-|-");
        assertThat(application(6)).isEqualTo("lost_requested|4|-|-|-");
        // With no claim to point at, the report keeps what it has.
        assertThat(application(7)).isEqualTo(
                "lost|-|/uploads/id-applications/d_photo.jpg|/uploads/id-applications/d_cor.jpg|LIB-4");

        Map<String, Object> report = mapper.toMap(applications.findById(2L).orElseThrow());
        assertThat(report.get("photo_url")).isEqualTo("/uploads/id-applications/a_photo.jpg");
        assertThat(report.get("cor_url")).isEqualTo("/uploads/id-applications/a_cor.jpg");
        assertThat(report.get("library_id")).isEqualTo("LIB-1");
        assertThat(applications.findClaimIdsReportedLost()).containsExactly(1L);
    }

    @Test
    void postDatesKeepTheirMoment() {
        assertThat(db.queryForList("SELECT IFNULL(DATE_FORMAT(post_date, '%Y-%m-%d %H:%i:%s.%f'), '-') "
                + "FROM fb_posts ORDER BY id", String.class))
                .containsExactly("2026-11-30 04:15:00.000000", "2026-11-29 10:00:00.500000",
                        "2026-11-28 09:30:00.000000", "-");
    }

    @Test
    void noRowsAreLost() {
        for (String expected : Arrays.asList("users:3", "student_grades:2", "id_applications:7",
                "fb_posts:4", "audit_log:1")) {
            String table = expected.substring(0, expected.indexOf(':'));
            assertThat(table + ":" + db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class))
                    .isEqualTo(expected);
        }
    }

    @Test
    void theUpgradeIsRecorded() {
        assertThat(db.queryForList("SELECT version FROM flyway_schema_history WHERE success = 1 "
                + "ORDER BY installed_rank", String.class)).containsExactly("0", "1", "2");
    }
}
