package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitRound;
import io.github.arthurcoode.arena.core.scoring.RoundScore;
import io.github.arthurcoode.arena.core.scoring.ScoreCalculator;
import io.github.arthurcoode.arena.core.scoring.TieBreaker;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pontuação de uma partida a partir do banco (seção 10). A regra de cálculo não mora aqui: é o
 * {@link ScoreCalculator} do arena-core (exato, divisão única). Esta classe só escolhe, por
 * rodada, a <b>última submissão válida</b> e o resultado dela.
 *
 * <p><b>O placar de uma rodada congela quando ela fecha.</b> Um resultado só conta se a
 * avaliação terminou até o fechamento (o início da rodada seguinte, ou o fim da partida). Se a
 * avaliação estourou o prazo (ADR 0020), a rodada vale 0 (RUNNER_ABORTED) para sempre, mesmo que o
 * worker termine depois. Assim o placar é reproduzível: não muda com o tempo.
 */
@Component
public class MatchScoring {

    private final JdbcTemplate jdbc;
    private final Map<String, Integer> hiddenTotals = new ConcurrentHashMap<>();

    public MatchScoring(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Resultado de uma rodada para um jogador.
     *
     * @param evaluation  NONE (sem submissão), PENDING (ainda avaliando), DONE, RUNNER_ABORTED
     * @param seconds     da abertura da rodada até a última submissão válida; null sem submissão
     */
    public record RoundOutcome(int round, RoundScore score, Long submissionId, Long resultId, Long seconds,
                               String evaluation) {
    }

    /** Quantos testes ocultos a rodada N avalia (cumulativo 1..N). */
    public int hiddenTotal(Kit kit, int round) {
        return hiddenTotals.computeIfAbsent(kit.id() + "@" + kit.version() + "#" + round,
                key -> kit.hiddenCasesUpTo(round).size());
    }

    /**
     * @param starts  início de cada rodada aberta
     * @param closes  fechamento de cada rodada já fechada (ausente = rodada em andamento, sem corte)
     */
    public List<RoundOutcome> outcomes(UUID matchId, long userId, Kit kit, Map<Integer, Instant> starts,
                                       Map<Integer, Instant> closes) {
        Map<Integer, Map<String, Object>> lastValid = new HashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (s.round_number)
                       s.round_number, s.id, s.received_at, j.status AS job_status, j.finished_at,
                       r.id AS result_id, r.passed, r.total
                FROM submissions s
                JOIN evaluation_jobs j ON j.submission_id = s.id
                LEFT JOIN evaluation_results r ON r.job_id = j.id
                WHERE s.match_id = ? AND s.user_id = ? AND s.status = 'ACCEPTED'
                ORDER BY s.round_number, s.received_at DESC, s.id DESC
                """, rs -> {
            Map<String, Object> row = new HashMap<>();
            row.put("id", rs.getLong("id"));
            row.put("received_at", rs.getTimestamp("received_at").toInstant());
            row.put("job_status", rs.getString("job_status"));
            Timestamp finished = rs.getTimestamp("finished_at");
            row.put("finished_at", finished == null ? null : finished.toInstant());
            row.put("result_id", rs.getObject("result_id"));
            row.put("passed", rs.getObject("passed"));
            row.put("total", rs.getObject("total"));
            lastValid.put(rs.getInt("round_number"), row);
        }, matchId, userId);

        List<RoundOutcome> outcomes = new ArrayList<>();
        for (KitRound round : kit.rounds()) {
            int n = round.number();
            Map<String, Object> row = lastValid.get(n);
            if (row == null || !starts.containsKey(n)) {
                outcomes.add(new RoundOutcome(n, RoundScore.noSubmission(n, round.weight()), null, null, null, "NONE"));
                continue;
            }
            Instant close = closes.get(n);
            Instant finished = (Instant) row.get("finished_at");
            boolean done = "DONE".equals(row.get("job_status")) && row.get("result_id") != null
                    && (close == null || (finished != null && !finished.isAfter(close)));
            long seconds = Math.max(0, Duration.between(starts.get(n), (Instant) row.get("received_at")).toSeconds());
            if (done) {
                outcomes.add(new RoundOutcome(n, new RoundScore(n, round.weight(), (Integer) row.get("passed"),
                        (Integer) row.get("total")), (Long) row.get("id"), ((Number) row.get("result_id")).longValue(),
                        seconds, "DONE"));
            } else {
                boolean stillRunning = close == null && !"FAILED".equals(row.get("job_status"));
                outcomes.add(new RoundOutcome(n, new RoundScore(n, round.weight(), 0, hiddenTotal(kit, n)),
                        (Long) row.get("id"), null, seconds, stillRunning ? "PENDING" : "RUNNER_ABORTED"));
            }
        }
        return outcomes;
    }

    public static BigDecimal finalScore(List<RoundOutcome> outcomes) {
        return ScoreCalculator.finalScore(outcomes.stream().map(RoundOutcome::score).toList());
    }

    /** Dados do jogador para o desempate (seção 10.2). */
    public static TieBreaker.PlayerResult playerResult(Kit kit, List<RoundOutcome> outcomes) {
        Map<Integer, Long> seconds = new HashMap<>();
        outcomes.stream().filter(o -> o.seconds() != null).forEach(o -> seconds.put(o.round(), o.seconds()));
        RoundScore last = outcomes.getLast().submissionId() == null ? null : outcomes.getLast().score();
        return new TieBreaker.PlayerResult(finalScore(outcomes), last,
                TieBreaker.submissionSeconds(kit.rounds(), seconds));
    }

    /**
     * A rodada terminou de avaliar? Sim se, para cada jogador, a última submissão válida já está
     * DONE ou FAILED (ou se ninguém submeteu).
     */
    public boolean evaluationDone(UUID matchId, int round) {
        Boolean done = jdbc.queryForObject("""
                SELECT NOT EXISTS (
                  SELECT 1 FROM (
                    SELECT DISTINCT ON (s.user_id) j.status
                    FROM submissions s JOIN evaluation_jobs j ON j.submission_id = s.id
                    WHERE s.match_id = ? AND s.round_number = ? AND s.status = 'ACCEPTED'
                    ORDER BY s.user_id, s.received_at DESC, s.id DESC
                  ) last
                  WHERE last.status NOT IN ('DONE', 'FAILED')
                )
                """, Boolean.class, matchId, round);
        return Boolean.TRUE.equals(done);
    }

    /** Início e fechamento de cada rodada, lidos do banco (o fechamento = início da seguinte). */
    public RoundTimes times(UUID matchId, Instant finishedAt) {
        Map<Integer, Instant> starts = new HashMap<>();
        Map<Integer, Instant> ends = new HashMap<>();
        jdbc.query("SELECT number, starts_at, ends_at FROM match_rounds WHERE match_id = ? ORDER BY number",
                rs -> {
                    starts.put(rs.getInt("number"), rs.getTimestamp("starts_at").toInstant());
                    ends.put(rs.getInt("number"), rs.getTimestamp("ends_at").toInstant());
                }, matchId);
        Map<Integer, Instant> closes = new HashMap<>();
        starts.forEach((number, start) -> {
            if (starts.containsKey(number + 1)) {
                closes.put(number, starts.get(number + 1));
            } else if (finishedAt != null) {
                closes.put(number, finishedAt);
            }
        });
        return new RoundTimes(starts, ends, closes);
    }

    public record RoundTimes(Map<Integer, Instant> starts, Map<Integer, Instant> ends, Map<Integer, Instant> closes) {
    }
}
