package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.api.kit.KitCatalog;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.TestKind;
import io.github.arthurcoode.arena.core.match.MatchEvent;
import io.github.arthurcoode.arena.core.match.MatchStatus;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Casos de uso da partida da Etapa 3: criar, iniciar, desistir, consultar, enunciado e testes
 * públicos. O avanço por prazo (agendador) e o fantasma chegam na Etapa 4.
 */
@Service
public class MatchService {

    private final MatchRepository matches;
    private final MatchPlayerRepository players;
    private final MatchRoundRepository rounds;
    private final KitCatalog catalog;
    private final Clock clock;

    public MatchService(MatchRepository matches, MatchPlayerRepository players, MatchRoundRepository rounds,
                        KitCatalog catalog, Clock clock) {
        this.matches = matches;
        this.players = players;
        this.rounds = rounds;
        this.catalog = catalog;
        this.clock = clock;
    }

    public record RoundView(int number, Instant startsAt, Instant endsAt) {
    }

    /** Snapshot para recarregar a página (seção 14.3). Fantasma e placar chegam na Etapa 4. */
    public record MatchSnapshot(UUID id, String kitId, String kitVersion, MatchMode mode, Tier tier, String state,
                                Integer currentRound, Instant serverTime, RoundView round) {
    }

    @Transactional
    public UUID create(ArenaUser user, String kitId, Tier tier, MatchMode mode) {
        if (mode != MatchMode.SOLO_GHOST) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MODE_NOT_AVAILABLE",
                    "o modo " + mode + " ainda não está disponível (MVP: SOLO_GHOST)");
        }
        KitCatalog.LoadedKit kit = catalog.active(kitId);
        UUID id = UUID.randomUUID();
        matches.save(new MatchEntity(id, kit.versionId(), mode, tier, clock.instant()));
        players.save(new MatchPlayerEntity(id, user.id()));
        return id;
    }

    /** Inicia a rodada 1: o prazo é calculado pelo relógio do servidor, nunca pelo cliente. */
    @Transactional
    public MatchSnapshot start(ArenaUser user, UUID matchId) {
        MatchEntity match = loadForPlayer(user, matchId);
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        MatchStatus next = match.status(kit.rounds().size()).transition(MatchEvent.START);
        Instant now = clock.instant();
        match.apply(next);
        match.markStarted(now);
        rounds.save(new MatchRoundEntity(matchId, 1, now,
                now.plus(Duration.ofSeconds(kit.round(1).durationSeconds()))));
        matches.saveAndFlush(match); // flush aqui: um conflito de @Version vira 409 nesta requisição
        return snapshot(match, kit);
    }

    @Transactional
    public MatchSnapshot abandon(ArenaUser user, UUID matchId) {
        MatchEntity match = loadForPlayer(user, matchId);
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        match.apply(match.status(kit.rounds().size()).transition(MatchEvent.ABANDON));
        match.markFinished(clock.instant());
        players.findById(new MatchPlayerEntity.Id(matchId, user.id())).ifPresent(p -> p.setResult("ABANDONED"));
        matches.saveAndFlush(match);
        return snapshot(match, kit);
    }

    @Transactional(readOnly = true)
    public MatchSnapshot snapshot(ArenaUser user, UUID matchId) {
        MatchEntity match = loadForPlayer(user, matchId);
        return snapshot(match, catalog.byVersionId(match.getKitVersionId()).kit());
    }

    /** Enunciado da rodada: só depois que ela começou (ADR 0015). */
    @Transactional(readOnly = true)
    public String roundSpec(ArenaUser user, UUID matchId, int round) {
        Kit kit = startedRoundKit(user, matchId, round);
        return read(kit.specFile(round));
    }

    /** Testes públicos da rodada: só depois que ela começou (ADR 0015). */
    @Transactional(readOnly = true)
    public String publicTests(ArenaUser user, UUID matchId, int round) {
        Kit kit = startedRoundKit(user, matchId, round);
        return read(kit.testsFile(TestKind.PUBLIC, round));
    }

    /**
     * A partida, se o usuário for jogador dela. Partida de outro usuário responde 404, e não 403,
     * para não confirmar que aquele id existe.
     */
    MatchEntity loadForPlayer(ArenaUser user, UUID matchId) {
        if (!players.existsById(new MatchPlayerEntity.Id(matchId, user.id()))) {
            throw ApiException.notFound("MATCH_NOT_FOUND", "partida não encontrada");
        }
        return matches.findById(matchId).orElseThrow(() -> ApiException.notFound("MATCH_NOT_FOUND", "partida não encontrada"));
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

    private MatchSnapshot snapshot(MatchEntity match, Kit kit) {
        RoundView round = match.getCurrentRound() == null ? null
                : rounds.findById(new MatchRoundEntity.Id(match.getId(), match.getCurrentRound()))
                        .map(r -> new RoundView(r.getNumber(), r.getStartsAt(), r.getEndsAt()))
                        .orElse(null);
        return new MatchSnapshot(match.getId(), kit.id(), kit.version(), match.getMode(), match.getTier(),
                match.getState().name(), match.getCurrentRound(), clock.instant(), round);
    }

    private static String read(java.nio.file.Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
