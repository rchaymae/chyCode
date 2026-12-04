package com.chycode.skill;

import com.chycode.common.NotFoundException;
import com.chycode.workspace.FileService;
import com.chycode.workspace.FileService.DirEntry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Service;

/**
 * Skills are reusable instruction packages the agent loads when a task needs them.
 * A skill is a folder with a SKILL.md (front matter with name and description, then the instructions)
 * and, optionally, more files the instructions refer to.
 * <ul>
 *   <li>built-in skills ship with chyCode in classpath:skills/&lt;name&gt;/</li>
 *   <li>project skills live in the project, in .chycode/skills/&lt;name&gt;/, and win over a built-in of the same name</li>
 * </ul>
 * Only names and descriptions go into the system prompt; the agent reads the full instructions with use_skill.
 */
@Service
public class SkillService {

    public static final String PROJECT_DIR = ".chycode/skills";
    static final String SKILL_FILE = "SKILL.md";
    static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");
    static final int MAX_DEPTH = 3;

    private static final Logger log = LoggerFactory.getLogger(SkillService.class);

    private final FileService files;
    private final Map<String, Builtin> builtins;

    public record SkillInfo(String name, String description, String source) {
    }

    public record SkillDetail(String name, String description, String source, String instructions, List<String> files) {
    }

    record Builtin(SkillInfo info, String instructions, Map<String, String> files) {
    }

    record Parsed(String name, String description, String body) {
    }

    public SkillService(FileService files) {
        this.files = files;
        this.builtins = loadBuiltins("classpath*:skills/");
    }

    /** Every skill the agent can use in this project, sorted by name. */
    public List<SkillInfo> list(String projectId) {
        Map<String, SkillInfo> all = new TreeMap<>();
        builtins.forEach((name, b) -> all.put(name, b.info()));
        for (String dir : projectSkillDirs(projectId)) {
            try {
                Parsed p = parse(files.read(projectId, PROJECT_DIR + "/" + dir + "/" + SKILL_FILE), dir);
                all.put(p.name(), new SkillInfo(p.name(), p.description(), "project"));
            } catch (IOException | RuntimeException e) {
                log.warn("Skipping project skill {} in {}: {}", dir, projectId, e.getMessage());
            }
        }
        return List.copyOf(all.values());
    }

    public SkillDetail get(String projectId, String name) throws IOException {
        String dir = projectDirOf(projectId, name);
        if (dir != null) {
            String base = PROJECT_DIR + "/" + dir;
            Parsed p = parse(files.read(projectId, base + "/" + SKILL_FILE), dir);
            List<String> extra = new ArrayList<>();
            collect(projectId, base, "", 0, extra);
            return new SkillDetail(p.name(), p.description(), "project", p.body(), extra);
        }
        Builtin b = builtins.get(name);
        if (b == null) throw new NotFoundException("No skill named " + name + ". Available: " + names(projectId));
        return new SkillDetail(b.info().name(), b.info().description(), "builtin", b.instructions(),
                List.copyOf(b.files().keySet()));
    }

    /** One of a skill's extra files, by its path inside the skill folder. */
    public String readFile(String projectId, String name, String path) throws IOException {
        String rel = clean(path);
        String dir = projectDirOf(projectId, name);
        if (dir != null) return files.read(projectId, PROJECT_DIR + "/" + dir + "/" + rel);
        Builtin b = builtins.get(name);
        if (b == null) throw new NotFoundException("No skill named " + name);
        String content = b.files().get(rel);
        if (content == null) throw new NotFoundException("Skill " + name + " has no file " + rel + ". Files: " + b.files().keySet());
        return content;
    }

    /** The part of the system prompt that tells the agent which skills exist. */
    public String catalog(String projectId) {
        List<SkillInfo> skills = list(projectId);
        if (skills.isEmpty()) return "";
        StringBuilder out = new StringBuilder("\n# Skills\n")
                .append("Skills are instructions for specific kinds of work. When a request matches a skill's description, ")
                .append("call use_skill with its name before you start, then follow what it says. ")
                .append("If it mentions other files, read them with read_skill_file. ")
                .append("Users add their own skills in ").append(PROJECT_DIR).append("/<name>/SKILL.md.\n\n");
        for (SkillInfo s : skills) out.append("- ").append(s.name()).append(": ").append(s.description()).append("\n");
        return out.toString();
    }

