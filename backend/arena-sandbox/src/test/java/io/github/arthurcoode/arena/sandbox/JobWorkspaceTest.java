package io.github.arthurcoode.arena.sandbox;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class JobWorkspaceTest {

    @TempDir
    Path base;

    @Test
    void criaEApagaAPastaDoJob() throws Exception {
        Path directory;
        try (JobWorkspace workspace = JobWorkspace.create(base.resolve("arena"), "job-1")) {
            directory = workspace.directory();
            Files.createDirectories(directory.resolve("lib"));
            Files.writeString(directory.resolve("lib/x.py"), "x = 1");
            assertThat(directory).exists();
        }
        assertThat(directory).doesNotExist();
    }

    @Test
    void removeRestoDeUmJobAnteriorComOMesmoId() throws Exception {
        Path leftover = base.resolve("arena/job-1/velho.py");
        Files.createDirectories(leftover.getParent());
        Files.writeString(leftover, "x");
        try (JobWorkspace workspace = JobWorkspace.create(base.resolve("arena"), "job-1")) {
            assertThat(workspace.directory().resolve("velho.py")).doesNotExist();
        }
    }

    @Test
    void rejeitaJobIdQuePoderiaEscaparDaPasta() {
        assertThatThrownBy(() -> JobWorkspace.create(base, "../x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JobWorkspace.create(base, "")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void permissoesPosix() throws Exception {
        assumeTrue(JobWorkspace.posixSupported(), "sistema de arquivos sem POSIX (Windows)");
        try (JobWorkspace workspace = JobWorkspace.create(base.resolve("arena"), "job-1")) {
            Files.writeString(workspace.directory().resolve("main.py"), "print(1)");
            workspace.seal();
            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(base.resolve("arena"))))
                    .isEqualTo("rwx------");
            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(workspace.directory())))
                    .isEqualTo("rwxr-xr-x");
            assertThat(PosixFilePermissions.toString(
                    Files.getPosixFilePermissions(workspace.directory().resolve("main.py"))))
                    .isEqualTo("rw-r--r--");
        }
    }
}
