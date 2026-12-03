package com.chycode.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** The terminal over a real WebSocket, as the browser opens it. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DisabledOnOs(OS.WINDOWS)
class TerminalWebSocketTest {

    @LocalServerPort
    int port;

    @Test
    void runsACommandAndStreamsItsOutput() throws Exception {
        StringBuffer screen = new StringBuffer();
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin("http://localhost:4200");
        WebSocketSession session = new StandardWebSocketClient().execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession s, TextMessage message) {
                screen.append(message.getPayload());
            }
        }, headers, URI.create("ws://localhost:" + port + "/api/ws/terminal/demo")).get(5, TimeUnit.SECONDS);

        await().atMost(Duration.ofSeconds(5)).until(() -> screen.toString().contains("demo $"));
        for (char c : "ls src\r".toCharArray()) session.sendMessage(new TextMessage(String.valueOf(c)));
        await().atMost(Duration.ofSeconds(5)).until(() -> screen.toString().contains("todo.service.ts"));
        session.close();
        assertThat(screen.toString()).contains("main.ts");
    }

    @Test
    void refusesOtherOrigins() {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin("https://evil.example");
        assertThatThrownBy(() -> new StandardWebSocketClient().execute(new TextWebSocketHandler(), headers,
                URI.create("ws://localhost:" + port + "/api/ws/terminal/demo")).get(5, TimeUnit.SECONDS))
                .hasMessageContaining("403");
    }
}
