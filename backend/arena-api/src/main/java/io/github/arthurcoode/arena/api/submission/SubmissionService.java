package io.github.arthurcoode.arena.api.submission;

import io.github.arthurcoode.arena.api.ArenaProperties;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.api.kit.KitCatalog;
import io.github.arthurcoode.arena.api.match.MatchEntity;
import io.github.arthurcoode.arena.api.match.MatchPlayerEntity;
import io.github.arthurcoode.arena.api.match.MatchPlayerRepository;
import io.github.arthurcoode.arena.api.match.MatchRepository;
import io.github.arthurcoode.arena.api.match.MatchRoundEntity;
import io.github.arthurcoode.arena.api.match.MatchRoundRepository;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.core.kit.TreeHash;
import io.github.arthurcoode.arena.core.match.MatchState;
import io.github.arthurcoode.arena.core.submission.SubmissionExtractor;
import io.github.arthurcoode.arena.core.submission.SubmissionRejectedException;
import io.github.arthurcoode.arena.api.events.MatchChanged;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Recebe uma submissão (seção 6.2, passos 1–3). Ordem das checagens:
 * <ol>
 *   <li>o usuário é jogador da partida (senão 404), com lock na linha dele;</li>
 *   <li>a rodada já começou (senão 409, não grava);</li>
 *   <li><b>prazo</b>, pelo relógio do servidor no recebimento: vencido → grava LATE, 409;</li>
 *   <li>a rodada é a atual e a partida está ativa (senão 409, não grava);</li>
 *   <li>limite de 10 tentativas na rodada (senão 429, não grava);</li>
 *   <li>validação do zip, a mesma do runner (seção 11.3): inválido → grava REJECTED, 422;</li>
 *   <li>grava ACCEPTED, cancela jobs pendentes anteriores e cria o job, <b>na mesma transação</b>.</li>
 * </ol>
 * A API responde 202 sem esperar a avaliação: quem avalia é o worker.
 */
@Service
public class SubmissionService {

    private static final List<SubmissionEntity.Status> COUNTED =
            List.of(SubmissionEntity.Status.ACCEPTED, SubmissionEntity.Status.REJECTED);

    private final MatchPlayerRepository players;
    private final MatchRepository matches;
    private final MatchRoundRepository rounds;
    private final SubmissionRepository submissions;
    private final KitCatalog catalog;
    private final ArenaProperties properties;
    private final SubmissionExtractor extractor = new SubmissionExtractor();
    private final ApplicationEventPublisher events;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public SubmissionService(MatchPlayerRepository players, MatchRepository matches, MatchRoundRepository rounds,
                             SubmissionRepository submissions, KitCatalog catalog, ArenaProperties properties,
                             ApplicationEventPublisher events, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.players = players;
        this.matches = matches;
        this.rounds = rounds;
        this.submissions = submissions;
        this.catalog = catalog;
        this.properties = properties;
        this.events = events;
    }

    /**
     * {@code noRollbackFor}: LATE e REJECTED respondem com erro, mas a linha PRECISA ficar
     * gravada (auditoria). Sem isso, lançar a exceção desfaria o INSERT.
     *
     * @param receivedAt instante de recebimento pelo servidor (o relógio do cliente é ignorado)
     */
    @Transactional(noRollbackFor = ApiException.class)
    public long submit(ArenaUser user, UUID matchId, int round, byte[] content, Instant receivedAt) {
        return submit(user, matchId, round, content, receivedAt, false);
    }

    /** Máximo de testes de prática por rodada: o sandbox é caro. */
    static final int MAX_PRACTICE = 20;

