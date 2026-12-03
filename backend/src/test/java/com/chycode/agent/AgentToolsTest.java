package com.chycode.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.chycode.agent.AgentEvent.Change;
import com.chycode.agent.AgentEvent.ToolCall;
import com.chycode.agent.AgentEvent.ToolResult;
import com.chycode.agent.tools.ListDirectoryTool;
import com.chycode.agent.tools.ReadFileTool;
import com.chycode.agent.tools.SearchTool;
import com.chycode.agent.tools.WriteFileTool;
import com.chycode.workspace.DiffService;
import com.chycode.workspace.FileService;
import com.chycode.workspace.PathGuard;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.model.ToolContext;

class AgentToolsTest {

    @TempDir
    Path workspace;

    Path project;
    FileService files;
    List<AgentEvent> events = new ArrayList<>();
    ToolContext context;

    @BeforeEach
    void setUp() throws Exception {
        PathGuard guard = new PathGuard(workspace);
        files = new FileService(guard);
        project = guard.projectRoot("demo");
        Files.createDirectories(project.resolve("src"));
        Files.createDirectories(project.resolve("node_modules/lib"));
        Files.writeString(project.resolve("src/todo.ts"), "export class Todo {\n  done = false;\n}\n");
        Files.writeString(project.resolve("README.md"), "# Todo app\n");
        Files.writeString(project.resolve("node_modules/lib/index.js"), "class Todo {}\n");
        context = new ToolContext(new AgentRun("demo", events::add).toolContext());
    }

    @Test
    void readFileReturnsContentAndReportsLineCount() {
        String result = new ReadFileTool(files).readFile("src/todo.ts", context);

        assertThat(result).contains("export class Todo");
        assertThat(events).hasSize(2);
        ToolCall call = (ToolCall) events.get(0);
        ToolResult done = (ToolResult) events.get(1);
        assertThat(call.tool()).isEqualTo("read_file");
        assertThat(call.summary()).isEqualTo("Read src/todo.ts");
        assertThat(done.id()).isEqualTo(call.id());
        assertThat(done.ok()).isTrue();
        assertThat(done.output()).isEqualTo("3 lines");
    }

    @Test
    void readFileFailureIsReportedNotThrown() {
        String result = new ReadFileTool(files).readFile("missing.ts", context);

        assertThat(result).startsWith("Error:").contains("missing.ts");
        assertThat(((ToolResult) events.get(1)).ok()).isFalse();
    }

    @Test
    void readFileRefusesPathsOutsideTheProject() throws Exception {
        Files.writeString(workspace.resolve("secret.txt"), "top secret");

        String result = new ReadFileTool(files).readFile("../secret.txt", context);

        assertThat(result).startsWith("Error:").doesNotContain("top secret");
        assertThat(((ToolResult) events.get(1)).ok()).isFalse();
    }

    @Test
    void listDirectoryShowsFoldersFirstAndSkipsIgnored() {
        String result = new ListDirectoryTool(files).listDirectory(".", context);

        assertThat(result).isEqualTo("src/\nREADME.md (11 bytes)");
        assertThat(((ToolCall) events.get(0)).summary()).isEqualTo("List project root");
        assertThat(((ToolResult) events.get(1)).output()).isEqualTo("2 entries");
    }

    @Test
    void searchFindsMatchesCaseInsensitivelyAndSkipsIgnoredFolders() {
        String result = new SearchTool(files).search("todo", null, context);

        assertThat(result).contains("README.md:1: # Todo app", "src/todo.ts:1: export class Todo {");
        assertThat(result).doesNotContain("node_modules");
        assertThat(((ToolResult) events.get(1)).output()).isEqualTo("2 matches in 2 files");
    }

    @Test
    void writeFileProposesAChangeWithoutTouchingTheDisk() throws Exception {
        String after = "export class Todo {\n  done = false;\n  title = '';\n}\n";

        String result = new WriteFileTool(files, new DiffService()).writeFile("src/todo.ts", after, context);

        assertThat(result).contains("not applied yet").contains("+1 -0");
        assertThat(Files.readString(project.resolve("src/todo.ts"))).doesNotContain("title");

        assertThat(events).hasSize(3);
        assertThat(((ToolCall) events.get(0)).summary()).isEqualTo("Edit src/todo.ts");
        Change change = (Change) events.get(1);
        assertThat(change.change().path()).isEqualTo("src/todo.ts");
        assertThat(change.change().before()).isEqualTo("export class Todo {\n  done = false;\n}\n");
        assertThat(change.change().after()).isEqualTo(after);
        assertThat(change.change().status()).isEqualTo("pending");
        assertThat(((ToolResult) events.get(2)).output()).isEqualTo("Waiting for your review (+1 -0)");
    }

    @Test
    void writeFileForANewFileHasAnEmptyBefore() {
        new WriteFileTool(files, new DiffService()).writeFile("src/new.ts", "export {};\n", context);

        assertThat(((ToolCall) events.get(0)).summary()).isEqualTo("Create src/new.ts");
        assertThat(((Change) events.get(1)).change().before()).isEmpty();
        assertThat(project.resolve("src/new.ts")).doesNotExist();
    }

    @Test
    void writeFileWithIdenticalContentProposesNothing() {
        String same = "export class Todo {\n  done = false;\n}\n";

        String result = new WriteFileTool(files, new DiffService()).writeFile("src/todo.ts", same, context);

        assertThat(result).startsWith("No change");
        assertThat(events).noneMatch(e -> e instanceof Change);
    }
}
