package com.chycode.llm;

import java.net.URI;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saves and reads the agent's model settings. The API key never leaves the backend once saved. */
@Service
public class LlmSettingsService {

    private final LlmSettingsRepository repository;
    private final ApiKeyEncryptor encryptor;
    private final String defaultOllamaUrl;
    private final String defaultOllamaModel;

    public LlmSettingsService(LlmSettingsRepository repository, ApiKeyEncryptor encryptor,
                              @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String defaultOllamaUrl,
                              @Value("${spring.ai.ollama.chat.options.model:qwen2.5-coder:7b}") String defaultOllamaModel) {
        this.repository = repository;
        this.encryptor = encryptor;
        this.defaultOllamaUrl = defaultOllamaUrl;
        this.defaultOllamaModel = defaultOllamaModel;
    }

    /** What the settings page shows. {@code apiKey} is always empty; {@code hasApiKey} says if one is stored. */
    public record SettingsView(Provider provider, String baseUrl, String model, String apiKey, boolean hasApiKey,
                               boolean saved) {
    }

    /** Settings with the key decrypted, for building a client. */
    public record ResolvedSettings(Provider provider, String baseUrl, String model, String apiKey) {
        @Override
        public String toString() {
            return "ResolvedSettings[" + provider.id() + ", " + baseUrl + ", " + model + "]";
        }
    }

    @Transactional(readOnly = true)
    public SettingsView view() {
        return repository.current()
                .map(s -> new SettingsView(s.getProvider(), s.getBaseUrl(), s.getModel(), "",
                        s.getApiKeyEncrypted() != null, true))
                .orElseGet(() -> new SettingsView(Provider.OLLAMA, defaultOllamaUrl, defaultOllamaModel, "", false, false));
    }

    /** The saved settings, or empty when the agent should use the default model from application.yml. */
    @Transactional(readOnly = true)
    public Optional<ResolvedSettings> resolved() {
        return repository.current().map(s -> new ResolvedSettings(
                s.getProvider(), s.getBaseUrl(), s.getModel(), encryptor.decrypt(s.getApiKeyEncrypted())));
    }

    /**
     * Saves new settings. A blank API key keeps the stored one when the provider is unchanged,
     * since the UI does not get the key back after a reload.
     */
    @Transactional
    public SettingsView save(String providerName, String baseUrl, String model, String apiKey) {
        Provider provider = Provider.parse(providerName);
        if (model == null || model.isBlank()) throw new IllegalArgumentException("Choose a model");
        String url = normalizeBaseUrl(provider, baseUrl);

        Optional<LlmSettings> existing = repository.current();
        String encryptedKey;
        if (apiKey != null && !apiKey.isBlank()) {
            encryptedKey = encryptor.encrypt(apiKey.strip());
        } else if (existing.isPresent() && existing.get().getProvider() == provider) {
            encryptedKey = existing.get().getApiKeyEncrypted();
        } else {
            encryptedKey = null;
        }
        if (provider.needsKey() && encryptedKey == null) {
            throw new IllegalArgumentException(provider.id() + " needs an API key");
        }
        if (!provider.needsKey() && (apiKey == null || apiKey.isBlank())) {
            encryptedKey = null; // Ollama: do not keep a key from an earlier provider
        }
        if (provider == Provider.BEDROCK) {
            encryptedKey = null; // AWS credentials come from the default credential chain, never from the UI
        }

        String cleanModel = model.strip();
        String keyToStore = encryptedKey;
        existing.ifPresentOrElse(
                s -> s.update(provider, url, cleanModel, keyToStore),
                () -> repository.save(new LlmSettings(provider, url, cleanModel, keyToStore)));
        return view();
    }

    private static final java.util.regex.Pattern AWS_REGION = java.util.regex.Pattern.compile("[a-z]{2}(-[a-z]+)+-\\d+");

    static String normalizeBaseUrl(Provider provider, String baseUrl) {
        if (provider == Provider.BEDROCK) {
            // For Bedrock this field is the AWS region, such as us-east-1.
            String region = baseUrl == null || baseUrl.isBlank() ? provider.defaultBaseUrl() : baseUrl.strip().toLowerCase(java.util.Locale.ROOT);
            if (!AWS_REGION.matcher(region).matches()) {
                throw new IllegalArgumentException("For Bedrock, enter an AWS region such as us-east-1");
            }
            return region;
        }
        String url = baseUrl == null || baseUrl.isBlank() ? provider.defaultBaseUrl() : baseUrl.strip();
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Not a valid URL: " + url);
        }
        if (uri.getScheme() == null || !(uri.getScheme().equals("http") || uri.getScheme().equals("https"))
                || uri.getHost() == null) {
            throw new IllegalArgumentException("The base URL must start with http:// or https://");
        }
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        // The OpenAI client expects the API version in the URL; the UI default is https://api.openai.com.
        if (provider == Provider.OPENAI && (uri.getPath() == null || uri.getPath().isEmpty() || uri.getPath().equals("/"))) {
            url = url + "/v1";
        }
        return url;
    }
}
