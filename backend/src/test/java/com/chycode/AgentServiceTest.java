package com.chycode;

import static org.assertj.core.api.Assertions.assertThat;

import com.chycode.agent.AgentEvent;
import com.chycode.agent.AgentEvent.Change;
import com.chycode.agent.AgentEvent.Done;
import com.chycode.agent.AgentEvent.Error;
import com.chycode.agent.AgentEvent.Token;
import com.chycode.agent.AgentEvent.ToolCall;
import com.chycode.agent.AgentEvent.ToolResult;
import com.chycode.agent.AgentService;
import com.chycode.agent.PromptBuilder;
import com.chycode.agent.tools.ListDirectoryTool;
import com.chycode.agent.tools.ReadFileTool;
import com.chycode.agent.tools.SearchTool;
import com.chycode.agent.tools.SkillTools;
import com.chycode.agent.tools.WriteFileTool;
import com.chycode.llm.ChatClientFactory;
import com.chycode.skill.SkillService;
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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.core.io.ByteArrayResource;

/**
 * Runs the real Spring AI Ollama client and tool-calling loop against a fake Ollama server,
 * so the test covers what the frontend sees without needing a model.
 */
class AgentServiceTest {

    @TempDir
    Path workspace;

    HttpServer ollama;
    List<List<String>> turns = new CopyOnWriteArrayList<>();
    List<String> requests = new CopyOnWriteArrayList<>();
    Path project;
    FileService files;

    @BeforeEach
    void setUp() throws Exception {
        PathGuard guard = new PathGuard(workspace);
        files = new FileService(guard);
        project = guard.projectRoot("demo");
        Files.createDirectories(project.resolve("src"));
        Files.writeString(project.resolve("src/todo.ts"), "export class Todo {}\n");

        AtomicInteger turn = new AtomicInteger();
        ollama = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ollama.createContext("/api/chat", exchange -> {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            List<String> lines = turns.get(Math.min(turn.getAndIncrement(), turns.size() - 1));
            exchange.getResponseHeaders().add("Content-Type", "application/x-ndjson");
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                for (String line : lines) {
                    out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
            }
        });
        ollama.start();
    }

    @AfterEach
    void tearDown() {
        ollama.stop(0);
    }

    @Test
    void streamsTokensThenDone() {
        turns.add(List.of(text("Hello"), text(" there"), finish()));

        List<AgentEvent> events = run("hi");

        assertThat(events).containsExactly(new Token("Hello"), new Token(" there"), new Done());
        assertThat(requests.get(0)).contains("chyCode").contains("hi").contains("read_file").contains("write_file");
    }

    @Test
    void toolCallsBecomeStepsAndTheirResultGoesBackToTheModel() {
        turns.add(List.of(toolCall("read_file", "{\"path\":\"src/todo.ts\"}"), finish()));
        turns.add(List.of(text("It is an empty class."), finish()));

        List<AgentEvent> events = run("what is in todo.ts?");

        assertThat(events).hasSize(4);
        ToolCall call = (ToolCall) events.get(0);
        assertThat(call.tool()).isEqualTo("read_file");
        assertThat(call.summary()).isEqualTo("Read src/todo.ts");
        assertThat(events.get(1)).isEqualTo(new ToolResult(call.id(), true, "1 line"));
        assertThat(events.get(2)).isEqualTo(new Token("It is an empty class."));
        assertThat(events.get(3)).isEqualTo(new Done());

        assertThat(requests).hasSize(2);
        assertThat(requests.get(1)).contains("\"role\":\"tool\"").contains("export class Todo {}");
    }

    @Test
    void writeFileStreamsAProposedChangeAndLeavesTheFileAlone() throws Exception {
        turns.add(List.of(toolCall("write_file",
                "{\"path\":\"src/todo.ts\",\"content\":\"export class Todo {\\n  done = false;\\n}\\n\"}"), finish()));
        turns.add(List.of(text("Added a done flag."), finish()));

        List<AgentEvent> events = run("add a done flag");

        assertThat(events).hasSize(5);
        assertThat(((ToolCall) events.get(0)).summary()).isEqualTo("Edit src/todo.ts");
        Change change = (Change) events.get(1);
        assertThat(change.change().before()).isEqualTo("export class Todo {}\n");
        assertThat(change.change().after()).isEqualTo("export class Todo {\n  done = false;\n}\n");
        assertThat(((ToolResult) events.get(2)).ok()).isTrue();
        assertThat(events.get(4)).isEqualTo(new Done());

        assertThat(Files.readString(project.resolve("src/todo.ts"))).isEqualTo("export class Todo {}\n");
        assertThat(requests.get(1)).contains("not applied yet");
    }

