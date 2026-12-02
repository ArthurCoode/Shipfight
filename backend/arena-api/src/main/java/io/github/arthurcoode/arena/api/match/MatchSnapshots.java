package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.ghost.GhostService;
import io.github.arthurcoode.arena.api.kit.KitCatalog;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.match.MatchState;
import io.github.arthurcoode.arena.core.scoring.RoundScore;
import io.github.arthurcoode.arena.core.scoring.ScoreCalculator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * O snapshot da partida (seção 14.3): o MESMO objeto vai no {@code GET /api/matches/{id}} e no
 * evento SSE {@code match.state}. É SEMPRE de um jogador: no duelo, cada um vê o próprio placar ao
 * vivo e, do adversário, só as rodadas já fechadas. O cliente sempre pode substituir o estado local por ele.
 *
 * <p>Relógio do cliente: o servidor manda {@code serverTime} e os prazos; o cliente calcula o
 * tempo restante com {@code performance.now()} a partir daí. O servidor NÃO envia "ticks".
 */
@Component
public class MatchSnapshots {

    private final MatchRepository matches;
    private final KitCatalog catalog;
    private final MatchScoring scoring;
    private final GhostService ghosts;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public MatchSnapshots(MatchRepository matches, KitCatalog catalog, MatchScoring scoring, GhostService ghosts,
                          JdbcTemplate jdbc, Clock clock) {
        this.matches = matches;
        this.catalog = catalog;
        this.scoring = scoring;
        this.ghosts = ghosts;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public record RoundView(int number, String title, Instant startsAt, Instant endsAt) {
    }

    /** Linha do tempo do fantasma; o cliente revela cada evento quando o relógio chega nele. */
    public record GhostEventView(int round, long atSeconds, int passed, int total, BigDecimal score) {
    }

    /** {@code finalScore} só aparece quando a partida termina; antes, os eventos são revelados aos poucos. */
    public record GhostView(String displayName, boolean synthetic, BigDecimal finalScore, List<GhostEventView> events) {
    }

    public record RoundScoreView(int round, BigDecimal points, String evaluation) {
    }

    /**
     * O adversário no duelo. {@code score} soma só as rodadas FECHADAS: ao vivo, ele diria quantos
     * testes o outro já passou.
     */
    public record OpponentView(String displayName, boolean ready, BigDecimal score, String result, boolean finishedRound) {
    }

    public record LanguageView(String id, String label, String mainFile, List<String> extensions) {
    }

    public record MatchSnapshot(UUID id, String kitId, String kitVersion, String kitTitle, MatchMode mode, Tier tier,
                                String state, Integer currentRound, int totalRounds, Instant serverTime,
                                RoundView round, List<RoundView> rounds, BigDecimal myScore, BigDecimal maxScore,
                                List<RoundScoreView> myRounds, GhostView ghost, String result,
                                boolean ranked, String inviteCode, boolean ready, OpponentView opponent,
                                LanguageView language, boolean finishedRound) {
    }

    @Transactional(readOnly = true)
    public MatchSnapshot load(UUID matchId, long userId) {
        MatchEntity match = matches.findById(matchId).orElseThrow();
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        MatchScoring.RoundTimes times = scoring.times(matchId, match.getFinishedAt());

        List<RoundView> rounds = new ArrayList<>();
        times.starts().keySet().stream().sorted().forEach(number -> rounds.add(new RoundView(number,
                kit.round(number).title(), times.starts().get(number), times.ends().get(number))));
        RoundView current = rounds.stream()
                .filter(round -> match.getCurrentRound() != null && round.number() == match.getCurrentRound())
                .findFirst().orElse(null);

        List<MatchScoring.RoundOutcome> outcomes = scoring.outcomes(matchId, userId, kit, times.starts(), times.closes());
        List<RoundScoreView> myRounds = outcomes.stream()
                .filter(outcome -> times.starts().containsKey(outcome.round()))
                .map(outcome -> new RoundScoreView(outcome.round(), outcome.score().displayPoints(), outcome.evaluation()))
                .toList();

        // result é NULL até a partida terminar (e findFirst() não aceita elemento nulo).
        List<String> results = jdbc.queryForList("SELECT result FROM match_players WHERE match_id = ? AND user_id = ?",
                String.class, matchId, userId);
        String result = results.isEmpty() ? null : results.getFirst();
        boolean finished = match.getState() == MatchState.FINISHED;
        GhostView ghost = match.getGhostRunId() == null ? null : ghostView(match.getGhostRunId(), finished);

        boolean created = match.getState() == MatchState.CREATED;
        Boolean ready = jdbc.queryForObject("SELECT ready_at IS NOT NULL FROM match_players WHERE match_id = ? AND user_id = ?",
                Boolean.class, matchId, userId);

        return new MatchSnapshot(match.getId(), kit.id(), kit.version(), kit.title(), match.getMode(), match.getTier(),
                match.getState().name(), match.getCurrentRound(), kit.rounds().size(), clock.instant(), current, rounds,
                MatchScoring.finalScore(outcomes), kit.maxScore(), myRounds, ghost, result,
                match.isRanked(), created ? match.getInviteCode() : null, Boolean.TRUE.equals(ready),
                opponent(match, userId, kit, times),
                new LanguageView(match.getLanguage().id(), match.getLanguage().label(), match.getLanguage().mainFile(), extensions(kit, match)),
                match.getCurrentRound() != null && Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT coalesce(finished_round, 0) >= ? FROM match_players WHERE match_id = ? AND user_id = ?",
                        Boolean.class, match.getCurrentRound(), matchId, userId)));
    }

    /** O que o zip aceita: as da linguagem e as do kit. */
    private static List<String> extensions(Kit kit, MatchEntity match) {
        return java.util.stream.Stream.concat(match.getLanguage().extensions().stream(), kit.limits().allowedExtensions().stream())
                .distinct().sorted().toList();
    }

    private OpponentView opponent(MatchEntity match, long userId, Kit kit, MatchScoring.RoundTimes times) {
        return jdbc.query("""
                SELECT p.user_id, u.display_name, p.ready_at IS NOT NULL AS ready, p.result,
                       coalesce(p.finished_round, 0) >= coalesce(?, 99) AS finished
                FROM match_players p JOIN users u ON u.id = p.user_id
                WHERE p.match_id = ? AND p.user_id <> ?
                """, (rs, n) -> {
            List<RoundScore> closed = scoring.outcomes(match.getId(), rs.getLong("user_id"), kit, times.starts(), times.closes())
                    .stream().filter(outcome -> times.closes().containsKey(outcome.round()))
                    .map(MatchScoring.RoundOutcome::score).toList();
            return new OpponentView(rs.getString("display_name"), rs.getBoolean("ready"),
                    ScoreCalculator.finalScore(closed), rs.getString("result"), rs.getBoolean("finished"));
        }, match.getCurrentRound(), match.getId(), userId).stream().findFirst().orElse(null);
    }

    private GhostView ghostView(long ghostRunId, boolean finished) {
        GhostService.Ghost ghost = ghosts.load(ghostRunId);
        return new GhostView(ghost.displayName(), ghost.synthetic(), finished ? ghost.finalScore() : null,
                ghost.events().stream()
                        .map(e -> new GhostEventView(e.round(), e.at_seconds(), e.passed(), e.total(), e.score()))
                        .toList());
    }
}
