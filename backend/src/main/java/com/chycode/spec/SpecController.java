package com.chycode.spec;

import com.chycode.spec.SpecService.SpecDoc;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects/{projectId}/specs")
public class SpecController {

    private final SpecService specs;

    public SpecController(SpecService specs) {
        this.specs = specs;
    }

    public record SpecContent(String content) {
    }

    @GetMapping
    public List<SpecDoc> all(@PathVariable String projectId) throws IOException {
        return specs.all(projectId);
    }

    @GetMapping("/{kind}")
    public SpecDoc get(@PathVariable String projectId, @PathVariable String kind) throws IOException {
        return specs.get(projectId, SpecKind.parse(kind));
    }

    @PutMapping("/{kind}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@PathVariable String projectId, @PathVariable String kind, @RequestBody SpecContent body)
            throws IOException {
        specs.save(projectId, SpecKind.parse(kind), body.content());
    }

    @PostMapping("/{kind}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(@PathVariable String projectId, @PathVariable String kind) throws IOException {
        specs.approve(projectId, SpecKind.parse(kind));
    }
}
