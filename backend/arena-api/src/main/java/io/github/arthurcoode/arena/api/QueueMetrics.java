package io.github.arthurcoode.arena.api;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code arena_queue_pending} (seção 14.5): quantos jobs esperam na fila AGORA. Fica na API, e não
 * no worker, porque continua respondendo mesmo quando nenhum worker está no ar (exatamente quando
 * a fila cresce e alguém precisa ver isso).
 *
 * <p>Gauge: o valor é lido do banco a cada coleta do Prometheus (índice parcial idx_jobs_pending).
 */
@Component
public class QueueMetrics {

    public QueueMetrics(MeterRegistry registry, JdbcTemplate jdbc) {
        Gauge.builder("arena_queue_pending", jdbc,
                        db -> {
                            Integer pending = db.queryForObject(
                                    "SELECT count(*) FROM evaluation_jobs WHERE status = 'PENDING'", Integer.class);
                            return pending == null ? 0 : pending;
                        })
                .description("Jobs de avaliação esperando na fila")
                .register(registry);
    }
}
