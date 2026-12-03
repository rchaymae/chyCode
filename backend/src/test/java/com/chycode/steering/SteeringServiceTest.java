package com.chycode.steering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.chycode.spec.SpecKind;
import com.chycode.spec.SpecService;
import com.chycode.spec.SpecService.SpecDoc;
import com.chycode.workspace.FileService;
import com.chycode.workspace.PathGuard;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ByteArrayResource;

class SteeringServiceTest {

    @TempDir
    Path workspace;

    @Test
    void addsSteeringFilesAndSpecsToTheAgentContext() throws Exception {
        PathGuard guard = new PathGuard(workspace);
        Path steering = guard.projectRoot("demo").resolve(".chycode/steering");
        Files.createDirectories(steering);
        Files.writeString(steering.resolve("style.md"), "Use tabs.");
        Files.writeString(steering.resolve("notes.txt"), "ignored");

        SpecService specs = mock(SpecService.class);
        when(specs.all("demo")).thenReturn(List.of(
                new SpecDoc(SpecKind.REQUIREMENTS, "# Requirements\nTodos.", true),
                new SpecDoc(SpecKind.DESIGN, "", false),
                new SpecDoc(SpecKind.TASKS, "- [ ] step", false)));

        SteeringService service = new SteeringService(new FileService(guard), specs,
                resource("REQ GUIDE"), resource("DESIGN GUIDE"), resource("TASKS GUIDE"));
        String context = service.context("demo");

        assertThat(context)
                .contains("## style.md\nUse tabs.")
                .doesNotContain("ignored")
                .contains("## requirements (.chycode/specs/requirements.md, approved)")
                .contains("## tasks (.chycode/specs/tasks.md, draft, not approved yet)")
                .doesNotContain("## design (")
                .contains("REQ GUIDE", "DESIGN GUIDE", "TASKS GUIDE");
    }

    private static ByteArrayResource resource(String text) {
        return new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8));
    }
}
