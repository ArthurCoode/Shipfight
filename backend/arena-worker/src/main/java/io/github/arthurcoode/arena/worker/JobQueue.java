package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.core.harness.CaseResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A fila de avaliação sobre PostgreSQL (ADR 0005). Tudo em SQL explícito: é aqui que mora a
 * concorrência, e ela precisa ser legível.
 *
 * <p><b>Fencing:</b> toda escrita de um worker sobre um job confere {@code locked_by} e
 * {@code attempts}. Se o job foi considerado travado e entregue a OUTRO worker (attempts mudou),
 * a escrita atrasada do primeiro não afeta nada. Assim um worker lento nunca sobrescreve o
 * resultado de quem assumiu o job.
 */
public class JobQueue {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public JobQueue(JdbcTemplate jdbc, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    /**
     * Um job reservado por este worker. {@code attempts} já inclui esta tentativa.
     *
     * @param waitSeconds tempo na fila, medido pelo relógio do BANCO ({@code now() - created_at}):
     *                    não sofre com diferença de relógio entre worker e banco
     */
    public record ClaimedJob(long id, long submissionId, int attempts, String workerId, double waitSeconds) {
    }

    /** O que o worker precisa para avaliar. */
    public record JobInput(long jobId, long submissionId, UUID matchId, int round, byte[] content, String sha256,
                           String kitId, String kitVersion, String hiddenTestsHash, String language, boolean practice) {
    }

    /** O que vai para evaluation_results / test_case_results. */
    public record StoredResult(int passed, int total, BigDecimal score, long durationMs, String kitVersion,
                               String hiddenTestsHash, String runtimeImage, String harnessVersion,
                               String submissionSha256, String stderr, List<CaseResult> cases,
                               boolean practice) {
    }

    /**
     * Reserva o próximo job (seção 13.1). {@code FOR UPDATE SKIP LOCKED}: se dois workers rodam
     * isto ao mesmo tempo, cada um pega um job diferente. As linhas travadas por um são PULADAS
     * pelo outro, em vez de esperar.
     */
    public Optional<ClaimedJob> claim(String workerId) {
        List<ClaimedJob> claimed = jdbc.query("""
                UPDATE evaluation_jobs
                SET status = 'RUNNING', locked_by = ?, locked_at = now(), attempts = attempts + 1
                WHERE id = (
                  SELECT id FROM evaluation_jobs
                  WHERE status = 'PENDING'
                  ORDER BY priority, created_at, id
                  FOR UPDATE SKIP LOCKED
                  LIMIT 1
                )
                RETURNING id, submission_id, attempts, EXTRACT(EPOCH FROM (now() - created_at)) AS wait_seconds
                """, (rs, n) -> new ClaimedJob(rs.getLong("id"), rs.getLong("submission_id"),
                rs.getInt("attempts"), workerId, rs.getDouble("wait_seconds")), workerId);
        return claimed.stream().findFirst();
    }

    public JobInput load(ClaimedJob job) {
        return jdbc.queryForObject("""
                SELECT s.id AS submission_id, s.match_id, s.round_number, s.content, s.sha256,
                       kv.kit_id, kv.version, kv.hidden_tests_hash, m.language, s.status = 'PRACTICE' AS practice
                FROM submissions s
                JOIN matches m ON m.id = s.match_id
                JOIN kit_versions kv ON kv.id = m.kit_version_id
                WHERE s.id = ?
                """, (rs, n) -> new JobInput(job.id(), rs.getLong("submission_id"),
                rs.getObject("match_id", UUID.class), rs.getInt("round_number"), rs.getBytes("content"),
                rs.getString("sha256").strip(), rs.getString("kit_id"), rs.getString("version"),
                rs.getString("hidden_tests_hash").strip(), rs.getString("language"), rs.getBoolean("practice")), job.submissionId());
    }

    /**
     * Grava o resultado e marca DONE numa transação; avisa a API com NOTIFY (seção 6.2).
     *
     * @return false se este worker não é mais o dono do job (fencing): nada foi gravado
     */
    public boolean complete(ClaimedJob job, StoredResult result) {
        Boolean done = transactions.execute(status -> {
            int updated = jdbc.update("""
                    UPDATE evaluation_jobs SET status = 'DONE', finished_at = now()
                    WHERE id = ? AND status = 'RUNNING' AND locked_by = ? AND attempts = ?
                    """, job.id(), job.workerId(), job.attempts());
            if (updated == 0) {
                return false;
            }
            long resultId = jdbc.queryForObject("""
                    INSERT INTO evaluation_results (job_id, passed, total, score, duration_ms, kit_version,
                      hidden_tests_hash, runtime_image, harness_version, submission_sha256, stderr_excerpt)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                    """, Long.class, job.id(), result.passed(), result.total(), result.score(),
                    (int) Math.min(Integer.MAX_VALUE, result.durationMs()), result.kitVersion(),
                    result.hiddenTestsHash(), result.runtimeImage(), result.harnessVersion(),
                    result.submissionSha256(), result.stderr());
            int position = 0;
            for (CaseResult testCase : result.cases()) {
                jdbc.update("""
                        INSERT INTO test_case_results (result_id, position, case_name, case_round, status, duration_ms, detail)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """, resultId, position++, testCase.name(), testCase.round(), testCase.status().name(),
                        (int) Math.min(Integer.MAX_VALUE, testCase.durationMs()),
                        // Diagnóstico só de caso PÚBLICO: o de um oculto revelaria o teste (ADR 0023).
                        result.practice() ? testCase.detail() : null);
            }
            jdbc.queryForObject("SELECT pg_notify('evaluation_done', ?)", Object.class, String.valueOf(job.id()));
            return true;
        });
        return Boolean.TRUE.equals(done);
    }

    /**
     * Falha de infraestrutura (Docker fora, por exemplo): devolve à fila, ou FAILED se esgotou as
     * tentativas. Com fencing, como o {@link #complete}.
     */
    public void release(ClaimedJob job, int maxAttempts) {
        jdbc.update("""
                UPDATE evaluation_jobs
                SET status = CASE WHEN attempts >= ? THEN 'FAILED' ELSE 'PENDING' END,
                    locked_by = NULL, locked_at = NULL,
                    finished_at = CASE WHEN attempts >= ? THEN now() END
                WHERE id = ? AND status = 'RUNNING' AND locked_by = ? AND attempts = ?
                """, maxAttempts, maxAttempts, job.id(), job.workerId(), job.attempts());
    }

    /** Falha permanente (kit com testes diferentes, zip inválido): FAILED sem nova tentativa. */
    public void fail(ClaimedJob job) {
        jdbc.update("""
                UPDATE evaluation_jobs SET status = 'FAILED', finished_at = now()
                WHERE id = ? AND status = 'RUNNING' AND locked_by = ? AND attempts = ?
                """, job.id(), job.workerId(), job.attempts());
    }

    public record Recovery(int requeued, int failed) {
    }

    /**
     * Jobs RUNNING sem conclusão há mais de {@code staleAfter}: o worker caiu (seção 13.1).
     * Voltam para PENDING, ou viram FAILED depois de {@code maxAttempts}.
     */
    public Recovery recoverStale(Duration staleAfter, int maxAttempts) {
        return transactions.execute(status -> {
            int failed = jdbc.update("""
                    UPDATE evaluation_jobs SET status = 'FAILED', finished_at = now()
                    WHERE status = 'RUNNING' AND locked_at < now() - make_interval(secs => ?) AND attempts >= ?
                    """, staleAfter.toMillis() / 1000.0, maxAttempts);
            int requeued = jdbc.update("""
                    UPDATE evaluation_jobs SET status = 'PENDING', locked_by = NULL, locked_at = NULL
                    WHERE status = 'RUNNING' AND locked_at < now() - make_interval(secs => ?) AND attempts < ?
                    """, staleAfter.toMillis() / 1000.0, maxAttempts);
            return new Recovery(requeued, failed);
        });
    }
}
