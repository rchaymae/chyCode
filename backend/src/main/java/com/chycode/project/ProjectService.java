package com.chycode.project;

import com.chycode.chat.ChatMessageRepository;
import com.chycode.common.ConflictException;
import com.chycode.common.NotFoundException;
import com.chycode.spec.SpecRepository;
import com.chycode.workspace.PathGuard;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final SpecRepository specs;
    private final ChatMessageRepository messages;
    private final PathGuard guard;

    public ProjectService(ProjectRepository projects, SpecRepository specs, ChatMessageRepository messages,
                          PathGuard guard) {
        this.projects = projects;
        this.specs = specs;
        this.messages = messages;
        this.guard = guard;
    }

    @Transactional(readOnly = true)
    public List<Project> list() {
        return projects.findAllByOrderByCreatedAtAsc();
    }

    @Transactional(readOnly = true)
    public Project get(String id) {
        return projects.findById(id).orElseThrow(() -> new NotFoundException("Project not found: " + id));
    }

    /** Creates the project and its folder. The id is derived from the name when not given. */
    @Transactional
    public Project create(String name, String requestedId) {
        String cleanName = name == null ? "" : name.strip();
        if (cleanName.isEmpty()) throw new IllegalArgumentException("A project needs a name");
        String id = requestedId == null || requestedId.isBlank() ? uniqueSlug(cleanName) : requestedId.strip();
        if (projects.existsById(id)) throw new ConflictException("A project with id \"" + id + "\" already exists");
        guard.projectRoot(id); // validates the id and creates the folder
        return projects.save(new Project(id, cleanName));
    }

    @Transactional
    public Project rename(String id, String name) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("A project needs a name");
        Project project = get(id);
        project.setName(name.strip());
        return project;
    }

    /** Removes the project and its chat and approvals. Its folder stays on disk, so no code is lost. */
    @Transactional
    public void delete(String id) {
        Project project = get(id);
        specs.deleteByProjectId(id);
        messages.deleteByConversationId(id);
        projects.delete(project);
    }

    private String uniqueSlug(String name) {
        String base = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (base.isEmpty()) base = "project";
        if (base.length() > 56) base = base.substring(0, 56).replaceAll("-+$", "");
        String id = base;
        for (int n = 2; projects.existsById(id); n++) id = base + "-" + n;
        return id;
    }
}
