package io.github.arthurcoode.arena.core.harness;

import io.github.arthurcoode.arena.core.TestSupport;
import io.github.arthurcoode.arena.core.json.Json;
import io.github.arthurcoode.arena.core.testcase.TestCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static io.github.arthurcoode.arena.core.harness.CaseStatus.CRASHED;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.FAILED;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.INVALID_OUTPUT;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.PASSED;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.RUNNER_ABORTED;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.TIMEOUT;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Comportamento do harness com programas que quebram o protocolo de propósito
 * (src/test/resources/programs). São programas nossos e inofensivos: os ataques de verdade
 * (fork bomb, memória, rede) são testados dentro do sandbox na Etapa 2.
 */
class HarnessTest {

    private final Harness harness = new Harness();

    @BeforeEach
    void requirePython() {
        TestSupport.assumePython();
    }

    /** n casos de um step cada, esperando só {"ok": true}. */
    private static List<TestCase> okCases(int count) {
        List<TestCase> cases = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            cases.add(new TestCase("caso_" + i, 1, List.of(new TestCase.Step(
                    Json.MAPPER.createObjectNode().put("op", "ping"),
                    Json.MAPPER.createObjectNode().put("ok", true))), "teste:" + i));
        }
        return cases;
    }

    private EvaluationResult run(String program, int cases, int caseTimeoutMs, int totalTimeoutMs) {
        return harness.run(okCases(cases), TestSupport.fastLauncher(TestSupport.program(program)),
                TestSupport.limits(caseTimeoutMs, totalTimeoutMs));
    }

    private static List<CaseStatus> statuses(EvaluationResult result) {
        return result.cases().stream().map(CaseResult::status).toList();
    }

    @Test
    void programaCorretoPassaEmTudo() {
        EvaluationResult result = run("echo-ok", 5, 2000, 20000);
        assertThat(statuses(result)).containsOnly(PASSED);
        assertThat(result.passed()).isEqualTo(5);
    }

    @Test
    void respostaDiferenteEFailedSemReiniciar() {
        List<TestCase> cases = List.of(new TestCase("espera_erro", 1, List.of(new TestCase.Step(
                Json.MAPPER.createObjectNode().put("op", "x"),
                Json.MAPPER.createObjectNode().put("ok", false))), "teste:1"));
        List<TestCase> all = new ArrayList<>(cases);
        all.addAll(okCases(2));
        EvaluationResult result = harness.run(all, TestSupport.fastLauncher(TestSupport.program("echo-ok")),
                TestSupport.limits(2000, 20000));
        assertThat(statuses(result)).containsExactly(FAILED, PASSED, PASSED);
        assertThat(result.cases().getFirst().detail())
                .contains("esperado: {\"ok\":false}")
                .contains("recebido: {\"id\":");
    }

    @Test
    @Timeout(30)
    void lacoInfinitoDaTimeoutEDepoisDe3ReiniciosAborta() {
        EvaluationResult result = run("loop", 6, 300, 20000);
        // 1 execução original + 3 reinícios = 4 TIMEOUTs; o resto não roda.
        assertThat(statuses(result)).containsExactly(TIMEOUT, TIMEOUT, TIMEOUT, TIMEOUT, RUNNER_ABORTED, RUNNER_ABORTED);
        assertThat(result.cases().get(4).detail()).contains("limite de 3 reinícios");
        // Cada TIMEOUT respeita o limite: timeout do caso + folga de boot (700 ms) + margem.
        assertThat(result.cases().subList(0, 4)).allSatisfy(c -> assertThat(c.durationMs()).isLessThan(2500));
    }

    @Test
    @Timeout(30)
    void tempoTotalCortaOQueSobrar() {
        EvaluationResult result = run("loop", 6, 1000, 1500);
        assertThat(statuses(result).getFirst()).isEqualTo(TIMEOUT);
        assertThat(statuses(result).getLast()).isEqualTo(RUNNER_ABORTED);
        assertThat(result.cases().getLast().detail()).contains("tempo total");
    }

    @Test
    void debugNoStdoutEInvalidOutput() {
        assertThat(statuses(run("stdout-garbage", 6, 2000, 20000)))
                .containsExactly(INVALID_OUTPUT, INVALID_OUTPUT, INVALID_OUTPUT, INVALID_OUTPUT,
                        RUNNER_ABORTED, RUNNER_ABORTED);
    }

    @Test
    void erroDeSintaxeECrashed() {
        EvaluationResult result = run("syntax-error", 2, 2000, 20000);
        assertThat(statuses(result)).containsExactly(CRASHED, CRASHED);
        assertThat(result.stderr()).contains("SyntaxError");
    }

    @Test
    @Timeout(60)
    void saidaGiganteSemQuebraDeLinhaEInvalidOutput() {
        EvaluationResult result = run("big-stdout", 2, 3000, 30000);
        assertThat(statuses(result)).containsExactly(INVALID_OUTPUT, INVALID_OUTPUT);
        assertThat(result.cases().getFirst().detail()).contains("linha maior que 65536 bytes");
    }

    @Test
    @Timeout(60)
    void stderrGiganteNaoTravaENaoPassaDe64KB() {
        EvaluationResult result = run("big-stderr", 3, 5000, 30000);
        assertThat(statuses(result)).containsOnly(PASSED);
        assertThat(result.stderr().length()).isLessThanOrEqualTo(PlayerProcess.STDERR_LIMIT_BYTES);
    }

    @Test
    void idTrocadoEInvalidOutput() {
        EvaluationResult result = run("wrong-id", 1, 2000, 20000);
        assertThat(statuses(result)).containsExactly(INVALID_OUTPUT);
        assertThat(result.cases().getFirst().detail()).contains("esperado 1");
    }

    @Test
    void lixoDepoisDoJsonEInvalidOutput() {
        assertThat(statuses(run("trailing-garbage", 1, 2000, 20000))).containsExactly(INVALID_OUTPUT);
    }

    @Test
    void mesmaEntradaGeraMesmaAssinatura() {
        List<List<String>> signatures = IntStream.range(0, 3)
                .mapToObj(i -> run("stdout-garbage", 6, 2000, 20000).signature())
                .toList();
        assertThat(signatures).allSatisfy(signature -> assertThat(signature).isEqualTo(signatures.getFirst()));
    }
}
