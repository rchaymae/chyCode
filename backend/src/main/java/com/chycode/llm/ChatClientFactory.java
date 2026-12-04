package com.chycode.llm;

import com.chycode.llm.LlmSettingsService.ResolvedSettings;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.bedrock.converse.BedrockChatOptions;
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;

/**
 * Hands the agent a {@link ChatClient} for the model chosen in the settings page. Until settings
 * are saved, it uses the model configured in application.yml. A client is rebuilt only when the
 * settings change.
 */
@Component
public class ChatClientFactory {

    private static final Logger log = LoggerFactory.getLogger(ChatClientFactory.class);
    private static final double TEMPERATURE = 0.2;
    private static final int MAX_TOKENS = 4096;

    private final ChatModel defaultModel;
    private final ChatMemory memory;
    private final LlmSettingsService settings;
    private final ToolCallingManager toolCallingManager;
    private final String awsProfile;

    private record Cached(ResolvedSettings key, ChatClient client) {
    }

    private volatile Cached cached;

    @Autowired
    public ChatClientFactory(ChatModel defaultModel, ChatMemory memory, LlmSettingsService settings,
                             ObjectProvider<ToolCallingManager> toolCallingManager,
                             @Value("${chycode.bedrock.aws-profile:}") String awsProfile) {
        this.defaultModel = defaultModel;
        this.memory = memory;
        this.settings = settings;
        this.toolCallingManager = toolCallingManager.getIfAvailable(() -> ToolCallingManager.builder().build());
        this.awsProfile = awsProfile == null ? "" : awsProfile.strip();
    }

    /** Always uses {@code model}; for tests. */
    public ChatClientFactory(ChatModel model, ChatMemory memory) {
        this.defaultModel = model;
        this.memory = memory;
        this.settings = null;
        this.toolCallingManager = ToolCallingManager.builder().build();
        this.awsProfile = "";
    }

    public ChatClient current() {
        Optional<ResolvedSettings> saved = settings == null ? Optional.empty() : settings.resolved();
        ResolvedSettings key = saved.orElse(null);
        Cached c = cached;
        if (c != null && Objects.equals(c.key(), key)) return c.client();
        synchronized (this) {
            c = cached;
            if (c != null && Objects.equals(c.key(), key)) return c.client();
            ChatModel model = key == null ? defaultModel : build(key);
            log.info("Agent model: {}", key == null ? "default from application.yml" : key);
            ChatClient client = ChatClient.builder(model)
                    .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory).build())
                    .build();
            cached = new Cached(key, client);
            return client;
        }
    }

    ChatModel build(ResolvedSettings s) {
        return switch (s.provider()) {
            case OLLAMA -> OllamaChatModel.builder()
                    .ollamaApi(OllamaApi.builder().baseUrl(s.baseUrl()).build())
                    .options(OllamaChatOptions.builder().model(s.model()).temperature(TEMPERATURE).build())
                    .toolCallingManager(toolCallingManager)
                    .build();
            case OPENAI -> OpenAiChatModel.builder()
                    .options(OpenAiChatOptions.builder()
                            .baseUrl(s.baseUrl())
                            .apiKey(s.apiKey())
                            .model(s.model())
                            .temperature(TEMPERATURE)
                            .build())
                    .toolCallingManager(toolCallingManager)
                    .build();
            case ANTHROPIC -> AnthropicChatModel.builder()
                    .options(AnthropicChatOptions.builder()
                            .baseUrl(s.baseUrl())
                            .apiKey(s.apiKey())
                            .model(s.model())
                            .maxTokens(MAX_TOKENS)
                            .temperature(TEMPERATURE)
                            .build())
                    .toolCallingManager(toolCallingManager)
                    .build();
            // No temperature: newer Claude models on Bedrock reject sampling parameters.
            case BEDROCK -> BedrockProxyChatModel.builder()
                    .region(Region.of(s.baseUrl()))
                    .credentialsProvider(awsCredentials())
                    .options(BedrockChatOptions.builder().model(s.model()).maxTokens(MAX_TOKENS).build())
                    .toolCallingManager(toolCallingManager)
                    .build();
        };
    }

    /**
     * AWS credentials are never stored by chyCode or kept in the repo. The default chain looks, in order, at
     * AWS_ACCESS_KEY_ID/AWS_SECRET_ACCESS_KEY, Java system properties, web identity, the ~/.aws profile
     * (including SSO), and container or EC2 instance roles. {@code chycode.bedrock.aws-profile} picks a profile.
     */
    AwsCredentialsProvider awsCredentials() {
        DefaultCredentialsProvider.Builder b = DefaultCredentialsProvider.builder();
        if (!awsProfile.isEmpty()) b.profileName(awsProfile);
        return b.build();
    }
}
