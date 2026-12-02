package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.ArenaProperties;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.api.events.MatchChanged;
import io.github.arthurcoode.arena.api.feedback.FeedbackService;
import io.github.arthurcoode.arena.api.ghost.GhostService;
import io.github.arthurcoode.arena.core.feedback.CaseOutcome;
import io.github.arthurcoode.arena.core.feedback.FeedbackEngine;
import io.github.arthurcoode.arena.core.feedback.FeedbackMessage;
import io.github.arthurcoode.arena.api.kit.KitCatalog;
import io.github.arthurcoode.arena.api.rating.RatingService;
import io.github.arthurcoode.arena.api.kit.DailyCatalog;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.core.kit.TestKind;
import io.github.arthurcoode.arena.core.match.MatchEvent;
import io.github.arthurcoode.arena.core.match.MatchState;
import io.github.arthurcoode.arena.core.match.MatchStatus;
import io.github.arthurcoode.arena.core.scoring.TieBreaker;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Casos de uso da partida iniciados pelo jogador; os do relógio estão em {@link MatchTransitions}. */
@Service
public class MatchService {

    private final MatchRepository matches;
    private final MatchPlayerRepository players;
    private final MatchRoundRepository rounds;
    private final KitCatalog catalog;
    private final GhostService ghosts;
    private final MatchSnapshots snapshots;
    private final MatchScoring scoring;
    private final ArenaProperties properties;
    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final FeedbackService feedback;
    private final DuelService duels;
    private final DailyCatalog daily;
    private final RatingService ratings;

