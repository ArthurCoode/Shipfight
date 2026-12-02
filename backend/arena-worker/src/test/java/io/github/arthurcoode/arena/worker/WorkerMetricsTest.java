package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.core.harness.CaseResult;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Seção 14.5: as métricas do worker com os NOMES que o Prometheus vê. Confere o texto exportado
 * ({@code scrape()}), que é exatamente o que {@code /actuator/prometheus} devolve.
 */
class WorkerMetricsTest {

    private final PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    private final JobQueue queue = new JobQueue(Database.JDBC, Database.TRANSACTIONS);
    private UUID match;

    @BeforeEach
    void setUp() {
        Database.clean();
        match = Database.match("a".repeat(64));
    }

    private EvaluationWorker worker(JobExecutor executor) {
        return new EvaluationWorker(queue, executor, Database.properties(1, Duration.ofMinutes(5), Duration.ofMinutes(5)),
                "worker-a", new WorkerMetrics(registry));
    }

    private static JobQueue.StoredResult result() {
        return new JobQueue.StoredResult(1, 2, new BigDecimal("50.00"), 5, "1.0.0", "a".repeat(64), "img", "0.1.0",
                "0".repeat(64), "", List.of(new CaseResult("a", 1, CaseStatus.PASSED, 1, null),
                new CaseResult("b", 1, CaseStatus.TIMEOUT, 2000, null)), false);
    }

    @Test
    void avaliacaoConcluidaGeraAsMetricasDaSecao14_5() {
        Database.job(match, 1, new byte[] {1});
        worker(input -> result()).processOne();

        String scrape = registry.scrape();
        assertThat(scrape)
                .contains("arena_queue_wait_seconds_bucket")
                .contains("arena_queue_wait_seconds_count 1")
                .contains("arena_evaluation_duration_seconds_bucket")
                .contains("arena_evaluation_duration_seconds_count 1")
                .contains("arena_evaluations_total{outcome=\"done\"} 1.0")
                .contains("arena_case_results_total{status=\"PASSED\"} 1.0")
                .contains("arena_case_results_total{status=\"TIMEOUT\"} 1.0");
    }

    @Test
    void falhasSeparamRetentativaDeFalhaDefinitiva() {
        Database.job(match, 1, new byte[] {1});
        EvaluationWorker failing = worker(input -> {
            throw new IllegalStateException("Docker fora do ar");
        });
        failing.processOne(); // tentativa 1: volta para a fila
        failing.processOne(); // tentativa 2
        failing.processOne(); // tentativa 3: esgotou

        String scrape = registry.scrape();
        assertThat(scrape)
                .contains("arena_evaluations_total{outcome=\"retried\"} 2.0")
                .contains("arena_evaluations_total{outcome=\"failed\"} 1.0")
                .contains("arena_evaluations_total{outcome=\"done\"} 0.0");
    }
}
