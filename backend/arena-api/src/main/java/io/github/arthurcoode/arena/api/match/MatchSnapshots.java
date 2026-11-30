package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.ghost.GhostService;
import io.github.arthurcoode.arena.api.kit.KitCatalog;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.match.MatchState;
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
 * evento SSE {@code match.state}. O cliente sempre pode substituir o estado local por ele.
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

    public record MatchSnapshot(UUID id, String kitId, String kitVersion, String kitTitle, MatchMode mode, Tier tier,
                                String state, Integer currentRound, int totalRounds, Instant serverTime,
                                RoundView round, List<RoundView> rounds, BigDecimal myScore, BigDecimal maxScore,
                                List<RoundScoreView> myRounds, GhostView ghost, String result) {
    }

    @Transactional(readOnly = true)
    public MatchSnapshot load(UUID matchId) {
        MatchEntity match = matches.findById(matchId).orElseThrow();
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        MatchScoring.RoundTimes times = scoring.times(matchId, match.getFinishedAt());

        List<RoundView> rounds = new ArrayList<>();
        times.starts().keySet().stream().sorted().forEach(number -> rounds.add(new RoundView(number,
                kit.round(number).title(), times.starts().get(number), times.ends().get(number))));
        RoundView current = rounds.stream()
                .filter(round -> match.getCurrentRound() != null && round.number() == match.getCurrentRound())
                .findFirst().orElse(null);

        Long userId = jdbc.queryForObject("SELECT user_id FROM match_players WHERE match_id = ? LIMIT 1",
                Long.class, matchId);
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

        return new MatchSnapshot(match.getId(), kit.id(), kit.version(), kit.title(), match.getMode(), match.getTier(),
                match.getState().name(), match.getCurrentRound(), kit.rounds().size(), clock.instant(), current, rounds,
                MatchScoring.finalScore(outcomes), kit.maxScore(), myRounds, ghost, result);
    }

    private GhostView ghostView(long ghostRunId, boolean finished) {
        GhostService.Ghost ghost = ghosts.load(ghostRunId);
        return new GhostView(ghost.displayName(), ghost.synthetic(), finished ? ghost.finalScore() : null,
                ghost.events().stream()
                        .map(e -> new GhostEventView(e.round(), e.at_seconds(), e.passed(), e.total(), e.score()))
                        .toList());
    }
}
