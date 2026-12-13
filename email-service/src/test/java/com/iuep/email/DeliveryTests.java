package com.iuep.email;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** From the queue to the mail server, with the mail server mocked. Needs RabbitMQ running. */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class DeliveryTests {

    private static final String EXCHANGE = "test.iuep.events";
    private static final String QUEUE = "test.iuep.email";
    private static final String DEAD = "test.iuep.email.dead";

    @Autowired RabbitTemplate rabbit;
    @Autowired RabbitAdmin admin;
    @MockitoBean JavaMailSender sender;

    @BeforeEach
    void emptyQueues() {
        when(sender.createMimeMessage()).thenAnswer(call -> new MimeMessage((Session) null));
        admin.initialize();
        admin.purgeQueue(QUEUE, false);
        admin.purgeQueue(DEAD, false);
    }

    @AfterAll
    static void removeQueues(@Autowired RabbitAdmin admin, @Autowired RabbitListenerEndpointRegistry listeners) {
        listeners.stop();
        admin.deleteQueue(QUEUE);
        admin.deleteQueue(DEAD);
        admin.deleteExchange(EXCHANGE);
        admin.deleteExchange(EXCHANGE + ".dead");
    }

    private String publishCode(String to) {
        return publishCode(to, null);
    }

    /** @param expiresAfterMillis how long the message may wait in the queue, or null for no limit */
    private String publishCode(String to, String expiresAfterMillis) {
        String eventId = UUID.randomUUID().toString();
        rabbit.convertAndSend(EXCHANGE, "otp.requested", Map.of("eventId", eventId, "to", to,
                "code", "482913", "purpose", "signup", "expiresInMinutes", 10), message -> {
            message.getMessageProperties().setMessageId(eventId);
            message.getMessageProperties().setExpiration(expiresAfterMillis);
            return message;
        });
        return eventId;
    }

    @Test
    void aCodeEventIsMailed() throws Exception {
        publishCode("student@example.com");

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender, timeout(5000)).send(sent.capture());
        assertThat(sent.getValue().getAllRecipients()[0]).hasToString("student@example.com");
        assertThat(sent.getValue().getSubject()).isEqualTo("iUEP Verification Code");
        assertThat((String) sent.getValue().getContent()).contains("482913");
    }

    @Test
    void aCodeThatExpiresWhileItWaitsIsNotSent() {
        doAnswer(call -> {
            Thread.sleep(1500); // a slow mail server
            return null;
        }).when(sender).send(any(MimeMessage.class));

        publishCode("first@example.com");
        publishCode("second@example.com", "300");

        assertThat(rabbit.receive(DEAD, 5000)).isNotNull();
        verify(sender, after(2000).times(1)).send(any(MimeMessage.class));
    }

    @Test
    void threeFailuresEndInTheDeadLetterQueue(CapturedOutput output) {
        doThrow(new MailSendException("cannot reach secret.person@example.com"))
                .when(sender).send(any(MimeMessage.class));

        String eventId = publishCode("secret.person@example.com");

        verify(sender, timeout(10000).times(3)).send(any(MimeMessage.class));
        Message dead = rabbit.receive(DEAD, 5000);
        assertThat(dead).isNotNull();
        assertThat(output).contains("dead letter queue", eventId)
                .doesNotContain("482913", "secret.person@");
    }
}
