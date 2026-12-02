package io.github.arthurcoode.arena.api.feedback;

import io.github.arthurcoode.arena.api.match.MatchEntity;
import io.github.arthurcoode.arena.api.match.MatchScoring;
import io.github.arthurcoode.arena.core.feedback.CaseOutcome;
import io.github.arthurcoode.arena.core.feedback.FeedbackEngine;
import io.github.arthurcoode.arena.core.feedback.FeedbackMessage;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import io.github.arthurcoode.arena.core.kit.Kit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Liga o {@link FeedbackEngine} do arena-core aos dados do banco (Etapa 5, seção 15).
 *
 * <p>Regressão = um caso que passava na avaliação que VALEU na rodada anterior (a última submissão
 * válida dela, congelada no fechamento) e falha agora. Comparar com uma submissão qualquer da
 * rodada anterior apontaria "regressões" que nunca contaram.
 *
 * <p>Avaliações ocultas: só nome e status dos casos, e nunca o stderr (ADR 0023).
 */
@Service
public class FeedbackService {

    private final JdbcTemplate jdbc;
    private final MatchScoring scoring;

    public FeedbackService(JdbcTemplate jdbc, MatchScoring scoring) {
        this.jdbc = jdbc;
        this.scoring = scoring;
    }

    /** Explica uma avaliação oculta de uma rodada, dados os casos da avaliação que valeu antes. */
    @FunctionalInterface
    public interface Explainer {
        List<FeedbackMessage> explain(List<CaseOutcome> current);
    }

    /** O "explicador" de uma rodada de uma partida: já sabe o kit e a avaliação anterior. */
    public Explainer explainer(MatchEntity match, long userId, Kit kit, int round) {
        FeedbackEngine engine = new FeedbackEngine(kit.hints(), kit.limits().caseTimeoutMs());
        List<CaseOutcome> previous = previousRound(match, userId, kit, round);
        return current -> engine.explain(round, current, previous, FeedbackEngine.Visibility.HIDDEN, null);
    }

    /** Testes públicos: o motor pode mostrar o trecho do log (ADR 0023). */
    public java.util.function.BiFunction<List<CaseOutcome>, String, List<FeedbackMessage>> practice(Kit kit, int round) {
        FeedbackEngine engine = new FeedbackEngine(kit.hints(), kit.limits().caseTimeoutMs());
        return (cases, stderr) -> engine.explain(round, cases, List.of(), FeedbackEngine.Visibility.PUBLIC, stderr)
                .stream().filter(m -> m.type() != io.github.arthurcoode.arena.core.feedback.FeedbackMessage.Type.HINT).toList();
    }

    public List<CaseOutcome> casesOf(long resultId) {
        return jdbc.query("SELECT case_name, case_round, status FROM test_case_results WHERE result_id = ? ORDER BY position",
                (rs, n) -> new CaseOutcome(rs.getString(1), rs.getInt(2), CaseStatus.valueOf(rs.getString(3))), resultId);
    }

    private List<CaseOutcome> previousRound(MatchEntity match, long userId, Kit kit, int round) {
        if (round <= 1) {
            return List.of();
        }
        MatchScoring.RoundTimes times = scoring.times(match.getId(), match.getFinishedAt());
        return scoring.outcomes(match.getId(), userId, kit, times.starts(), times.closes()).stream()
                .filter(outcome -> outcome.round() == round - 1 && outcome.resultId() != null)
                .findFirst()
                .map(outcome -> casesOf(outcome.resultId()))
                .orElse(List.of());
    }
}
