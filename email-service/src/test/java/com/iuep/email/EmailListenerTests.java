package com.iuep.email;

import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(OutputCaptureExtension.class)
class EmailListenerTests {

    /** Lets a demo run without a mail account. */
    @Test
    void withoutSmtpTheCodeIsPrintedAndNothingIsSent(CapturedOutput output) throws Exception {
        JavaMailSender sender = mock(JavaMailSender.class);
        EmailListener listener = new EmailListener(sender, "", "", "iUEP Connect");

        listener.handle(Map.of("to", "a@example.com", "code", "482913", "expiresInMinutes", 10), "otp.requested");

        assertThat(output).contains("482913");
        verify(sender, never()).send(any(MimeMessage.class));
    }
}
