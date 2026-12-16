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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An account may only be created after the server itself has seen a correct birthday and a
 * correct emailed code, and neither can be guessed by trying over and over.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SignupSecurityTests {

    private static final String BIRTHDAY = "2004-05-12";
    private static final String WRONG_BIRTHDAY = "2004-05-13";
    private static final String SECRET = "test-only-" + UUID.randomUUID();
    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository userRepo;
    @Autowired OtpCodeRepository otpRepo;

    /* ── Helpers ── */

    private String createStudent(String stuId) throws Exception {
        Map<String, Object> body = Map.of("stuId", stuId, "firstName", "Sign", "lastName", "Up",
                "course", "BSIT", "yearLevel", "3", "section", "E", "birthday", BIRTHDAY);
        mvc.perform(post("/api/faculty/students").with(user("1").roles("FACULTY"))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());
        return stuId;
    }

    /** Calls a public auth endpoint, each time from a new address so the per-IP limiter stays out of the way. */
    private ResultActions auth(String endpoint, Map<String, ?> body) throws Exception {
        return mvc.perform(post("/api/auth/" + endpoint)
                .header("X-Forwarded-For", "test-client-" + CLIENTS.incrementAndGet())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String verifyBirthday(String stuId) throws Exception {
        JsonNode reply = body(auth("verify-birthday", Map.of("stuId", stuId, "birthday", BIRTHDAY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(true)));
        assertThat(reply.path("signupToken").asText()).hasSizeGreaterThanOrEqualTo(32);
        return reply.path("signupToken").asText();
    }

    private ResultActions sendCode(String token, String email) throws Exception {
        return auth("send-otp", with(token, Map.of("email", email, "purpose", "signup")));
    }

    private ResultActions verifyCode(String token, String email, String code) throws Exception {
        return auth("verify-otp", with(token, Map.of("email", email, "code", code, "purpose", "signup")));
    }

    private ResultActions register(String token, String stuId, String email) throws Exception {
        Map<String, Object> request = with(token, Map.of("stuId", stuId, "username", "user_" + stuId, "password", SECRET));
        if (email != null) request.put("email", email);
        return auth("register", request);
    }

    private static Map<String, Object> with(String token, Map<String, ?> fields) {
        Map<String, Object> request = new HashMap<>(fields);
        if (token != null) request.put("signupToken", token);
        return request;
    }

    private String mailedCode(String email, String purpose) {
        return otpRepo.findFirstByEmailAndPurposeAndVerifiedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                email, purpose, LocalDateTime.now()).orElseThrow().getCode();
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "000001" : "000000";
    }

    /** Birthday and email both verified; returns the token that may now register. */
    private String verified(String stuId, String email) throws Exception {
        String token = verifyBirthday(stuId);
        sendCode(token, email).andExpect(status().isOk());
        verifyCode(token, email, mailedCode(email, "signup")).andExpect(status().isOk());
        return token;
    }

    private ResultActions rename(String stuId, String username) throws Exception {
        return mvc.perform(patch("/api/users/" + stuId + "/username").with(user(stuId).roles("STUDENT"))
                .header("X-Forwarded-For", "test-client-" + CLIENTS.incrementAndGet())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", username))));
    }

    private User account(String stuId) {
        return userRepo.findByStuId(stuId).orElseThrow();
    }

    /* ── The normal flow ── */

    @Test
    void verifiedStudentCanRegisterAndLogIn() throws Exception {
        String stuId = createStudent("770001");
        String token = verified(stuId, "normal@example.com");

        register(token, stuId, "Normal@Example.com ").andExpect(status().isCreated());

        assertThat(account(stuId).getUsername()).isEqualTo("user_770001");
        assertThat(account(stuId).getEmail()).isEqualTo("normal@example.com");
        auth("login", Map.of("stuId", stuId, "password", SECRET)).andExpect(status().isOk());
    }

    @Test
    void aUsernameChangedLaterFollowsTheSignupRules() throws Exception {
        String stuId = createStudent("770090");

        for (String refused : new String[]{"ab", "a".repeat(21), "has space", "sym<bol>"}) {
            rename(stuId, refused).andExpect(status().isBadRequest());
        }
        rename(stuId, " new_name_1 ").andExpect(status().isOk());

        assertThat(account(stuId).getUsername()).isEqualTo("new_name_1");
    }

    @Test
    void aTakenUsernameDoesNotThrowAwayTheVerification() throws Exception {
        String first = createStudent("770002");
        register(verified(first, "first@example.com"), first, "first@example.com").andExpect(status().isCreated());

        String second = createStudent("770003");
        String token = verified(second, "second@example.com");
        auth("register", with(token, Map.of("stuId", second, "username", "user_770002", "password", SECRET,
                "email", "second@example.com"))).andExpect(status().isConflict());

        register(token, second, "second@example.com").andExpect(status().isCreated());
    }

    /* ── Skipping steps ── */

    @Test
    void registrationWithoutAnyVerificationIsRefused() throws Exception {
        String stuId = createStudent("770010");

        register(null, stuId, null).andExpect(status().isForbidden());
        register("made-up-token", stuId, "intruder@example.com").andExpect(status().isForbidden());

        assertThat(account(stuId).getUsername()).isNull();
        assertThat(account(stuId).getPasswordHash()).isNull();
    }

    @Test
    void registrationWithOnlyTheBirthdayIsRefused() throws Exception {
        String stuId = createStudent("770011");
        String token = verifyBirthday(stuId);

        register(token, stuId, "unproven@example.com").andExpect(status().isForbidden());
        sendCode(token, "unproven@example.com").andExpect(status().isOk());
        register(token, stuId, "unproven@example.com").andExpect(status().isForbidden());

        assertThat(account(stuId).getUsername()).isNull();
    }

    @Test
    void onlyTheVerifiedEmailCanBeRegistered() throws Exception {
        String stuId = createStudent("770012");
        String token = verified(stuId, "proven@example.com");

        register(token, stuId, "other@example.com").andExpect(status().isForbidden());
        register(token, stuId, null).andExpect(status().isForbidden());

        assertThat(account(stuId).getUsername()).isNull();
    }

    @Test
    void changingTheEmailNeedsANewCode() throws Exception {
        String stuId = createStudent("770013");
        String token = verified(stuId, "old@example.com");
        sendCode(token, "new@example.com").andExpect(status().isOk());

        register(token, stuId, "new@example.com").andExpect(status().isForbidden());
        register(token, stuId, "old@example.com").andExpect(status().isForbidden());
    }

    @Test
    void aTokenCannotRegisterAnotherStudent() throws Exception {
        String mine = createStudent("770014");
        String theirs = createStudent("770015");
        String token = verified(mine, "mine@example.com");

        register(token, theirs, "mine@example.com").andExpect(status().isForbidden());

        assertThat(account(theirs).getUsername()).isNull();
    }

    @Test
    void aTokenWorksOnlyOnce() throws Exception {
        String stuId = createStudent("770016");
        String token = verified(stuId, "once@example.com");
        register(token, stuId, "once@example.com").andExpect(status().isCreated());

        User user = account(stuId);
        user.setUsername(null);
        user.setPasswordHash(null);
        userRepo.save(user);

        register(token, stuId, "once@example.com").andExpect(status().isForbidden());
    }

    @Test
    void signupCodesNeedAVerifiedBirthday() throws Exception {
        auth("send-otp", Map.of("email", "anyone@example.com", "purpose", "signup")).andExpect(status().isForbidden());
        auth("send-otp", Map.of("email", "anyone@example.com")).andExpect(status().isForbidden());
        auth("verify-otp", Map.of("email", "anyone@example.com", "code", "123456", "purpose", "signup"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aCodeCanOnlyBeConfirmedForTheEmailItWasSentTo() throws Exception {
        String owner = createStudent("770017");
        String ownerToken = verifyBirthday(owner);
        sendCode(ownerToken, "owner@example.com").andExpect(status().isOk());

        String other = createStudent("770018");
        String otherToken = verifyBirthday(other);
        verifyCode(otherToken, "owner@example.com", mailedCode("owner@example.com", "signup"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownPurposesAreRejected() throws Exception {
        auth("send-otp", Map.of("email", "anyone@example.com", "purpose", "signup ")).andExpect(status().isBadRequest());
        auth("send-otp", Map.of("email", "anyone@example.com", "purpose", "anything")).andExpect(status().isBadRequest());
    }

    @Test
    void aRegisteredStudentCannotStartSignupAgain() throws Exception {
        String stuId = createStudent("770019");
        register(verified(stuId, "taken@example.com"), stuId, "taken@example.com").andExpect(status().isCreated());

        auth("verify-birthday", Map.of("stuId", stuId, "birthday", BIRTHDAY)).andExpect(status().isConflict());
    }

    /* ── Guessing ── */

    @Test
    void theBirthdayCannotBeGuessed() throws Exception {
        String stuId = createStudent("770020");
        for (int i = 0; i < 5; i++) {
            auth("verify-birthday", Map.of("stuId", stuId, "birthday", WRONG_BIRTHDAY))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(false));
        }
        // Locked even for the right answer, and a different client address makes no difference.
        auth("verify-birthday", Map.of("stuId", stuId, "birthday", BIRTHDAY))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.signupToken").doesNotExist());
    }

    @Test
    void aCodeDiesAfterFiveWrongGuesses() throws Exception {
        String stuId = createStudent("770021");
        String token = verifyBirthday(stuId);
        sendCode(token, "guess@example.com").andExpect(status().isOk());
        String code = mailedCode("guess@example.com", "signup");

        for (int i = 0; i < 5; i++) {
            verifyCode(token, "guess@example.com", wrong(code)).andExpect(status().isBadRequest());
        }
        verifyCode(token, "guess@example.com", code).andExpect(status().isBadRequest());
        register(token, stuId, "guess@example.com").andExpect(status().isForbidden());
    }

    @Test
    void recoveryCodesCannotBeGuessedEither() throws Exception {
        String stuId = createStudent("770022");
        register(verified(stuId, "recover@example.com"), stuId, "recover@example.com").andExpect(status().isCreated());
        auth("send-otp-for-recovery", Map.of("stuId", stuId)).andExpect(status().isOk());
        String code = mailedCode("recover@example.com", "password_reset");

        for (int i = 0; i < 5; i++) {
            auth("verify-otp-for-recovery", Map.of("stuId", stuId, "code", wrong(code)))
                    .andExpect(status().isBadRequest());
        }
        auth("verify-otp-for-recovery", Map.of("stuId", stuId, "code", code)).andExpect(status().isBadRequest());
    }

    @Test
    void newCodesAreLimitedPerEmail() throws Exception {
        String token = verifyBirthday(createStudent("770023"));
        for (int i = 0; i < 5; i++) {
            sendCode(token, "flood@example.com").andExpect(status().isOk());
        }
        sendCode(token, "flood@example.com").andExpect(status().isTooManyRequests());
    }
}
