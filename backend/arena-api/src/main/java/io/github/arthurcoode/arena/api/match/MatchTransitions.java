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
 *     ROUND_ACTIVE(n+1)   ou   FINISHED (placar final, resultado, rating, novos fantasmas)
 * </pre>
 */
@Service
public class MatchTransitions {

    private final MatchRepository matches;
    private final MatchRoundRepository rounds;
    private final KitCatalog catalog;
    private final MatchScoring scoring;
    private final GhostService ghosts;
    private final DuelService duels;
    private final ArenaProperties properties;
    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final Counter evaluationTimeouts;

    public MatchTransitions(MatchRepository matches, MatchRoundRepository rounds, KitCatalog catalog,
                            MatchScoring scoring, GhostService ghosts, DuelService duels, ArenaProperties properties,
                            ApplicationEventPublisher events, JdbcTemplate jdbc, Clock clock, MeterRegistry meters) {
        this.matches = matches;
        this.rounds = rounds;
        this.catalog = catalog;
        this.scoring = scoring;
        this.ghosts = ghosts;
        this.duels = duels;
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
        events.publishEvent(MatchChanged.toAll(matchId, "round.closed", Map.of("number", round.getNumber())));
    }

    /** Sala de duelo que nunca começou: o convite não fica valendo para sempre. */
    @Transactional
    public void expireRoom(UUID matchId) {
        duels.lockMatch(matchId);
        MatchEntity match = matches.findById(matchId).orElse(null);
        Instant now = clock.instant();
        if (match == null || match.getMode() != MatchMode.DUEL || match.getState() != MatchState.CREATED
                || now.isBefore(match.getCreatedAt().plus(ArenaProperties.ROOM_TTL))) {
            return;
        }
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        match.apply(match.status(kit.rounds().size()).transition(MatchEvent.ABANDON));
        match.markFinished(now);
        matches.saveAndFlush(match);
        events.publishEvent(MatchChanged.state(matchId));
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
            events.publishEvent(MatchChanged.toAll(matchId, "round.started", Map.of(
                    "number", number, "startsAt", now, "endsAt", endsAt, "serverTime", now)));
        } else {
            match.markFinished(now);
            matches.saveAndFlush(match);
            finish(match, kit, now);
        }
    }

    /**
     * Placar final, resultado (contra o fantasma ou o adversário), rating e novos fantasmas. Cada
     * jogador recebe o próprio resumo: as pontuações são vistas de lados opostos.
     */
    private void finish(MatchEntity match, Kit kit, Instant finishedAt) {
        UUID matchId = match.getId();
        MatchScoring.RoundTimes times = scoring.times(matchId, finishedAt);
        Map<Long, TieBreaker.PlayerResult> scores = new LinkedHashMap<>();
        for (long userId : duels.playerIds(matchId)) {
            scores.put(userId, MatchScoring.playerResult(kit,
                    scoring.outcomes(matchId, userId, kit, times.starts(), times.closes())));
        }
        GhostService.Ghost ghost = match.getGhostRunId() == null ? null : ghosts.load(match.getGhostRunId());

        scores.forEach((userId, mine) -> {
            TieBreaker.PlayerResult rival = match.getMode() == MatchMode.DUEL
                    ? scores.entrySet().stream().filter(e -> !e.getKey().equals(userId)).findFirst().orElseThrow().getValue()
                    : ghost == null ? null : ghosts.asPlayer(ghost, kit);
            String result = rival == null ? null : switch (TieBreaker.decide(mine, rival).winner()) {
                case FIRST -> "WIN";
                case SECOND -> "LOSS";
                case DRAW -> "DRAW";
            };
            jdbc.update("UPDATE match_players SET final_score = ?, result = ? WHERE match_id = ? AND user_id = ?",
                    mine.finalScore(), result, matchId, userId);
            ghosts.recordFromMatch(matchId, userId, match.getKitVersionId(), match.getTier(), mine.finalScore(),
                    times.starts(), times.closes());

            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("finalScore", mine.finalScore());
            summary.put(match.getMode() == MatchMode.DUEL ? "opponentScore" : "ghostScore",
                    rival == null ? null : rival.finalScore());
            summary.put("result", result);
            events.publishEvent(MatchChanged.toPlayer(matchId, userId, "match.finished", summary));
        });

        if (match.getMode() == MatchMode.DUEL) {
            List<Long> ids = List.copyOf(scores.keySet());
            double firstScore = switch (TieBreaker.decide(scores.get(ids.get(0)), scores.get(ids.get(1))).winner()) {
                case FIRST -> 1;
                case SECOND -> 0;
                case DRAW -> 0.5;
            };
            duels.rate(match, kit, ids.get(0), ids.get(1), firstScore, finishedAt);
        }
    }

    private MatchRoundEntity currentRound(MatchEntity match) {
        return rounds.findById(new MatchRoundEntity.Id(match.getId(), match.getCurrentRound())).orElseThrow();
    }
}
