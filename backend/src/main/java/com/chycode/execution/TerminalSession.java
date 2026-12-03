package com.chycode.execution;

import com.chycode.workspace.PathGuard;
import com.chycode.workspace.PathGuard.PathOutsideWorkspaceException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * One terminal tab. The browser sends raw keystrokes (xterm.js); this class does the line editing,
 * runs each line as its own command in the current folder, and streams the output back. "cd" is
 * handled here and can never leave the project folder.
 */
public class TerminalSession implements AutoCloseable {

    private static final String PROMPT_COLOR = "\u001b[38;5;111m";
    private static final String DIM = "\u001b[2m";
    private static final String RESET = "\u001b[0m";

    private final SandboxService sandbox;
    private final PathGuard guard;
    private final String projectId;
    private final Path root;
    private final String container;
    private final Consumer<String> output;

    private final StringBuilder line = new StringBuilder();
    private Path cwd;
    private Process running;
    private boolean closed;

    TerminalSession(SandboxService sandbox, PathGuard guard, String projectId, Path root, String container,
                    Consumer<String> output) {
        this.sandbox = sandbox;
        this.guard = guard;
        this.projectId = projectId;
        this.root = root;
        this.cwd = root;
        this.container = container;
        this.output = output;
        String where = container != null ? "in a sandbox container" : "on the backend machine";
        output.accept("chyCode terminal for " + projectId + " (" + where + "). Each line runs as its own command.\r\n");
        prompt();
    }

    /** Keystrokes or pasted text from the browser. */
    public synchronized void input(String data) {
        if (closed || data.isEmpty()) return;
        if (data.charAt(0) == '\u001b') return; // arrow keys and other escape sequences: no history or cursor moves
        for (int i = 0; i < data.length(); i++) {
            char c = data.charAt(i);
            switch (c) {
                case '\r', '\n' -> {
                    if (c == '\n' && i > 0 && data.charAt(i - 1) == '\r') continue;
                    enter();
                }
                case '\u0003' -> interrupt();
                case '\u007f', '\b' -> {
                    if (!line.isEmpty()) {
                        line.setLength(line.length() - 1);
                        output.accept("\b \b");
                    }
                }
                case '\u000c' -> {
                    if (running == null) {
                        output.accept("\u001b[2J\u001b[H");
                        prompt();
                        output.accept(line.toString());
                    }
                }
                default -> {
                    if (c >= ' ' || c == '\t') {
                        line.append(c);
                        output.accept(String.valueOf(c));
                    }
                }
            }
        }
    }

    private void enter() {
        String text = line.toString();
        line.setLength(0);
        output.accept("\r\n");
        if (running != null) {
            // The command is still running: the line is its input.
            try {
                OutputStream in = running.getOutputStream();
                in.write((text + "\n").getBytes(StandardCharsets.UTF_8));
                in.flush();
            } catch (IOException ignored) {
                // the command does not read input
            }
            return;
        }
        run(text.strip());
    }

    private void run(String command) {
        if (command.isEmpty()) {
            prompt();
            return;
        }
        if (command.equals("cd") || command.startsWith("cd ")) {
            changeDirectory(command.substring(2).strip());
            prompt();
            return;
        }
        if (command.equals("clear")) {
            output.accept("\u001b[2J\u001b[H");
            prompt();
            return;
        }
        Process process;
        try {
            process = sandbox.command(root, cwd, container, command).start();
        } catch (IOException e) {
            output.accept("Could not run the command: " + e.getMessage() + "\r\n");
            prompt();
            return;
        }
        running = process;
        Thread.ofVirtual().name("terminal-" + projectId).start(() -> pump(process));
    }

    /** Streams one command's output, then shows its exit code and a new prompt. */
    private void pump(Process process) {
        try (Reader reader = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)) {
            char[] buffer = new char[4096];
            int n;
            while ((n = reader.read(buffer)) >= 0) {
                if (n > 0) output.accept(toTerminal(new String(buffer, 0, n)));
            }
        } catch (IOException ignored) {
            // killed
        }
        boolean finished;
        try {
            finished = process.waitFor(sandbox.commandTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            finished = false;
        }
        if (!finished) kill(process);
        synchronized (this) {
            if (running != process) return;
            running = null;
            if (closed) return;
            int code = finished ? process.exitValue() : -1;
            if (code != 0) output.accept(DIM + "[exit " + code + "]" + RESET + "\r\n");
            prompt();
        }
    }

    private void interrupt() {
        if (running != null) {
            output.accept("^C\r\n");
            kill(running);
        } else {
            line.setLength(0);
            output.accept("^C\r\n");
            prompt();
        }
    }

    private void changeDirectory(String target) {
        String arg = target.isEmpty() || target.equals("~") || target.equals("/") ? "" : target;
        if (arg.startsWith("~/")) arg = arg.substring(2);
        String rel = arg.isEmpty() ? "" : root.relativize(cwd).resolve(arg).normalize().toString();
        try {
            Path next = guard.resolve(projectId, rel.replace('\\', '/'));
            if (!Files.isDirectory(next)) {
                output.accept("cd: no such folder: " + target + "\r\n");
                return;
            }
            cwd = next;
        } catch (PathOutsideWorkspaceException e) {
            output.accept("cd: stays inside the project folder\r\n");
        }
    }

    private void prompt() {
        String rel = root.relativize(cwd).toString().replace('\\', '/');
        output.accept(PROMPT_COLOR + projectId + (rel.isEmpty() ? "" : "/" + rel) + " $" + RESET + " ");
    }

    static String toTerminal(String text) {
        return text.replace("\r\n", "\n").replace("\n", "\r\n");
    }

    private static void kill(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        if (running != null) kill(running);
        if (container != null) sandbox.stopContainer(container);
    }
}
