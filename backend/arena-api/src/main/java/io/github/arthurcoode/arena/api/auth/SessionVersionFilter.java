package io.github.arthurcoode.arena.api.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Derruba sessões antigas. O login guarda na sessão a {@code session_version} do usuário; trocar a
 * senha, redefini-la ou excluir a conta incrementa esse número, e toda sessão aberta com o número
 * velho vira 401 na requisição seguinte. Sem isso, quem roubou uma sessão continuaria dentro.
 *
 * <p>Custa uma consulta pela chave primária por requisição, limitada a 30 por minuto por usuário.
 */
public final class SessionVersionFilter extends OncePerRequestFilter {

    static final String ATTRIBUTE = "arena.sessionVersion";

    private final JdbcTemplate jdbc;

    public SessionVersionFilter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof ArenaUser user) {
            HttpSession session = request.getSession(false);
            Object known = session == null ? null : session.getAttribute(ATTRIBUTE);
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT session_version, deleted_at FROM users WHERE id = ?", user.id());
            boolean gone = rows.isEmpty() || rows.getFirst().get("deleted_at") != null;
            int current = gone ? -1 : ((Number) rows.getFirst().get("session_version")).intValue();
            // Sem atributo (sessão de antes desta mudança, ou testes): vale a versão inicial, 0.
            int mine = known instanceof Integer v ? v : 0;
            if (gone || current != mine) {
                if (session != null) {
                    session.invalidate();
                }
                SecurityContextHolder.clearContext();
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
