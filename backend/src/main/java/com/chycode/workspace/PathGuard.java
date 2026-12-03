package com.chycode.workspace;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Maps project ids and project-relative paths onto the disk, and refuses anything
 * that would land outside the project's folder (../, absolute paths, symlinks out).
 */
@Component
public class PathGuard {

    private static final Pattern PROJECT_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");

    private final Path workspaceRoot;

    public PathGuard(@Value("${chycode.workspace.root:./workspace}") Path workspaceRoot) {
        this.workspaceRoot = workspaceRoot.toAbsolutePath().normalize();
    }

    /** The project's folder, created if it does not exist yet. */
    public Path projectRoot(String projectId) {
        if (projectId == null || !PROJECT_ID.matcher(projectId).matches()) {
            throw new PathOutsideWorkspaceException("Invalid project id: " + projectId);
        }
        Path root = workspaceRoot.resolve(projectId);
        try {
            Files.createDirectories(root);
            return root.toRealPath();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Resolves a path relative to the project root; "" or "." is the root itself. */
    public Path resolve(String projectId, String relativePath) {
        Path root = projectRoot(projectId);
        String rel = relativePath == null ? "" : relativePath.strip().replace('\\', '/');
        while (rel.startsWith("./")) rel = rel.substring(2);
        if (rel.startsWith("/") || rel.matches("^[A-Za-z]:.*")) {
            throw new PathOutsideWorkspaceException("Path must be relative to the project: " + relativePath);
        }
        Path resolved = root.resolve(rel).normalize();
        if (!resolved.startsWith(root)) {
            throw new PathOutsideWorkspaceException("Path escapes the project: " + relativePath);
        }
        // Follow symlinks for the deepest part of the path that exists.
        Path existing = resolved;
        while (existing != null && !Files.exists(existing)) existing = existing.getParent();
        if (existing != null) {
            try {
                if (!existing.toRealPath().startsWith(root)) {
                    throw new PathOutsideWorkspaceException("Path escapes the project: " + relativePath);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return resolved;
    }

    /** The project-relative form of an absolute path, with forward slashes. */
    public String relativize(String projectId, Path path) {
        return projectRoot(projectId).relativize(path).toString().replace('\\', '/');
    }

    public static class PathOutsideWorkspaceException extends RuntimeException {
        public PathOutsideWorkspaceException(String message) {
            super(message);
        }
    }
}
