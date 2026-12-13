package com.iuep;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The single staff sign-in: the account found decides which portal opens.
 * Needs the database server running and set up (powershell -File scripts/db.ps1 setup).
 */
@SpringBootTest
@AutoConfigureMockMvc
class StaffLoginTests {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private ResultActions signIn(String username, String password) throws Exception {
        return mvc.perform(post("/api/auth/staff-login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", username, "password", password))));
    }

    @Test
    void idOfficeAccountOpensTheAdminPortal() throws Exception {
        signIn("admin", "admin123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portal").value("admin"))
                .andExpect(jsonPath("$.account.username").value("admin"))
                .andExpect(header().exists("Set-Cookie"));
    }

    @Test
    void facultyAccountOpensTheFacultyPortal() throws Exception {
        signIn("faculty", "faculty123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portal").value("faculty"))
                .andExpect(jsonPath("$.account.username").value("faculty"))
                .andExpect(header().exists("Set-Cookie"));
    }

    @Test
    void wrongPasswordAndUnknownUsernameGetTheSameAnswer() throws Exception {
        for (String username : new String[] {"admin", "faculty", "nobody"}) {
            signIn(username, "not-the-password")
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value("Invalid username or password."))
                    .andExpect(header().doesNotExist("Set-Cookie"));
        }
    }
}
