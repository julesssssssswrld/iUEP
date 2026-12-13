package com.iuep.email;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Mails each event on the queue. A failure is thrown so the listener retries it, and
 * {@link DeadLetterRecoverer} takes over when the retries run out.
 */
@Component
public class EmailListener {

    private static final Logger log = LoggerFactory.getLogger(EmailListener.class);

    private final JavaMailSender mailSender;
    private final String smtpUsername;
    private final String fromAddress;
    private final String fromName;

    public EmailListener(JavaMailSender mailSender,
                         @Value("${spring.mail.username:}") String smtpUsername,
                         @Value("${app.mail.from:}") String fromAddress,
                         @Value("${app.mail.from-name:iUEP Connect}") String fromName) {
        this.mailSender = mailSender;
        this.smtpUsername = smtpUsername;
        this.fromAddress = fromAddress;
        this.fromName = fromName;
    }

    @RabbitListener(queues = "${iuep.messaging.prefix:}iuep.email")
    public void handle(@Payload Map<String, Object> event,
                       @Header(AmqpHeaders.RECEIVED_ROUTING_KEY) String routingKey)
            throws MessagingException, UnsupportedEncodingException {
        EmailComposer.Email email = EmailComposer.compose(routingKey, event);

        if (smtpUsername.isBlank()) {
            // Without a mail account the code is shown here, so a local demo can still finish signing up
            if (event.containsKey("code")) {
                log.warn("[Email] SMTP is not configured (SMTP_USERNAME / SMTP_PASSWORD missing); email not sent to {}. Code: {}",
                        email.to(), event.get("code"));
            } else {
                log.warn("[Email] SMTP is not configured; status email not sent to {}", email.to());
            }
            return;
        }

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
        // Most SMTP providers (Gmail included) require From to be the authenticated account or a verified alias
        helper.setFrom(fromAddress.isBlank() ? smtpUsername : fromAddress, fromName);
        helper.setTo(email.to());
        helper.setSubject(email.subject());
        helper.setText(email.text(), false);
        mailSender.send(message);
        log.info("[Email] Sent {} to {}", routingKey, email.to());
    }
}
