package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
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

import java.util.Map;
import java.util.UUID;

/** Seção 14.3 (parte da Etapa 3). */
@RestController
@RequestMapping("/api/matches")
public class MatchController {

    private final MatchService service;

    public MatchController(MatchService service) {
        this.service = service;
    }

    public record CreateMatchRequest(@NotBlank String kitId, @NotNull Tier tier, @NotNull MatchMode mode) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> create(@AuthenticationPrincipal ArenaUser user, @Valid @RequestBody CreateMatchRequest request) {
        return Map.of("matchId", service.create(user, request.kitId(), request.tier(), request.mode()));
    }

    @PostMapping("/{id}/start")
    public MatchService.MatchSnapshot start(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id) {
        return service.start(user, id);
    }

    @PostMapping("/{id}/abandon")
    public MatchService.MatchSnapshot abandon(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id) {
        return service.abandon(user, id);
    }

    @GetMapping("/{id}")
    public MatchService.MatchSnapshot snapshot(@AuthenticationPrincipal ArenaUser user, @PathVariable UUID id) {
        return service.snapshot(user, id);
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
