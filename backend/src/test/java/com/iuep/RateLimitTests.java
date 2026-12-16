package com.iuep;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** One caller may only try the sign-in endpoints so often. */
@SpringBootTest
@AutoConfigureMockMvc
class RateLimitTests {

    @Autowired MockMvc mvc;

    private int attempt(String client) throws Exception {
        return mvc.perform(post("/api/auth/check-student").header("X-Forwarded-For", client)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"stuId\":\"000000\"}"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void theEleventhAuthRequestInAMinuteIsRefused() throws Exception {
        for (int i = 1; i <= 10; i++) {
            assertThat(attempt("limited-client")).isEqualTo(200);
        }
        mvc.perform(post("/api/auth/check-student").header("X-Forwarded-For", "limited-client")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"stuId\":\"000000\"}"))
                .andExpect(status().isTooManyRequests());
    }
}
