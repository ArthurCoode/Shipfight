package io.github.arthurcoode.arena.core.harness;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.arthurcoode.arena.core.json.Json;
import io.github.arthurcoode.arena.core.json.JsonMatcher;
import io.github.arthurcoode.arena.core.kit.KitLimits;
import io.github.arthurcoode.arena.core.testcase.TestCase;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Executa os casos de teste contra o programa do jogador (seção 8.3).
 *
 * <ul>
 *   <li>Um processo para a avaliação inteira (subir container com gVisor custa ~1 s).</li>
 *   <li>{@code reset} antes de cada caso, enviado pelo harness.</li>
 *   <li>{@code case_timeout_ms} vale para o caso inteiro: um único deadline.</li>
 *   <li>TIMEOUT, CRASHED ou INVALID_OUTPUT: o processo é destruído e outro sobe no próximo
 *       caso. Depois de 3 reinícios, os casos restantes viram RUNNER_ABORTED.</li>
 *   <li>{@code total_timeout_ms} corta o que sobrar.</li>
 * </ul>
 *
 * <p>Os tempos usam {@link System#nanoTime()}, que é monotônico: mudar o relógio do sistema no
 * meio da avaliação não afeta nenhum prazo.
 */
public final class Harness {

    /** Versão do contrato do harness, gravada em toda avaliação (seção 10.4). */
    public static final String VERSION = "0.1.0";
    public static final int MAX_RESTARTS = 3;

    private static final String RESET_NOT_OK = "o comando reset não respondeu {\"ok\": true}";
    private static final String TOTAL_TIMEOUT = "tempo total da avaliação esgotado";

    public EvaluationResult run(List<TestCase> cases, ProgramLauncher launcher, KitLimits limits) {
        long caseTimeout = TimeUnit.MILLISECONDS.toNanos(limits.caseTimeoutMs());
        long startupTimeout = caseTimeout + launcher.bootAllowance().toNanos();
        long totalDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(limits.totalTimeoutMs());

        int restartsLeft = MAX_RESTARTS;
        PlayerProcess process = null;
        String abortReason = null;
        List<CaseResult> results = new ArrayList<>();
        StringBuilder stderr = new StringBuilder();

        try {
            for (TestCase testCase : cases) {
                if (abortReason == null && expired(totalDeadline)) {
                    abortReason = TOTAL_TIMEOUT;
                }
                if (abortReason != null) {
                    results.add(new CaseResult(testCase.name(), testCase.round(), CaseStatus.RUNNER_ABORTED, 0,
                            abortReason));
                    continue;
                }

                long started = System.nanoTime();
                CaseStatus status;
                String detail;
                try {
                    if (process == null) {
                        process = launcher.start(limits.maxOutputBytes());
                        // Aquecimento: a subida do processo/container não consome o prazo do caso.
                        PlayerProcess.Exchange warmup = process.request(reset(),
                                earliest(System.nanoTime() + startupTimeout, totalDeadline));
                        if (!JsonMatcher.matches(okResponse(), warmup.response())) {
                            throw new ProtocolFailure(CaseStatus.FAILED, RESET_NOT_OK);
                        }
                        started = System.nanoTime();
                    }
                    Outcome outcome = runCase(process, testCase, earliest(started + caseTimeout, totalDeadline));
                    status = outcome.status();
                    detail = outcome.detail();
                } catch (ProtocolFailure failure) {
                    status = failure.status();
                    detail = failure.detail();
                }

                long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
                results.add(new CaseResult(testCase.name(), testCase.round(), status, durationMs, detail));

                if (status.requiresRestart()) {
                    stderr.append(process.stderrText());
                    process.kill();
                    process = null;
                    if (expired(totalDeadline)) {
                        abortReason = TOTAL_TIMEOUT;
                    } else if (restartsLeft == 0) {
                        abortReason = "limite de " + MAX_RESTARTS + " reinícios atingido";
                    } else {
                        restartsLeft--;
                    }
                }
            }
        } finally {
            if (process != null) {
                stderr.append(process.stderrText());
                process.close();
            }
        }

        String log = stderr.length() > PlayerProcess.STDERR_LIMIT_BYTES
                ? stderr.substring(0, PlayerProcess.STDERR_LIMIT_BYTES)
                : stderr.toString();
        return new EvaluationResult(results, log);
    }

    private record Outcome(CaseStatus status, String detail) {
    }

    private Outcome runCase(PlayerProcess process, TestCase testCase, long deadline) throws ProtocolFailure {
        PlayerProcess.Exchange reset = process.request(reset(), deadline);
        if (!JsonMatcher.matches(okResponse(), reset.response())) {
            return new Outcome(CaseStatus.FAILED, RESET_NOT_OK);
        }
        int index = 0;
        for (TestCase.Step step : testCase.steps()) {
            index++;
            PlayerProcess.Exchange exchange;
            try {
                exchange = process.request(step.send(), deadline);
            } catch (ProtocolFailure failure) {
                throw new ProtocolFailure(failure.status(), "step " + index + ": " + failure.detail());
            }
            if (!JsonMatcher.matches(step.expect(), exchange.response())) {
                return new Outcome(CaseStatus.FAILED, "step " + index + "\n"
                        + "    enviado:  " + Json.compact(exchange.sent()) + "\n"
                        + "    esperado: " + Json.compact(step.expect()) + "\n"
                        + "    recebido: " + Json.compact(exchange.response()));
            }
        }
        return new Outcome(CaseStatus.PASSED, null);
    }

    private static ObjectNode reset() {
        return Json.MAPPER.createObjectNode().put("op", "reset");
    }

    private static ObjectNode okResponse() {
        return Json.MAPPER.createObjectNode().put("ok", true);
    }

    /** Comparação segura com nanoTime (pode dar overflow; a diferença não). */
    private static boolean expired(long deadline) {
        return System.nanoTime() - deadline >= 0;
    }

    private static long earliest(long a, long b) {
        return a - b < 0 ? a : b;
    }
}
