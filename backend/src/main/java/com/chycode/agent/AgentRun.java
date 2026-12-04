package com.chycode.agent;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.ai.chat.model.ToolContext;

/**
 * State for one chat request: which project the tools act on and where their events go.
 * Handed to tools through Spring AI's {@link ToolContext}.
 */
public final class AgentRun {

    static final String CONTEXT_KEY = "chycode.run";

    private final String projectId;
    private final Consumer<AgentEvent> events;
    private final String prefix = UUID.randomUUID().toString().substring(0, 8);
    private int steps;
    private int changes;

    public AgentRun(String projectId, Consumer<AgentEvent> events) {
        this.projectId = projectId;
        this.events = events;
    }

    public static AgentRun from(ToolContext context) {
        Object run = context == null ? null : context.getContext().get(CONTEXT_KEY);
        if (run instanceof AgentRun r) return r;
        throw new IllegalStateException("Tool called outside an agent run");
    }

    public Map<String, Object> toolContext() {
        return Map.of(CONTEXT_KEY, this);
    }

    public String projectId() {
        return projectId;
    }

    public void emit(AgentEvent event) {
        events.accept(event);
    }

    /** Ids are unique across runs, since the UI keeps steps and changes from earlier messages. */
    public synchronized String nextStepId() {
        return prefix + "-s" + (++steps);
    }

    public synchronized String nextChangeId() {
        return prefix + "-c" + (++changes);
    }
}
