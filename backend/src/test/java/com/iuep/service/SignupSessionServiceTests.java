package com.iuep.service;

import com.iuep.exception.GlobalExceptionHandler.ApiException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The parts of a signup that depend on time passing. No server or database needed. */
class SignupSessionServiceTests {

    private static class MovableClock extends Clock {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");

        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        void pass(Duration time) { now = now.plus(time); }
    }

    private final MovableClock clock = new MovableClock();
    private final SignupSessionService signups = new SignupSessionService(clock);

    private String verified(String stuId) {
        String token = signups.start(stuId);
        signups.awaitCode(token, "a@example.com");
        signups.confirmEmail(token, "a@example.com");
        return token;
    }

    @Test
    void aSignupExpires() {
        String token = verified("100001");
        clock.pass(SignupSessionService.SESSION_LIFETIME.minusSeconds(1));
        assertThatCode(() -> signups.requireVerified(token, "100001", "a@example.com")).doesNotThrowAnyException();

        clock.pass(Duration.ofSeconds(1));
        assertThatThrownBy(() -> signups.consume(token, "100001", "a@example.com")).isInstanceOf(ApiException.class);
    }

    @Test
    void verifyingTheBirthdayAgainReplacesTheEarlierSignup() {
        String first = verified("100002");
        String second = signups.start("100002");

        assertThatThrownBy(() -> signups.requireActive(first)).isInstanceOf(ApiException.class);
        assertThatCode(() -> signups.requireActive(second)).doesNotThrowAnyException();
    }

    @Test
    void theBirthdayLockLiftsAfterADay() {
        for (int i = 0; i < SignupSessionService.MAX_BIRTHDAY_ATTEMPTS; i++) {
            signups.countBirthdayAttempt("100003");
        }
        assertThatThrownBy(() -> signups.countBirthdayAttempt("100003")).isInstanceOf(ApiException.class);

        // Retrying while locked must not push the unlock further away.
        clock.pass(SignupSessionService.BIRTHDAY_WINDOW.minusSeconds(1));
        assertThatThrownBy(() -> signups.countBirthdayAttempt("100003")).isInstanceOf(ApiException.class);
        clock.pass(Duration.ofSeconds(1));
        assertThatCode(() -> signups.countBirthdayAttempt("100003")).doesNotThrowAnyException();
    }
}
