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

/** The parts of a password reset that depend on time passing. No server or database needed. */
class ResetTokenServiceTests {

    private static class MovableClock extends Clock {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");

        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        void pass(Duration time) { now = now.plus(time); }
    }

    private final MovableClock clock = new MovableClock();
    private final ResetTokenService tokens = new ResetTokenService(clock);

    @Test
    void aTokenExpires() {
        String token = tokens.issue("100001", "a@example.com");
        clock.pass(ResetTokenService.LIFETIME.minusSeconds(1));
        assertThatCode(() -> tokens.require(token, "100001")).doesNotThrowAnyException();

        clock.pass(Duration.ofSeconds(1));
        assertThatThrownBy(() -> tokens.consume(token, "100001", "a@example.com")).isInstanceOf(ApiException.class);
    }

    @Test
    void confirmingAgainReplacesTheEarlierToken() {
        String first = tokens.issue("100002", "a@example.com");
        String second = tokens.issue("100002", "a@example.com");

        assertThatThrownBy(() -> tokens.require(first, "100002")).isInstanceOf(ApiException.class);
        assertThatCode(() -> tokens.require(second, "100002")).doesNotThrowAnyException();
    }
}
