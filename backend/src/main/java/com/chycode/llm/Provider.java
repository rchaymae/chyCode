package com.chycode.llm;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

public enum Provider {
    OLLAMA("http://localhost:11434", false),
    OPENAI("https://api.openai.com/v1", true),
    ANTHROPIC("https://api.anthropic.com", true);

    private final String defaultBaseUrl;
    private final boolean needsKey;

    Provider(String defaultBaseUrl, boolean needsKey) {
        this.defaultBaseUrl = defaultBaseUrl;
        this.needsKey = needsKey;
    }

    @JsonValue
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String defaultBaseUrl() {
        return defaultBaseUrl;
    }

    public boolean needsKey() {
        return needsKey;
    }

    public static Provider parse(String value) {
        for (Provider p : values()) {
            if (p.id().equalsIgnoreCase(value == null ? "" : value.strip())) return p;
        }
        throw new IllegalArgumentException("Unknown provider: " + value + " (use ollama, openai or anthropic)");
    }
}
