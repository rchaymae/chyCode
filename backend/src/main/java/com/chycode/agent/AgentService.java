package com.chycode.agent;

import com.chycode.agent.tools.ListDirectoryTool;
import com.chycode.agent.tools.ReadFileTool;
import com.chycode.agent.tools.SearchTool;
import com.chycode.agent.tools.SkillTools;
import com.chycode.agent.tools.WriteFileTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.chycode.llm.ChatClientFactory;
import com.chycode.skill.SkillService;
import com.chycode.skill.SkillService.SkillDetail;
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

    private final ChatClientFactory chatClients;
    private final PromptBuilder prompts;
    private final Object[] tools;
    private final SkillService skills;

    public AgentService(ChatClientFactory chatClients, PromptBuilder prompts,
                        ReadFileTool readFile, ListDirectoryTool listDirectory, SearchTool search,
                        WriteFileTool writeFile, SkillTools skillTools, SkillService skills) {
        this.chatClients = chatClients;
        this.prompts = prompts;
        this.skills = skills;
        this.tools = new Object[] {readFile, listDirectory, search, writeFile, skillTools};
    }

    public Flux<AgentEvent> stream(String projectId, String message) {
        return Flux.create(sink -> {
            AgentRun run = new AgentRun(projectId, sink::next);
            String system = prompts.system(projectId) + invokedSkill(skills, run, message);
            Disposable model = chatClients.current().prompt()
                    .system(system)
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

    /**
     * "/name rest of the message" runs the skill called name: its instructions go into this turn's
     * system prompt, and the UI shows it as a step.
     */
    public static String invokedSkill(SkillService skills, AgentRun run, String message) {
        if (skills == null) return "";
        SkillDetail skill = skills.invoked(run.projectId(), message == null ? null : message.strip());
        if (skill == null) return "";
        String id = run.nextStepId();
        run.emit(new AgentEvent.ToolCall(id, "use_skill", "Use skill " + skill.name()));
        run.emit(new AgentEvent.ToolResult(id, true, skill.description()));
        return "\n# The user invoked the skill \"" + skill.name() + "\" for this message\n"
                + "Follow it for this request. The rest of the user's message, after /" + skill.name()
                + ", is what to apply it to.\n\n" + SkillTools.describe(skill) + "\n";
    }

    static String describe(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        String text = (root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage());
        String lower = text.toLowerCase();
        if (lower.contains("connection refused") || root instanceof java.net.ConnectException) {
            return "Could not reach the model server. Is Ollama (or your provider) running, and is the base URL in Settings right? (" + text + ")";
        }
        if (lower.contains("not found") && lower.contains("model")) {
            return "The model is not available. For Ollama, pull it first with `ollama pull <model>`. (" + text + ")";
        }
        return "The agent stopped: " + text;
    }
}
