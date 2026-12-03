package com.chycode.agent.tools;

import com.chycode.agent.AgentRun;
import com.chycode.workspace.FileService;
import com.chycode.workspace.FileService.SearchHit;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class SearchTool {

    static final int MAX_HITS = 50;

    private final FileService files;

    public SearchTool(FileService files) {
        this.files = files;
    }

    @Tool(name = "search",
            description = "Case-insensitive text search across the project's files. Returns matches as path:line: text.")
    public String search(@ToolParam(description = "Text to look for") String query,
                         @ToolParam(description = "Folder to search in, relative to the project root. Defaults to the whole project.",
                                 required = false) String path,
                         ToolContext context) {
        AgentRun run = AgentRun.from(context);
        String where = path == null || path.isBlank() || path.equals(".") ? "" : " in " + path;
        return ToolStep.run(run, "search", "Search for \"" + query + "\"" + where, id -> {
            List<SearchHit> hits = files.search(run.projectId(), query, path, MAX_HITS);
            if (hits.isEmpty()) return new ToolStep.Outcome("No matches.", "No matches");
            String body = hits.stream().map(SearchHit::toString).collect(Collectors.joining("\n"));
            if (hits.size() >= MAX_HITS) body += "\n(stopped at " + MAX_HITS + " matches; narrow the search)";
            long fileCount = hits.stream().map(SearchHit::path).distinct().count();
            return new ToolStep.Outcome(body,
                    ToolStep.count(hits.size(), "match", "matches") + " in " + ToolStep.count(fileCount, "file", "files"));
        });
    }
}
