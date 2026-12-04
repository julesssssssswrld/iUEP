package com.iuep;

import com.fasterxml.jackson.databind.JsonNode;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** How the ID office sees a claimed card once its loss has been approved. */
@SpringBootTest
@AutoConfigureMockMvc
class AdminLostCardTests {

    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired IdApplicationRepository appRepo;

    /** The test classes share one context, so each call needs its own address to leave the rate limit alone. */
    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("X-Forwarded-For", "lost-client-" + CLIENTS.incrementAndGet()));
    }

    /** Creates a student with one application per status and returns the application ids in order. */
    private List<Long> studentWithHistory(String stuId, String... statuses) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Office", "lastName", "Student",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        call(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());
        List<Long> ids = new ArrayList<>();
        IdApplication claim = null;
        for (String applicationStatus : statuses) {
            IdApplication app = new IdApplication();
            app.setStudentId(stuId);
            app.setStatus(applicationStatus);
            if (applicationStatus.startsWith("lost")) app.setClaim(claim);
            ids.add(appRepo.save(app).getId());
            if ("claimed".equals(applicationStatus)) claim = app;
        }
        return ids;
    }

    private JsonNode adminGet(String path) throws Exception {
        return json.readTree(call(get(path).with(user("1").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private List<Long> listedIds(String path) throws Exception {
        List<Long> ids = new ArrayList<>();
        adminGet(path).forEach(row -> ids.add(row.get("id").asLong()));
        return ids;
    }

    private boolean reportedLostInHistory(Long id) throws Exception {
        for (JsonNode row : adminGet("/api/admin/claimed-history")) {
            if (row.get("id").asLong() == id) return row.get("reported_lost").asBoolean();
        }
        throw new AssertionError("Claim " + id + " is missing from the history");
    }

    private long count(String stat) throws Exception {
        return adminGet("/api/admin/stats").get(stat).asLong();
    }

    @Test
    void anApprovedLossRemovesTheOldClaimFromTheQueueAndItsCounts() throws Exception {
        long claimed = count("claimed");
        long total = count("total");
        List<Long> ids = studentWithHistory("990301", "claimed", "lost");

        assertThat(listedIds("/api/admin/applications")).contains(ids.get(1)).doesNotContain(ids.get(0));
        assertThat(listedIds("/api/admin/applications?status=claimed")).doesNotContain(ids.get(0));
        assertThat(count("claimed")).isEqualTo(claimed);
        assertThat(count("total")).isEqualTo(total + 1);
    }

    @Test
    void onlyTheCardThatWasReportedIsMarkedLost() throws Exception {
        List<Long> ids = studentWithHistory("990305", "claimed", "claimed", "lost_requested", "lost_declined", "lost");

        assertThat(reportedLostInHistory(ids.get(0))).isFalse();
        assertThat(reportedLostInHistory(ids.get(1))).isTrue();
    }

    @Test
    void theHistoryKeepsTheClaimAndMarksItLost() throws Exception {
        List<Long> ids = studentWithHistory("990302", "claimed", "lost", "claimed");

        assertThat(reportedLostInHistory(ids.get(0))).isTrue();
        assertThat(reportedLostInHistory(ids.get(2))).isFalse();
        assertThat(listedIds("/api/admin/applications?status=claimed")).contains(ids.get(2)).doesNotContain(ids.get(0));
    }

    @Test
    void aLossThatIsPendingOrDeclinedLeavesTheClaimAlone() throws Exception {
        long before = count("claimed");
        Long pending = studentWithHistory("990303", "claimed", "lost_requested").get(0);
        Long declined = studentWithHistory("990304", "claimed", "lost_declined").get(0);

        assertThat(listedIds("/api/admin/applications")).contains(pending, declined);
        assertThat(reportedLostInHistory(pending)).isFalse();
        assertThat(reportedLostInHistory(declined)).isFalse();
        assertThat(count("claimed")).isEqualTo(before + 2);
    }
}
