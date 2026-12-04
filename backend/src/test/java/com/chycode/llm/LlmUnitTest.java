package com.chycode.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.chycode.llm.LlmSettingsService.ResolvedSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.ObjectProvider;

class LlmUnitTest {

    @TempDir
    Path dir;

    @Test
    void encryptsWithAGeneratedKeyFileAndDecryptsAfterRestart() throws Exception {
        Path keyFile = dir.resolve("secret.key");
        ApiKeyEncryptor first = new ApiKeyEncryptor("", keyFile);
        String stored = first.encrypt("sk-123");

        assertThat(Files.exists(keyFile)).isTrue();
        assertThat(stored).isNotEqualTo(first.encrypt("sk-123")); // random IV
        assertThat(new ApiKeyEncryptor("", keyFile).decrypt(stored)).isEqualTo("sk-123");
        assertThat(first.encrypt("")).isNull();

        ApiKeyEncryptor other = new ApiKeyEncryptor("", dir.resolve("other.key"));
        assertThatThrownBy(() -> other.decrypt(stored)).hasMessageContaining("Save the settings again");
    }

    @Test
    void normalizesBaseUrls() {
        assertThat(LlmSettingsService.normalizeBaseUrl(Provider.OPENAI, "https://api.openai.com/")).isEqualTo("https://api.openai.com/v1");
        assertThat(LlmSettingsService.normalizeBaseUrl(Provider.OPENAI, "http://localhost:1234/v1")).isEqualTo("http://localhost:1234/v1");
        assertThat(LlmSettingsService.normalizeBaseUrl(Provider.ANTHROPIC, "")).isEqualTo("https://api.anthropic.com");
        assertThat(LlmSettingsService.normalizeBaseUrl(Provider.OLLAMA, null)).isEqualTo("http://localhost:11434");
        assertThatThrownBy(() -> LlmSettingsService.normalizeBaseUrl(Provider.OLLAMA, "file:///etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(LlmSettingsService.normalizeBaseUrl(Provider.BEDROCK, " EU-West-3 ")).isEqualTo("eu-west-3");
        assertThat(LlmSettingsService.normalizeBaseUrl(Provider.BEDROCK, "")).isEqualTo("us-east-1");
        assertThat(LlmSettingsService.normalizeBaseUrl(Provider.BEDROCK, "us-gov-west-1")).isEqualTo("us-gov-west-1");
        assertThatThrownBy(() -> LlmSettingsService.normalizeBaseUrl(Provider.BEDROCK, "https://bedrock.example.com"))
                .hasMessageContaining("AWS region");
    }

    @Test
    void buildsAModelForEachProviderAndRebuildsOnlyWhenSettingsChange() {
        ChatModel fallback = mock(ChatModel.class);
        LlmSettingsService settings = mock(LlmSettingsService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<org.springframework.ai.model.tool.ToolCallingManager> tools = mock(ObjectProvider.class);
        when(tools.getIfAvailable(org.mockito.ArgumentMatchers.any())).thenAnswer(i ->
                org.springframework.ai.model.tool.ToolCallingManager.builder().build());
        ChatClientFactory factory = new ChatClientFactory(fallback, MessageWindowChatMemory.builder().build(), settings, tools, "");

        when(settings.resolved()).thenReturn(Optional.empty());
        ChatClient a = factory.current();
        assertThat(factory.current()).isSameAs(a);

        ResolvedSettings openai = new ResolvedSettings(Provider.OPENAI, "https://api.openai.com/v1", "gpt-4o", "sk-x");
        when(settings.resolved()).thenReturn(Optional.of(openai));
        ChatClient b = factory.current();
        assertThat(b).isNotSameAs(a);
        assertThat(factory.current()).isSameAs(b);

        assertThat(factory.build(openai)).isInstanceOf(OpenAiChatModel.class);
        assertThat(factory.build(new ResolvedSettings(Provider.ANTHROPIC, "https://api.anthropic.com", "claude-sonnet-4-5", "k")))
                .isInstanceOf(AnthropicChatModel.class);
        assertThat(factory.build(new ResolvedSettings(Provider.OLLAMA, "http://localhost:11434", "llama3.1", null)))
                .isInstanceOf(OllamaChatModel.class);
        // Builds without AWS credentials: they are looked up only when a request is sent.
        assertThat(factory.build(new ResolvedSettings(Provider.BEDROCK, "us-east-1", "global.anthropic.claude-opus-5-5", null)))
                .isInstanceOf(BedrockProxyChatModel.class);
        assertThat(openai.toString()).doesNotContain("sk-x");
    }
}
