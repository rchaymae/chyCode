package com.chycode.team;

import com.chycode.agent.AgentEvent;
import com.chycode.agent.AgentRun;
import com.chycode.agent.tools.ListDirectoryTool;
import com.chycode.agent.tools.ReadFileTool;
import com.chycode.agent.tools.SearchTool;
import com.chycode.agent.tools.SkillTools;
import com.chycode.agent.tools.WriteFileTool;
import com.chycode.common.NotFoundException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The single agent's tools, offered to the Strands agent team over HTTP: the team gets the same
 * names, descriptions and JSON schemas, and every call produces the same UI events (steps, proposed changes)
 * as when the single agent makes it. Path checks and "propose, never write" stay in Java.
 */
@Component
public class ToolGateway {

    private final Map<String, ToolCallback> tools = new LinkedHashMap<>();
    private final JsonMapper json;

    public record ToolSpec(String name, String description, JsonNode inputSchema) {
    }

    /** What the model gets back, plus the events to show in the chat. */
    public record CallResult(String result, List<AgentEvent> events) {
    }

    public ToolGateway(ReadFileTool readFile, ListDirectoryTool listDirectory, SearchTool search,
                       WriteFileTool writeFile, SkillTools skills, JsonMapper json) {
        for (ToolCallback cb : ToolCallbacks.from(readFile, listDirectory, search, writeFile, skills)) {
            tools.put(cb.getToolDefinition().name(), cb);
        }
        this.json = json;
    }

    public List<ToolSpec> specs() {
        return tools.values().stream()
                .map(cb -> new ToolSpec(cb.getToolDefinition().name(), cb.getToolDefinition().description(),
                        json.readTree(cb.getToolDefinition().inputSchema())))
                .toList();
    }

    public CallResult call(String projectId, String name, String argumentsJson) {
        ToolCallback tool = tools.get(name);
        if (tool == null) throw new NotFoundException("No tool named " + name);
        List<AgentEvent> events = new ArrayList<>();
        AgentRun run = new AgentRun(projectId, events::add);
        String args = argumentsJson == null || argumentsJson.isBlank() ? "{}" : argumentsJson;
        String result = tool.call(args, new ToolContext(run.toolContext()));
        return new CallResult(unquote(result), events);
    }

    /** Spring AI returns a String result as a JSON string; the model should see the plain text. */
    private String unquote(String result) {
        if (result != null && result.startsWith("\"")) {
            try {
                return json.readTree(result).asString();
            } catch (RuntimeException e) {
                return result;
            }
        }
        return result;
    }
}
