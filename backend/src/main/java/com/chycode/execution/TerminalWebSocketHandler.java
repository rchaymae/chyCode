package com.chycode.execution;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** WS /api/ws/terminal/{projectId}: raw terminal data both ways, as text frames. */
@Component
public class TerminalWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(TerminalWebSocketHandler.class);

    private final SandboxService sandbox;
    private final Map<String, TerminalSession> terminals = new ConcurrentHashMap<>();

    public TerminalWebSocketHandler(SandboxService sandbox) {
        this.sandbox = sandbox;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession raw) throws IOException {
        WebSocketSession session = new ConcurrentWebSocketSessionDecorator(raw, 10_000, 1024 * 1024);
        String path = raw.getUri() == null ? "" : raw.getUri().getPath();
        String projectId = path.substring(path.lastIndexOf('/') + 1);
        try {
            terminals.put(raw.getId(), sandbox.open(projectId, text -> send(session, text)));
        } catch (RuntimeException e) {
            log.warn("Could not open a terminal for project {}: {}", projectId, e.getMessage());
            send(session, "\r\n" + e.getMessage() + "\r\n");
            raw.close(CloseStatus.SERVER_ERROR);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        TerminalSession terminal = terminals.get(session.getId());
        if (terminal != null) terminal.input(message.getPayload());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        TerminalSession terminal = terminals.remove(session.getId());
        if (terminal != null) terminal.close();
    }

    private static void send(WebSocketSession session, String text) {
        if (!session.isOpen()) return;
        try {
            session.sendMessage(new TextMessage(text));
        } catch (IOException | IllegalStateException e) {
            log.debug("Terminal output dropped: {}", e.getMessage());
        }
    }
}
