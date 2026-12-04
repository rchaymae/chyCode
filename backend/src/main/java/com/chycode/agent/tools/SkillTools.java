package com.chycode.agent.tools;

import com.chycode.agent.AgentRun;
import com.chycode.skill.SkillService;
import com.chycode.skill.SkillService.SkillDetail;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** Lets the agent load a skill's instructions, and the extra files a skill comes with. */
@Component
public class SkillTools {

    private final SkillService skills;

    public SkillTools(SkillService skills) {
        this.skills = skills;
    }

    @Tool(name = "use_skill", description = "Load the full instructions of a skill listed under Skills in your instructions. "
            + "Call it before starting work that matches the skill's description.")
    public String useSkill(@ToolParam(description = "The skill's name, e.g. code-review") String name, ToolContext context) {
        AgentRun run = AgentRun.from(context);
        return ToolStep.run(run, "use_skill", "Use skill " + name, id -> {
            SkillDetail skill = skills.get(run.projectId(), name);
            return new ToolStep.Outcome(describe(skill), skill.description());
        });
    }

    @Tool(name = "read_skill_file", description = "Read one of the extra files that come with a skill, as listed by use_skill.")
    public String readSkillFile(@ToolParam(description = "The skill's name") String name,
                                @ToolParam(description = "The file's path inside the skill folder, e.g. checklist.md") String path,
                                ToolContext context) {
        AgentRun run = AgentRun.from(context);
        return ToolStep.run(run, "read_skill_file", "Read " + path + " from skill " + name, id -> {
            String content = skills.readFile(run.projectId(), name, path);
            return new ToolStep.Outcome(content, ToolStep.count(content.lines().count(), "line", "lines"));
        });
    }

    /** The text the model gets for a skill: its instructions, then the files it can read. */
    public static String describe(SkillDetail skill) {
        StringBuilder out = new StringBuilder("# Skill: ").append(skill.name()).append("\n\n").append(skill.instructions());
        if (!skill.files().isEmpty()) {
            out.append("\n\nFiles in this skill (read them with read_skill_file when the instructions call for them):\n");
            skill.files().forEach(f -> out.append("- ").append(f).append("\n"));
        }
        return out.toString();
    }
}
