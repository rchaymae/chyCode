package com.chycode.agent.tools;

import com.chycode.agent.AgentRun;
import com.chycode.workspace.FileService;
import com.chycode.workspace.FileService.DirEntry;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class ListDirectoryTool {

    private final FileService files;

    public ListDirectoryTool(FileService files) {
        this.files = files;
    }

    @Tool(name = "list_directory",
            description = "List the files and folders in a project folder. Folders end with '/'.")
    public String listDirectory(@ToolParam(description = "Folder path relative to the project root; use '.' for the root")
                                String path,
                                ToolContext context) {
        AgentRun run = AgentRun.from(context);
        String shown = path == null || path.isBlank() || path.equals(".") ? "project root" : path;
        return ToolStep.run(run, "list_directory", "List " + shown, id -> {
            List<DirEntry> entries = files.list(run.projectId(), path);
            String listing = entries.isEmpty() ? "(empty folder)" : entries.stream()
                    .map(e -> e.dir() ? e.name() + "/" : e.name() + " (" + e.size() + " bytes)")
                    .collect(Collectors.joining("\n"));
            return new ToolStep.Outcome(listing, ToolStep.count(entries.size(), "entry", "entries"));
        });
    }
}
