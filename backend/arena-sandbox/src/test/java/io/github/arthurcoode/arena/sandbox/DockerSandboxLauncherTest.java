package io.github.arthurcoode.arena.sandbox;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** O comando do docker run tem TODAS as flags obrigatórias da seção 11.2 (sem precisar de Docker). */
class DockerSandboxLauncherTest {

    @TempDir
    Path program;

    private DockerSandboxLauncher launcher(SandboxRuntime runtime, List<String> warnings) {
        return new DockerSandboxLauncher(new DockerClient("docker"), runtime, "arena-sandbox-python:3.12",
                List.of("python", "-u", "main.py"), SandboxTestSupport.kitLimits(), program, "42", "worker-a",
                warnings::add);
    }

    @Test
    void comandoTemTodasAsFlagsDeIsolamento() {
        List<String> command = launcher(SandboxRuntime.GVISOR, new ArrayList<>()).command("arena-job-42-1");

        assertThat(command).startsWith("docker", "run", "--rm", "-i");
        assertThat(command).contains(
                "--runtime=runsc",
                "--network=none",
                "--read-only",
                "--ipc=none", "--log-driver=none", "--pull=never",
                "/tmp:rw,size=16m,noexec",
                "--memory=256m", "--memory-swap=256m",
                "--cpus=0.5",
                "--pids-limit=64",
                "--cap-drop=ALL",
                "--security-opt=no-new-privileges",
                "--user=10001:10001",
                "nofile=64:64",
                program.toAbsolutePath().normalize() + ":/app:ro",
                "arena.job=42",
                "arena.worker=worker-a",
                "PYTHONHASHSEED=0");
        assertThat(command).endsWith("arena-sandbox-python:3.12", "python", "-u", "main.py");
    }

    @Test
    void naoRepassaNadaDoAmbienteDoWorker() {
        List<String> command = launcher(SandboxRuntime.GVISOR, new ArrayList<>()).command("c");
        List<String> variables = new ArrayList<>();
        for (int i = 0; i < command.size() - 1; i++) {
            if (command.get(i).equals("-e")) {
                variables.add(command.get(i + 1).split("=")[0]);
            }
        }
        assertThat(variables).containsExactly("PYTHONDONTWRITEBYTECODE", "PYTHONHASHSEED", "PYTHONUNBUFFERED",
                "PYTHONUTF8");
        assertThat(command).noneMatch(arg -> arg.contains("docker.sock"));
        assertThat(command).doesNotContain("--privileged", "--env-file");
    }

    @Test
    void runtimeInsegroOmiteRuntimeEAvisaEmVermelhoACadaJob() {
        List<String> warnings = new ArrayList<>();
        List<String> command = launcher(SandboxRuntime.INSECURE_RUNC, warnings).command("c");

        assertThat(command).noneMatch(arg -> arg.startsWith("--runtime"));
        assertThat(warnings).singleElement().satisfies(warning -> assertThat(warning)
                .startsWith("\u001B[31m")
                .contains("job 42")
                .contains("SEM gVisor"));
    }

    @Test
    void cadaReinicioUsaUmNomeDeContainerNovo() {
        DockerSandboxLauncher launcher = launcher(SandboxRuntime.GVISOR, new ArrayList<>());
        assertThat(launcher.containerName(1)).isEqualTo("arena-job-42-1");
        assertThat(launcher.containerName(2)).isEqualTo("arena-job-42-2");
    }
}
