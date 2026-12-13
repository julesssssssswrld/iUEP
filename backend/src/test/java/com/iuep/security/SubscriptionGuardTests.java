package com.iuep.security;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionGuardTests {

    private final SubscriptionGuard guard = new SubscriptionGuard();

    private static UsernamePasswordAuthenticationToken session(String name, String role) {
        return new UsernamePasswordAuthenticationToken(name, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    private static final UsernamePasswordAuthenticationToken ADMIN = session("1", "ADMIN");
    private static final UsernamePasswordAuthenticationToken STUDENT = session("240475", "STUDENT");
    private static final UsernamePasswordAuthenticationToken FACULTY = session("1", "FACULTY");

    private boolean passes(StompCommand command, UsernamePasswordAuthenticationToken user, String destination) {
        StompHeaderAccessor headers = StompHeaderAccessor.create(command);
        if (destination != null) headers.setDestination(destination);
        headers.setUser(user);
        Message<byte[]> frame = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
        return guard.preSend(frame, null) != null;
    }

    @Test
    void anAdminMayListenToTheAdminChannel() {
        assertThat(passes(StompCommand.SUBSCRIBE, ADMIN, "/topic/admin")).isTrue();
    }

    @Test
    void aStudentMayListenToTheirOwnStatus() {
        assertThat(passes(StompCommand.SUBSCRIBE, STUDENT, "/topic/status/240475")).isTrue();
    }

    @Test
    void aStudentMayNotListenToAnythingElse() {
        for (String destination : List.of("/topic/admin", "/topic/status/235828", "/topic/**", "/topic/status/*")) {
            assertThat(passes(StompCommand.SUBSCRIBE, STUDENT, destination)).as(destination).isFalse();
        }
    }

    @Test
    void staffAndStrangersAreKeptOutOfChannelsThatAreNotTheirs() {
        assertThat(passes(StompCommand.SUBSCRIBE, FACULTY, "/topic/admin")).isFalse();
        assertThat(passes(StompCommand.SUBSCRIBE, ADMIN, "/topic/status/240475")).isFalse();
        assertThat(passes(StompCommand.SUBSCRIBE, null, "/topic/admin")).isFalse();
    }

    @Test
    void clientsCannotSendMessages() {
        assertThat(passes(StompCommand.SEND, ADMIN, "/topic/admin")).isFalse();
    }

    @Test
    void connectingItselfIsNotBlocked() {
        assertThat(passes(StompCommand.CONNECT, null, null)).isTrue();
    }
}
