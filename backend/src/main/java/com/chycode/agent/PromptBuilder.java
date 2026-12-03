package com.chycode.agent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** Builds the system prompt from prompts/system.md. */
@Component
public class PromptBuilder {

    private final String systemTemplate;

    public PromptBuilder(@Value("classpath:prompts/system.md") Resource systemPrompt) {
        try {
            this.systemTemplate = systemPrompt.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public String system(String projectId) {
        return systemTemplate.replace("{projectId}", projectId);
    }
}
