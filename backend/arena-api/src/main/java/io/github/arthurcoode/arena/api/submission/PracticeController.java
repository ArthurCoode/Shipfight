package io.github.arthurcoode.arena.api.submission;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.api.feedback.FeedbackService;
import io.github.arthurcoode.arena.api.kit.KitCatalog;
import io.github.arthurcoode.arena.api.match.MatchEntity;
import io.github.arthurcoode.arena.api.match.MatchService;
import io.github.arthurcoode.arena.api.security.AuditLog;
import io.github.arthurcoode.arena.api.security.ClientIp;
import io.github.arthurcoode.arena.core.kit.Kit;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Testar antes de enviar (seção 10.3, ADR 0031): roda os testes PÚBLICOS das rodadas 1..N no
 * sandbox, pela mesma fila. Como os casos já são do jogador, a resposta mostra tudo.
 */
@RestController
@RequestMapping("/api/matches/{matchId}/rounds/{round}/practice")
public class PracticeController {

    private final SubmissionService service;
    private final SubmissionQueries queries;
    private final MatchService matches;
    private final KitCatalog catalog;
    private final FeedbackService feedback;
    private final Clock clock;

    public PracticeController(SubmissionService service, SubmissionQueries queries, MatchService matches, KitCatalog catalog,
                              FeedbackService feedback, Clock clock) {
        this.service = service;
        this.queries = queries;
        this.matches = matches;
        this.catalog = catalog;
        this.feedback = feedback;
        this.clock = clock;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, Long> practice(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID matchId, @PathVariable int round,
                                      @RequestPart("file") MultipartFile file, HttpServletRequest http) throws IOException {
        Instant receivedAt = clock.instant();
        try {
            long id = service.submit(user, matchId, round, file.getBytes(), receivedAt, true);
            AuditLog.record("practice", user.id(), ClientIp.of(http), "match=" + matchId + " round=" + round + " id=" + id);
            return Map.of("submissionId", id);
        } catch (ApiException e) {
            AuditLog.record("practice", user.id(), ClientIp.of(http), "match=" + matchId + " round=" + round + " code=" + e.code());
            throw e;
        }
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<SubmissionQueries.PracticeView> mine(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID matchId,
                                                     @PathVariable int round) {
        MatchEntity match = matches.loadForPlayer(user, matchId);
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        return queries.practice(matchId, user.id(), round, feedback.practice(kit, round));
    }
}
