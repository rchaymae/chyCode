package com.chycode.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.chycode.workspace.PathGuard;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

@DisabledOnOs(OS.WINDOWS)
class TerminalSessionTest {

    @TempDir
    Path workspace;

    StringBuffer screen = new StringBuffer();
    TerminalSession terminal;

    @BeforeEach
    void setUp() throws Exception {
        PathGuard guard = new PathGuard(workspace);
        Files.createDirectories(guard.projectRoot("demo").resolve("src"));
        Files.writeString(guard.projectRoot("demo").resolve("src/a.txt"), "hello\n");
        SandboxService sandbox = new SandboxService(guard, "local", "unused", Duration.ofSeconds(5));
        terminal = sandbox.open("demo", screen::append);
    }

    @AfterEach
    void tearDown() {
        terminal.close();
    }

    @Test
    void echoesTypingAndRunsTheLineInTheProjectFolder() throws Exception {
        type("echo hi && pwd\r");
        await().atMost(Duration.ofSeconds(5)).until(() -> screen.toString().endsWith("demo $\u001b[0m "));
        assertThat(screen.toString())
                .contains("echo hi && pwd\r\n")
                .contains("hi\r\n")
                .contains(workspace.toRealPath().resolve("demo") + "\r\n");
    }

    @Test
    void cdMovesWithinTheProjectButNotOutOfIt() {
        type("cd src\r");
        assertThat(screen.toString()).endsWith("demo/src $\u001b[0m ");
        type("cat a.txt\r");
        await().atMost(Duration.ofSeconds(5)).until(() -> screen.toString().contains("hello\r\n"));

        type("cd ../..\r");
        assertThat(screen.toString()).contains("cd: stays inside the project folder");
        type("cd nope\r");
        assertThat(screen.toString()).contains("cd: no such folder: nope");
        type("cd\r");
        assertThat(screen.toString()).endsWith("demo $\u001b[0m ");
    }

    @Test
    void showsAFailedExitCodeAndBackspaceEditsTheLine() {
        type("exiz\u007ft 3\r");
        await().atMost(Duration.ofSeconds(5)).until(() -> screen.toString().contains("[exit 3]"));
    }

    @Test
    void ctrlCStopsALongCommand() {
        type("sleep 30\r");
        type("\u0003");
        await().atMost(Duration.ofSeconds(5)).until(() -> screen.toString().contains("^C\r\n")
                && screen.toString().endsWith("demo $\u001b[0m "));
    }

    @Test
    void convertsNewlinesForTheTerminal() {
        assertThat(TerminalSession.toTerminal("a\nb\r\nc")).isEqualTo("a\r\nb\r\nc");
    }

    private void type(String keys) {
        terminal.input(keys);
    }
}
