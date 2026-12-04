package com.iuep;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iuep.service.IdApplicationService;
import com.iuep.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** An admin dashboard reloads as soon as it is told of a change, so the change must be saved by then. */
@SpringBootTest
@AutoConfigureMockMvc
class NotificationOrderTests {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired IdApplicationService applications;
    @MockitoBean NotificationService notifications;

    @Test
    void adminsAreToldOfAnApplicationOnlyOnceOthersCanSeeIt() throws Exception {
        String stuId = "990701";
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Notice", "lastName", "Student",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        mvc.perform(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .header("X-Forwarded-For", "notice-client")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());

        // Counted on another thread, which gets its own connection and sees committed rows only
        List<Integer> visibleRows = new ArrayList<>();
        doAnswer(invocation -> {
            visibleRows.add(CompletableFuture.supplyAsync(() -> db.queryForObject(
                    "SELECT COUNT(*) FROM id_applications WHERE student_id = ?", Integer.class, stuId)).join());
            return null;
        }).when(notifications).notifyAdmins(anyString(), any());

        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", png);
        String image = "data:image/png;base64," + Base64.getEncoder().encodeToString(png.toByteArray());
        applications.submit(stuId, image, image, "LIB-1");

        db.update("UPDATE id_applications SET status = 'claimed' WHERE student_id = ?", stuId);
        applications.reportLost(stuId, "Dropped it");

        assertThat(visibleRows).containsExactly(1, 2);
    }
}
