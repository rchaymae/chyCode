package com.chycode.llm;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

public enum Provider {
    OLLAMA("http://localhost:11434", false),
    OPENAI("https://api.openai.com/v1", true),
    ANTHROPIC("https://api.anthropic.com", true),
    /**
     * Amazon Bedrock. The "base URL" setting holds the AWS region instead of a URL. No key is stored:
     * the backend signs requests with the AWS default credential chain (env vars, ~/.aws profile, SSO, IAM role).
     */
    BEDROCK("us-east-1", false);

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
        throw new IllegalArgumentException("Unknown provider: " + value + " (use ollama, openai, anthropic or bedrock)");
    }
}
