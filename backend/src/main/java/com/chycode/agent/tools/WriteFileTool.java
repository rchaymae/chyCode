package com.chycode.agent.tools;

import com.chycode.agent.AgentEvent;
import com.chycode.agent.AgentEvent.ProposedChange;
import com.chycode.agent.AgentRun;
import com.chycode.workspace.DiffService;
import com.chycode.workspace.DiffService.DiffStats;
import com.chycode.workspace.FileService;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * Proposes a file edit. It never writes to disk: the change goes to the UI as a diff,
 * and the user's Accept saves it through PUT /files.
 */
@Component
public class WriteFileTool {

    private final FileService files;
    private final DiffService diffs;

    public WriteFileTool(FileService files, DiffService diffs) {
        this.files = files;
        this.diffs = diffs;
    }

    @Tool(name = "write_file", description = """
            Propose new content for a file (creates it if missing). Always pass the COMPLETE new file content, \
            not a fragment. The user reviews the change as a diff before it is saved, so it is not applied yet.""")
    public String writeFile(@ToolParam(description = "File path relative to the project root") String path,
                            @ToolParam(description = "The complete new content of the file") String content,
                            ToolContext context) {
        AgentRun run = AgentRun.from(context);
        boolean exists = existsSafely(run.projectId(), path);
        return ToolStep.run(run, "write_file", (exists ? "Edit " : "Create ") + path, id -> {
            String before = files.exists(run.projectId(), path) ? files.read(run.projectId(), path) : "";
            String after = content == null ? "" : content;
            if (before.equals(after)) {
                return new ToolStep.Outcome("No change: the file already has this content.", "No changes");
            }
            DiffStats stats = diffs.stats(before, after);
            run.emit(new AgentEvent.Change(ProposedChange.pending(run.nextChangeId(), path, before, after)));
            return new ToolStep.Outcome(
                    "Proposed " + (exists ? "edit to " : "new file ") + path + " (" + stats + " lines). "
                            + "It is waiting for the user's review and is not applied yet.",
                    "Waiting for your review (" + stats + ")");
        });
    }

    private boolean existsSafely(String projectId, String path) {
        try {
            return files.exists(projectId, path);
        } catch (RuntimeException e) {
            return false; // the step itself reports the bad path
        }
    }
}
