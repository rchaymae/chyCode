package com.chycode.agent.tools;

import com.chycode.agent.AgentRun;
import com.chycode.workspace.FileService;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class ReadFileTool {

    private final FileService files;

    public ReadFileTool(FileService files) {
        this.files = files;
    }

    @Tool(name = "read_file", description = "Read a text file from the project. Returns its full content.")
    public String readFile(@ToolParam(description = "File path relative to the project root, e.g. src/app/main.ts") String path,
                           ToolContext context) {
        AgentRun run = AgentRun.from(context);
        return ToolStep.run(run, "read_file", "Read " + path, id -> {
            String content = files.read(run.projectId(), path);
            return new ToolStep.Outcome(content, ToolStep.count(content.lines().count(), "line", "lines"));
        });
    }
}
