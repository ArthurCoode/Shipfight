package io.github.arthurcoode.arena.api.repo;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.api.error.TooManyRequestsException;
import io.github.arthurcoode.arena.api.match.MatchEntity;
import io.github.arthurcoode.arena.api.match.MatchService;
import io.github.arthurcoode.arena.api.security.AuditLog;
import io.github.arthurcoode.arena.api.security.ClientIp;
import io.github.arthurcoode.arena.api.security.RateLimiter;
import io.github.arthurcoode.arena.api.submission.SubmissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Envio por repositório Git (ADR 0032): o jogador cola o link uma vez e, a cada envio, o
 * servidor busca o commit atual. O .zip continua valendo, pelo {@code SubmissionController}.
 */
@RestController
public class RepoController {

    private final RepoFetcher fetcher;
    private final SubmissionService submissions;
    private final MatchService matches;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    /** Cada chamada sai para a internet: um teto próprio, além do de envios. */
    private final RateLimiter downloads;

    public RepoController(RepoFetcher fetcher, SubmissionService submissions, MatchService matches, JdbcTemplate jdbc, Clock clock) {
        this.fetcher = fetcher;
        this.submissions = submissions;
        this.matches = matches;
        this.jdbc = jdbc;
        this.clock = clock;
        this.downloads = new RateLimiter(clock, 12, Duration.ofMinutes(1));
    }

    public record RepoRequest(@NotBlank @Size(max = 300) String url) {
    }

    public record RepoCheck(String repo, String commit, int files, int skipped) {
    }

    public record RepoSent(long submissionId, String commit) {
    }

    /** Antes da partida: o link funciona, o repositório é público e tem o arquivo principal na raiz? */
    @PostMapping("/api/matches/{matchId}/repo-check")
    public RepoCheck check(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID matchId,
                           @Valid @RequestBody RepoRequest request) {
        MatchEntity match = matches.loadForPlayer(user, matchId);
        RepoRef ref = parse(request.url());
        Fetched fetched = fetch(user, ref, match);
        return new RepoCheck(ref.url(), fetched.archive().commit(), fetched.packed().files(), fetched.packed().skipped());
    }

    @PostMapping("/api/matches/{matchId}/rounds/{round}/submissions/repo")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RepoSent submit(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID matchId, @PathVariable int round,
                           @Valid @RequestBody RepoRequest request, HttpServletRequest http) {
        return send(user, matchId, round, request, http, false);
    }

    @PostMapping("/api/matches/{matchId}/rounds/{round}/practice/repo")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RepoSent practice(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID matchId, @PathVariable int round,
                             @Valid @RequestBody RepoRequest request, HttpServletRequest http) {
        return send(user, matchId, round, request, http, true);
    }

    private RepoSent send(ArenaUser user, UUID matchId, int round, RepoRequest request, HttpServletRequest http, boolean practice) {
        // O prazo vale pelo instante em que o pedido chegou, não pelo fim do download.
        Instant receivedAt = clock.instant();
        String event = practice ? "practice" : "submission";
        String context = "match=" + matchId + " round=" + round + " source=repo code=";
        try {
            MatchEntity match = matches.loadForPlayer(user, matchId);
            RepoRef ref = parse(request.url());
            Fetched fetched = fetch(user, ref, match);
            long id = submissions.submit(user, matchId, round, fetched.packed().zip(), receivedAt, practice);
            jdbc.update("UPDATE submissions SET source_repo = ?, source_commit = ? WHERE id = ?",
                    ref.url(), fetched.archive().commit(), id);
            AuditLog.record(event, user.id(), ClientIp.of(http), context + "ACCEPTED id=" + id + " commit=" + fetched.archive().commit());
            return new RepoSent(id, fetched.archive().commit());
        } catch (ApiException e) {
            AuditLog.record(event, user.id(), ClientIp.of(http), context + e.code());
            throw e;
        }
    }

    private record Fetched(RepoFetcher.Archive archive, RepoPackager.Packed packed) {
    }

    private Fetched fetch(ArenaUser user, RepoRef ref, MatchEntity match) {
        String key = "u" + user.id();
        if (!downloads.tryAcquire(key)) {
            throw new TooManyRequestsException("RATE_LIMITED", "muitos envios por repositório; aguarde", downloads.retryAfterSeconds(key));
        }
        try {
            RepoFetcher.Archive archive = fetcher.fetch(ref);
            return new Fetched(archive, RepoPackager.pack(archive.zip(), match.getLanguage()));
        } catch (RepoFetcher.RepoException e) {
            HttpStatus status = e.code().equals("REPO_UNAVAILABLE") ? HttpStatus.BAD_GATEWAY : HttpStatus.UNPROCESSABLE_ENTITY;
            throw new ApiException(status, e.code(), e.getMessage());
        }
    }

    private static RepoRef parse(String url) {
        try {
            return RepoRef.parse(url);
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_REPO_URL", e.getMessage());
        }
    }
}
