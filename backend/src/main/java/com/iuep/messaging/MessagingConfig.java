package com.iuep.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The exchanges and queues shared with the email service, which declares the same ones with the same
 * arguments. Declaring them here too keeps a message published before the service has ever run.
 */
@Configuration
public class MessagingConfig {

    @Bean
    public Declarables emailTopology(@Value("${iuep.messaging.prefix:}") String prefix) {
        TopicExchange events = new TopicExchange(prefix + "iuep.events");
        DirectExchange deadLetters = new DirectExchange(prefix + "iuep.events.dead");
        Queue email = QueueBuilder.durable(prefix + "iuep.email")
                .deadLetterExchange(deadLetters.getName())
                .deadLetterRoutingKey("email")
                .build();
        Queue dead = QueueBuilder.durable(prefix + "iuep.email.dead").build();

        Binding codes = BindingBuilder.bind(email).to(events).with("otp.requested");
        Binding statuses = BindingBuilder.bind(email).to(events).with("id.status.changed");
        Binding failures = BindingBuilder.bind(dead).to(deadLetters).with("email");
        return new Declarables(events, deadLetters, email, dead, codes, statuses, failures);
    }

    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
