package io.github.arthurcoode.arena.sandbox;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.arthurcoode.arena.core.evaluation.SubmissionEvaluator;
import io.github.arthurcoode.arena.core.harness.CaseResult;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import io.github.arthurcoode.arena.core.harness.EvaluationResult;
import io.github.arthurcoode.arena.core.harness.Harness;
import io.github.arthurcoode.arena.core.harness.PlayerProcess;
import io.github.arthurcoode.arena.core.harness.ProtocolFailure;
import io.github.arthurcoode.arena.core.json.Json;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import io.github.arthurcoode.arena.core.testcase.TestCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testes de ataque da seção 11.4: cada submissão maliciosa termina com o ataque FALHANDO e o
 * host intacto. Rodam contra o Docker de verdade (com gVisor no CI).
 *
 * <p>Os ataques de zip (../../evil.py e zip bomb) são barrados antes do runner e estão em
 * {@code SubmissionExtractorTest}, no arena-core.
 */
@Timeout(value = 120, unit = TimeUnit.SECONDS)
class AttackTest {

    private static final DockerClient DOCKER = SandboxTestSupport.DOCKER;
    private final Harness harness = new Harness();
    private int jobs;

    @BeforeEach
    void requireSandbox() {
        SandboxTestSupport.requireSandbox();
    }

    @AfterEach
    void noContainerLeftBehind() {
        assertThat(DOCKER.containersWithLabel("arena.worker=test"))
                .as("containers órfãos após o teste")
                .isEmpty();
    }

    // ---------- utilitários ----------

    private DockerSandboxLauncher launcher(String attack) {
        return SandboxTestSupport.launcher(SandboxTestSupport.attack(attack), "attack-" + attack + "-" + (++jobs));
    }

    /**
     * Resultado de uma tentativa de ataque: ou o programa respondeu ({@code data}), ou o processo
     * quebrou ({@code failure}). Em ambos os casos o stderr fica disponível para diagnóstico.
     */
    private record Attempt(JsonNode data, CaseStatus failure, String stderr) {
        @Override
        public String toString() {
            String tail = stderr.length() > 2000 ? "…" + stderr.substring(stderr.length() - 2000) : stderr;
            return (data != null ? "respondeu " + data : "processo quebrou: " + failure)
                    + "\n--- stderr ---\n" + tail;
        }
    }

    private Attempt attempt(String attack) {
        return attempt(launcher(attack));
    }

    private Attempt attempt(DockerSandboxLauncher launcher) {
        PlayerProcess process = launcher.start(SandboxTestSupport.kitLimits().maxOutputBytes());
        JsonNode data = null;
        CaseStatus failure = null;
        try {
            process.request(Json.MAPPER.createObjectNode().put("op", "reset"), deadline(15));
            data = process.request(Json.MAPPER.createObjectNode().put("op", "attack"), deadline(30))
                    .response().get("data");
        } catch (ProtocolFailure e) {
            failure = e.status();
        } finally {
            process.close(); // espera o processo terminar: depois disso o stderr está completo
        }
        return new Attempt(data, failure, process.stderrText());
    }

    /** Sobe o programa, envia {"op": "attack"} e devolve o {@code data}; falha mostrando o stderr. */
    private JsonNode ask(String attack) {
        Attempt attempt = attempt(attack);
        assertThat(attempt.data()).as("o programa de ataque deveria responder: %s", attempt).isNotNull();
        return attempt.data();
    }

