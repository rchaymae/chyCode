package com.chycode;

import static org.assertj.core.api.Assertions.assertThat;

import com.chycode.agent.AgentService;
import com.chycode.chat.ChatController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

/** The app wires up with Ollama as the only chat model, on an in-memory H2 database migrated by Flyway. */
@SpringBootTest
@ActiveProfiles("test")
class ChyCodeApplicationTests {

    @Autowired
    ApplicationContext context;

    @Test
    void contextLoadsWithOllamaChatModel() {
        assertThat(context.getBean(ChatController.class)).isNotNull();
        assertThat(context.getBean(AgentService.class)).isNotNull();
        assertThat(context.getBeansOfType(org.springframework.ai.chat.model.ChatModel.class))
                .containsOnlyKeys("ollamaChatModel");
    }
}
