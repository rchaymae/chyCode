package com.chycode.agent;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * One event in the chat stream. Serialized as {"type": "...", ...}, matching
 * {@code AgentEvent} in frontend/src/app/core/models.ts.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = AgentEvent.Token.class, name = "token"),
        @JsonSubTypes.Type(value = AgentEvent.ToolCall.class, name = "tool_call"),
        @JsonSubTypes.Type(value = AgentEvent.ToolResult.class, name = "tool_result"),
        @JsonSubTypes.Type(value = AgentEvent.Change.class, name = "change"),
        @JsonSubTypes.Type(value = AgentEvent.Error.class, name = "error"),
        @JsonSubTypes.Type(value = AgentEvent.Done.class, name = "done"),
})
public sealed interface AgentEvent {

    record Token(String text) implements AgentEvent {
    }

    record ToolCall(String id, String tool, String summary) implements AgentEvent {
    }

    record ToolResult(String id, boolean ok, String output) implements AgentEvent {
    }

    record Change(ProposedChange change) implements AgentEvent {
    }

    record Error(String message) implements AgentEvent {
    }

    record Done() implements AgentEvent {
    }

    /** A file edit the agent proposes. Nothing is written until the user accepts it in the UI. */
    record ProposedChange(String id, String path, String before, String after, String status) {
        public static ProposedChange pending(String id, String path, String before, String after) {
            return new ProposedChange(id, path, before, after, "pending");
        }
    }
}
