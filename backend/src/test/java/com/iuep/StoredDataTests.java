package com.iuep;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Facts stored once in the database and still reported in full by the API. */
@SpringBootTest
@AutoConfigureMockMvc
class StoredDataTests {

    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    private JsonNode send(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        var response = mvc.perform(request.header("X-Forwarded-For", "stored-client-" + CLIENTS.incrementAndGet()))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        return json.readTree(response.getContentAsString());
    }

    private void createStudent(String stuId) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Stored", "lastName", "Student",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        send(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)), 201);
    }

    @Test
    void aLossReportPointsAtTheClaimedCardInsteadOfCopyingIt() throws Exception {
        String stuId = "990601";
        createStudent(stuId);
        db.update("INSERT INTO id_applications (student_id, status, photo_path, cor_path, library_id) "
                        + "VALUES (?, 'claimed', '/uploads/id-applications/card.jpg', "
                        + "'/uploads/id-applications/cor.jpg', 'LIB-9')", stuId);
        Long claim = db.queryForObject("SELECT id FROM id_applications WHERE student_id = ?", Long.class, stuId);

        send(post("/api/id-application/" + stuId + "/report-lost").with(user(stuId).roles("STUDENT"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Dropped it\"}"), 200);

        var row = db.queryForMap("SELECT claim_id, photo_path, cor_path, library_id FROM id_applications "
                + "WHERE student_id = ? AND status = 'lost_requested'", stuId);
        assertThat(((Number) row.get("claim_id")).longValue()).isEqualTo(claim);
        assertThat(row.get("photo_path")).isNull();
        assertThat(row.get("cor_path")).isNull();
        assertThat(row.get("library_id")).isNull();

        JsonNode latest = send(get("/api/id-application/" + stuId).with(user(stuId).roles("STUDENT")), 200);
        assertThat(latest.get("status").asText()).isEqualTo("lost_requested");
        assertThat(latest.get("photo_url").asText()).isEqualTo("/uploads/id-applications/card.jpg");
        assertThat(latest.get("cor_url").asText()).isEqualTo("/uploads/id-applications/cor.jpg");
        assertThat(latest.get("library_id").asText()).isEqualTo("LIB-9");
    }

    @Test
    void postsAreNamedFromTheirDepartmentAndDatedInUtc() throws Exception {
        db.update("INSERT INTO fb_posts (fb_post_id, department, post_text, post_date) "
                + "VALUES ('stored-1', 'cvm', 'Open house', '2026-11-30 04:15:00')");

        JsonNode posts = send(get("/api/posts").param("dept", "cvm"), 200);

        assertThat(posts).hasSize(1);
        assertThat(posts.get(0).get("dept_label").asText()).isEqualTo("College of Vet Medicine");
        assertThat(posts.get(0).get("post_date").asText()).isEqualTo("2026-11-30T04:15:00Z");
    }

    @Test
    void studentDetailsKeepTheirTextFormInTheApi() throws Exception {
        String stuId = "990602";
        createStudent(stuId);

        JsonNode profile = send(get("/api/users/" + stuId).with(user(stuId).roles("STUDENT")), 200);
        assertThat(profile.get("year_level").isTextual()).isTrue();
        assertThat(profile.get("year_level").asText()).isEqualTo("3");

        JsonNode record = send(get("/api/faculty/students/" + stuId).with(user("1").roles("FACULTY")), 200);
        assertThat(record.get("yearLevel").isTextual()).isTrue();
        assertThat(record.get("birthday").asText()).isEqualTo("2004-05-12");
    }
}
