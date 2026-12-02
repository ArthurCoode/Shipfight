package io.github.arthurcoode.arena.api.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;

/**
 * 30 requisições por minuto por usuário (seção 11.5), ou 60 por IP sem login. Submissão e SSE têm
 * cota própria: atualizar a tela não pode gastar a ficha de quem vai submeter no último segundo.
 */
public final class RateLimitFilter extends OncePerRequestFilter {

    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final RateLimiter users;
    private final RateLimiter anonymous;
    private final RateLimiter submissions;
    private final RateLimiter streams;
    private final RateLimiter logging;

    public RateLimitFilter(Clock clock) {
        this.users = new RateLimiter(clock, 30, MINUTE);
        this.anonymous = new RateLimiter(clock, 60, MINUTE);
        this.submissions = new RateLimiter(clock, 15, MINUTE);
        this.streams = new RateLimiter(clock, 30, MINUTE);
        this.logging = new RateLimiter(clock, 1, MINUTE);
    }

    /** Fora do limite só o Actuator. Não filtrar por "/api/" aqui: uma variação da URL escaparia. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getServletPath().startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Long userId = authentication != null && authentication.getPrincipal() instanceof ArenaUser user ? user.id() : null;
        String key = userId != null ? "u" + userId : ClientIp.of(request);
        String path = request.getServletPath();
        RateLimiter limiter = userId == null ? anonymous
                : request.getMethod().equals("POST") && (path.endsWith("/submissions") || path.endsWith("/practice") || path.endsWith("/repo")) ? submissions
                : path.endsWith("/events") ? streams
                : users;
        if (limiter.tryAcquire(key)) {
            chain.doFilter(request, response);
            return;
        }
        if (logging.tryAcquire(key)) { // uma linha por minuto: o log não pode virar o alvo
            AuditLog.record("rate_limited", userId, ClientIp.of(request), "");
        }
        response.setStatus(429);
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(limiter.retryAfterSeconds(key)));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        JSON.writeValue(response.getOutputStream(), Map.of("status", 429, "title", "Too Many Requests",
                "code", "RATE_LIMITED", "detail", "muitas requisições; aguarde alguns segundos"));
    }
}
