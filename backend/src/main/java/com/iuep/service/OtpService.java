package com.iuep.service;

import com.iuep.entity.OtpCode;
import com.iuep.exception.GlobalExceptionHandler.ApiException;
import com.iuep.messaging.EventPublisher;
import com.iuep.repository.OtpCodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class OtpService {

    private static final Logger log = LoggerFactory.getLogger(OtpService.class);
    private final OtpCodeRepository otpRepo;
    private final EventPublisher events;
    private final SecureRandom random = new SecureRandom();

    private static final Set<String> PURPOSES = Set.of("signup", "password_reset", "password_change");
    private static final int MAX_GUESSES_PER_CODE = 5;
    private static final int MAX_CODES_PER_WINDOW = 5;
    private static final int CODE_WINDOW_MINUTES = 15;

    /** Guesses made at each code, by code row id. */
    private final ConcurrentHashMap<Long, Integer> guesses = new ConcurrentHashMap<>();

    @Value("${app.otp.expiration-minutes}")
    private int expirationMinutes;


    public OtpService(OtpCodeRepository otpRepo, EventPublisher events) {
        this.otpRepo = otpRepo;
        this.events = events;
    }

    /** Generates a 6-digit OTP and sends it via email. Synchronized so the per-email limit holds. */
    public synchronized Map<String, Object> sendOtp(String email, String purpose) {
        if (email == null || email.isBlank()) {
            throw ApiException.badRequest("Email is required.");
        }
        if (purpose == null) purpose = "signup";
        requireKnown(purpose);

        // Every code allows a few guesses, so the number of codes has to be limited too.
        long recent = otpRepo.countByEmailAndPurposeAndCreatedAtAfter(
                email, purpose, LocalDateTime.now().minusMinutes(CODE_WINDOW_MINUTES));
        if (recent >= MAX_CODES_PER_WINDOW) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many codes requested for this email. Please wait 15 minutes and try again.");
        }

        String code = String.format("%06d", random.nextInt(1_000_000));

        // Invalidate all older unverified OTPs for this email+purpose
        List<OtpCode> replaced = otpRepo.findAllByEmailAndPurposeAndVerifiedFalse(email, purpose);
        replaced.forEach(old -> {
            old.setVerified(true); // mark as consumed
            otpRepo.save(old);
        });

        OtpCode otp = new OtpCode();
        otp.setEmail(email);
        otp.setCode(code);
        otp.setPurpose(purpose);
        otp.setExpiresAt(LocalDateTime.now().plusMinutes(expirationMinutes));
        otpRepo.save(otp);

        // Queued for the email service, so the response does not wait for the mail server
        try {
            events.otpRequested(email, code, purpose, expirationMinutes);
        } catch (AmqpException e) {
            log.error("[OTP] Could not queue the code email", e);
            // Nothing was sent, so earlier codes stay usable and this request does not count toward the limit
            otpRepo.delete(otp);
            replaced.forEach(old -> {
                old.setVerified(false);
                otpRepo.save(old);
            });
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "We couldn't send the code right now. Please try again in a moment.");
        }

        return Map.of("success", true, "message", "Verification code sent.");
    }

    /** Verifies an OTP code. A code stops working after a few wrong guesses. */
    @Transactional(noRollbackFor = ApiException.class)
    public Map<String, Object> verifyOtp(String email, String code, String purpose) {
        if (email == null || code == null) {
            throw ApiException.badRequest("Email and code are required.");
        }
        if (purpose == null) purpose = "signup";
        requireKnown(purpose);

        OtpCode otp = otpRepo.findFirstByEmailAndPurposeAndVerifiedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                        email, purpose, LocalDateTime.now())
                .orElseThrow(OtpService::invalidCode);

        // Counted before comparing, so parallel requests cannot squeeze in extra guesses.
        int guess = guesses.merge(otp.getId(), 1, Integer::sum);
        if (guess > MAX_GUESSES_PER_CODE) {
            throw invalidCode();
        }
        if (!otp.getCode().equals(code)) {
            if (guess < MAX_GUESSES_PER_CODE) {
                throw invalidCode();
            }
            otp.setVerified(true); // used up
            otpRepo.save(otp);
            throw ApiException.badRequest("Too many wrong codes. Please request a new one.");
        }

        otp.setVerified(true);
        otpRepo.save(otp);

        return Map.of("success", true, "verified", true);
    }

    /** Purge expired OTP entries daily at 4 AM */
    @Scheduled(cron = "0 0 4 * * *")
    @Transactional
    public void purgeExpiredOtps() {
        otpRepo.deleteByExpiresAtBefore(LocalDateTime.now());
        guesses.keySet().removeIf(id -> !otpRepo.existsById(id));
        log.info("[OTP] Purged expired OTP entries");
    }

    private static void requireKnown(String purpose) {
        if (!PURPOSES.contains(purpose)) {
            throw ApiException.badRequest("Unknown verification purpose.");
        }
    }

    private static ApiException invalidCode() {
        return ApiException.badRequest("Invalid or expired verification code.");
    }
}
