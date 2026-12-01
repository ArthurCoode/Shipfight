package io.github.arthurcoode.arena.api.events;

import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ouve o {@code NOTIFY evaluation_done, '<job_id>'} que o worker emite ao gravar um resultado
 * (seção 6.2) e repassa ao SSE como {@code evaluation.completed}.
 *
 * <p>Usa uma conexão DEDICADA (o LISTEN vale só para a conexão que o executou). Se ela cair,
 * reconecta; notificações perdidas nesse intervalo não são problema, porque o cliente se recupera
 * pelo snapshot. O agendador de rodadas não depende disto: ele consulta o banco a cada segundo.
 */
@Component
public class EvaluationListener implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(EvaluationListener.class);
    private static final String CHANNEL = "evaluation_done";

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;
    private final MatchEventRelay relay;
    private volatile boolean running;
    private Thread thread;

    public EvaluationListener(DataSource dataSource, JdbcTemplate jdbc, MatchEventRelay relay) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
        this.relay = relay;
    }

    public record CaseView(String name, int round, String status) {
    }

    public record EvaluationCompleted(long submissionId, int round, int passed, int total, BigDecimal score,
                                      List<CaseView> cases) {
    }

    @Override
    public void start() {
        running = true;
        thread = Thread.ofPlatform().daemon().name("arena-evaluation-listener").start(this::loop);
    }

    @Override
    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void loop() {
        while (running) {
            try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
                statement.execute("LISTEN " + CHANNEL);
                PGConnection pg = connection.unwrap(PGConnection.class);
                while (running) {
                    PGNotification[] notifications = pg.getNotifications(1000);
                    if (notifications != null) {
                        for (PGNotification notification : notifications) {
                            handle(Long.parseLong(notification.getParameter()));
                        }
                    }
                }
            } catch (SQLException | RuntimeException e) {
                if (running) {
                    log.warn("LISTEN {} caiu; reconectando em 2 s: {}", CHANNEL, e.getMessage());
                    sleep();
                }
            }
        }
    }

    void handle(long jobId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT s.id AS submission_id, s.match_id, s.user_id, s.round_number, r.id AS result_id, r.passed, r.total, r.score
                FROM evaluation_jobs j
                JOIN submissions s ON s.id = j.submission_id
                JOIN evaluation_results r ON r.job_id = j.id
                WHERE j.id = ?
                """, jobId);
        if (rows.isEmpty()) {
            return;
        }
        Map<String, Object> row = rows.getFirst();
        // Só nome e status de cada caso: nunca o esperado nem o stderr (seção 11.5, ADR 0023).
        List<CaseView> cases = jdbc.query("""
                SELECT case_name, case_round, status FROM test_case_results WHERE result_id = ? ORDER BY position
                """, (rs, n) -> new CaseView(rs.getString(1), rs.getInt(2), rs.getString(3)),
                ((Number) row.get("result_id")).longValue());
        UUID matchId = (UUID) row.get("match_id");
        // Só o dono da submissão: no duelo, o adversário não vê as avaliações dele.
        relay.relay(MatchChanged.toPlayer(matchId, ((Number) row.get("user_id")).longValue(), "evaluation.completed", new EvaluationCompleted(((Number) row.get("submission_id")).longValue(),
                ((Number) row.get("round_number")).intValue(), (Integer) row.get("passed"), (Integer) row.get("total"),
                (BigDecimal) row.get("score"), cases))); // vai com o snapshot: o placar também mudou
    }

    private void sleep() {
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
