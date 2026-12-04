package com.chycode.team;

import com.chycode.agent.AgentEvent;
import com.chycode.agent.AgentRun;
import com.chycode.agent.AgentService;
import com.chycode.agent.PromptBuilder;
import com.chycode.llm.LlmSettingsService;
import com.chycode.llm.LlmSettingsService.ResolvedSettings;
import com.chycode.llm.LlmSettingsService.SettingsView;
import com.chycode.skill.SkillService;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs a chat message through the Strands agent team (the Python service in agents/).
 * The team gets the project context and model settings from here, calls back into {@link ToolGateway}
 * for every file or skill tool, and streams the same JSON events as the single agent, one per line.
 */
@Service
public class TeamAgentService {

    private static final Logger log = LoggerFactory.getLogger(TeamAgentService.class);

    private final String teamUrl;
    private final String callbackBase;
    private final Environment env;
    private final PromptBuilder prompts;
    private final SkillService skills;
    private final LlmSettingsService settings;
    private final JsonMapper json;
    private final HttpClient http;
    private final String token;

    public TeamAgentService(@Value("${chycode.team.url:http://127.0.0.1:8090}") String teamUrl,
                            @Value("${chycode.team.callback-url:}") String callbackBase,
                            Environment env, PromptBuilder prompts, SkillService skills,
                            LlmSettingsService settings, JsonMapper json) {
        this.teamUrl = teamUrl.replaceAll("/+$", "");
        this.callbackBase = callbackBase;
        this.env = env;
        this.prompts = prompts;
        this.skills = skills;
        this.settings = settings;
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).version(HttpClient.Version.HTTP_1_1).build();
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        this.token = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    }

    /** True only for the token this backend gives the agents service with each run. */
    public boolean isValidToken(String candidate) {
        return candidate != null && MessageDigest.isEqual(
                candidate.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
    }

    /** One JSON event per element, the same shape as the single agent's stream. */
    public Flux<String> stream(String projectId, String message) {
        return Flux.<String>create(sink -> {
            AtomicBoolean done = new AtomicBoolean();
            AgentRun run = new AgentRun(projectId, e -> sink.next(write(e)));
            String context = prompts.system(projectId) + AgentService.invokedSkill(skills, run, message);

            HttpRequest request = HttpRequest.newBuilder(URI.create(teamUrl + "/runs"))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/x-ndjson")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body(projectId, message, context))))
                    .build();
            try {
                HttpResponse<Stream<String>> response = http.send(request, HttpResponse.BodyHandlers.ofLines());
                try (Stream<String> lines = response.body()) {
                    if (response.statusCode() != 200) {
                        String text = String.join("\n", lines.limit(20).toList());
                        sink.next(write(new AgentEvent.Error("The agent team failed (" + response.statusCode() + "): " + text)));
                    } else {
                        sink.onDispose(lines::close);
                        lines.filter(l -> !l.isBlank()).forEach(line -> {
                            JsonNode event = json.readTree(line);
                            if ("done".equals(event.path("type").asString(""))) done.set(true);
                            sink.next(line.strip());
                        });
                    }
                }
            } catch (ConnectException e) {
                sink.next(write(new AgentEvent.Error("The agent team service is not running at " + teamUrl
                        + ". Start it from the agents folder (see agents/README.md), or switch the chat back to Single agent.")));
            } catch (IOException | RuntimeException e) {
                log.warn("Team run failed for project {}", projectId, e);
                sink.next(write(new AgentEvent.Error("The agent team stopped: " + e.getMessage())));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (!done.get()) sink.next(write(new AgentEvent.Done()));
            sink.complete();
        }).subscribeOn(Schedulers.boundedElastic());
    }

    private Map<String, Object> body(String projectId, String message, String context) {
        SettingsView view = settings.view();
        Optional<ResolvedSettings> saved = settings.resolved();
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("provider", view.provider().id());
        model.put("model", view.model());
        model.put("baseUrl", view.baseUrl());
        // Sent only to the local agents service, so the team can use the key saved in Settings.
        model.put("apiKey", saved.map(ResolvedSettings::apiKey).orElse(""));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("projectId", projectId);
        body.put("message", message);
        body.put("context", context);
        body.put("toolsUrl", callbackBase() + "/api/projects/" + projectId + "/agent/tools");
        body.put("token", token);
        body.put("model", model);
        return body;
    }

    private String callbackBase() {
        if (callbackBase != null && !callbackBase.isBlank()) return callbackBase.replaceAll("/+$", "");
        String port = env.getProperty("local.server.port", env.getProperty("server.port", "8080"));
        return "http://127.0.0.1:" + port;
    }

    private String write(AgentEvent event) {
        return json.writeValueAsString(event);
    }
}