    public MatchService(MatchRepository matches, MatchPlayerRepository players, MatchRoundRepository rounds,
                        KitCatalog catalog, GhostService ghosts, MatchSnapshots snapshots, MatchScoring scoring,
                        ArenaProperties properties, ApplicationEventPublisher events, JdbcTemplate jdbc, Clock clock,
                        FeedbackService feedback, DuelService duels, RatingService ratings, DailyCatalog daily) {
        this.daily = daily;
        this.duels = duels;
        this.ratings = ratings;
        this.feedback = feedback;
        this.matches = matches;
        this.players = players;
        this.rounds = rounds;
        this.catalog = catalog;
        this.ghosts = ghosts;
        this.snapshots = snapshots;
        this.scoring = scoring;
        this.properties = properties;
        this.events = events;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional
    public UUID create(ArenaUser user, String kitId, Tier tier, MatchMode mode, String languageId) {
        KitCatalog.LoadedKit kit = daily.playable(kitId);
        if (kit.kit().tier() != null && !kit.kit().tier().equals(tier.name())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TIER_MISMATCH", "este desafio é da faixa " + kit.kit().tier());
        }
        // Sem linguagem no pedido, vale a primeira do kit: clientes antigos continuam funcionando.
        Language language = kit.kit().languages().stream().filter(l -> languageId == null || l.id().equals(languageId)).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "LANGUAGE_NOT_AVAILABLE", "este desafio não aceita essa linguagem"));
        if (mode == MatchMode.DUEL) {
            limit(user, 3, "TOO_MANY_OPEN_DUELS", "você já tem 3 salas abertas; cancele uma antes",
                    "SELECT count(*) FROM matches WHERE host_id = ? AND state = 'CREATED'");
        }
        UUID id = UUID.randomUUID();
        MatchEntity match = new MatchEntity(id, kit.versionId(), mode, tier, language, clock.instant());
        if (mode == MatchMode.DUEL) {
            match.openDuel(DuelService.newInviteCode(), user.id(), kit.kit().ranked());
        } else {
            match.setGhostRunId(ghosts.choose(kit.versionId(), tier).orElse(null));
        }
        matches.save(match);
        players.save(new MatchPlayerEntity(id, user.id()));
        return id;
    }

    /**
     * Inicia a rodada 1: o prazo é calculado pelo relógio do servidor, nunca pelo cliente. No duelo,
     * cada jogador sinaliza "pronto" e o segundo dispara o início, igual para os dois.
     */
    @Transactional
    public MatchSnapshots.MatchSnapshot start(ArenaUser user, UUID matchId) {
        MatchEntity match = lockForPlayer(user, matchId);
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        MatchStatus next = match.status(kit.rounds().size()).transition(MatchEvent.START);
        // Cada partida ativa dá direito a 30 submissões na fila: sem teto, um usuário a monopolizaria.
        limit(user, 3, "TOO_MANY_ACTIVE_MATCHES", "você já tem 3 partidas em andamento", """
                SELECT count(*) FROM matches m JOIN match_players p ON p.match_id = m.id
                WHERE p.user_id = ? AND m.state IN ('ROUND_ACTIVE', 'ROUND_EVALUATING')
                """);
        Instant now = clock.instant();
        if (match.getMode() == MatchMode.DUEL && !duels.markReady(matchId, user.id(), now)) {
            events.publishEvent(MatchChanged.state(matchId));
            return snapshots.load(matchId, user.id());
        }
        Instant endsAt = now.plus(properties.roundDuration(kit.round(1).durationSeconds()));
        match.apply(next);
        match.markStarted(now);
        rounds.save(new MatchRoundEntity(matchId, 1, now, endsAt));
        matches.saveAndFlush(match); // flush aqui: um conflito de @Version vira 409 nesta requisição
        events.publishEvent(MatchChanged.toAll(matchId, "round.started",
                Map.of("number", 1, "startsAt", now, "endsAt", endsAt, "serverTime", now)));
        return snapshots.load(matchId, user.id());
    }

    /**
     * Concluir a rodada antes do prazo. Sozinho, o prazo passa a ser agora. No duelo, só quando os
     * dois concluírem; até lá o relógio segue e quem concluiu não envia mais nada.
     */
    @Transactional
    public MatchSnapshots.MatchSnapshot finishRound(ArenaUser user, UUID matchId, int round) {
        MatchEntity match = lockForPlayer(user, matchId);
        if (match.getState() != MatchState.ROUND_ACTIVE || match.getCurrentRound() == null || match.getCurrentRound() != round) {
            throw ApiException.conflict("ROUND_NOT_ACTIVE", "a rodada " + round + " não está aberta");
        }
        jdbc.update("UPDATE match_players SET finished_round = ? WHERE match_id = ? AND user_id = ?", round, matchId, user.id());
        Integer missing = jdbc.queryForObject("""
                SELECT count(*) FROM match_players WHERE match_id = ? AND (finished_round IS NULL OR finished_round < ?)
                """, Integer.class, matchId, round);
        if (missing != null && missing == 0) {
            jdbc.update("UPDATE match_rounds SET ends_at = ? WHERE match_id = ? AND number = ? AND ends_at > ?",
                    java.sql.Timestamp.from(clock.instant()), matchId, round, java.sql.Timestamp.from(clock.instant()));
        }
        events.publishEvent(MatchChanged.state(matchId));
        return snapshots.load(matchId, user.id());
    }

    /** Desistência explícita (seção 12.2). Antes do início, cancela a sala. Fechar a aba NÃO pausa nada. */
    @Transactional
    public MatchSnapshots.MatchSnapshot abandon(ArenaUser user, UUID matchId) {
        MatchEntity match = lockForPlayer(user, matchId);
        duels.lockPlayers(matchId);
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        boolean started = match.getState() != MatchState.CREATED;
        Instant now = clock.instant();
        match.apply(match.status(kit.rounds().size()).transition(MatchEvent.ABANDON));
        match.markFinished(now);
        matches.saveAndFlush(match); // antes do rating: um conflito de @Version desfaz tudo
        if (started) {
            jdbc.update("UPDATE match_players SET result = 'ABANDONED' WHERE match_id = ? AND user_id = ?", matchId, user.id());
            if (match.getMode() == MatchMode.DUEL) {
                duels.forfeit(match, kit, user.id(), now);
            }
        }
        events.publishEvent(MatchChanged.state(matchId));
        return snapshots.load(matchId, user.id());
    }

    @Transactional(readOnly = true)
    public MatchSnapshots.MatchSnapshot snapshot(ArenaUser user, UUID matchId) {
        loadForPlayer(user, matchId);
        return snapshots.load(matchId, user.id());
    }

    // ---------- resultado e histórico ----------

    public record CaseView(String name, int round, String status) {
    }

    public record RoundResult(int round, String title, int passed, int total, BigDecimal points, Long submissionSeconds,
                              String evaluation, List<CaseView> cases, List<FeedbackMessage> feedback) {
    }

    public record GhostRound(int round, int passed, int total, BigDecimal points, long atSeconds) {
    }

    public record GhostResult(String displayName, boolean synthetic, BigDecimal finalScore, List<GhostRound> rounds) {
    }

    /** Do adversário: placar e testes por rodada. Nunca o código nem os casos dele (seção 11.5). */
    public record OpponentRound(int round, int passed, int total, BigDecimal points, Long submissionSeconds) {
    }

    public record OpponentResult(String displayName, BigDecimal finalScore, List<OpponentRound> rounds) {
    }

    public record MatchResult(UUID id, String kitTitle, Tier tier, BigDecimal finalScore, BigDecimal maxScore,
                              String result, String decidedBy, List<RoundResult> rounds, GhostResult ghost,
                              MatchMode mode, boolean ranked, OpponentResult opponent,
                              RatingService.RatingChange rating, String language) {
    }

    /** Resultado final (seção 14.3): só com a partida FINISHED. Mostra o NOME do caso e o status, nunca o esperado. */
    @Transactional(readOnly = true)
    public MatchResult result(ArenaUser user, UUID matchId) {
        MatchEntity match = loadForPlayer(user, matchId);
        if (match.getState() != MatchState.FINISHED) {
            throw ApiException.conflict("MATCH_NOT_FINISHED", "a partida ainda não terminou");
        }
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        MatchScoring.RoundTimes times = scoring.times(matchId, match.getFinishedAt());
        List<MatchScoring.RoundOutcome> outcomes = scoring.outcomes(matchId, user.id(), kit, times.starts(), times.closes());

        List<RoundResult> roundResults = new ArrayList<>();
        FeedbackEngine engine = new FeedbackEngine(kit.hints(), kit.limits().caseTimeoutMs());
        List<CaseOutcome> previous = List.of(); // a avaliação que valeu na rodada anterior (regressão)
        for (MatchScoring.RoundOutcome outcome : outcomes) {
            List<CaseOutcome> current = outcome.resultId() == null ? List.of() : feedback.casesOf(outcome.resultId());
            List<CaseView> cases = current.stream()
                    .map(c -> new CaseView(c.name(), c.round(), c.status().name())).toList();
            roundResults.add(new RoundResult(outcome.round(), kit.round(outcome.round()).title(),
                    outcome.score().passed(), outcome.score().total(), outcome.score().displayPoints(), outcome.seconds(),
                    outcome.evaluation(), cases,
                    engine.explain(outcome.round(), current, previous, FeedbackEngine.Visibility.HIDDEN, null)));
            previous = current;
        }

        GhostResult ghostResult = null;
        String decidedBy = null;
        if (match.getGhostRunId() != null) {
            GhostService.Ghost ghost = ghosts.load(match.getGhostRunId());
            List<GhostRound> ghostRounds = new ArrayList<>();
            ghost.events().stream()
                    .collect(java.util.stream.Collectors.toMap(GhostService.GhostEvent::round, e -> e,
                            (a, b) -> a.at_seconds() >= b.at_seconds() ? a : b, java.util.TreeMap::new))
                    .values()
                    .forEach(e -> ghostRounds.add(new GhostRound(e.round(), e.passed(), e.total(), e.score(), e.at_seconds())));
            ghostResult = new GhostResult(ghost.displayName(), ghost.synthetic(), ghost.finalScore(), ghostRounds);
            decidedBy = TieBreaker.decide(MatchScoring.playerResult(kit, outcomes), ghosts.asPlayer(ghost, kit))
                    .decidedBy().name();
        }
        OpponentResult opponent = null;
        if (match.getMode() == MatchMode.DUEL) {
            long opponentId = duels.playerIds(matchId).stream().filter(id -> !id.equals(user.id())).findFirst().orElseThrow();
            List<MatchScoring.RoundOutcome> theirs = scoring.outcomes(matchId, opponentId, kit, times.starts(), times.closes());
            opponent = new OpponentResult(
                    jdbc.queryForObject("SELECT display_name FROM users WHERE id = ?", String.class, opponentId),
                    MatchScoring.finalScore(theirs),
                    theirs.stream().map(o -> new OpponentRound(o.round(), o.score().passed(), o.score().total(),
                            o.score().displayPoints(), o.seconds())).toList());
            decidedBy = TieBreaker.decide(MatchScoring.playerResult(kit, outcomes), MatchScoring.playerResult(kit, theirs))
                    .decidedBy().name();
        }
        String result = jdbc.queryForObject("SELECT result FROM match_players WHERE match_id = ? AND user_id = ?",
                String.class, matchId, user.id());
        return new MatchResult(matchId, kit.title(), match.getTier(), MatchScoring.finalScore(outcomes), kit.maxScore(),
                result, decidedBy, roundResults, ghostResult, match.getMode(), match.isRanked(), opponent,
                ratings.change(matchId, user.id()).orElse(null), match.getLanguage().label());
    }

    public record HistoryItem(UUID id, String kitId, String kitTitle, Tier tier, String state, Instant createdAt,
                              BigDecimal finalScore, String result, MatchMode mode, String opponent, String language) {
    }

    @Transactional(readOnly = true)
    public List<HistoryItem> history(ArenaUser user) {
        return jdbc.query("""
                SELECT m.id, kv.kit_id, k.title, m.tier, m.state, m.created_at, p.final_score, p.result, m.mode, m.language,
                       (SELECT u.display_name FROM match_players o JOIN users u ON u.id = o.user_id
                        WHERE o.match_id = m.id AND o.user_id <> p.user_id) AS opponent
                FROM matches m
                JOIN match_players p ON p.match_id = m.id
                JOIN kit_versions kv ON kv.id = m.kit_version_id
                JOIN kits k ON k.id = kv.kit_id
                WHERE p.user_id = ?
                ORDER BY m.created_at DESC
                LIMIT 100
                """, (rs, n) -> new HistoryItem(rs.getObject("id", UUID.class), rs.getString("kit_id"),
                rs.getString("title"), Tier.valueOf(rs.getString("tier")), rs.getString("state"),
                rs.getTimestamp("created_at").toInstant(), rs.getBigDecimal("final_score"), rs.getString("result"),
                MatchMode.valueOf(rs.getString("mode")), rs.getString("opponent"), Language.of(rs.getString("language")).label()),
                user.id());
    }

    // ---------- enunciado e testes públicos ----------

    /** Enunciado da rodada: só depois que ela começou (ADR 0015). */
    @Transactional(readOnly = true)
    public String roundSpec(ArenaUser user, UUID matchId, int round) {
        return read(startedRoundKit(user, matchId, round).specFile(round));
    }

    /** Testes públicos da rodada: só depois que ela começou (ADR 0015). */
    @Transactional(readOnly = true)
    public String publicTests(ArenaUser user, UUID matchId, int round) {
        return read(startedRoundKit(user, matchId, round).testsFile(TestKind.PUBLIC, round));
    }

    /**
     * A partida, se o usuário for jogador dela. Partida de outro usuário responde 404, e não 403,
     * para não confirmar que aquele id existe.
     */
    public MatchEntity loadForPlayer(ArenaUser user, UUID matchId) {
        if (!players.existsById(new MatchPlayerEntity.Id(matchId, user.id()))) {
            throw ApiException.notFound("MATCH_NOT_FOUND", "partida não encontrada");
        }
        return matches.findById(matchId).orElseThrow(() -> ApiException.notFound("MATCH_NOT_FOUND", "partida não encontrada"));
    }

    /** Trava a linha do usuário antes de contar: requisições simultâneas não passam juntas do teto. */
    private void limit(ArenaUser user, int max, String code, String detail, String countSql) {
        jdbc.queryForList("SELECT 1 FROM users WHERE id = ? FOR NO KEY UPDATE", user.id());
        Integer count = jdbc.queryForObject(countSql, Integer.class, user.id());
        if (count != null && count >= max) {
            throw ApiException.conflict(code, detail);
        }
    }

    /**
     * Como {@link #loadForPlayer}, mas trava a partida ANTES de ler: quem decide algo a partir do
     * estado (os dois prontos? já abandonada?) precisa do estado mais recente.
     */
    private MatchEntity lockForPlayer(ArenaUser user, UUID matchId) {
        duels.lockMatch(matchId);
        return loadForPlayer(user, matchId);
    }

    private Kit startedRoundKit(ArenaUser user, UUID matchId, int round) {
        MatchEntity match = loadForPlayer(user, matchId);
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        if (round < 1 || round > kit.rounds().size()) {
            throw ApiException.notFound("ROUND_NOT_FOUND", "rodada inexistente");
        }
        if (!rounds.existsById(new MatchRoundEntity.Id(matchId, round))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ROUND_NOT_STARTED", "a rodada " + round + " ainda não começou");
        }
        return kit;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
