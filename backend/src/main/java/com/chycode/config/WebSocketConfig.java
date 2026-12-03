package com.chycode.config;

import com.chycode.execution.TerminalWebSocketHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final TerminalWebSocketHandler terminal;
    private final String allowedOrigins;

    public WebSocketConfig(TerminalWebSocketHandler terminal, @Value("${chycode.cors.allowed-origins}") String allowedOrigins) {
        this.terminal = terminal;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Same-origin pages are always allowed; other sites cannot open a shell from a visitor's browser.
        registry.addHandler(terminal, "/api/ws/terminal/{projectId}")
                .setAllowedOriginPatterns(CorsConfig.allowedOrigins(allowedOrigins).toArray(String[]::new));
    }
}
