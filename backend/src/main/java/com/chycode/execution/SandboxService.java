package com.chycode.execution;

import com.chycode.workspace.PathGuard;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Starts terminal sessions for a project and decides where their commands run:
 * <ul>
 *   <li>{@code local}: a shell on this machine, as the backend's user, inside the project folder</li>
 *   <li>{@code docker}: inside a container from the sandbox image, with only the project folder mounted</li>
 *   <li>{@code disabled}: no terminal</li>
 * </ul>
 */
@Service
public class SandboxService {

    public enum Mode { LOCAL, DOCKER, DISABLED }

    private static final Logger log = LoggerFactory.getLogger(SandboxService.class);
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    private final PathGuard guard;
    private final Mode mode;
    private final String image;
    private final Duration commandTimeout;

    public SandboxService(PathGuard guard,
                          @Value("${chycode.sandbox.mode:local}") String mode,
                          @Value("${chycode.sandbox.image:chycode-sandbox}") String image,
                          @Value("${chycode.sandbox.command-timeout:10m}") Duration commandTimeout) {
        this.guard = guard;
        this.mode = Mode.valueOf(mode.strip().toUpperCase(Locale.ROOT));
        this.image = image;
        this.commandTimeout = commandTimeout;
    }

    public Mode mode() {
        return mode;
    }

    public Duration commandTimeout() {
        return commandTimeout;
    }

    /** Opens a terminal for the project; its output (already in terminal form, \r\n) goes to {@code output}. */
    public TerminalSession open(String projectId, Consumer<String> output) {
        if (mode == Mode.DISABLED) throw new IllegalStateException("The terminal is turned off (chycode.sandbox.mode=disabled)");
        Path root = guard.projectRoot(projectId);
        String container = mode == Mode.DOCKER ? startContainer(projectId, root) : null;
        return new TerminalSession(this, guard, projectId, root, container, output);
    }

    /** The process that runs one command line in {@code cwd}. */
    ProcessBuilder command(Path root, Path cwd, String container, String line) {
        List<String> cmd = new ArrayList<>();
        if (container != null) {
            String rel = root.relativize(cwd).toString().replace('\\', '/');
            cmd.addAll(List.of("docker", "exec", "-i", "-w", rel.isEmpty() ? "/workspace" : "/workspace/" + rel,
                    container, "sh", "-c", line));
        } else if (WINDOWS) {
            cmd.addAll(List.of("cmd.exe", "/c", line));
        } else {
            cmd.addAll(List.of(Files.isExecutable(Path.of("/bin/bash")) ? "/bin/bash" : "/bin/sh", "-c", line));
        }
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        if (container == null) {
            pb.directory(cwd.toFile());
            pb.environment().put("TERM", "dumb");
        }
        return pb;
    }

    private String startContainer(String projectId, Path root) {
        String name = "chycode-" + projectId + "-" + UUID.randomUUID().toString().substring(0, 8);
        List<String> cmd = List.of("docker", "run", "-d", "--rm", "--name", name,
                "--memory=2g", "--pids-limit=512",
                "-v", root + ":/workspace", "-w", "/workspace", image, "sleep", "infinity");
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes());
            if (!p.waitFor(60, TimeUnit.SECONDS) || p.exitValue() != 0) {
                throw new IllegalStateException("Could not start the sandbox container (is Docker running and is the "
                        + image + " image built?): " + out.strip());
            }
            log.info("Started sandbox container {} for project {}", name, projectId);
            return name;
        } catch (IOException e) {
            throw new IllegalStateException("Could not run docker: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while starting the sandbox", e);
        }
    }

    void stopContainer(String container) {
        try {
            new ProcessBuilder("docker", "rm", "-f", container).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            log.warn("Could not remove sandbox container {}", container, e);
        }
    }
}
