package com.iuep;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Neither the log nor the audit trail keeps a readable email address. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class LoggingTests {

    private static final Logger log = LoggerFactory.getLogger(LoggingTests.class);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    @Test
    void addressesAreMaskedInMessagesAndStackTraces(CapturedOutput output) {
        log.warn("contact {}", "secret.person@example.com",
                new IllegalStateException("bad address other.person@example.com"));

        assertThat(output).contains("s***@example.com", "o***@example.com", "IllegalStateException")
                .doesNotContain("secret.person@", "other.person@");
    }

    @Test
    void auditRowsMaskTheEmailAndBirthday() throws Exception {
        Map<String, Object> body = Map.of("stuId", "990811", "firstName", "Masked", "lastName", "Student",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12",
                "email", "masked.me@example.com");
        mvc.perform(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .header("X-Forwarded-For", "masking-client")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());

        String details = db.queryForObject(
                "SELECT details FROM audit_log WHERE action = 'CREATE_STUDENT' AND target = 'student:990811'",
                String.class);

        assertThat(details).contains("email=m***@example.com", "bday=****-**-**")
                .doesNotContain("2004-05-12", "masked.me");
    }
}
