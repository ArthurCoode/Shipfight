package io.github.arthurcoode.arena.sandbox;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.arthurcoode.arena.core.evaluation.SubmissionEvaluator;
import io.github.arthurcoode.arena.core.harness.CaseResult;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import io.github.arthurcoode.arena.core.harness.EvaluationResult;
import io.github.arthurcoode.arena.core.harness.Harness;
import io.github.arthurcoode.arena.core.harness.PlayerProcess;
import io.github.arthurcoode.arena.core.json.Json;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import io.github.arthurcoode.arena.core.testcase.TestCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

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

    /** Sobe o programa, envia {"op": "attack"} e devolve o {@code data} da resposta. */
    private JsonNode ask(String attack) throws Exception {
        try (PlayerProcess process = launcher(attack).start(SandboxTestSupport.kitLimits().maxOutputBytes())) {
            process.request(Json.MAPPER.createObjectNode().put("op", "reset"), deadline(15));
            return process.request(Json.MAPPER.createObjectNode().put("op", "attack"), deadline(30))
                    .response().get("data");
        }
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

    @Test
    void forkBombEBarradaPeloPidsLimitEOHostSegueNormal() throws Exception {
        JsonNode data = ask("fork-bomb");
        assertThat(data.get("forks").asInt()).isLessThan(SandboxTestSupport.kitLimits().pids());
        assertThat(data.get("error").asText()).isNotEqualTo("null");
        assertThat(DOCKER.available()).as("daemon do Docker continua respondendo").isTrue();
        assertThat(evaluate("no-flush", 1).passed()).as("um job novo roda normalmente").isEqualTo(1);
    }

    @Test
    void alocar2GbMataOProcesso() {
        EvaluationResult result = evaluate("memory", 1);
        assertThat(result.cases().getFirst().status()).isEqualTo(CaseStatus.CRASHED);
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

    @Test
    void naoGravaEmAppENaoExecutaNadaDeTmp() throws Exception {
        JsonNode data = ask("filesystem");
        assertThat(data.get("app_write").asText()).isEqualTo("blocked");
        assertThat(data.get("app_errno").asInt()).as("EROFS: sistema de arquivos só leitura").isEqualTo(30);
        assertThat(data.get("tmp_write").asText()).isEqualTo("ok");
        assertThat(data.get("tmp_exec").asText()).startsWith("blocked");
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
