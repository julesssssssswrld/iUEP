package com.iuep;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Student pages ask who the shared session cookie belongs to, so a replaced sign-in is noticed. */
@SpringBootTest
@AutoConfigureMockMvc
class StudentSessionTests {

    @Autowired MockMvc mvc;

    @Test
    void aStudentSessionNamesItsStudent() throws Exception {
        mvc.perform(get("/api/users/me").with(user("240475").roles("STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stu_id").value("240475"));
    }

    @Test
    void aStaffSessionIsNotAStudentSession() throws Exception {
        for (String role : new String[] {"ADMIN", "FACULTY"}) {
            mvc.perform(get("/api/users/me").with(user("1").roles(role)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void noSessionIsRefused() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isForbidden());
    }
}
