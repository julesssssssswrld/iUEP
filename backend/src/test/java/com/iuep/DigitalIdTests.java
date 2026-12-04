package com.iuep;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iuep.entity.IdApplication;
import com.iuep.repository.IdApplicationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Which entry of a student's application history counts as their current digital ID. */
@SpringBootTest
@AutoConfigureMockMvc
class DigitalIdTests {

    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired IdApplicationRepository appRepo;

    /** The test classes share one context, so each call needs its own address to leave the rate limit alone. */
    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("X-Forwarded-For", "digital-client-" + CLIENTS.incrementAndGet()));
    }

    private String studentWithHistory(String stuId, String... statuses) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Card", "lastName", "Student",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        call(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());
        for (String applicationStatus : statuses) {
            IdApplication app = new IdApplication();
            app.setStudentId(stuId);
            app.setStatus(applicationStatus);
            app.setLibraryId("LIB-" + applicationStatus);
            appRepo.save(app);
        }
        return stuId;
    }

    /** Id of the application shown as the digital ID, or null when there is none. */
    private Long digitalId(String stuId) throws Exception {
        String response = call(get("/api/id-application/" + stuId + "/digital-id")
                        .with(user(stuId).roles("STUDENT")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var node = json.readTree(response);
        return node.isNull() ? null : node.get("id").asLong();
    }

    private Long entry(String stuId, int index) {
        return appRepo.findByStudentId(stuId).stream().map(IdApplication::getId).sorted().toList().get(index);
    }

    @Test
    void aClaimedCardStaysValidWhileAReplacementIsOnlyRequested() throws Exception {
        String requested = studentWithHistory("990201", "claimed", "lost_requested");
        String declined = studentWithHistory("990202", "claimed", "lost_requested", "lost_declined");

        assertThat(digitalId(requested)).isEqualTo(entry(requested, 0));
        assertThat(digitalId(declined)).isEqualTo(entry(declined, 0));
    }

    @Test
    void theDigitalIdStaysAvailableWhileALostCardIsBeingReplaced() throws Exception {
        String lost = studentWithHistory("990203", "claimed", "lost");
        String reapplied = studentWithHistory("990204", "claimed", "lost", "uploaded");
        String rejected = studentWithHistory("990205", "claimed", "lost", "rejected");

        assertThat(digitalId(lost)).isEqualTo(entry(lost, 0));
        assertThat(digitalId(reapplied)).isEqualTo(entry(reapplied, 0));
        assertThat(digitalId(rejected)).isEqualTo(entry(rejected, 0));
    }

    @Test
    void aStudentWhoNeverHadAFinishedCardHasNoDigitalId() throws Exception {
        String applying = studentWithHistory("990207", "uploaded");
        String rejected = studentWithHistory("990208", "rejected");

        assertThat(digitalId(applying)).isNull();
        assertThat(digitalId(rejected)).isNull();
    }

    @Test
    void theNewestFinishedCardIsTheOneShown() throws Exception {
        String stuId = studentWithHistory("990206", "claimed", "lost", "completed");

        assertThat(digitalId(stuId)).isEqualTo(entry(stuId, 2));
    }
}
