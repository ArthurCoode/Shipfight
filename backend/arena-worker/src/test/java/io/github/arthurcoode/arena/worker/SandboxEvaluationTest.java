package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.core.ArenaException;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import io.github.arthurcoode.arena.core.submission.DirectoryPackager;
import io.github.arthurcoode.arena.sandbox.DockerClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * De ponta a ponta no worker: submissão no banco → job → sandbox Docker de verdade → resultado
 * gravado. Pulado sem Docker/gVisor localmente; obrigatório no CI (ARENA_REQUIRE_SANDBOX=true).
 */
@Timeout(value = 120, unit = TimeUnit.SECONDS)
class SandboxEvaluationTest {

    private static final String IMAGE = "arena-sandbox-python:3.12";

    @TempDir
    Path workspace;

    private Kit kit;
    private Path kitsDir;

    @BeforeEach
    void setUp() {
        Path root = Path.of(System.getProperty("arena.repoRoot", "../..")).toAbsolutePath().normalize();
        kitsDir = root.resolve("kits");
        kit = KitLoader.load(kitsDir.resolve("api-tarefas"));
        Database.clean();
    }

    private SandboxJobExecutor executor() {
        DockerClient docker = new DockerClient();
        String reason = null;
        if (!docker.available()) {
            reason = "Docker indisponível";
        } else if (!docker.imageExists(IMAGE)) {
            reason = "imagem " + IMAGE + " não construída (docker build -t " + IMAGE + " sandbox/python)";
        }
        if (reason == null) {
            try {
                return new SandboxJobExecutor(docker, System.getenv(), "worker-test", kitsDir, workspace);
            } catch (ArenaException e) {
                reason = e.getMessage();
            }
        }
        if ("true".equalsIgnoreCase(System.getenv("ARENA_REQUIRE_SANDBOX"))) {
            fail("ARENA_REQUIRE_SANDBOX=true, mas: " + reason);
        }
        assumeTrue(false, reason);
        return null;
    }

    @Test
    void submissaoDaReferenciaEAvaliadaNoSandboxEGravada() throws Exception {
        SandboxJobExecutor executor = executor();
        UUID match = Database.match(kit.hiddenTestsHash());
        long job = Database.job(match, 3, DirectoryPackager.zip(kit.referenceDir()));

        EvaluationWorker worker = new EvaluationWorker(new JobQueue(Database.JDBC, Database.TRANSACTIONS), executor,
                Database.properties(1, Duration.ofMinutes(5), Duration.ofMinutes(5)), "worker-test");
        assertThat(worker.processOne()).isTrue();

        assertThat(Database.status(job)).isEqualTo("DONE");
        Map<String, Object> result = Database.JDBC.queryForMap(
                "SELECT passed, total, score, kit_version, hidden_tests_hash, runtime_image, harness_version "
                        + "FROM evaluation_results");
        assertThat(result.get("passed")).isEqualTo(26);
        assertThat(result.get("total")).isEqualTo(26);
        assertThat(result.get("score").toString()).isEqualTo("150.00");
        assertThat(result.get("kit_version")).isEqualTo("1.0.0");
        assertThat(result.get("hidden_tests_hash").toString().strip()).isEqualTo(kit.hiddenTestsHash());
        assertThat(result.get("runtime_image").toString()).startsWith(IMAGE + "@sha256:");
        assertThat(Database.JDBC.queryForObject("SELECT count(*) FROM test_case_results", Integer.class)).isEqualTo(26);
        try (var leftovers = Files.list(workspace)) {
            assertThat(leftovers).as("a pasta do job é apagada no fim").isEmpty();
        }
    }

    @Test
    void kitComTestesDiferentesDosRegistradosFalhaSemAvaliar() {
        SandboxJobExecutor executor = executor();
        UUID match = Database.match("f".repeat(64)); // hash que não bate com o kit em disco
        long job = Database.job(match, 1, DirectoryPackager.zip(kit.referenceDir()));

        new EvaluationWorker(new JobQueue(Database.JDBC, Database.TRANSACTIONS), executor,
                Database.properties(1, Duration.ofMinutes(5), Duration.ofMinutes(5)), "worker-test").processOne();

        assertThat(Database.status(job)).isEqualTo("FAILED");
        assertThat(Database.JDBC.queryForObject("SELECT count(*) FROM evaluation_results", Integer.class)).isZero();
    }
}
