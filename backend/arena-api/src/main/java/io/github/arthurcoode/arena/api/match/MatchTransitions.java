package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.ArenaProperties;
import io.github.arthurcoode.arena.api.events.MatchChanged;
import io.github.arthurcoode.arena.api.ghost.GhostService;
import io.github.arthurcoode.arena.api.kit.KitCatalog;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.match.MatchEvent;
import io.github.arthurcoode.arena.core.match.MatchState;
import io.github.arthurcoode.arena.core.match.MatchStatus;
import io.github.arthurcoode.arena.core.scoring.TieBreaker;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * As transições disparadas pelo RELÓGIO DO SERVIDOR (seção 12.1). Cada método é uma transação
 * própria e começa reconferindo o estado: chamar duas vezes não avança duas vezes.
 * Se duas instâncias chegarem juntas, o {@code @Version} da partida faz a segunda falhar sem
 * efeito (o {@link RoundScheduler} ignora esse conflito).
 *
 * <pre>
 * ROUND_ACTIVE(n) ──prazo──▶ ROUND_EVALUATING(n)
 * ROUND_EVALUATING(n) ──avaliação concluída (ou ends_at + 120 s), e pelo menos ends_at + 10 s──▶
 *     ROUND_ACTIVE(n+1)   ou   FINISHED (placar final, resultado contra o fantasma, novo fantasma)
 * </pre>
 */
@Service
public class MatchTransitions {

    private final MatchRepository matches;
    private final MatchRoundRepository rounds;
    private final KitCatalog catalog;
    private final MatchScoring scoring;
    private final GhostService ghosts;
    private final ArenaProperties properties;
    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final Counter evaluationTimeouts;

    public MatchTransitions(MatchRepository matches, MatchRoundRepository rounds, KitCatalog catalog,
                            MatchScoring scoring, GhostService ghosts, ArenaProperties properties,
                            ApplicationEventPublisher events, JdbcTemplate jdbc, Clock clock, MeterRegistry meters) {
        this.matches = matches;
        this.rounds = rounds;
        this.catalog = catalog;
        this.scoring = scoring;
        this.ghosts = ghosts;
        this.properties = properties;
        this.events = events;
        this.jdbc = jdbc;
        this.clock = clock;
        // O Prometheus acrescenta "_total" aos contadores: exportado como arena_rounds_evaluation_timeout_total.
        this.evaluationTimeouts = Counter.builder("arena_rounds_evaluation_timeout")
                .description("Rodadas fechadas pelo prazo de avaliação sem resultado (ADR 0020)")
                .register(meters);
    }

    /** Prazo vencido: ROUND_ACTIVE(n) → ROUND_EVALUATING(n). Não aceita mais submissões. */
    @Transactional
    public void closeRound(UUID matchId) {
        MatchEntity match = matches.findById(matchId).orElse(null);
        if (match == null || match.getState() != MatchState.ROUND_ACTIVE) {
            return;
        }
        MatchRoundEntity round = currentRound(match);
        if (clock.instant().isBefore(round.getEndsAt())) {
            return;
        }
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        match.apply(match.status(kit.rounds().size()).transition(MatchEvent.ROUND_DEADLINE_REACHED));
        matches.saveAndFlush(match);
        events.publishEvent(new MatchChanged(matchId, "round.closed", Map.of("number", round.getNumber())));
    }

    /** Avaliação concluída (ou prazo de avaliação vencido): abre a próxima rodada ou termina. */
    @Transactional
    public void advanceIfReady(UUID matchId) {
        MatchEntity match = matches.findById(matchId).orElse(null);
        if (match == null || match.getState() != MatchState.ROUND_EVALUATING) {
            return;
        }
        MatchRoundEntity round = currentRound(match);
        Instant now = clock.instant();
        if (now.isBefore(round.getEndsAt().plus(ArenaProperties.ROUND_INTERVAL))) {
            return; // intervalo mínimo entre rodadas: deixa chegar o que foi enviado no último segundo
        }
        boolean done = scoring.evaluationDone(matchId, round.getNumber());
        boolean timedOut = !now.isBefore(round.getEndsAt().plus(ArenaProperties.EVALUATION_DEADLINE));
        if (!done && !timedOut) {
            return;
        }
        if (!done) {
            evaluationTimeouts.increment();
        }
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        MatchStatus next = match.status(kit.rounds().size())
                .transition(done ? MatchEvent.EVALUATION_COMPLETED : MatchEvent.EVALUATION_TIMED_OUT);
        match.apply(next);

        if (next.state() == MatchState.ROUND_ACTIVE) {
            int number = next.currentRound();
            Instant endsAt = now.plus(properties.roundDuration(kit.round(number).durationSeconds()));
            rounds.save(new MatchRoundEntity(matchId, number, now, endsAt));
            matches.saveAndFlush(match);
            events.publishEvent(new MatchChanged(matchId, "round.started", Map.of(
                    "number", number, "startsAt", now, "endsAt", endsAt, "serverTime", now)));
        } else {
            match.markFinished(now);
            matches.saveAndFlush(match);
            events.publishEvent(new MatchChanged(matchId, "match.finished", finish(match, kit, now)));
        }
    }

    /** Placar final, resultado contra o fantasma e gravação do novo fantasma. */
    private Map<String, Object> finish(MatchEntity match, Kit kit, Instant finishedAt) {
        UUID matchId = match.getId();
        MatchScoring.RoundTimes times = scoring.times(matchId, finishedAt);
        Map<String, Object> summary = new LinkedHashMap<>();
        List<Long> players = jdbc.queryForList("SELECT user_id FROM match_players WHERE match_id = ?", Long.class, matchId);
        for (long userId : players) {
            List<MatchScoring.RoundOutcome> outcomes = scoring.outcomes(matchId, userId, kit, times.starts(), times.closes());
            BigDecimal finalScore = MatchScoring.finalScore(outcomes);
            String result = null;
            BigDecimal ghostScore = null;
            if (match.getGhostRunId() != null) {
                GhostService.Ghost ghost = ghosts.load(match.getGhostRunId());
                ghostScore = ghost.finalScore();
                result = switch (TieBreaker.decide(MatchScoring.playerResult(kit, outcomes), ghosts.asPlayer(ghost, kit)).winner()) {
                    case FIRST -> "WIN";
                    case SECOND -> "LOSS";
                    case DRAW -> "DRAW";
                };
            }
            jdbc.update("UPDATE match_players SET final_score = ?, result = ? WHERE match_id = ? AND user_id = ?",
                    finalScore, result, matchId, userId);
            ghosts.recordFromMatch(matchId, userId, match.getKitVersionId(), match.getTier(), finalScore,
                    times.starts(), times.closes());
            summary.put("finalScore", finalScore);
            summary.put("ghostScore", ghostScore);
            summary.put("result", result);
        }
        return summary;
    }

    private MatchRoundEntity currentRound(MatchEntity match) {
        return rounds.findById(new MatchRoundEntity.Id(match.getId(), match.getCurrentRound())).orElseThrow();
    }
}
