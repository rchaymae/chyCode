package com.chycode.project;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projects;

    public ProjectController(ProjectService projects) {
        this.projects = projects;
    }

    public record ProjectDto(String id, String name, Instant createdAt) {
        static ProjectDto of(Project p) {
            return new ProjectDto(p.getId(), p.getName(), p.getCreatedAt());
        }
    }

    public record CreateProject(@NotBlank String name, String id) {
    }

    public record RenameProject(@NotBlank String name) {
    }

    @GetMapping
    public List<ProjectDto> list() {
        return projects.list().stream().map(ProjectDto::of).toList();
    }

    @GetMapping("/{projectId}")
    public ProjectDto get(@PathVariable String projectId) {
        return ProjectDto.of(projects.get(projectId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectDto create(@Valid @RequestBody CreateProject body) {
        return ProjectDto.of(projects.create(body.name(), body.id()));
    }

    @PatchMapping("/{projectId}")
    public ProjectDto rename(@PathVariable String projectId, @Valid @RequestBody RenameProject body) {
        return ProjectDto.of(projects.rename(projectId, body.name()));
    }

    @DeleteMapping("/{projectId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String projectId) {
        projects.delete(projectId);
    }
}
