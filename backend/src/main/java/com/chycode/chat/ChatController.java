package com.chycode.chat;

import com.chycode.agent.AgentEvent;
import com.chycode.agent.AgentService;
import com.chycode.team.TeamAgentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

/**
 * POST /api/projects/{id}/chat/stream: runs the agent and streams its events as
 * server-sent events, one JSON {@link AgentEvent} per {@code data:} line.
 */
@RestController
@RequestMapping("/api/projects/{projectId}/chat")
public class ChatController {

    private final AgentService agent;
    private final TeamAgentService team;
    private final JsonMapper json;

    public ChatController(AgentService agent, TeamAgentService team, JsonMapper json) {
        this.agent = agent;
        this.team = team;
        this.json = json;
    }

    /** mode: "single" (default) runs the Spring AI agent; "team" runs the Strands agent team in agents/. */
    public record ChatRequest(@NotBlank String message, String mode) {
    }

    @PostMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@PathVariable String projectId, @Valid @RequestBody ChatRequest request) {
        Flux<String> events = "team".equalsIgnoreCase(request.mode())
                ? team.stream(projectId, request.message())
                : agent.stream(projectId, request.message()).map(json::writeValueAsString);
        return events.map(event -> ServerSentEvent.builder(event).build());
    }
}
