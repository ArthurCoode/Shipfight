package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.core.harness.CaseResult;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import io.github.arthurcoode.arena.core.harness.EvaluationResult;
import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.core.testcase.TestCase;
import io.github.arthurcoode.arena.daily.DailyBot;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
        return executor(null);
    }

    private SandboxJobExecutor executor(Path dailyDir) {
        DockerClient docker = new DockerClient();
        String reason = null;
        if (!docker.available()) {
            reason = "Docker indisponível";
        } else if (!docker.imageExists(IMAGE)) {
            reason = "imagem " + IMAGE + " não construída (docker build -t " + IMAGE + " sandbox/python)";
        }
        if (reason == null) {
            try {
                return new SandboxJobExecutor(docker, System.getenv(), "worker-test", kitsDir, dailyDir, workspace);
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

    /** Aprova tudo sem rodar nada: aqui o que se testa é a avaliação, e não a prova do bot. */
    private static EvaluationResult approve(List<TestCase> cases, String job) {
        return new EvaluationResult(cases.stream().map(c -> new CaseResult(c.name(), c.round(),
                job.endsWith("-ref") ? CaseStatus.PASSED : CaseStatus.FAILED, 1, null)).toList(), "");
    }

    @Test
    void desafioDiarioEAvaliadoEmCadaLinguagemSemReiniciarOWorker(@TempDir Path daily) throws Exception {
        SandboxJobExecutor executor = executor(daily); // sobe ANTES de o desafio existir
        new DailyBot(daily, "segredo-de-teste-123456", (kit, language, program, cases, job) -> approve(cases, job), 2, m -> { })
                .ensure(LocalDate.of(2026, 12, 2));
        Kit kit = KitLoader.load(daily.resolve("2026-12-02/d20261202-senior-1"));
        int total = kit.hiddenCasesUpTo(3).size();
        for (Language language : Language.values()) {
            byte[] reference = DirectoryPackager.zip(kit.referenceDir(language));
            JobQueue.StoredResult result = executor.execute(new JobQueue.JobInput(1, 1, UUID.randomUUID(), 3, reference, "0".repeat(64),
                    kit.id(), "1.0.0", kit.hiddenTestsHash(), language.id(), false));
            assertThat(result.passed()).as(language.label()).isEqualTo(total);
            assertThat(result.runtimeImage()).startsWith(language.image() + "@sha256:");
        }
        // O zip de uma linguagem não serve em outra.
        assertThatThrownBy(() -> executor.execute(new JobQueue.JobInput(1, 1, UUID.randomUUID(), 3,
                DirectoryPackager.zip(kit.referenceDir(Language.PYTHON)), "0".repeat(64), kit.id(), "1.0.0", kit.hiddenTestsHash(), "java", false)))
                .isInstanceOf(JobExecutor.PermanentFailure.class);
    }

    @Test
    void agendadorGeraHojeEAmanhaESobreviveAFalhas(@TempDir Path daily) {
        Clock clock = Clock.fixed(Instant.parse("2026-12-02T02:30:00Z"), ZoneId.of("America/Sao_Paulo")); // ainda dia 1 em São Paulo
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        AtomicBoolean broken = new AtomicBoolean(true);
        DailyScheduler scheduler = new DailyScheduler(new DailyBot(daily, "segredo-de-teste-123456", (kit, language, program, cases, job) -> {
            if (broken.get()) {
                throw new IllegalStateException("Docker fora do ar");
            }
            return approve(cases, job);
        }, 2, m -> { }), clock, meters);

        scheduler.tick();
        assertThat(daily.resolve("2026-12-01")).doesNotExist();
        assertThat(meters.counter("arena_daily_failures").count()).isEqualTo(2);
        broken.set(false);
        scheduler.tick();
        scheduler.tick();
        assertThat(daily.resolve("2026-12-01")).isDirectory();
        assertThat(daily.resolve("2026-12-02")).isDirectory();
        assertThat(meters.counter("arena_daily_published").count()).isEqualTo(2);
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
