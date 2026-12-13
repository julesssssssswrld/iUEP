package com.iuep.email;

import java.util.Map;

/** Turns the data of an event from the main app into the email a person reads. */
public final class EmailComposer {

    public record Email(String to, String subject, String text) {}

    private static final Map<String, String> STATUS_SENTENCES = Map.of(
            "uploaded", "Your ID application is back in the queue for review.",
            "received", "The ID office received your application.",
            "processing", "Your ID is being produced.",
            "completed", "Your ID is ready for pickup.",
            "claimed", "Your ID was marked as claimed.",
            "rejected", "Your application was rejected.",
            "lost", "Your replacement request was approved.",
            "lost_declined", "Your replacement request was declined.");

    private EmailComposer() {
    }

    public static Email compose(String routingKey, Map<String, Object> event) {
        String to = (String) event.get("to");
        return switch (routingKey) {
            case "otp.requested" -> new Email(to, "iUEP Verification Code",
                    "Your verification code is: %s%n%nThis code expires in %s minutes."
                            .formatted(event.get("code"), event.get("expiresInMinutes")));
            case "id.status.changed" -> new Email(to, "Your iUEP ID application", statusText(event));
            default -> throw new IllegalArgumentException("Unknown event: " + routingKey);
        };
    }

    private static String statusText(Map<String, Object> event) {
        Object status = event.get("status");
        String sentence = status == null ? null : STATUS_SENTENCES.get(status.toString());
        if (sentence == null) throw new IllegalArgumentException("Unknown status: " + status);

        String text = "Hello %s,%n%n%s".formatted(event.get("studentName"), sentence);
        Object reason = event.get("reason");
        return reason == null || reason.toString().isBlank() ? text : text + "%n%nReason: ".formatted() + reason;
    }
}
