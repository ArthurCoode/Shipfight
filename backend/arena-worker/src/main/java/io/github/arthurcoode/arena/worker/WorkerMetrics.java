package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.core.harness.CaseResult;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Métricas do worker (seção 14.5). Nomes no Micrometer → nomes no Prometheus:
 * <ul>
 *   <li>{@code arena_queue_wait} (timer) → {@code arena_queue_wait_seconds}: da criação do job até RUNNING;</li>
 *   <li>{@code arena_evaluation_duration} (timer) → {@code arena_evaluation_duration_seconds};</li>
 *   <li>{@code arena_evaluations{outcome}} → {@code arena_evaluations_total}: done, failed, retried;</li>
 *   <li>{@code arena_case_results{status}} → {@code arena_case_results_total}: PASSED, TIMEOUT...</li>
 * </ul>
 * Os timers publicam histograma (buckets), para o Prometheus calcular p95/p99 no servidor.
 */
public final class WorkerMetrics {

    public enum Outcome { DONE, FAILED, RETRIED }

    private final Timer queueWait;
    private final Timer evaluation;
    private final Map<Outcome, Counter> outcomes = new EnumMap<>(Outcome.class);
    private final Map<CaseStatus, Counter> caseResults = new EnumMap<>(CaseStatus.class);

    public WorkerMetrics(MeterRegistry registry) {
        queueWait = Timer.builder("arena_queue_wait")
                .description("Espera na fila: da criação do job até o worker reservá-lo")
                .publishPercentileHistogram()
                .register(registry);
        evaluation = Timer.builder("arena_evaluation_duration")
                .description("Duração de uma avaliação (extração, sandbox e testes)")
                .publishPercentileHistogram()
                .register(registry);
        // Registradas de antemão: a série existe (com 0) desde o início, e um "rate()" não fica vazio.
        for (Outcome outcome : Outcome.values()) {
            outcomes.put(outcome, Counter.builder("arena_evaluations").tag("outcome", outcome.name().toLowerCase())
                    .description("Avaliações por desfecho").register(registry));
        }
        for (CaseStatus status : CaseStatus.values()) {
            caseResults.put(status, Counter.builder("arena_case_results").tag("status", status.name())
                    .description("Resultados de casos de teste por status").register(registry));
        }
    }

    public void queueWait(double seconds) {
        queueWait.record(Duration.ofMillis(Math.max(0, Math.round(seconds * 1000))));
    }

    public void recordEvaluation(Duration duration) {
        evaluation.record(duration);
    }

    public void outcome(Outcome outcome) {
        outcomes.get(outcome).increment();
    }

    public void cases(List<CaseResult> cases) {
        cases.forEach(c -> caseResults.get(c.status()).increment());
    }
}
