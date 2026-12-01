package io.github.arthurcoode.arena.api.submission;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.api.security.AuditLog;
import io.github.arthurcoode.arena.api.security.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import io.github.arthurcoode.arena.api.feedback.FeedbackService;
import io.github.arthurcoode.arena.api.kit.KitCatalog;
import io.github.arthurcoode.arena.api.match.MatchEntity;
import io.github.arthurcoode.arena.api.match.MatchService;
import io.github.arthurcoode.arena.core.kit.Kit;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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

@RestController
@RequestMapping("/api/matches/{matchId}/rounds/{round}/submissions")
public class SubmissionController {

    private final SubmissionService service;
    private final SubmissionQueries queries;
    private final MatchService matches;
    private final KitCatalog catalog;
    private final FeedbackService feedback;
    private final Clock clock;

    public SubmissionController(SubmissionService service, SubmissionQueries queries, MatchService matches,
                                KitCatalog catalog, FeedbackService feedback, Clock clock) {
        this.service = service;
        this.queries = queries;
        this.matches = matches;
        this.catalog = catalog;
        this.feedback = feedback;
        this.clock = clock;
    }

    /**
     * 202 Accepted: a submissão foi aceita na fila, mas ainda não avaliada (seção 6.2).
     *
     * <p>O instante de recebimento é lido na PRIMEIRA linha, antes de qualquer processamento.
     * (O corpo multipart já foi recebido inteiro pelo servidor neste ponto.)
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, Long> submit(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID matchId,
                                    @PathVariable int round, @RequestPart("file") MultipartFile file,
                                    HttpServletRequest http)
            throws IOException {
        Instant receivedAt = clock.instant();
        String context = "match=" + matchId + " round=" + round + " code=";
        try {
            long id = service.submit(user, matchId, round, file.getBytes(), receivedAt);
            AuditLog.record("submission", user.id(), ClientIp.of(http), context + "ACCEPTED id=" + id);
            return Map.of("submissionId", id);
        } catch (ApiException e) {
            AuditLog.record("submission", user.id(), ClientIp.of(http), context + e.code());
            throw e;
        }
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<SubmissionQueries.SubmissionView> mine(@AuthenticationPrincipal ArenaUser user,
                                                       @PathVariable UUID matchId, @PathVariable int round) {
        MatchEntity match = matches.loadForPlayer(user, matchId); // 404 se a partida não for do usuário
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        return queries.forRound(matchId, user.id(), round, feedback.explainer(match, user.id(), kit, round));
    }
}
