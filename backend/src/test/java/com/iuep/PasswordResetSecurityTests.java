package com.iuep;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iuep.entity.User;
import com.iuep.repository.OtpCodeRepository;
import com.iuep.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A password may only be reset after the server itself has seen the code mailed to the account. */
@SpringBootTest
@AutoConfigureMockMvc
class PasswordResetSecurityTests {

    private static final String OLD_SECRET = "test-old-" + UUID.randomUUID();
    private static final String NEW_SECRET = "test-new-" + UUID.randomUUID();
    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository userRepo;
    @Autowired OtpCodeRepository otpRepo;
    @Autowired PasswordEncoder passwordEncoder;

    /* ── Helpers ── */

    private static String email(String stuId) {
        return "reset" + stuId + "@example.com";
    }

    /** A student who has already signed up. */
    private String createAccount(String stuId) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Re", "lastName", "Set",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", "2004-05-12");
        mvc.perform(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());
        User account = account(stuId);
        account.setUsername("reset_" + stuId);
        account.setPasswordHash(passwordEncoder.encode(OLD_SECRET));
        account.setEmail(email(stuId));
        userRepo.save(account);
        return stuId;
    }

    private User account(String stuId) {
        return userRepo.findByStuId(stuId).orElseThrow();
    }

    /** Calls a public auth endpoint, each time from a new address so the per-IP limiter stays out of the way. */
    private ResultActions auth(String endpoint, Map<String, ?> body) throws Exception {
        return mvc.perform(post("/api/auth/" + endpoint)
                .header("X-Forwarded-For", "reset-client-" + CLIENTS.incrementAndGet())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private String requestCode(String stuId) throws Exception {
        auth("send-otp-for-recovery", Map.of("stuId", stuId)).andExpect(status().isOk());
        return otpRepo.findFirstByEmailAndPurposeAndVerifiedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                email(stuId), "password_reset", LocalDateTime.now()).orElseThrow().getCode();
    }

    /** Requests and confirms a code; returns the token that may now set a new password. */
    private String confirmed(String stuId) throws Exception {
        String code = requestCode(stuId);
        String reply = auth("verify-otp-for-recovery", Map.of("stuId", stuId, "code", code))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode token = json.readTree(reply).path("resetToken");
        assertThat(token.asText()).hasSizeGreaterThanOrEqualTo(32);
        return token.asText();
    }

    private ResultActions reset(String token, String stuId, String password) throws Exception {
        Map<String, Object> request = new HashMap<>(Map.of("stuId", stuId, "newPassword", password));
        if (token != null) request.put("resetToken", token);
        return auth("reset-password", request);
    }

    private void assertPassword(String stuId, String expected) {
        assertThat(passwordEncoder.matches(expected, account(stuId).getPasswordHash())).isTrue();
    }

    /* ── The normal flow ── */

    @Test
    void confirmingTheMailedCodeAllowsOneNewPassword() throws Exception {
        String stuId = createAccount("780001");

        reset(confirmed(stuId), stuId, NEW_SECRET).andExpect(status().isOk());

        auth("login", Map.of("stuId", stuId, "password", NEW_SECRET)).andExpect(status().isOk());
        auth("login", Map.of("stuId", stuId, "password", OLD_SECRET)).andExpect(status().isUnauthorized());
    }

    @Test
    void aTooShortPasswordDoesNotThrowAwayTheVerification() throws Exception {
        String stuId = createAccount("780002");
        String token = confirmed(stuId);

        reset(token, stuId, "short").andExpect(status().isBadRequest());

        reset(token, stuId, NEW_SECRET).andExpect(status().isOk());
    }

    /* ── Taking over an account ── */

    @Test
    void aStudentIdAloneCannotResetAPassword() throws Exception {
        String stuId = createAccount("780010");

        reset(null, stuId, NEW_SECRET).andExpect(status().isForbidden());
        reset("made-up-token", stuId, NEW_SECRET).andExpect(status().isForbidden());
        // Unknown IDs get the same answer, so this endpoint does not tell which ones exist.
        reset(null, "789999", NEW_SECRET).andExpect(status().isForbidden());

        assertPassword(stuId, OLD_SECRET);
    }

    @Test
    void requestingACodeIsNotEnough() throws Exception {
        String stuId = createAccount("780011");
        String code = requestCode(stuId);

        reset(null, stuId, NEW_SECRET).andExpect(status().isForbidden());
        reset(code, stuId, NEW_SECRET).andExpect(status().isForbidden());
        auth("verify-otp-for-recovery", Map.of("stuId", stuId, "code", code.equals("000000") ? "000001" : "000000"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.resetToken").doesNotExist());

        assertPassword(stuId, OLD_SECRET);
    }

    @Test
    void confirmingByEmailAddressInsteadOfStudentIdGrantsNothing() throws Exception {
        String stuId = createAccount("780012");
        String code = requestCode(stuId);

        auth("verify-otp", Map.of("email", email(stuId), "code", code, "purpose", "password_reset"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.resetToken").doesNotExist());

        reset(null, stuId, NEW_SECRET).andExpect(status().isForbidden());
        assertPassword(stuId, OLD_SECRET);
    }

    @Test
    void aTokenCannotResetAnotherStudent() throws Exception {
        String mine = createAccount("780013");
        String theirs = createAccount("780014");

        reset(confirmed(mine), theirs, NEW_SECRET).andExpect(status().isForbidden());

        assertPassword(theirs, OLD_SECRET);
    }

    @Test
    void aTokenWorksOnlyOnce() throws Exception {
        String stuId = createAccount("780015");
        String token = confirmed(stuId);
        reset(token, stuId, NEW_SECRET).andExpect(status().isOk());

        reset(token, stuId, OLD_SECRET).andExpect(status().isForbidden());

        assertPassword(stuId, NEW_SECRET);
    }

    @Test
    void aTokenStopsWorkingWhenTheAccountsEmailChanges() throws Exception {
        String stuId = createAccount("780016");
        String token = confirmed(stuId);
        User account = account(stuId);
        account.setEmail("moved@example.com");
        userRepo.save(account);

        reset(token, stuId, NEW_SECRET).andExpect(status().isForbidden());

        assertPassword(stuId, OLD_SECRET);
    }

    @Test
    void aStudentWithoutAnAccountGetsNoToken() throws Exception {
        String stuId = createAccount("780017");
        String code = requestCode(stuId);
        User account = account(stuId);
        account.setUsername(null);
        account.setPasswordHash(null);
        userRepo.save(account);

        auth("verify-otp-for-recovery", Map.of("stuId", stuId, "code", code))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.resetToken").doesNotExist());
    }
}
