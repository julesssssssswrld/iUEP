package com.iuep.service;

import com.iuep.exception.GlobalExceptionHandler.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The server's own record of how far each signup has got. A correct birthday earns a random,
 * short-lived token; the token then collects a verified email and is spent creating the account.
 * <p>
 * Held in memory: a restart makes students in the middle of signing up start again, and
 * forgets the birthday attempt counts.
 */
@Service
public class SignupSessionService {

    static final Duration SESSION_LIFETIME = Duration.ofMinutes(30);
    static final int MAX_BIRTHDAY_ATTEMPTS = 5;
    static final Duration BIRTHDAY_WINDOW = Duration.ofHours(24);

    private record Session(String stuId, Instant expiresAt, String email, boolean emailVerified) {}

    private record Attempts(int count, Instant windowEnds) {}

    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Attempts> birthdayAttempts = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public SignupSessionService() {
        this(Clock.systemUTC());
    }

    SignupSessionService(Clock clock) {
        this.clock = clock;
    }

    /* ── Birthday attempts, counted per student so changing IP address does not help ── */

    /** Counts one birthday attempt, before it is checked. Throws once the student ID has used them up. */
    public void countBirthdayAttempt(String stuId) {
        Instant now = clock.instant();
        Attempts attempts = birthdayAttempts.compute(stuId, (id, old) ->
                old == null || !now.isBefore(old.windowEnds())
                        ? new Attempts(1, now.plus(BIRTHDAY_WINDOW))
                        : new Attempts(Math.min(old.count() + 1, MAX_BIRTHDAY_ATTEMPTS + 1), old.windowEnds()));
        if (attempts.count() > MAX_BIRTHDAY_ATTEMPTS) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many wrong birthday attempts for this student ID. Try again tomorrow or contact the registrar.");
        }
    }

    public void clearBirthdayAttempts(String stuId) {
        birthdayAttempts.remove(stuId);
    }

    /* ── Signup sessions ── */

    /** Starts a signup for a student whose birthday was just verified, replacing any earlier one. */
    public String start(String stuId) {
        sessions.values().removeIf(s -> s.stuId().equals(stuId));
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token, new Session(stuId, clock.instant().plus(SESSION_LIFETIME), null, false));
        return token;
    }

    /** Throws unless the token belongs to a live signup. */
    public void requireActive(String token) {
        active(token);
    }

    /** A code is about to be mailed to {@code email}; whatever was verified before no longer counts. */
    public void awaitCode(String token, String email) {
        active(token);
        sessions.computeIfPresent(token, (t, s) -> new Session(s.stuId(), s.expiresAt(), email, false));
    }

    /** Throws unless this signup asked for its code to be sent to {@code email}. */
    public void requireCodeSentTo(String token, String email) {
        if (!email.equals(active(token).email())) {
            throw refused("Request a verification code for this email first.");
        }
    }

    /** Records that the code mailed to {@code email} was entered correctly. */
    public void confirmEmail(String token, String email) {
        sessions.computeIfPresent(token, (t, s) ->
                email.equals(s.email()) ? new Session(s.stuId(), s.expiresAt(), email, true) : s);
    }

    /** Throws unless both the birthday of {@code stuId} and {@code email} were verified under this token. */
    public void requireVerified(String token, String stuId, String email) {
        verified(token, stuId, email);
    }

    /** Like {@link #requireVerified}, and spends the token so it cannot be used again. */
    public void consume(String token, String stuId, String email) {
        if (!sessions.remove(token, verified(token, stuId, email))) {
            throw expired();
        }
    }

    @Scheduled(fixedRate = 300_000)
    public void evictExpired() {
        Instant now = clock.instant();
        sessions.values().removeIf(s -> !now.isBefore(s.expiresAt()));
        birthdayAttempts.values().removeIf(a -> !now.isBefore(a.windowEnds()));
    }

    private Session verified(String token, String stuId, String email) {
        Session session = active(token);
        if (!session.stuId().equals(stuId)) {
            throw refused("This verification belongs to a different student ID.");
        }
        if (!session.emailVerified() || !session.email().equals(email)) {
            throw refused("Verify your email address before creating the account.");
        }
        return session;
    }

    private Session active(String token) {
        Session session = token == null ? null : sessions.get(token);
        if (session == null || !clock.instant().isBefore(session.expiresAt())) {
            throw expired();
        }
        return session;
    }

    private static ApiException expired() {
        return refused("Your signup verification is missing or has expired. Reload the page and start again.");
    }

    private static ApiException refused(String message) {
        return ApiException.forbidden(message);
    }
}
