package com.iuep;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iuep.service.IdApplicationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Writes that arrive at the same moment, such as a double tap. A race does not show on every
 * attempt, so each rule is tried on several students.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ConcurrentWriteTests {

    private static final int ROUNDS = 8;
    private static final int PARALLEL = 4;
    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired IdApplicationService applications;

    private int send(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return mvc.perform(request.header("X-Forwarded-For", "race-client-" + CLIENTS.incrementAndGet())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andReturn().getResponse().getStatus();
    }

    private void createStudent(String stuId) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Race", "lastName", "Student",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        assertThat(send(post("/api/faculty/students").with(user("1").roles("FACULTY")), body)).isEqualTo(201);
    }

    /** Runs the calls together and returns each result, or the exception it threw. */
    private List<Object> together(IntFunction<Callable<Object>> calls) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(PARALLEL);
        try {
            CyclicBarrier start = new CyclicBarrier(PARALLEL);
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < PARALLEL; i++) {
                Callable<Object> call = calls.apply(i);
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return call.call();
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) results.add(future.get());
            return results;
        } finally {
            pool.shutdown();
        }
    }

    private int rows(String sql, Object... args) {
        return db.queryForObject(sql, Integer.class, args);
    }

    @Test
    void reportingALossTwiceAtOnceFilesOneRequest() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            String stuId = "99050" + round;
            createStudent(stuId);
            db.update("INSERT INTO id_applications (student_id, status) VALUES (?, 'claimed')", stuId);

            together(i -> () -> applications.reportLost(stuId, "Dropped it"));

            assertThat(rows("SELECT COUNT(*) FROM id_applications WHERE student_id = ? AND status = 'lost_requested'",
                    stuId)).isEqualTo(1);
        }
    }

    @Test
    void submittingTwiceAtOnceLeavesOneActiveApplication() throws Exception {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", png);
        String image = "data:image/png;base64," + Base64.getEncoder().encodeToString(png.toByteArray());

        for (int round = 0; round < ROUNDS; round++) {
            String stuId = "99051" + round;
            createStudent(stuId);

            List<Object> results = together(i -> () -> applications.submit(stuId, image, image, "LIB-" + i));

            assertThat(results).noneMatch(result -> result instanceof Exception);
            assertThat(rows("SELECT COUNT(*) FROM id_applications WHERE student_id = ?", stuId)).isEqualTo(1);
        }
    }

    @Test
    void addingTheSameGradeTwiceAtOnceIsAConflict() throws Exception {
        String subject = db.queryForObject("SELECT MIN(subject_code) FROM subjects", String.class);
        for (int round = 0; round < ROUNDS; round++) {
            String stuId = "99052" + round;
            createStudent(stuId);
            Map<String, Object> grade = Map.of("subjectCode", subject, "grade", "1.50",
                    "semester", "1st Semester", "academicYear", "2025-2026", "yearLevel", "3");

            List<Object> statuses = together(i -> () ->
                    send(post("/api/faculty/students/" + stuId + "/grades").with(user("1").roles("FACULTY")), grade));

            assertThat(statuses).containsExactlyInAnyOrder(201, 409, 409, 409);
        }
    }

    @Test
    void studentsPickingOneUsernameAtOnceGetOneWinner() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            String username = "wanted_name_" + round;
            List<String> students = new ArrayList<>();
            for (int i = 0; i < PARALLEL; i++) {
                String stuId = String.valueOf(996000 + round * PARALLEL + i);
                createStudent(stuId);
                students.add(stuId);
            }

            List<Object> statuses = together(i -> () -> send(
                    patch("/api/users/" + students.get(i) + "/username").with(user(students.get(i)).roles("STUDENT")),
                    Map.of("username", username)));

            assertThat(statuses).containsExactlyInAnyOrder(200, 409, 409, 409);
        }
    }
}
