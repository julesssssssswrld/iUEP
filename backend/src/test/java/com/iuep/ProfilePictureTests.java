package com.iuep;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iuep.repository.UserRepository;
import com.iuep.service.UploadCleanupService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Collections;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Profile pictures are files in the uploads folder; the database only holds their link.
 * Uses the test database and test upload folder from src/test/resources.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProfilePictureTests {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository userRepo;
    @Autowired UploadCleanupService uploadCleanup;

    @Value("${app.upload-dir}")
    String uploadDir;

    private static String png(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private String createStudent(String stuId) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Pic", "lastName", "Student",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        mvc.perform(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());
        return stuId;
    }

    private ResultActions send(String stuId, String picture) throws Exception {
        return mvc.perform(patch("/api/users/" + stuId + "/profile-pic").with(user(stuId).roles("STUDENT"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Collections.singletonMap("profilePic", picture))));
    }

    private String storedLink(String stuId) {
        return userRepo.findByStuId(stuId).orElseThrow().getProfilePic();
    }

    private Path fileFor(String link) {
        assertThat(link).startsWith("/uploads/profile-pictures/").endsWith(".jpg");
        return Path.of(uploadDir, link.substring("/uploads/".length()));
    }

    @Test
    void pictureIsStoredAsFileAndReplacedOrRemovedWithIt() throws Exception {
        String stuId = createStudent("990101");

        send(stuId, png(600, 400)).andExpect(status().isOk());
        String first = storedLink(stuId);
        BufferedImage saved = ImageIO.read(fileFor(first).toFile());
        assertThat(saved.getWidth()).isEqualTo(256);
        assertThat(saved.getHeight()).isBetween(170, 171);
        mvc.perform(get(first)).andExpect(status().isOk());

        send(stuId, png(40, 40)).andExpect(status().isOk());
        String second = storedLink(stuId);
        assertThat(second).isNotEqualTo(first);
        assertThat(fileFor(first)).doesNotExist();
        assertThat(ImageIO.read(fileFor(second).toFile()).getWidth()).isEqualTo(40);

        send(stuId, null).andExpect(status().isOk());
        assertThat(storedLink(stuId)).isNull();
        assertThat(fileFor(second)).doesNotExist();
    }

    @Test
    void onlyImageDataIsAccepted() throws Exception {
        String stuId = createStudent("990102");
        send(stuId, png(40, 40)).andExpect(status().isOk());
        String link = storedLink(stuId);

        for (String bad : new String[]{"https://example.com/a.jpg", "/uploads/id-applications/a.jpg",
                "data:image/png;base64,AAAA", "data:image/png;base64,%%%", "data:text/html;base64,AAAA",
                png(5000, 10)}) {
            send(stuId, bad).andExpect(status().isBadRequest());
        }

        assertThat(storedLink(stuId)).isEqualTo(link);
        assertThat(fileFor(link)).exists();
    }

    @Test
    void cleanupKeepsUsedPicturesAndDeletingTheStudentRemovesThem() throws Exception {
        String stuId = createStudent("990103");
        send(stuId, png(40, 40)).andExpect(status().isOk());
        Path used = fileFor(storedLink(stuId));
        Path orphan = Files.writeString(used.resolveSibling("orphan.jpg"), "unused");

        uploadCleanup.cleanup();
        assertThat(used).exists();
        assertThat(orphan).doesNotExist();

        mvc.perform(delete("/api/faculty/students/" + stuId).with(user("1").roles("FACULTY")))
                .andExpect(status().isOk());
        assertThat(used).doesNotExist();
    }
}
