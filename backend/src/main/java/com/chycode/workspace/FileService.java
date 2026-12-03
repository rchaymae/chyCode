package com.chycode.workspace;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** Reads and writes files inside a project's folder. Every path goes through {@link PathGuard}. */
@Service
public class FileService {

    /** Folders that are never listed, searched or shown in the tree. */
    static final Set<String> IGNORED = Set.of(".git", "node_modules", "target", "dist", "build", ".angular", ".idea");

    static final long MAX_READ_BYTES = 512 * 1024;

    private final PathGuard guard;

    public FileService(PathGuard guard) {
        this.guard = guard;
    }

    public record SearchHit(String path, int line, String text) {
        @Override
        public String toString() {
            return path + ":" + line + ": " + text;
        }
    }

    public record DirEntry(String name, boolean dir, long size) {
    }

    public List<FileNode> tree(String projectId) throws IOException {
        Path root = guard.projectRoot(projectId);
        return children(projectId, root);
    }

    private List<FileNode> children(String projectId, Path dir) throws IOException {
        List<FileNode> nodes = new ArrayList<>();
        for (Path child : sortedChildren(dir)) {
            String name = child.getFileName().toString();
            String rel = guard.relativize(projectId, child);
            if (Files.isDirectory(child)) {
                nodes.add(FileNode.dir(name, rel, children(projectId, child)));
            } else {
                nodes.add(FileNode.file(name, rel));
            }
        }
        return nodes;
    }

    public List<DirEntry> list(String projectId, String path) throws IOException {
        Path dir = guard.resolve(projectId, path);
        if (!Files.isDirectory(dir)) throw new NoSuchFileException(path);
        List<DirEntry> entries = new ArrayList<>();
        for (Path child : sortedChildren(dir)) {
            boolean isDir = Files.isDirectory(child);
            entries.add(new DirEntry(child.getFileName().toString(), isDir, isDir ? 0 : Files.size(child)));
        }
        return entries;
    }

    public boolean isDirectory(String projectId, String path) {
        return Files.isDirectory(guard.resolve(projectId, path));
    }

    public boolean exists(String projectId, String path) {
        return Files.isRegularFile(guard.resolve(projectId, path));
    }

    public String read(String projectId, String path) throws IOException {
        Path file = guard.resolve(projectId, path);
        if (!Files.isRegularFile(file)) throw new NoSuchFileException(path);
        if (Files.size(file) > MAX_READ_BYTES) {
            throw new IllegalArgumentException("File is larger than " + MAX_READ_BYTES / 1024 + " KB: " + path);
        }
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (MalformedInputException e) {
            throw new IllegalArgumentException("Not a UTF-8 text file: " + path);
        }
    }

    public void write(String projectId, String path, String content) throws IOException {
        Path file = guard.resolve(projectId, path);
        if (file.equals(guard.projectRoot(projectId)) || Files.isDirectory(file)) {
            throw new IllegalArgumentException("Not a file path: " + path);
        }
        Files.createDirectories(file.getParent());
        Files.writeString(file, content == null ? "" : content, StandardCharsets.UTF_8);
    }

    /** Case-insensitive literal search through text files under {@code path}. */
    public List<SearchHit> search(String projectId, String query, String path, int maxHits) throws IOException {
        if (query == null || query.isBlank()) throw new IllegalArgumentException("Search query is empty");
        Path start = guard.resolve(projectId, path);
        String needle = query.toLowerCase(Locale.ROOT);
        List<SearchHit> hits = new ArrayList<>();
        try (Stream<Path> files = Files.walk(start)) {
            for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile).filter(this::notIgnored).sorted()::iterator) {
                if (Files.size(file) > MAX_READ_BYTES) continue;
                List<String> lines;
                try {
                    lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                } catch (MalformedInputException e) {
                    continue; // binary file
                }
                for (int i = 0; i < lines.size(); i++) {
                    if (lines.get(i).toLowerCase(Locale.ROOT).contains(needle)) {
                        hits.add(new SearchHit(guard.relativize(projectId, file), i + 1, trim(lines.get(i))));
                        if (hits.size() >= maxHits) return hits;
                    }
                }
            }
        }
        return hits;
    }

    private boolean notIgnored(Path file) {
        for (Path part : file) {
            if (IGNORED.contains(part.toString())) return false;
        }
        return true;
    }

    private static String trim(String line) {
        String s = line.strip();
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }

    private static List<Path> sortedChildren(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> !IGNORED.contains(p.getFileName().toString()))
                    .sorted(Comparator.comparing((Path p) -> !Files.isDirectory(p))
                            .thenComparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .toList();
        }
    }
}
