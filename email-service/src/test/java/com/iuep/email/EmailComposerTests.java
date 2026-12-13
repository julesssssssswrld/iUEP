package com.iuep.email;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** How an event from the main app becomes a readable email. */
class EmailComposerTests {

    private static Map<String, Object> status(String status, String reason) {
        return reason == null
                ? Map.of("to", "a@example.com", "studentName", "Eve", "status", status)
                : Map.of("to", "a@example.com", "studentName", "Eve", "status", status, "reason", reason);
    }

    @Test
    void aCodeEventBecomesTheVerificationEmail() {
        EmailComposer.Email email = EmailComposer.compose("otp.requested",
                Map.of("to", "a@example.com", "code", "482913", "expiresInMinutes", 10));

        assertThat(email.to()).isEqualTo("a@example.com");
        assertThat(email.subject()).isEqualTo("iUEP Verification Code");
        assertThat(email.text()).isEqualTo(
                String.format("Your verification code is: 482913%n%nThis code expires in 10 minutes."));
    }

    @Test
    void everyStatusHasASentence() {
        Map.of("uploaded", "Your ID application is back in the queue for review.",
                "received", "The ID office received your application.",
                "processing", "Your ID is being produced.",
                "completed", "Your ID is ready for pickup.",
                "claimed", "Your ID was marked as claimed.",
                "rejected", "Your application was rejected.",
                "lost", "Your replacement request was approved.",
                "lost_declined", "Your replacement request was declined."
        ).forEach((code, sentence) -> {
            EmailComposer.Email email = EmailComposer.compose("id.status.changed", status(code, null));
            assertThat(email.subject()).isEqualTo("Your iUEP ID application");
            assertThat(email.text()).isEqualTo(String.format("Hello Eve,%n%n%s", sentence));
        });
    }

    @Test
    void theReasonIsIncludedWhenThereIsOne() {
        assertThat(EmailComposer.compose("id.status.changed", status("rejected", "Blurry photo")).text())
                .endsWith("Reason: Blurry photo");
    }

    @Test
    void whatItDoesNotKnowIsAnError() {
        assertThatThrownBy(() -> EmailComposer.compose("id.status.changed", status("shipped", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EmailComposer.compose("grade.posted", Map.of("to", "a@example.com")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
