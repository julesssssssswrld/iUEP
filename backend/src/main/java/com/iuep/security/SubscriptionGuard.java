package com.iuep.security;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Decides which live update frames a client may send. A refused frame is dropped without an error,
 * because an error closes the connection and the page would reconnect every few seconds.
 */
@Component
public class SubscriptionGuard implements ChannelInterceptor {

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor headers = StompHeaderAccessor.wrap(message);
        StompCommand command = headers.getCommand();
        // Only the server publishes
        if (command == StompCommand.SEND) return null;
        if (command == StompCommand.SUBSCRIBE && !maySubscribe(headers)) return null;
        return message;
    }

    /** Destinations are compared exactly: the broker would expand a wildcard into other people's channels. */
    private static boolean maySubscribe(StompHeaderAccessor headers) {
        if (!(headers.getUser() instanceof Authentication user)) return false;
        String destination = headers.getDestination();
        if (hasRole(user, AccessGuard.ROLE_ADMIN)) return "/topic/admin".equals(destination);
        return hasRole(user, AccessGuard.ROLE_STUDENT) && ("/topic/status/" + user.getName()).equals(destination);
    }

    private static boolean hasRole(Authentication user, String role) {
        return user.getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }
}
