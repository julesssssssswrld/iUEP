package com.iuep.messaging;

import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Publishes the events the email service turns into mail. Both methods throw
 * {@link org.springframework.amqp.AmqpException} when RabbitMQ cannot be reached.
 */
@Component
public class EventPublisher {

    private final RabbitTemplate rabbit;
    private final String exchange;

    public EventPublisher(RabbitTemplate rabbit, @Value("${iuep.messaging.prefix:}") String prefix) {
        this.rabbit = rabbit;
        this.exchange = prefix + "iuep.events";
    }

    /** The message expires with the code, so a code that can no longer be used is never mailed. */
    public void otpRequested(String to, String code, String purpose, int expiresInMinutes) {
        Map<String, Object> event = event(to);
        event.put("code", code);
        event.put("purpose", purpose);
        event.put("expiresInMinutes", expiresInMinutes);
        publish("otp.requested", event, Duration.ofMinutes(expiresInMinutes));
    }

    public void idStatusChanged(String to, String studentName, String status, String reason) {
        Map<String, Object> event = event(to);
        event.put("studentName", studentName);
        event.put("status", status);
        event.put("reason", reason);
        publish("id.status.changed", event, null);
    }

    private static Map<String, Object> event(String to) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventId", UUID.randomUUID().toString());
        event.put("occurredAt", Instant.now().toString());
        event.put("to", to);
        return event;
    }

    private void publish(String routingKey, Map<String, Object> event, Duration expiry) {
        rabbit.convertAndSend(exchange, routingKey, event, message -> {
            MessageProperties properties = message.getMessageProperties();
            properties.setMessageId((String) event.get("eventId"));
            properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            if (expiry != null) properties.setExpiration(String.valueOf(expiry.toMillis()));
            return message;
        });
    }
}
