package com.chycode.agent;

import com.chycode.agent.tools.ListDirectoryTool;
import com.chycode.agent.tools.ReadFileTool;
import com.chycode.agent.tools.SearchTool;
import com.chycode.agent.tools.WriteFileTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

/**
 * Runs the agent for one user message and turns everything it does into a stream of
 * {@link AgentEvent}s: model tokens, tool steps, proposed changes, then done.
 */
@Service
public class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);

    private final ChatClient chatClient;
    private final PromptBuilder prompts;
    private final Object[] tools;

    public AgentService(ChatClient.Builder chatClientBuilder, ChatMemory chatMemory, PromptBuilder prompts,
                        ReadFileTool readFile, ListDirectoryTool listDirectory, SearchTool search,
                        WriteFileTool writeFile) {
        this.chatClient = chatClientBuilder
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
        this.prompts = prompts;
        this.tools = new Object[] {readFile, listDirectory, search, writeFile};
    }

    public Flux<AgentEvent> stream(String projectId, String message) {
        return Flux.create(sink -> {
            AgentRun run = new AgentRun(projectId, sink::next);
            Disposable model = chatClient.prompt()
                    .system(prompts.system(projectId))
                    .user(message)
                    .tools(tools)
                    .toolContext(run.toolContext())
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, projectId))
                    .stream()
                    .content()
                    .subscribe(
                            text -> {
                                if (text != null && !text.isEmpty()) sink.next(new AgentEvent.Token(text));
                            },
                            error -> {
                                log.warn("Agent run failed for project {}", projectId, error);
                                sink.next(new AgentEvent.Error(describe(error)));
                                sink.next(new AgentEvent.Done());
                                sink.complete();
                            },
                            () -> {
                                sink.next(new AgentEvent.Done());
                                sink.complete();
                            });
            sink.onDispose(model);
        });
    }

    static String describe(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        String text = (root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage());
        String lower = text.toLowerCase();
        if (lower.contains("connection refused") || root instanceof java.net.ConnectException) {
            return "Could not reach the model server. Is Ollama running? (" + text + ")";
        }
        if (lower.contains("not found") && lower.contains("model")) {
            return "The model is not available in Ollama. Pull it first with `ollama pull <model>`. (" + text + ")";
        }
        return "The agent stopped: " + text;
    }
}