    /**
     * @param practice teste com os casos PÚBLICOS (seção 10.3): não pontua, não conta nas 10
     *                 tentativas, não cancela o envio que vale ponto e vai para o fim da fila.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public long submit(ArenaUser user, UUID matchId, int round, byte[] content, Instant receivedAt, boolean practice) {
        players.lockById(new MatchPlayerEntity.Id(matchId, user.id()))
                .orElseThrow(() -> ApiException.notFound("MATCH_NOT_FOUND", "partida não encontrada"));
        MatchEntity match = matches.findById(matchId)
                .orElseThrow(() -> ApiException.notFound("MATCH_NOT_FOUND", "partida não encontrada"));
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();

        MatchRoundEntity roundRow = rounds.findById(new MatchRoundEntity.Id(matchId, round))
                .orElseThrow(() -> ApiException.conflict("ROUND_NOT_STARTED", "a rodada " + round + " não começou"));
        String sha256 = TreeHash.sha256(content);

        if (practice && (receivedAt.isAfter(roundRow.getEndsAt()) || match.getState() != MatchState.ROUND_ACTIVE)) {
            throw ApiException.conflict("ROUND_NOT_ACTIVE", "a rodada " + round + " não está aberta para testes");
        }
        if (receivedAt.isAfter(roundRow.getEndsAt())) {
            // As atrasadas também têm teto: cada uma guarda o zip, e sem ele encheriam o banco.
            long late = submissions.countByMatchIdAndUserIdAndRoundNumberAndStatusIn(matchId, user.id(), round,
                    List.of(SubmissionEntity.Status.LATE));
            if (late < properties.maxSubmissionsPerRound()) {
                submissions.save(new SubmissionEntity(matchId, user.id(), round, SubmissionEntity.Status.LATE, null,
                        sha256, content, receivedAt));
            }
            throw ApiException.conflict("SUBMISSION_LATE", "o prazo da rodada " + round + " terminou em "
                    + roundRow.getEndsAt());
        }
        // Recebida ANTES do prazo vale, mesmo que o agendador já tenha fechado a rodada enquanto
        // esta requisição era processada (ROUND_EVALUATING da mesma rodada). O intervalo de 10 s
        // antes da próxima rodada existe para isso.
        Integer finished = jdbc.queryForObject("SELECT finished_round FROM match_players WHERE match_id = ? AND user_id = ?",
                Integer.class, matchId, user.id());
        if (finished != null && finished >= round) {
            throw ApiException.conflict("ROUND_FINISHED", "você já concluiu a rodada " + round);
        }
        boolean openState = match.getState() == MatchState.ROUND_ACTIVE || match.getState() == MatchState.ROUND_EVALUATING;
        if (!openState || match.getCurrentRound() == null || match.getCurrentRound() != round) {
            throw ApiException.conflict("ROUND_NOT_ACTIVE", "a rodada " + round + " não está aberta para submissões");
        }
        long attempts = submissions.countByMatchIdAndUserIdAndRoundNumberAndStatusIn(matchId, user.id(), round,
                practice ? List.of(SubmissionEntity.Status.PRACTICE) : COUNTED);
        if (attempts >= (practice ? MAX_PRACTICE : properties.maxSubmissionsPerRound())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "SUBMISSION_LIMIT",
                    "limite de " + (practice ? MAX_PRACTICE + " testes" : properties.maxSubmissionsPerRound() + " submissões") + " nesta rodada");
        }

        try {
            validate(content, kit, match.getLanguage());
        } catch (SubmissionRejectedException rejected) {
            if (practice) { // teste não vale ponto: não precisa ficar gravado para auditoria
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SUBMISSION_REJECTED", rejected.getMessage());
            }
            submissions.save(new SubmissionEntity(matchId, user.id(), round, SubmissionEntity.Status.REJECTED,
                    rejected.code(), sha256, content, receivedAt));
            ApiException error = new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SUBMISSION_REJECTED",
                    rejected.getMessage());
            throw error;
        }

        SubmissionEntity accepted = submissions.save(new SubmissionEntity(matchId, user.id(), round,
                practice ? SubmissionEntity.Status.PRACTICE : SubmissionEntity.Status.ACCEPTED, null, sha256, content, receivedAt));
        submissions.flush();
        submissions.cancelPendingJobs(matchId, user.id(), round, accepted.getId(), receivedAt);
        submissions.enqueue(accepted.getId(), receivedAt, practice ? 1 : 0);
        events.publishEvent(MatchChanged.toPlayer(matchId, user.id(), "submission.received",
                Map.of("submissionId", accepted.getId(), "round", round, "status", practice ? "PRACTICE" : "ACCEPTED")));
        return accepted.getId();
    }

    /** Extrai numa pasta temporária só para validar; nada é executado aqui. */
    private void validate(byte[] content, Kit kit, Language language) {
        Path temp = null;
        try {
            temp = Files.createTempDirectory("arena-validate-");
            extractor.extract(content, kit.limits(), language, temp.resolve("submission"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteQuietly(temp);
        }
    }

    private static void deleteQuietly(Path root) {
        if (root == null) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException ignored) {
            // pasta temporária: o sistema limpa depois
        }
    }
}
