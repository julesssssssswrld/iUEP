package com.iuep.exception;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A client's mistake is a 4xx; only a failure of our own is a 500, and that one is logged. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTests {

    @Autowired MockMvc mvc;

    /** Each request comes from its own address so the per-IP limiter stays out of the way. */
    private static MockHttpServletRequestBuilder from(String client, MockHttpServletRequestBuilder request) {
        return request.header("X-Forwarded-For", client);
    }

    @Test
    void theWrongMethodIsNotAServerError() throws Exception {
        mvc.perform(from("errors-1", put("/api/auth/login")))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.error").value("Bad request."));
    }

    @Test
    void unreadableJsonIsNotAServerError() throws Exception {
        mvc.perform(from("errors-2", post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Bad request."));
    }

    @Test
    void theWrongContentTypeIsNotAServerError() throws Exception {
        mvc.perform(from("errors-3", post("/api/auth/login")).contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void anUnknownAddressIsNotFound() throws Exception {
        mvc.perform(from("errors-4", get("/api/nothing-here")).with(user("1").roles("ADMIN")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("Not found."));
    }

    @Test
    void aRefusedWriteIsLoggedWithoutTheStudentId(CapturedOutput output) {
        var refused = new DataIntegrityViolationException("refused",
                new SQLException("Duplicate entry '240475' for key 'PRIMARY'"));

        new GlobalExceptionHandler().handleConflict(refused);

        assertThat(output).contains("The database refused a write", "2404**").doesNotContain("240475");
    }

    @Test
    void anUnexpectedFailureIsLoggedWithoutTheQueryString(CapturedOutput output) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/thing");
        request.setQueryString("secret=1");

        var response = new GlobalExceptionHandler().handleGeneral(new RuntimeException("boom"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(output).contains("GET /api/thing", "RuntimeException: boom").doesNotContain("secret=1");
    }
}
