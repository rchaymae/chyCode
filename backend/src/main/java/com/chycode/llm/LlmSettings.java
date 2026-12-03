package com.chycode.llm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** The model the agent talks to. There is a single row (id 1). */
@Entity
@Table(name = "llm_settings")
public class LlmSettings {

    static final int SINGLETON_ID = 1;

    @Id
    private Integer id = SINGLETON_ID;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provider provider;

    @Column(name = "base_url", nullable = false)
    private String baseUrl;

    @Column(nullable = false)
    private String model;

    @Column(name = "api_key_encrypted")
    private String apiKeyEncrypted;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LlmSettings() {
    }

    public LlmSettings(Provider provider, String baseUrl, String model, String apiKeyEncrypted) {
        update(provider, baseUrl, model, apiKeyEncrypted);
    }

    public void update(Provider provider, String baseUrl, String model, String apiKeyEncrypted) {
        this.provider = provider;
        this.baseUrl = baseUrl;
        this.model = model;
        this.apiKeyEncrypted = apiKeyEncrypted;
        this.updatedAt = Instant.now();
    }

    public Provider getProvider() {
        return provider;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getModel() {
        return model;
    }

    public String getApiKeyEncrypted() {
        return apiKeyEncrypted;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
