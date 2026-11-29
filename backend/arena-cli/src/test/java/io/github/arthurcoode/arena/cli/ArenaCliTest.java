package io.github.arthurcoode.arena.cli;

import io.github.arthurcoode.arena.core.ArenaException;
import io.github.arthurcoode.arena.core.harness.LocalProcessLauncher;
import io.github.arthurcoode.arena.sandbox.DockerClient;
import io.github.arthurcoode.arena.sandbox.SandboxRuntime;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ArenaCliTest {

    private static Path kit;

    @BeforeAll
    static void setUp() throws Exception {
        String configured = System.getProperty("arena.repoRoot");
        Path root = configured != null ? Path.of(configured) : Path.of("../..");
        kit = root.resolve("kits/api-tarefas").toAbsolutePath().normalize();
        assumeTrue(Files.isRegularFile(kit.resolve("kit.yaml")), "kit não encontrado em " + kit);
    }

    private record Run(int exitCode, String out, String err) {
    }

    private static Run run(String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int code = ArenaCli.commandLine()
                .setOut(new PrintWriter(out))
                .setErr(new PrintWriter(err))
                .execute(args);
        return new Run(code, out.toString(), err.toString());
    }

    private static void assumePython() throws InterruptedException {
        boolean available;
        try {
            Process process = new ProcessBuilder(LocalProcessLauncher.defaultPython(), "--version").start();
            available = process.waitFor(20, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (IOException e) {
            available = false;
        }
        assumeTrue(available, "Python não encontrado");
    }

    @Test
    void zipMaliciosoERecusadoAntesDeRodar(@TempDir Path temp) throws Exception {
        Path zip = temp.resolve("evil.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("main.py"));
            out.closeEntry();
            out.putNextEntry(new ZipEntry("../../evil.py"));
            out.write("x = 1".getBytes());
            out.closeEntry();
        }
        Run run = run("evaluate", "--kit", kit.toString(), "--round", "1", "--submission", zip.toString());
        assertThat(run.exitCode()).isEqualTo(ArenaCli.EXIT_REJECTED);
        assertThat(run.err()).startsWith("submissão rejeitada: INVALID_PATH");
    }

    @Test
    void evaluatePorPadraoRodaNoSandbox() {
        DockerClient docker = new DockerClient();
        assumeTrue(docker.available(), "Docker indisponível");
        try {
            SandboxRuntime.detect(docker, System.getenv());
        } catch (ArenaException e) {
            assumeTrue(false, e.getMessage());
        }
        assumeTrue(docker.imageExists("arena-sandbox-python:3.12"), "imagem do sandbox não construída");

        Run run = run("evaluate", "--kit", kit.toString(), "--round", "3",
                "--submission", kit.resolve("reference").toString());
        assertThat(run.exitCode()).isZero();
        assertThat(run.out())
                .contains("Aprovados: 26/26")
                .contains("runtime: docker arena-sandbox-python:3.12");
    }

    @Test
    void evaluateDaReferenceNaRodada3() throws Exception {
        assumePython();
        Run run = run("evaluate", "--kit", kit.toString(), "--round", "3",
                "--submission", kit.resolve("reference").toString(), "--trusted");
        assertThat(run.exitCode()).isZero();
        assertThat(run.out())
                .contains("Aprovados: 26/26")
                .contains("Pontos da rodada 3: 150.00 (peso 1.5)")
                .contains("hidden_tests_hash: b9a7094f0f9f329b3eb398da3d9fc33a253f719dbf8a84fb84ca2db0b611bb9d")
                .doesNotContain("esperado:"); // nunca revela o conteúdo dos ocultos
    }

    @Test
    void scoreDaReferenceE350() throws Exception {
        assumePython();
        String reference = kit.resolve("reference").toString();
        Run run = run("score", "--kit", kit.toString(), "--trusted",
                "--round1", reference, "--round2", reference, "--round3", reference);
        assertThat(run.exitCode()).isZero();
        assertThat(run.out()).contains("Pontuação final: 350.00 / 350.00");
    }

    @Test
    void scoreSemSubmissaoContaZero() throws Exception {
        assumePython();
        Run run = run("score", "--kit", kit.toString(), "--trusted", "--round1", kit.resolve("reference").toString());
        assertThat(run.out())
                .contains("Rodada 2: sem submissão válida → 0.00")
                .contains("Pontuação final: 100.00 / 350.00");
    }

    @Test
    void validateDoKitReal() throws Exception {
        assumePython();
        Run run = run("validate", "--kit", kit.toString());
        assertThat(run.exitCode()).isZero();
        assertThat(run.out()).contains("starter: 0.00 / 350.00").contains("Kit válido.");
    }

    @Test
    void kitInexistenteDaErroSemStackTrace() {
        Run run = run("validate", "--kit", "nao/existe");
        assertThat(run.exitCode()).isEqualTo(ArenaCli.EXIT_USAGE);
        assertThat(run.err()).startsWith("erro: kit.yaml não encontrado").doesNotContain("at io.github");
    }
}
