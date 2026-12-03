package com.chycode.agent;

import com.chycode.steering.SteeringService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** Builds the system prompt from prompts/system.md plus the project's steering files and specs. */
@Component
public class PromptBuilder {

    private final String systemTemplate;
    private final SteeringService steering;

    @Autowired
    public PromptBuilder(@Value("classpath:prompts/system.md") Resource systemPrompt, SteeringService steering) {
        try {
            this.systemTemplate = systemPrompt.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        this.steering = steering;
    }

    /** Only the template, without project context; for tests. */
    public PromptBuilder(Resource systemPrompt) {
        this(systemPrompt, null);
    }

    public String system(String projectId) {
        String base = systemTemplate.replace("{projectId}", projectId);
        return steering == null ? base : base + "\n" + steering.context(projectId);
    }
}
