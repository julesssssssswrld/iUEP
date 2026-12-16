package com.iuep;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iuep.entity.User;
import com.iuep.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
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
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** An ID application from submission to claiming, across the student, ID office and email queue. */
@SpringBootTest
@AutoConfigureMockMvc
class IdApplicationFlowTests {

    private static final String QUEUE = "test.iuep.email";
    private static final String STUDENT = "667301";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired UserRepository userRepo;
    @Autowired RabbitTemplate rabbit;
    @Autowired RabbitAdmin rabbitAdmin;

    @BeforeEach
    void emptyQueue() {
        rabbitAdmin.initialize();
        rabbitAdmin.purgeQueue(QUEUE, false);
    }

    private void createStudent(String stuId) throws Exception {
        Map<String, Object> student = Map.of("stuId", stuId, "firstName", "Flo", "lastName", "Wu",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        mvc.perform(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .header("X-Forwarded-For", "flow-faculty")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(student)))
                .andExpect(status().isCreated());
    }

    private static String picture() throws IOException {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", png);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png.toByteArray());
    }

    @Test
    void anApplicationWithABlankLibraryIdIsRefused() throws Exception {
        createStudent("667302");

        mvc.perform(post("/api/id-application").with(user("667302").roles("STUDENT"))
                        .header("X-Forwarded-For", "flow-blank")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("studentId", "667302",
                                "photoBase64", picture(), "corBase64", picture(), "libraryId", "  "))))
                .andExpect(status().isBadRequest());

        assertThat(db.queryForObject("SELECT COUNT(*) FROM id_applications WHERE student_id = '667302'",
                Integer.class)).isZero();
    }

    @Test
    void anApplicationMovesFromSubmissionToClaimedAndTheStudentIsToldAtEachStep() throws Exception {
        createStudent(STUDENT);
        User account = userRepo.findByStuId(STUDENT).orElseThrow();
        account.setUsername("flow_" + STUDENT);
        account.setEmail("flow.667301@example.com");
        userRepo.save(account);

        String image = picture();
        mvc.perform(post("/api/id-application").with(user(STUDENT).roles("STUDENT"))
                        .header("X-Forwarded-For", "flow-student")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("studentId", STUDENT,
                                "photoBase64", image, "corBase64", image, "libraryId", "LIB-1"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("uploaded"));
        long application = db.queryForObject(
                "SELECT id FROM id_applications WHERE student_id = ?", Long.class, STUDENT);

        for (String next : List.of("received", "processing", "completed", "claimed")) {
            mvc.perform(patch("/api/admin/applications/" + application + "/status").with(user("1").roles("ADMIN"))
                            .header("X-Forwarded-For", "flow-admin")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("status", next))))
                    .andExpect(status().isOk());

            Message message = rabbit.receive(QUEUE, 5000);
            assertThat(message).as("email event for %s", next).isNotNull();
            assertThat(json.readTree(message.getBody()).path("status").asText()).isEqualTo(next);
        }

        mvc.perform(get("/api/id-application/" + STUDENT).with(user(STUDENT).roles("STUDENT"))
                        .header("X-Forwarded-For", "flow-student"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("claimed"));
    }
}
