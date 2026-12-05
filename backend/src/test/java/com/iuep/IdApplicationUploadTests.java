package com.iuep;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The ID photo and COR sent with an application are converted before anything is saved. */
@SpringBootTest
@AutoConfigureMockMvc
class IdApplicationUploadTests {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    @Value("${app.upload-dir}")
    String uploadDir;

    private static String png(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private String createStudent(String stuId) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Upload", "lastName", "Student",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        mvc.perform(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());
        return stuId;
    }

    private ResultActions apply(String stuId, String photo, String cor) throws Exception {
        Map<String, String> body = Map.of("studentId", stuId, "photoBase64", photo,
                "corBase64", cor, "libraryId", "LIB-" + stuId);
        return mvc.perform(post("/api/id-application").with(user(stuId).roles("STUDENT"))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private BufferedImage stored(JsonNode response, String field) throws IOException {
        String link = response.get(field).asText();
        assertThat(link).startsWith("/uploads/id-applications/").endsWith(".jpg");
        return ImageIO.read(Path.of(uploadDir, link.substring("/uploads/".length())).toFile());
    }

    private List<Path> filesOf(String stuId) throws IOException {
        Path folder = Path.of(uploadDir, "id-applications");
        if (!Files.exists(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().startsWith(stuId + "_")).toList();
        }
    }

    @Test
    void photoIsStoredSquareAndCorKeepsItsShape() throws Exception {
        String stuId = createStudent("990801");

        JsonNode response = json.readTree(apply(stuId, png(1200, 900), png(3000, 2000))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        BufferedImage photo = stored(response, "photo_path");
        assertThat(photo.getWidth()).isEqualTo(800);
        assertThat(photo.getHeight()).isEqualTo(800);
        Color corner = new Color(photo.getRGB(0, 0));
        assertThat(Math.min(corner.getRed(), Math.min(corner.getGreen(), corner.getBlue())))
                .isGreaterThanOrEqualTo(250);

        BufferedImage cor = stored(response, "cor_path");
        assertThat(cor.getWidth()).isEqualTo(1600);
        assertThat(cor.getHeight()).isBetween(1066, 1068);
    }

    @Test
    void badImagesAreRejectedAndLeaveNothingBehind() throws Exception {
        String stuId = createStudent("990802");
        String good = png(40, 40);
        String damaged = "data:image/png;base64,AAAA";

        String[][] attempts = {
                {damaged, good, "ID Photo"},
                {good, damaged, "COR"},
                {good, png(5000, 10), "COR"},
                {good, "data:text/html;base64,AAAA", "COR"},
        };
        for (String[] attempt : attempts) {
            String body = apply(stuId, attempt[0], attempt[1])
                    .andExpect(status().isBadRequest())
                    .andReturn().getResponse().getContentAsString();
            assertThat(json.readTree(body).get("error").asText()).startsWith(attempt[2]);
        }

        assertThat(db.queryForObject("SELECT COUNT(*) FROM id_applications WHERE student_id = ?",
                Integer.class, stuId)).isZero();
        assertThat(filesOf(stuId)).isEmpty();
    }
}