    /** Instructions for a skill the user invoked with /name in the chat; null if there is no such skill. */
    public SkillDetail invoked(String projectId, String message) {
        if (message == null || !message.startsWith("/")) return null;
        String name = message.substring(1).split("\\s", 2)[0];
        if (!NAME.matcher(name).matches()) return null;
        try {
            return get(projectId, name);
        } catch (NotFoundException e) {
            return null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // --- project skills ---

    private List<String> projectSkillDirs(String projectId) {
        try {
            if (!files.isDirectory(projectId, PROJECT_DIR)) return List.of();
            return files.list(projectId, PROJECT_DIR).stream()
                    .filter(DirEntry::dir)
                    .map(DirEntry::name)
                    .filter(d -> files.exists(projectId, PROJECT_DIR + "/" + d + "/" + SKILL_FILE))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The folder of the project skill with this name (its front-matter name, else its folder name). */
    private String projectDirOf(String projectId, String name) {
        for (String dir : projectSkillDirs(projectId)) {
            try {
                if (parse(files.read(projectId, PROJECT_DIR + "/" + dir + "/" + SKILL_FILE), dir).name().equals(name)) return dir;
            } catch (IOException | RuntimeException e) {
                // a broken skill is skipped, like in list()
            }
        }
        return null;
    }

    private void collect(String projectId, String base, String rel, int depth, List<String> out) throws IOException {
        if (depth > MAX_DEPTH) return;
        for (DirEntry e : files.list(projectId, rel.isEmpty() ? base : base + "/" + rel)) {
            String path = rel.isEmpty() ? e.name() : rel + "/" + e.name();
            if (e.dir()) collect(projectId, base, path, depth + 1, out);
            else if (!path.equals(SKILL_FILE)) out.add(path);
        }
    }

    private String names(String projectId) {
        return String.join(", ", list(projectId).stream().map(SkillInfo::name).toList());
    }

    // --- built-in skills ---

    private static Map<String, Builtin> loadBuiltins(String location) {
        ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Map<String, Builtin> out = new LinkedHashMap<>();
        try {
            for (Resource skillFile : resolver.getResources(location + "*/" + SKILL_FILE)) {
                String url = skillFile.getURL().toString();
                String folderUrl = url.substring(0, url.length() - SKILL_FILE.length());
                String dir = folderUrl.substring(0, folderUrl.length() - 1);
                dir = dir.substring(dir.lastIndexOf('/') + 1);
                Parsed p = parse(skillFile.getContentAsString(StandardCharsets.UTF_8), dir);
                Map<String, String> extra = new TreeMap<>();
                for (Resource r : resolver.getResources(location + dir + "/**/*")) {
                    if (!r.isReadable()) continue;
                    String rel = r.getURL().toString().substring(folderUrl.length());
                    if (rel.isEmpty() || rel.endsWith("/") || rel.equals(SKILL_FILE)) continue;
                    extra.put(rel, r.getContentAsString(StandardCharsets.UTF_8));
                }
                out.put(p.name(), new Builtin(new SkillInfo(p.name(), p.description(), "builtin"), p.body(), extra));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load built-in skills", e);
        }
        return out;
    }

    // --- SKILL.md ---

    /** Reads the front matter (name, description) and the instructions after it. */
    static Parsed parse(String text, String folderName) {
        String name = null;
        String description = null;
        String body = text;
        String normalized = text.replace("\r\n", "\n");
        if (normalized.startsWith("---\n")) {
            int end = normalized.indexOf("\n---", 4);
            if (end > 0) {
                for (String line : normalized.substring(4, end).split("\n")) {
                    int colon = line.indexOf(':');
                    if (colon <= 0 || Character.isWhitespace(line.charAt(0))) continue;
                    String key = line.substring(0, colon).strip();
                    String value = unquote(line.substring(colon + 1).strip());
                    if (key.equals("name")) name = value;
                    else if (key.equals("description")) description = value;
                }
                int bodyStart = normalized.indexOf('\n', end + 4);
                body = bodyStart < 0 ? "" : normalized.substring(bodyStart + 1);
            }
        }
        if (name == null || name.isBlank()) name = folderName;
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Skill name must be lowercase letters, digits and dashes: " + name);
        }
        if (description == null || description.isBlank()) description = firstLine(body);
        return new Parsed(name, description, body.strip());
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"") || value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static String firstLine(String body) {
        return body.lines().map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).findFirst().orElse("");
    }

    private static String clean(String path) {
        if (path == null || path.isBlank()) throw new IllegalArgumentException("Give the file's path inside the skill folder");
        String p = path.replace('\\', '/').strip();
        while (p.startsWith("./")) p = p.substring(2);
        if (p.startsWith("/") || p.equals("..") || p.startsWith("../") || p.contains("/../") || p.endsWith("/..")) {
            throw new IllegalArgumentException("Path must stay inside the skill folder: " + path);
        }
        return p;
    }
}
