package com.iuep;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iuep.entity.User;
import com.iuep.repository.OtpCodeRepository;
import com.iuep.repository.UserRepository;
import com.iuep.service.IdApplicationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What the app puts on the queue for the email service. */
@SpringBootTest
@AutoConfigureMockMvc
class EventPublishingTests {

    private static final String QUEUE = "test.iuep.email";
    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired UserRepository userRepo;
    @Autowired OtpCodeRepository otpRepo;
    @Autowired IdApplicationService applications;
    @Autowired RabbitTemplate rabbit;
    @Autowired RabbitAdmin rabbitAdmin;

    @BeforeEach
    void emptyQueue() {
        rabbitAdmin.initialize();
        rabbitAdmin.purgeQueue(QUEUE, false);
    }

    private String client() {
        return "event-client-" + CLIENTS.incrementAndGet();
    }

    /** A signed-up student; pass a null email for one the university has no address for. */
    private String createAccount(String stuId, String email) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Eve", "lastName", "Nt",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        mvc.perform(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .header("X-Forwarded-For", client())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());
        User account = userRepo.findByStuId(stuId).orElseThrow();
        account.setUsername("event_" + stuId);
        account.setEmail(email);
        userRepo.save(account);
        return stuId;
    }

    private long submitApplication(String stuId) throws Exception {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", png);
        String image = "data:image/png;base64," + Base64.getEncoder().encodeToString(png.toByteArray());
        applications.submit(stuId, image, image, "LIB-1");
        return db.queryForObject("SELECT id FROM id_applications WHERE student_id = ?", Long.class, stuId);
    }

    private void setStatus(long application, String newStatus) throws Exception {
        mvc.perform(patch("/api/admin/applications/" + application + "/status").with(user("1").roles("ADMIN"))
                        .header("X-Forwarded-For", client())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("status", newStatus))))
                .andExpect(status().isOk());
    }

    private JsonNode body(Message message) throws Exception {
        return json.readTree(message.getBody());
    }

    @Test
    void aRecoveryCodeRequestPublishesAnEvent() throws Exception {
        String stuId = createAccount("660101", "code.660101@example.com");

        mvc.perform(post("/api/auth/send-otp-for-recovery").header("X-Forwarded-For", client())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("stuId", stuId))))
                .andExpect(status().isOk());

        Message message = rabbit.receive(QUEUE, 5000);
        assertThat(message).isNotNull();
        assertThat(message.getMessageProperties().getReceivedRoutingKey()).isEqualTo("otp.requested");
        assertThat(message.getMessageProperties().getReceivedDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(message.getMessageProperties().getExpiration()).isEqualTo("600000");
        JsonNode event = body(message);
        assertThat(message.getMessageProperties().getMessageId()).isEqualTo(event.path("eventId").asText());
        assertThat(event.path("occurredAt").asText()).isNotBlank();
        assertThat(event.path("to").asText()).isEqualTo("code.660101@example.com");
        assertThat(event.path("purpose").asText()).isEqualTo("password_reset");
        assertThat(event.path("expiresInMinutes").asInt()).isEqualTo(10);
        assertThat(event.path("code").asText()).isEqualTo(otpRepo
                .findFirstByEmailAndPurposeAndVerifiedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                        "code.660101@example.com", "password_reset", LocalDateTime.now())
                .orElseThrow().getCode());
    }

    @Test
    void aStatusChangePublishesOneEvent() throws Exception {
        String stuId = createAccount("660102", "status.660102@example.com");
        long application = submitApplication(stuId);

        setStatus(application, "completed");

        Message message = rabbit.receive(QUEUE, 5000);
        assertThat(message).isNotNull();
        assertThat(message.getMessageProperties().getReceivedRoutingKey()).isEqualTo("id.status.changed");
        assertThat(message.getMessageProperties().getExpiration()).isNull();
        JsonNode event = body(message);
        assertThat(event.path("to").asText()).isEqualTo("status.660102@example.com");
        assertThat(event.path("studentName").asText()).isEqualTo("Eve");
        assertThat(event.path("status").asText()).isEqualTo("completed");

        setStatus(application, "completed");
        assertThat(rabbit.receive(QUEUE, 500)).isNull();
    }

    @Test
    void aStudentWithoutEmailGetsNoEvent() throws Exception {
        long application = submitApplication(createAccount("660103", null));

        setStatus(application, "received");

        assertThat(rabbit.receive(QUEUE, 500)).isNull();
    }
}
