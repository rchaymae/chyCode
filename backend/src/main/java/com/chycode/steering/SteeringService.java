package com.chycode.steering;

import com.chycode.spec.SpecKind;
import com.chycode.spec.SpecService;
import com.chycode.spec.SpecService.SpecDoc;
import com.chycode.workspace.FileService;
import com.chycode.workspace.FileService.DirEntry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * Project context added to the agent's system prompt on every turn:
 * <ul>
 *   <li>steering files: the project's own rules for the agent, in .chycode/steering/*.md</li>
 *   <li>the project's specs (requirements, design, tasks) and whether each one is approved</li>
 *   <li>how to write a spec when asked</li>
 * </ul>
 */
@Service
public class SteeringService {

    public static final String STEERING_DIR = ".chycode/steering";
    static final int MAX_CHARS_PER_FILE = 8_000;

    private static final Logger log = LoggerFactory.getLogger(SteeringService.class);

    private final FileService files;
    private final SpecService specs;
    private final String specGuide;

    public SteeringService(FileService files, SpecService specs,
                           @Value("classpath:prompts/spec-requirements.md") Resource requirements,
                           @Value("classpath:prompts/spec-design.md") Resource design,
                           @Value("classpath:prompts/spec-tasks.md") Resource tasks) {
        this.files = files;
        this.specs = specs;
        this.specGuide = String.join("\n", read(requirements), read(design), read(tasks));
    }

    public String context(String projectId) {
        StringBuilder out = new StringBuilder();
        try {
            appendSteering(projectId, out);
            appendSpecs(projectId, out);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not load steering or specs for project {}", projectId, e);
        }
        out.append("\n# Writing specs\n")
                .append("When the user asks for a spec, propose it with write_file at the path below. ")
                .append("Write requirements, then design, then tasks, and only build from specs the user approved.\n\n")
                .append(specGuide);
        return out.toString();
    }

    private void appendSteering(String projectId, StringBuilder out) throws IOException {
        if (!files.isDirectory(projectId, STEERING_DIR)) return;
        List<DirEntry> entries = files.list(projectId, STEERING_DIR).stream()
                .filter(e -> !e.dir() && e.name().endsWith(".md"))
                .toList();
        if (entries.isEmpty()) return;
        out.append("\n# Project rules (from ").append(STEERING_DIR).append(")\nFollow these in this project.\n");
        for (DirEntry entry : entries) {
            String text = files.read(projectId, STEERING_DIR + "/" + entry.name());
            out.append("\n## ").append(entry.name()).append("\n").append(cap(text)).append("\n");
        }
    }

    private void appendSpecs(String projectId, StringBuilder out) throws IOException {
        List<SpecDoc> written = specs.all(projectId).stream().filter(d -> !d.content().isBlank()).toList();
        if (written.isEmpty()) return;
        out.append("\n# Project specs\n");
        for (SpecDoc doc : written) {
            SpecKind kind = doc.kind();
            out.append("\n## ").append(kind.id()).append(" (").append(kind.path()).append(", ")
                    .append(doc.approved() ? "approved" : "draft, not approved yet").append(")\n")
                    .append(cap(doc.content())).append("\n");
        }
    }

    private static String cap(String text) {
        return text.length() <= MAX_CHARS_PER_FILE ? text.strip() : text.substring(0, MAX_CHARS_PER_FILE) + "\n…(cut)";
    }

    private static String read(Resource resource) {
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8).strip() + "\n";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
