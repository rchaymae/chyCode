package com.chycode.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.chycode.agent.AgentEvent;
import com.chycode.agent.PromptBuilder;
import com.chycode.agent.tools.ListDirectoryTool;
import com.chycode.agent.tools.ReadFileTool;
import com.chycode.agent.tools.SearchTool;
import com.chycode.agent.tools.SkillTools;
import com.chycode.agent.tools.WriteFileTool;
import com.chycode.llm.LlmSettingsService;
import com.chycode.llm.LlmSettingsService.SettingsView;
import com.chycode.llm.Provider;
import com.chycode.skill.SkillService;
import com.chycode.team.ToolGateway.CallResult;
import com.chycode.team.ToolGateway.ToolSpec;
import com.chycode.workspace.DiffService;
import com.chycode.workspace.FileService;
import com.chycode.workspace.PathGuard;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class TeamTest {

    @TempDir
    Path workspace;

    JsonMapper json = JsonMapper.builder().build();
    FileService files;
    SkillService skills;
    ToolGateway gateway;
    HttpServer sidecar;
    AtomicReference<String> sidecarRequest = new AtomicReference<>();
    List<String> sidecarLines;

    @BeforeEach
    void setUp() throws Exception {
        PathGuard guard = new PathGuard(workspace);
        files = new FileService(guard);
        Path project = guard.projectRoot("demo");
        Files.createDirectories(project.resolve("src"));
        Files.writeString(project.resolve("src/todo.ts"), "export class Todo {}\n");
        skills = new SkillService(files);
        gateway = new ToolGateway(new ReadFileTool(files), new ListDirectoryTool(files), new SearchTool(files),
                new WriteFileTool(files, new DiffService()), new SkillTools(skills), json);

        sidecar = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        sidecar.createContext("/runs", exchange -> {
            sidecarRequest.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("Content-Type", "application/x-ndjson");
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                for (String line : sidecarLines) out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            }
        });
        sidecar.start();
    }

    @AfterEach
    void tearDown() {
        sidecar.stop(0);
    }

    @Test
    void gatewayPublishesTheAgentsToolsWithTheirSchemas() {
        List<ToolSpec> specs = gateway.specs();
        assertThat(specs).extracting(ToolSpec::name).containsExactlyInAnyOrder(
                "read_file", "list_directory", "search", "write_file", "use_skill", "read_skill_file");
        ToolSpec read = specs.stream().filter(s -> s.name().equals("read_file")).findFirst().orElseThrow();
        assertThat(read.inputSchema().path("properties").has("path")).isTrue();
        assertThat(read.inputSchema().path("properties").has("context")).isFalse();
    }

    @Test
    void gatewayCallsReturnTheResultAndTheChatEvents() throws Exception {
        CallResult read = gateway.call("demo", "read_file", "{\"path\":\"src/todo.ts\"}");
        assertThat(read.result()).isEqualTo("export class Todo {}\n");
        assertThat(read.events()).hasSize(2);
        assertThat(((AgentEvent.ToolCall) read.events().get(0)).summary()).isEqualTo("Read src/todo.ts");

        CallResult write = gateway.call("demo", "write_file", "{\"path\":\"src/todo.ts\",\"content\":\"x\\n\"}");
        AgentEvent.Change change = (AgentEvent.Change) write.events().get(1);
        assertThat(change.change().after()).isEqualTo("x\n");
        assertThat(Files.readString(workspace.resolve("demo/src/todo.ts"))).isEqualTo("export class Todo {}\n");
    }

    @Test
    void streamsTheSidecarsEventsAndSendsItContextModelAndToken() {
        sidecarLines = List.of("{\"type\":\"token\",\"text\":\"Planner: hi\"}", "", "{\"type\":\"done\"}");
        TeamAgentService team = team("http://127.0.0.1:" + sidecar.getAddress().getPort());

        List<String> events = team.stream("demo", "/code-review src/todo.ts").collectList().block(Duration.ofSeconds(10));

        assertThat(events).hasSize(4);
        assertThat(events.get(0)).contains("\"tool_call\"").contains("Use skill code-review");
        assertThat(events.get(2)).isEqualTo("{\"type\":\"token\",\"text\":\"Planner: hi\"}");
        assertThat(events.get(3)).isEqualTo("{\"type\":\"done\"}");

        JsonNode body = json.readTree(sidecarRequest.get());
        assertThat(body.path("message").asString()).isEqualTo("/code-review src/todo.ts");
        assertThat(body.path("context").asString()).contains("You are chyCode in demo").contains("# Skill: code-review");
        assertThat(body.path("toolsUrl").asString()).isEqualTo("http://127.0.0.1:8123/api/projects/demo/agent/tools");
        assertThat(team.isValidToken(body.path("token").asString())).isTrue();
        assertThat(team.isValidToken("guess")).isFalse();
        assertThat(body.path("model").path("provider").asString()).isEqualTo("ollama");
        assertThat(body.path("model").path("model").asString()).isEqualTo("qwen2.5-coder:7b");
    }

    @Test
    void addsDoneWhenTheSidecarStopsWithoutIt() {
        sidecarLines = List.of("{\"type\":\"token\",\"text\":\"partial\"}");
        List<String> events = team("http://127.0.0.1:" + sidecar.getAddress().getPort())
                .stream("demo", "hi").collectList().block(Duration.ofSeconds(10));
        assertThat(events).containsExactly("{\"type\":\"token\",\"text\":\"partial\"}", "{\"type\":\"done\"}");
    }

    @Test
    void explainsHowToStartTheSidecarWhenItIsNotRunning() {
        sidecar.stop(0);
        List<String> events = team("http://127.0.0.1:" + sidecar.getAddress().getPort())
                .stream("demo", "hi").collectList().block(Duration.ofSeconds(10));
        assertThat(events).hasSize(2);
        assertThat(events.get(0)).contains("\"error\"").contains("agents/README.md");
        assertThat(events.get(1)).isEqualTo("{\"type\":\"done\"}");
    }

    private TeamAgentService team(String url) {
        LlmSettingsService settings = mock(LlmSettingsService.class);
        when(settings.view()).thenReturn(new SettingsView(Provider.OLLAMA, "http://localhost:11434", "qwen2.5-coder:7b", "", false, false));
        when(settings.resolved()).thenReturn(Optional.empty());
        PromptBuilder prompts = new PromptBuilder(new ByteArrayResource(
                "You are chyCode in {projectId}.".getBytes(StandardCharsets.UTF_8)), null, skills);
        return new TeamAgentService(url, "", new MockEnvironment().withProperty("server.port", "8123"),
                prompts, skills, settings, json);
    }
}
