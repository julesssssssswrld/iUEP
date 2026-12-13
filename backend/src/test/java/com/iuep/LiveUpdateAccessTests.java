package com.iuep;

import com.iuep.security.JwtUtil;
import com.iuep.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Live updates reach only a signed-in user of this site. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LiveUpdateAccessTests {

    @LocalServerPort int port;
    @Autowired JwtUtil jwt;
    @Autowired NotificationService notifications;

    private StompSession connect(WebSocketHttpHeaders handshake) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        return client.connectAsync("ws://localhost:" + port + "/ws/websocket", handshake,
                new StompSessionHandlerAdapter() {}).get(5, TimeUnit.SECONDS);
    }

    private static BlockingQueue<Object> listenForAdminUpdates(StompSession session) {
        BlockingQueue<Object> received = new LinkedBlockingQueue<>();
        session.subscribe("/topic/admin", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add(payload);
            }
        });
        return received;
    }

    /** Publishes repeatedly, because a subscription takes effect a moment after it is sent. */
    private boolean anUpdateArrives(BlockingQueue<Object> received, int attempts) throws InterruptedException {
        for (int i = 0; i < attempts; i++) {
            notifications.notifyAdmins("test", Map.of());
            if (received.poll(200, TimeUnit.MILLISECONDS) != null) return true;
        }
        return false;
    }

    @Test
    void adminWithSessionCookieReceivesUpdates() throws Exception {
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.add("Cookie", "iUEP_token=" + jwt.generateAdminToken(1L, "admin"));
        StompSession session = connect(handshake);

        assertThat(anUpdateArrives(listenForAdminUpdates(session), 25)).isTrue();
        session.disconnect();
    }

    @Test
    void anonymousReceivesNothing() throws Exception {
        StompSession session = connect(new WebSocketHttpHeaders());

        assertThat(anUpdateArrives(listenForAdminUpdates(session), 5)).isFalse();
        assertThat(session.isConnected()).isTrue();
        session.disconnect();
    }

    @Test
    void foreignOriginIsRefused() {
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.setOrigin("http://evil.example");

        assertThatThrownBy(() -> connect(handshake)).isInstanceOf(ExecutionException.class);
    }
}
