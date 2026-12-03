package com.chycode.config;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiConfig {

    /** Keeps the last messages of each project's conversation in memory. */
    @Bean
    ChatMemory chatMemory(AgentProperties props) {
        return MessageWindowChatMemory.builder().maxMessages(props.memoryMessages()).build();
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
