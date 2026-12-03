package com.chycode.agent.tools;

import com.chycode.agent.AgentEvent;
import com.chycode.agent.AgentRun;
import java.nio.file.NoSuchFileException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs one tool call as a visible step: emits tool_call, runs the body, emits tool_result.
 * Failures are reported to the UI and returned to the model as text, so the agent can recover.
 */
final class ToolStep {

    private static final Logger log = LoggerFactory.getLogger(ToolStep.class);

    record Outcome(String forModel, String forUser) {
    }

    @FunctionalInterface
    interface Body {
        Outcome run(String stepId) throws Exception;
    }

    private ToolStep() {
    }

    static String run(AgentRun run, String tool, String summary, Body body) {
        String id = run.nextStepId();
        run.emit(new AgentEvent.ToolCall(id, tool, summary));
        try {
            Outcome outcome = body.run(id);
            run.emit(new AgentEvent.ToolResult(id, true, outcome.forUser()));
            return outcome.forModel();
        } catch (Exception e) {
            String message = describe(e);
            log.debug("Tool {} failed: {}", tool, message);
            run.emit(new AgentEvent.ToolResult(id, false, message));
            return "Error: " + message;
        }
    }

    private static String describe(Exception e) {
        if (e instanceof NoSuchFileException) return "Not found: " + e.getMessage();
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    static String count(long n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }
}
