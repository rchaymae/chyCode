package com.chycode.config;

import com.chycode.chat.ChatService;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiConfig {

    /** Keeps the last messages of each project's conversation, stored in the database. */
    @Bean
    ChatMemory chatMemory(AgentProperties props, ChatService store) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(store)
                .maxMessages(props.memoryMessages())
                .build();
    }

    /**
     * @param memoryMessages how many past messages per project the agent sees
     */
    @ConfigurationProperties("chycode.agent")
    public record AgentProperties(Integer memoryMessages) {
        public AgentProperties {
            if (memoryMessages == null) memoryMessages = 20;
        }
    }
}
