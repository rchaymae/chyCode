package com.chycode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.chycode.workspace.PathGuard;
import com.chycode.workspace.PathGuard.PathOutsideWorkspaceException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PathGuardTest {

    @TempDir
    Path workspace;

    PathGuard guard;
    Path project;

    @BeforeEach
    void setUp() throws Exception {
        guard = new PathGuard(workspace);
        project = guard.projectRoot("demo");
    }

    @Test
    void createsProjectFolderUnderWorkspace() throws Exception {
        assertThat(project).isDirectory();
        assertThat(project).isEqualTo(workspace.toRealPath().resolve("demo"));
    }

    @Test
    void resolvesRelativePaths() {
        assertThat(guard.resolve("demo", "src/app.ts")).isEqualTo(project.resolve("src/app.ts"));
        assertThat(guard.resolve("demo", "./src/../README.md")).isEqualTo(project.resolve("README.md"));
        assertThat(guard.resolve("demo", ".")).isEqualTo(project);
        assertThat(guard.resolve("demo", "")).isEqualTo(project);
        assertThat(guard.resolve("demo", null)).isEqualTo(project);
    }

    @Test
    void rejectsTraversalOutOfTheProject() {
        assertThatThrownBy(() -> guard.resolve("demo", "../other/secret.txt"))
                .isInstanceOf(PathOutsideWorkspaceException.class);
        assertThatThrownBy(() -> guard.resolve("demo", "src/../../../etc/passwd"))
                .isInstanceOf(PathOutsideWorkspaceException.class);
        assertThatThrownBy(() -> guard.resolve("demo", "..\\..\\etc\\passwd"))
                .isInstanceOf(PathOutsideWorkspaceException.class);
    }

    @Test
    void rejectsAbsolutePaths() {
        assertThatThrownBy(() -> guard.resolve("demo", "/etc/passwd"))
                .isInstanceOf(PathOutsideWorkspaceException.class);
        assertThatThrownBy(() -> guard.resolve("demo", "C:/Windows/win.ini"))
                .isInstanceOf(PathOutsideWorkspaceException.class);
    }

    @Test
    void rejectsSymlinksThatLeaveTheProject() throws Exception {
        Path outside = Files.createDirectories(workspace.resolve("outside"));
        Files.writeString(outside.resolve("secret.txt"), "secret");
        Files.createSymbolicLink(project.resolve("link"), outside);

        assertThatThrownBy(() -> guard.resolve("demo", "link/secret.txt"))
                .isInstanceOf(PathOutsideWorkspaceException.class);
        assertThatThrownBy(() -> guard.resolve("demo", "link/new-file.txt"))
                .isInstanceOf(PathOutsideWorkspaceException.class);
    }

    @Test
    void rejectsBadProjectIds() {
        for (String id : new String[] {"..", "../x", "a/b", "", ".hidden"}) {
            assertThatThrownBy(() -> guard.projectRoot(id)).isInstanceOf(PathOutsideWorkspaceException.class);
        }
    }
}
