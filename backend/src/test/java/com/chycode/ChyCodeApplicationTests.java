package com.chycode;

import static org.assertj.core.api.Assertions.assertThat;

import com.chycode.agent.AgentService;
import com.chycode.chat.ChatController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

/** The app wires up with Ollama as the only chat model. The database is left out here. */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration,"
                + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration",
        "chycode.workspace.root=${java.io.tmpdir}/chycode-test-workspace"
})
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
