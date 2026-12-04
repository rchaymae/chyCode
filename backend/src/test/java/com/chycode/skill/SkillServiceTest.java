package com.chycode.skill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.chycode.common.NotFoundException;
import com.chycode.skill.SkillService.SkillDetail;
import com.chycode.skill.SkillService.SkillInfo;
import com.chycode.workspace.FileService;
import com.chycode.workspace.PathGuard;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SkillServiceTest {

    @TempDir
    Path workspace;

    Path skillsDir;
    SkillService skills;

    @BeforeEach
    void setUp() throws Exception {
        PathGuard guard = new PathGuard(workspace);
        skillsDir = guard.projectRoot("demo").resolve(".chycode/skills");
        Files.createDirectories(skillsDir);
        skills = new SkillService(new FileService(guard));
    }

    @Test
    void listsTheBuiltInSkills() {
        assertThat(skills.list("demo")).extracting(SkillInfo::name)
                .containsExactly("code-review", "create-skill", "write-tests");
        assertThat(skills.list("demo")).allSatisfy(s -> {
            assertThat(s.source()).isEqualTo("builtin");
            assertThat(s.description()).isNotBlank();
        });
    }

    @Test
    void builtInSkillsCarryTheirExtraFiles() throws Exception {
        SkillDetail review = skills.get("demo", "code-review");
        assertThat(review.instructions()).startsWith("# Code review").doesNotContain("description:");
        assertThat(review.files()).containsExactly("checklist.md");
        assertThat(skills.readFile("demo", "code-review", "checklist.md")).contains("Security");
        assertThatThrownBy(() -> skills.readFile("demo", "code-review", "../write-tests/SKILL.md"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void projectSkillsAreAddedAndOverrideBuiltIns() throws Exception {
        write("release-notes/SKILL.md", "---\nname: release-notes\ndescription: \"Write release notes\"\n---\n# Notes\nDo it.\n");
        write("release-notes/templates/notes.md", "## Added");
        write("code-review/SKILL.md", "---\ndescription: Our own review\n---\nUse our rules.");
        write("broken/SKILL.md", "---\nname: Not Valid!\n---\n");
        write("no-skill-file/readme.md", "ignored");

        assertThat(skills.list("demo")).extracting(SkillInfo::name)
                .containsExactly("code-review", "create-skill", "release-notes", "write-tests");
        assertThat(skills.list("demo")).contains(
                new SkillInfo("release-notes", "Write release notes", "project"),
                new SkillInfo("code-review", "Our own review", "project"));

        SkillDetail notes = skills.get("demo", "release-notes");
        assertThat(notes.instructions()).isEqualTo("# Notes\nDo it.");
        assertThat(notes.files()).containsExactly("templates/notes.md");
        assertThat(skills.readFile("demo", "release-notes", "templates/notes.md")).isEqualTo("## Added");
        assertThat(skills.get("demo", "code-review").instructions()).isEqualTo("Use our rules.");
    }

    @Test
    void catalogListsNamesAndDescriptionsOnly() {
        String catalog = skills.catalog("demo");
        assertThat(catalog).contains("# Skills", "use_skill", "- write-tests: Write or extend")
                .doesNotContain("Find how the project tests today");
    }

    @Test
    void slashInvokesASkill() {
        assertThat(skills.invoked("demo", "/write-tests for todo.ts").name()).isEqualTo("write-tests");
        assertThat(skills.invoked("demo", "/nope do it")).isNull();
        assertThat(skills.invoked("demo", "write-tests")).isNull();
        assertThatThrownBy(() -> skills.get("demo", "nope")).isInstanceOf(NotFoundException.class)
                .hasMessageContaining("code-review");
    }

    @Test
    void descriptionFallsBackToTheFirstLineOfText() {
        assertThat(SkillService.parse("# Title\n\nSummarise logs.\n", "logs"))
                .isEqualTo(new SkillService.Parsed("logs", "Summarise logs.", "# Title\n\nSummarise logs."));
    }

    private void write(String rel, String content) throws Exception {
        Path file = skillsDir.resolve(rel);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
