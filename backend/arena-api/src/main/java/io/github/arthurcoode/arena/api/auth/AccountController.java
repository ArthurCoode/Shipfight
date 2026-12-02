package io.github.arthurcoode.arena.api.auth;

import io.github.arthurcoode.arena.api.events.MatchEventBus;
import io.github.arthurcoode.arena.api.security.AuditLog;
import io.github.arthurcoode.arena.api.security.ClientIp;
import io.github.arthurcoode.arena.api.security.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/** Conta, senha e relatos (ADR 0031). */
@RestController
public class AccountController {

    private final AccountService accounts;
    private final MatchEventBus bus;
    private final boolean inviteOnly;
    private final RateLimiter resets;
    private final RateLimiter reports;

    public AccountController(AccountService accounts, MatchEventBus bus, Clock clock,
                             @Value("${arena.registration.invite-only:false}") boolean inviteOnly) {
        this.accounts = accounts;
        this.bus = bus;
        this.inviteOnly = inviteOnly;
        this.resets = new RateLimiter(clock, 10, Duration.ofHours(1));
        this.reports = new RateLimiter(clock, 10, Duration.ofHours(1));
    }

    /** O frontend precisa saber se mostra o campo de convite. */
    @GetMapping("/api/auth/config")
    public Map<String, Object> config() {
        return accounts.config(inviteOnly);
    }

    public record ResetRequest(@NotBlank String token, @NotBlank String password) {
    }

    @PostMapping("/api/auth/password-reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody ResetRequest request, HttpServletRequest http) {
        limit(resets, ClientIp.of(http));
        accounts.resetPassword(request.token(), request.password());
        AuditLog.record("password_reset", null, ClientIp.of(http), "");
    }

    public record PasswordRequest(@NotBlank String current, @NotBlank String password) {
    }

    @PostMapping("/api/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void password(@AuthenticationPrincipal ArenaUser user, @Valid @RequestBody PasswordRequest request,
                         HttpServletRequest http) {
        accounts.changePassword(user.id(), request.current(), request.password());
        // As OUTRAS sessões caem; esta continua, com a versão nova.
        Object version = http.getSession().getAttribute(SessionVersionFilter.ATTRIBUTE);
        http.getSession().setAttribute(SessionVersionFilter.ATTRIBUTE, (version instanceof Integer v ? v : 0) + 1);
        AuditLog.record("password_changed", user.id(), ClientIp.of(http), "");
    }

    public record DeleteRequest(@NotBlank String password) {
    }

    @DeleteMapping("/api/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal ArenaUser user, @Valid @RequestBody DeleteRequest request,
                       HttpServletRequest http) {
        accounts.delete(user.id(), request.password());
        bus.disconnect(user.id());
        http.getSession().invalidate();
        SecurityContextHolder.clearContext();
        AuditLog.record("account_deleted", user.id(), ClientIp.of(http), "");
    }

    public record ReportRequest(@NotBlank @Size(max = 2000) String message, @Size(max = 200) String page, UUID matchId) {
    }

    @PostMapping("/api/reports")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> report(@AuthenticationPrincipal ArenaUser user, @Valid @RequestBody ReportRequest request,
                                    HttpServletRequest http) {
        limit(reports, "u" + user.id());
        long id = accounts.report(user.id(), request.matchId(), request.page() == null ? "" : request.page(), request.message());
        AuditLog.record("report", user.id(), ClientIp.of(http), "report=" + id);
        return Map.of("id", id);
    }

    private static void limit(RateLimiter limiter, String key) {
        if (!limiter.tryAcquire(key)) {
            throw new io.github.arthurcoode.arena.api.error.TooManyRequestsException("RATE_LIMITED",
                    "muitas tentativas; aguarde", limiter.retryAfterSeconds(key));
        }
    }
}
