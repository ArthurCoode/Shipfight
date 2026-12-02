package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.events.MatchEventBus;
import io.github.arthurcoode.arena.api.security.AuditLog;
import io.github.arthurcoode.arena.api.security.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Seção 14.3 e 14.4. */
@RestController
@RequestMapping("/api/matches")
public class MatchController {

    private final MatchService service;
    private final MatchSnapshots snapshots;
    private final MatchEventBus bus;

    public MatchController(MatchService service, MatchSnapshots snapshots, MatchEventBus bus) {
        this.service = service;
        this.snapshots = snapshots;
        this.bus = bus;
    }

    public record CreateMatchRequest(@NotBlank String kitId, @NotNull Tier tier, @NotNull MatchMode mode, String language) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> create(@AuthenticationPrincipal ArenaUser user, @Valid @RequestBody CreateMatchRequest request,
                                    HttpServletRequest http) {
        UUID id = service.create(user, request.kitId(), request.tier(), request.mode(), request.language());
        AuditLog.record("match_created", user.id(), ClientIp.of(http), "match=" + id + " mode=" + request.mode());
        return Map.of("matchId", id);
    }

    /** Histórico: {@code GET /api/matches?mine=true} (no MVP, a lista é sempre do próprio usuário). */
    @GetMapping
    public List<MatchService.HistoryItem> history(@AuthenticationPrincipal ArenaUser user) {
        return service.history(user);
    }

    @PostMapping("/{id}/start")
    public MatchSnapshots.MatchSnapshot start(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id,
                                              HttpServletRequest http) {
        MatchSnapshots.MatchSnapshot snapshot = service.start(user, id);
        AuditLog.record("match_start", user.id(), ClientIp.of(http), "match=" + id + " state=" + snapshot.state());
        return snapshot;
    }

    @PostMapping("/{id}/rounds/{round}/finish")
    public MatchSnapshots.MatchSnapshot finish(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id, @PathVariable int round,
                                               HttpServletRequest http) {
        MatchSnapshots.MatchSnapshot snapshot = service.finishRound(user, id, round);
        AuditLog.record("round_finished", user.id(), ClientIp.of(http), "match=" + id + " round=" + round);
        return snapshot;
    }

    @PostMapping("/{id}/abandon")
    public MatchSnapshots.MatchSnapshot abandon(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id,
                                                HttpServletRequest http) {
        MatchSnapshots.MatchSnapshot snapshot = service.abandon(user, id);
        AuditLog.record("match_abandoned", user.id(), ClientIp.of(http), "match=" + id);
        return snapshot;
    }

    @GetMapping("/{id}")
    public MatchSnapshots.MatchSnapshot snapshot(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id) {
        return service.snapshot(user, id);
    }

    @GetMapping("/{id}/result")
    public MatchService.MatchResult result(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id) {
        return service.result(user, id);
    }

    /**
     * Eventos da partida (SSE, seção 14.4). Ao conectar, recebe {@code match.state} com o snapshot
     * completo; depois, um evento a cada mudança. Autenticado pela sessão: o EventSource do
     * navegador manda o cookie sozinho (ADR 0004).
     */
    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id) throws IOException {
        service.loadForPlayer(user, id);
        SseEmitter emitter = bus.subscribe(id, user.id());
        emitter.send(SseEmitter.event().name("match.state").data(snapshots.load(id, user.id()), MediaType.APPLICATION_JSON));
        return emitter;
    }

    @GetMapping(value = "/{id}/rounds/{round}/spec", produces = "text/markdown;charset=UTF-8")
    public String spec(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id, @PathVariable int round) {
        return service.roundSpec(user, id, round);
    }

    @GetMapping("/{id}/rounds/{round}/public-tests")
    public ResponseEntity<String> publicTests(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id,
                                              @PathVariable int round) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/jsonl;charset=UTF-8"))
                .body(service.publicTests(user, id, round));
    }
}
