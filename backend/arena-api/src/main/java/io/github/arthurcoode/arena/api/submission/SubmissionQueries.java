package io.github.arthurcoode.arena.api.submission;

import io.github.arthurcoode.arena.api.feedback.FeedbackService;
import io.github.arthurcoode.arena.core.feedback.CaseOutcome;
import io.github.arthurcoode.arena.core.feedback.FeedbackMessage;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Leitura das submissões com resultados, em SQL direto: é uma consulta de exibição que junta
 * quatro tabelas, mais clara assim do que em entidades JPA.
 *
 * <p>NUNCA seleciona {@code stderr_excerpt} nem o conteúdo do zip (ADR 0023).
 */
@Repository
public class SubmissionQueries {

    private final JdbcTemplate jdbc;

    public SubmissionQueries(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record CaseView(String name, int round, String status) {
    }

    /** Estado da avaliação como o jogador vê: QUEUED → RUNNING → DONE (ou FAILED/CANCELLED). */
    public record EvaluationView(String status, Integer passed, Integer total, BigDecimal score, List<CaseView> cases,
                                 List<FeedbackMessage> feedback) {
    }

    /** @param commit o commit avaliado, quando o envio veio de um repositório; null no .zip */
    public record SubmissionView(long id, String status, String rejectReason, Instant receivedAt,
                                 EvaluationView evaluation, String commit) {
    }

    public List<SubmissionView> forRound(UUID matchId, long userId, int round, FeedbackService.Explainer explainer) {
        Map<Long, Long> resultBySubmission = new LinkedHashMap<>();
        Map<Long, Object[]> rows = new LinkedHashMap<>();
        jdbc.query("""
                SELECT s.id, s.status, s.reject_reason, s.received_at, s.source_commit,
                       j.status AS job_status, r.id AS result_id, r.passed, r.total, r.score
                FROM submissions s
                LEFT JOIN evaluation_jobs j ON j.submission_id = s.id
                LEFT JOIN evaluation_results r ON r.job_id = j.id
                WHERE s.match_id = ? AND s.user_id = ? AND s.round_number = ? AND s.status <> 'PRACTICE'
                ORDER BY s.received_at DESC, s.id DESC
                """, rs -> {
            long id = rs.getLong("id");
            Long resultId = (Long) rs.getObject("result_id");
            if (resultId != null) {
                resultBySubmission.put(id, resultId);
            }
            rows.put(id, new Object[] {rs.getString("status"), rs.getString("reject_reason"),
                    rs.getTimestamp("received_at"), rs.getString("job_status"),
                    rs.getObject("passed"), rs.getObject("total"), rs.getBigDecimal("score"), rs.getString("source_commit")});
        }, matchId, userId, round);

        Map<Long, List<CaseView>> casesByResult = cases(resultBySubmission.values());
        List<SubmissionView> views = new ArrayList<>();
        rows.forEach((id, row) -> {
            String jobStatus = (String) row[3];
            List<CaseView> cases = casesByResult.getOrDefault(resultBySubmission.get(id), List.of());
            List<FeedbackMessage> feedback = cases.isEmpty() ? List.of() : explainer.explain(cases.stream()
                    .map(c -> new CaseOutcome(c.name(), c.round(), CaseStatus.valueOf(c.status()))).toList());
            EvaluationView evaluation = jobStatus == null ? null : new EvaluationView(
                    "PENDING".equals(jobStatus) ? "QUEUED" : jobStatus,
                    (Integer) row[4], (Integer) row[5], (BigDecimal) row[6], cases, feedback);
            views.add(new SubmissionView(id, (String) row[0], (String) row[1],
                    ((Timestamp) row[2]).toInstant(), evaluation, (String) row[7]));
        });
        return views;
    }

    /** Um caso público com o diagnóstico completo: o jogador já tem esses testes. */
    public record PracticeCase(String name, int round, String status, String detail) {
    }

    public record PracticeView(long id, Instant receivedAt, String status, Integer passed, Integer total,
                               List<PracticeCase> cases, String stderr, List<FeedbackMessage> feedback, String commit) {
    }

    /** Os testes de prática da rodada, do mais novo ao mais antigo. Só aqui o stderr sai do banco (ADR 0023). */
    public List<PracticeView> practice(UUID matchId, long userId, int round,
                                       java.util.function.BiFunction<List<CaseOutcome>, String, List<FeedbackMessage>> explain) {
        return jdbc.query("""
                SELECT s.id, s.received_at, s.source_commit, j.status AS job_status, r.id AS result_id, r.passed, r.total, r.stderr_excerpt
                FROM submissions s
                JOIN evaluation_jobs j ON j.submission_id = s.id
                LEFT JOIN evaluation_results r ON r.job_id = j.id
                WHERE s.match_id = ? AND s.user_id = ? AND s.round_number = ? AND s.status = 'PRACTICE'
                ORDER BY s.received_at DESC, s.id DESC LIMIT 5
                """, (rs, n) -> {
            Long resultId = (Long) rs.getObject("result_id");
            List<PracticeCase> cases = resultId == null ? List.of() : jdbc.query("""
                    SELECT case_name, case_round, status, detail FROM test_case_results WHERE result_id = ? ORDER BY position
                    """, (c, i) -> new PracticeCase(c.getString(1), c.getInt(2), c.getString(3), c.getString(4)), resultId);
            String stderr = rs.getString("stderr_excerpt");
            String tail = stderr == null || stderr.length() <= 4000 ? stderr : "…" + stderr.substring(stderr.length() - 4000);
            String status = rs.getString("job_status");
            return new PracticeView(rs.getLong("id"), rs.getTimestamp("received_at").toInstant(),
                    "PENDING".equals(status) ? "QUEUED" : status, (Integer) rs.getObject("passed"), (Integer) rs.getObject("total"),
                    cases, tail, cases.isEmpty() ? List.of() : explain.apply(cases.stream()
                            .map(c -> new CaseOutcome(c.name(), c.round(), CaseStatus.valueOf(c.status()))).toList(), stderr),
                    rs.getString("source_commit"));
        }, matchId, userId, round);
    }

    private Map<Long, List<CaseView>> cases(java.util.Collection<Long> resultIds) {
        Map<Long, List<CaseView>> byResult = new LinkedHashMap<>();
        if (resultIds.isEmpty()) {
            return byResult;
        }
        jdbc.query("""
                SELECT result_id, case_name, case_round, status FROM test_case_results
                WHERE result_id = ANY (?) ORDER BY result_id, position
                """, rs -> {
            byResult.computeIfAbsent(rs.getLong("result_id"), k -> new ArrayList<>())
                    .add(new CaseView(rs.getString("case_name"), rs.getInt("case_round"), rs.getString("status")));
        }, (Object) resultIds.toArray(Long[]::new));
        return byResult;
    }
}
