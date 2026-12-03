package com.chycode.spec;

import com.chycode.workspace.FileService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Specs drive bigger changes: requirements, then design, then tasks. Their text is stored as
 * .chycode/specs/&lt;kind&gt;.md in the project, so the agent reads and proposes edits to them like
 * any other file.
 */
@Service
public class SpecService {

    private final FileService files;
    private final SpecRepository approvals;

    public SpecService(FileService files, SpecRepository approvals) {
        this.files = files;
        this.approvals = approvals;
    }

    public record SpecDoc(SpecKind kind, String content, boolean approved) {
    }

    /** All three specs in order; a spec nobody wrote yet is empty and not approved. */
    @Transactional(readOnly = true)
    public List<SpecDoc> all(String projectId) throws IOException {
        Map<SpecKind, Spec> byKind = approvals.findByProjectId(projectId).stream()
                .collect(Collectors.toMap(Spec::getKind, Function.identity()));
        List<SpecDoc> docs = new ArrayList<>();
        for (SpecKind kind : SpecKind.values()) {
            String content = content(projectId, kind);
            Spec approval = byKind.get(kind);
            docs.add(new SpecDoc(kind, content, approval != null && approval.getContentHash().equals(hash(content))));
        }
        return docs;
    }

    @Transactional(readOnly = true)
    public SpecDoc get(String projectId, SpecKind kind) throws IOException {
        String content = content(projectId, kind);
        boolean approved = approvals.findByProjectIdAndKind(projectId, kind)
                .map(a -> a.getContentHash().equals(hash(content)))
                .orElse(false);
        return new SpecDoc(kind, content, approved);
    }

    /** Saves the text. A changed spec is no longer approved. */
    @Transactional
    public void save(String projectId, SpecKind kind, String content) throws IOException {
        String text = content == null ? "" : content;
        if (text.equals(content(projectId, kind))) return; // unchanged, keeps its approval
        files.write(projectId, kind.path(), text);
        approvals.deleteByProjectIdAndKind(projectId, kind);
    }

    @Transactional
    public void approve(String projectId, SpecKind kind) throws IOException {
        String content = content(projectId, kind);
        if (content.isBlank()) throw new IllegalArgumentException("Write the " + kind.id() + " spec before approving it");
        String hash = hash(content);
        approvals.findByProjectIdAndKind(projectId, kind).ifPresentOrElse(
                a -> a.approve(hash),
                () -> approvals.save(new Spec(projectId, kind, hash)));
    }

    String content(String projectId, SpecKind kind) throws IOException {
        return files.exists(projectId, kind.path()) ? files.read(projectId, kind.path()) : "";
    }

    static String hash(String content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
