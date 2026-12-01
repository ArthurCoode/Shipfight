package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.security.AuditLog;
import io.github.arthurcoode.arena.api.security.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/** Convites de duelo. O GET só mostra; entrar é POST (pré-visualizar um link não pode ocupar a vaga). */
@RestController
@RequestMapping("/api/duels")
public class DuelController {

    private final DuelService duels;

    public DuelController(DuelService duels) {
        this.duels = duels;
    }

    @GetMapping("/{code}")
    public DuelService.Invite invite(@AuthenticationPrincipal ArenaUser user, @PathVariable String code) {
        return duels.invite(user, code);
    }

    @PostMapping("/{code}/join")
    public Map<String, UUID> join(@AuthenticationPrincipal ArenaUser user, @PathVariable String code,
                                  HttpServletRequest http) {
        UUID id = duels.join(user, code);
        AuditLog.record("duel_joined", user.id(), ClientIp.of(http), "match=" + id);
        return Map.of("matchId", id);
    }
}
