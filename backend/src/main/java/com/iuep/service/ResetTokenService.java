package com.iuep.service;

import com.iuep.exception.GlobalExceptionHandler.ApiException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Permission to set a new password, earned by entering the code mailed to the account.
 * A token is random, short-lived, good for one student and spent by one reset.
 * <p>
 * Held in memory: after a restart a student in the middle of a reset asks for a new code.
 */
@Service
public class ResetTokenService {

    static final Duration LIFETIME = Duration.ofMinutes(10);

    /** {@code email} is where the confirmed code went; the account must still use it. */
    private record Grant(String stuId, String email, Instant expiresAt) {}

    private final ConcurrentHashMap<String, Grant> grants = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public ResetTokenService() {
        this(Clock.systemUTC());
    }

    ResetTokenService(Clock clock) {
        this.clock = clock;
    }

    /** Issues a token for a student who just confirmed a mailed code, replacing any earlier one. */
    public String issue(String stuId, String email) {
        grants.values().removeIf(g -> g.stuId().equals(stuId));
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        grants.put(token, new Grant(stuId, email, clock.instant().plus(LIFETIME)));
        return token;
    }

    /** Throws unless the token is live and was issued for {@code stuId}. */
    public void require(String token, String stuId) {
        live(token, stuId);
    }

    /** Spends the token. Throws if it is not valid for this student and the account's current email. */
    public void consume(String token, String stuId, String currentEmail) {
        Grant grant = live(token, stuId);
        if (!grant.email().equals(currentEmail) || !grants.remove(token, grant)) {
            throw refused();
        }
    }

    @Scheduled(fixedRate = 300_000)
    public void evictExpired() {
        Instant now = clock.instant();
        grants.values().removeIf(g -> !now.isBefore(g.expiresAt()));
    }

    private Grant live(String token, String stuId) {
        Grant grant = token == null ? null : grants.get(token);
        if (grant == null || !grant.stuId().equals(stuId) || !clock.instant().isBefore(grant.expiresAt())) {
            throw refused();
        }
        return grant;
    }

    private static ApiException refused() {
        return ApiException.forbidden(
                "Your email verification is missing or has expired. Reload the page and request a new code.");
    }
}