    @Test
    void skillsAreListedAndTheAgentCanLoadOne() {
        turns.add(List.of(toolCall("use_skill", "{\"name\":\"code-review\"}"), finish()));
        turns.add(List.of(text("Reviewed."), finish()));

        List<AgentEvent> events = run("review todo.ts");

        assertThat(requests.get(0)).contains("# Skills").contains("- code-review:").contains("use_skill");
        assertThat(((ToolCall) events.get(0)).summary()).isEqualTo("Use skill code-review");
        assertThat(((ToolResult) events.get(1)).ok()).isTrue();
        assertThat(requests.get(1)).contains("# Skill: code-review").contains("checklist.md");
    }

    @Test
    void slashCommandPutsTheSkillInThisTurnsPrompt() {
        turns.add(List.of(text("Here are tests."), finish()));

        List<AgentEvent> events = run("/write-tests for src/todo.ts");

        assertThat(((ToolCall) events.get(0)).summary()).isEqualTo("Use skill write-tests");
        assertThat(events.get(2)).isEqualTo(new Token("Here are tests."));
        assertThat(requests.get(0)).contains("The user invoked the skill").contains("Find how the project tests today");
    }

    @Test
    void unreachableModelEndsWithErrorThenDone() {
        ollama.stop(0);

        List<AgentEvent> events = run("hi");

        assertThat(events).hasSize(2);
        assertThat(((Error) events.get(0)).message()).contains("Ollama");
        assertThat(events.get(1)).isEqualTo(new Done());
    }

    @Test
    void conversationIsRememberedPerProject() {
        turns.add(List.of(text("First answer"), finish()));

        run("first question");
        run("second question");

        assertThat(requests.get(1)).contains("first question").contains("First answer").contains("second question");
    }

    private List<AgentEvent> run(String message) {
        return agent().stream("demo", message).collectList().block(Duration.ofSeconds(30));
    }

    private AgentService agent() {
        if (agent == null) {
            OllamaApi api = OllamaApi.builder().baseUrl("http://127.0.0.1:" + ollama.getAddress().getPort()).build();
            OllamaChatModel model = OllamaChatModel.builder()
                    .ollamaApi(api)
                    .options(OllamaChatOptions.builder().model("test-model").build())
                    .build();
            SkillService skills = new SkillService(files);
            PromptBuilder prompts = new PromptBuilder(new ByteArrayResource(
                    "You are chyCode in {projectId}.".getBytes(StandardCharsets.UTF_8)), null, skills);
            agent = new AgentService(new ChatClientFactory(model, MessageWindowChatMemory.builder().build()), prompts,
                    new ReadFileTool(files), new ListDirectoryTool(files), new SearchTool(files),
                    new WriteFileTool(files, new DiffService()), new SkillTools(skills), skills);
        }
        return agent;
    }

    private AgentService agent;

    private static String text(String content) {
        return chunk("{\"role\":\"assistant\",\"content\":\"" + content + "\"}", false);
    }

    private static String toolCall(String name, String argumentsJson) {
        return chunk("{\"role\":\"assistant\",\"content\":\"\",\"tool_calls\":[{\"function\":{\"name\":\""
                + name + "\",\"arguments\":" + argumentsJson + "}}]}", false);
    }

    private static String finish() {
        return chunk("{\"role\":\"assistant\",\"content\":\"\"}", true);
    }

    private static String chunk(String message, boolean done) {
        return "{\"model\":\"test-model\",\"created_at\":\"2026-12-03T10:00:00Z\",\"message\":" + message
                + ",\"done\":" + done + (done ? ",\"done_reason\":\"stop\",\"eval_count\":3,\"prompt_eval_count\":5" : "")
                + "}";
    }
}
