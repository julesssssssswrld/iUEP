package com.iuep;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iuep.entity.OtpCode;
import com.iuep.entity.User;
import com.iuep.messaging.EventPublisher;
import com.iuep.repository.OtpCodeRepository;
import com.iuep.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What still works, and what says it does not, while RabbitMQ is down. */
@SpringBootTest
@AutoConfigureMockMvc
class EventFailureTests {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired UserRepository userRepo;
    @Autowired OtpCodeRepository codes;
    @MockitoBean EventPublisher events;

    @BeforeEach
    void queueIsDown() {
        AmqpConnectException down = new AmqpConnectException(new IOException("down"));
        doThrow(down).when(events).idStatusChanged(any(), any(), any(), any());
        doThrow(down).when(events).otpRequested(any(), any(), any(), anyInt());
    }

    private String createAccount(String stuId) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Down", "lastName", "Time",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        mvc.perform(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .header("X-Forwarded-For", "down-create-" + stuId)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());
        User account = userRepo.findByStuId(stuId).orElseThrow();
        account.setUsername("down_" + stuId);
        account.setEmail("down." + stuId + "@example.com");
        userRepo.save(account);
        return stuId;
    }

    @Test
    void aStatusChangeSavesWhenTheQueueIsDown() throws Exception {
        String stuId = createAccount("660201");
        db.update("INSERT INTO id_applications (student_id, status, submitted_at, updated_at) "
                + "VALUES (?, 'uploaded', NOW(), NOW())", stuId);
        long application = db.queryForObject("SELECT id FROM id_applications WHERE student_id = ?", Long.class, stuId);

        mvc.perform(patch("/api/admin/applications/" + application + "/status").with(user("1").roles("ADMIN"))
                        .header("X-Forwarded-For", "down-status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"received\"}"))
                .andExpect(status().isOk());

        assertThat(db.queryForObject("SELECT status FROM id_applications WHERE id = ?", String.class, application))
                .isEqualTo("received");
    }

    @Test
    void aCodeRequestFailsVisiblyWhenTheQueueIsDown() throws Exception {
        String stuId = createAccount("660202");

        mvc.perform(post("/api/auth/send-otp-for-recovery").header("X-Forwarded-For", "down-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("stuId", stuId))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error")
                        .value("We couldn't send the code right now. Please try again in a moment."));
    }

    /** A code that never left must not cancel the one the student holds, or count toward the limit. */
    @Test
    void aCodeThatCouldNotBeSentLeavesNoTrace() throws Exception {
        String stuId = createAccount("660203");
        String email = "down." + stuId + "@example.com";
        OtpCode held = new OtpCode();
        held.setEmail(email);
        held.setCode("111111");
        held.setPurpose("password_reset");
        held.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        codes.save(held);

        mvc.perform(post("/api/auth/send-otp-for-recovery").header("X-Forwarded-For", "down-trace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("stuId", stuId))))
                .andExpect(status().isServiceUnavailable());

        assertThat(codes.findAllByEmailAndPurposeAndVerifiedFalse(email, "password_reset"))
                .extracting(OtpCode::getId).containsExactly(held.getId());
        assertThat(codes.countByEmailAndPurposeAndCreatedAtAfter(
                email, "password_reset", LocalDateTime.now().minusMinutes(15))).isEqualTo(1);
    }
}
