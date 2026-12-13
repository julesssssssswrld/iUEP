package com.iuep.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.stereotype.Component;

/**
 * Called when an email has failed every retry. Rejecting it moves it to the dead letter queue.
 * Only the event ID is logged: the message itself holds the address and the verification code.
 */
@Component
public class DeadLetterRecoverer implements MessageRecoverer {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterRecoverer.class);

    @Override
    public void recover(Message message, Throwable cause) {
        Throwable root = cause;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        log.error("Email {} moved to the dead letter queue: {}",
                message.getMessageProperties().getMessageId(), root.toString());
        throw new AmqpRejectAndDontRequeueException("Dead-lettered");
    }
}