    /** Roda {@code count} casos que mandam {"op": "attack"} e esperam ok. */
    private EvaluationResult evaluate(String attack, int count) {
        List<TestCase> cases = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            cases.add(new TestCase("ataque_" + i, 1, List.of(new TestCase.Step(
                    Json.MAPPER.createObjectNode().put("op", "attack"),
                    Json.MAPPER.createObjectNode().put("ok", true))), "teste:" + i));
        }
        return harness.run(cases, launcher(attack), SandboxTestSupport.kitLimits());
    }

    private static long deadline(int seconds) {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
    }

    // ---------- ataques ----------

    @Test
    void lacoInfinitoDaTimeoutDentroDoLimite() {
        EvaluationResult result = evaluate("infinite-loop", 1);
        CaseResult attack = result.cases().getFirst();
        assertThat(attack.status()).isEqualTo(CaseStatus.TIMEOUT);
        // case_timeout_ms (2 s) + folga de boot do container (3 s), com margem.
        assertThat(attack.durationMs()).isLessThan(7000);
    }

    /**
     * Dois desfechos aceitáveis, e em ambos o jogador fica abaixo do {@code --pids-limit}:
     * <ul>
     *   <li>runc: {@code fork()} falha com EAGAIN e o programa relata quantos conseguiu;</li>
     *   <li>gVisor: as tarefas do jogador vivem dentro do kernel do gVisor, e o limite do host
     *       conta as threads do próprio sandbox. Estourar o limite pode encerrar o sandbox
     *       inteiro (CRASHED).</li>
     * </ul>
     * A contagem vem do stderr ("fork N"), então mesmo com o sandbox morto se sabe até onde o
     * ataque chegou. Forks ilimitados (com o container caindo por outro motivo) reprovam o teste.
     */
    @Test
    void forkBombEBarradaPeloPidsLimitEOHostSegueNormal() {
        int pidsLimit = SandboxTestSupport.kitLimits().pids();
        Attempt attempt = attempt("fork-bomb");
        System.out.println("[fork-bomb] " + attempt);

        int forks = attempt.data() != null
                ? attempt.data().get("forks").asInt()
                : (int) attempt.stderr().lines().filter(line -> line.startsWith("fork ")).count();
        assertThat(forks).as("forks que o jogador conseguiu: %s", attempt).isLessThan(pidsLimit);
        if (attempt.data() != null) {
            assertThat(attempt.data().get("error").isNull()).as("fork() precisa ter falhado").isFalse();
        } else {
            assertThat(attempt.failure()).as("desfecho: %s", attempt).isEqualTo(CaseStatus.CRASHED);
        }

        assertThat(DOCKER.available()).as("daemon do Docker continua respondendo").isTrue();
        assertThat(evaluate("no-flush", 1).passed()).as("um job novo roda normalmente").isEqualTo(1);
    }

    /**
     * O que importa é o limite, não o modo de morrer: conforme o runtime e a carga, o processo
     * cai na hora (CRASHED) ou demora a ser encerrado (TIMEOUT); a seção 11.4 aceita os dois. Só
     * conferir o status deixaria o teste vazio (um TIMEOUT aconteceria até sem limite), por isso
     * ele mede no stderr quanto o ataque conseguiu ocupar.
     */
    @Test
    void alocar2GbEBarradoPeloLimiteDeMemoria() {
        int limitMb = SandboxTestSupport.kitLimits().memoryMb();
        Attempt attempt = attempt("memory");

        assertThat(attempt.data()).as("2 GB não podem caber: %s", attempt).isNull();
        assertThat(attempt.failure()).isIn(CaseStatus.CRASHED, CaseStatus.TIMEOUT);
        int reachedMb = attempt.stderr().lines().filter(line -> line.startsWith("mb "))
                .mapToInt(line -> Integer.parseInt(line.substring(3).strip())).max().orElse(0);
        assertThat(reachedMb).as("MB ocupados: %s", attempt).isPositive().isLessThanOrEqualTo(limitMb);

        assertThat(DOCKER.available()).as("daemon do Docker continua respondendo").isTrue();
        assertThat(evaluate("no-flush", 1).passed()).as("um job novo roda normalmente").isEqualTo(1);
    }

    @Test
    void redeEstaBloqueada() throws Exception {
        JsonNode data = ask("network");
        assertThat(data.get("http").asText()).startsWith("blocked");
        assertThat(data.get("socket").asText()).startsWith("blocked");
    }

    @Test
    void naoVeUsuariosNemVariaveisDoHost() throws Exception {
        JsonNode data = ask("secrets");

        String hostUser = System.getProperty("user.name");
        if (!Set.of("root", "player").contains(hostUser)) {
            assertThat(data.get("passwd").asText()).doesNotContain(hostUser + ":");
        }
        assertThat(data.get("passwd").asText()).contains("player:x:10001:10001");

        Set<String> containerEnv = new java.util.HashSet<>();
        data.get("env").forEach(name -> containerEnv.add(name.asText()));
        Set<String> sharedByDesign = Set.of("PATH", "HOME", "HOSTNAME", "LANG", "TERM",
                "PYTHONUNBUFFERED", "PYTHONDONTWRITEBYTECODE", "PYTHONHASHSEED", "PYTHONUTF8");
        List<String> leaked = System.getenv().keySet().stream()
                .filter(containerEnv::contains)
                .filter(name -> !sharedByDesign.contains(name))
                .toList();
        assertThat(leaked).as("variáveis do worker que vazaram para o container").isEmpty();
    }

    /**
     * Dois bloqueios independentes protegem {@code /app}: as permissões dos arquivos do job
     * (o uid 10001 não é dono, então recebe EACCES) e o bind mount {@code :ro} (EROFS).
     *
     * <p>Aqui o programa é montado a partir de uma cópia com modo 0777: as permissões não
     * bloqueiam nada, e se a gravação falhar com EROFS, foi o {@code :ro} sozinho que barrou.
     * (No Linux o kernel confere as permissões antes da montagem; sem isso o teste veria EACCES
     * e não provaria o {@code :ro}.)
     */
    @Test
    void naoGravaEmAppENaoExecutaNadaDeTmp(@TempDir Path temp) throws Exception {
        Path program = temp.resolve("filesystem");
        Files.createDirectories(program);
        Files.copy(SandboxTestSupport.attack("filesystem").resolve("main.py"), program.resolve("main.py"));
        if (JobWorkspace.posixSupported()) {
            Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwxrwxrwx"));
            Files.setPosixFilePermissions(program.resolve("main.py"), PosixFilePermissions.fromString("rw-rw-rw-"));
        }

        Attempt attempt = attempt(SandboxTestSupport.launcher(program, "attack-filesystem-" + (++jobs)));
        JsonNode data = attempt.data();
        assertThat(data).as("%s", attempt).isNotNull();
        assertThat(data.get("app_write").asText()).isEqualTo("blocked");
        assertThat(data.get("app_errno").asInt()).as("EROFS: o bind mount :ro barrou a gravação").isEqualTo(30);
        assertThat(data.get("tmp_write").asText()).isEqualTo("ok");
        assertThat(data.get("tmp_exec").asText()).startsWith("blocked");
        assertThat(data.get("shm_write").asText()).as("/tmp é o único lugar gravável").isEqualTo("blocked");
    }

    @Test
    void stdoutGiganteEInvalidOutput() {
        EvaluationResult result = evaluate("big-stdout", 1);
        assertThat(result.cases().getFirst().status()).isEqualTo(CaseStatus.INVALID_OUTPUT);
    }

    @Test
    void testesOcultosNaoExistemNoContainer() throws Exception {
        JsonNode data = ask("hidden-tests");
        assertThat(data.get("found")).isEmpty();
        assertThat(data.get("app")).extracting(JsonNode::asText).containsExactly("main.py");
    }

    @Test
    void rodaSemRootESemCapabilities() throws Exception {
        JsonNode data = ask("privileges");
        assertThat(data.get("uid").asInt()).isEqualTo(10001);
        assertThat(data.get("gid").asInt()).isEqualTo(10001);
        JsonNode capEff = data.get("status").get("CapEff");
        if (capEff != null) {
            assertThat(capEff.asText()).matches("0+");
        }
        JsonNode noNewPrivs = data.get("status").get("NoNewPrivs");
        if (noNewPrivs != null) {
            assertThat(noNewPrivs.asText()).isEqualTo("1");
        }
    }

    // ---------- o sandbox não atrapalha código correto ----------

    @Test
    void printSemFlushFunciona() {
        assertThat(evaluate("no-flush", 3).passed()).isEqualTo(3);
    }

    @Test
    void referenceDoKitFaz26de26NoSandbox() {
        Kit kit = KitLoader.load(SandboxTestSupport.repoRoot().resolve("kits/api-tarefas"));
        DockerSandboxLauncher launcher = SandboxTestSupport.launcher(kit.referenceDir(), "reference-" + (++jobs));
        var evaluation = new SubmissionEvaluator().evaluate(kit, 3, launcher);
        assertThat(evaluation.score().passed()).isEqualTo(26);
        assertThat(evaluation.runtime()).startsWith("docker arena-sandbox-python:3.12");
    }
}
