package io.github.arthurcoode.arena.api.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;

import java.util.function.Supplier;

/**
 * CSRF para SPA, conforme a documentação do Spring Security 6 (no 7 isso vira {@code csrf.spa()}).
 *
 * <ul>
 *   <li>O front lê o cookie {@code XSRF-TOKEN} e manda o valor CRU no header {@code X-XSRF-TOKEN}:
 *       esse valor é validado pelo handler simples.</li>
 *   <li>Tokens renderizados no servidor (atributo da requisição) continuam protegidos contra
 *       BREACH pelo handler XOR.</li>
 *   <li>{@code csrfToken.get()} força o token a ser gerado em toda requisição, para o cookie
 *       existir antes do primeiro POST.</li>
 * </ul>
 */
final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

    private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
    private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
        xor.handle(request, response, csrfToken);
        csrfToken.get();
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
        String header = request.getHeader(csrfToken.getHeaderName());
        return (StringUtils.hasText(header) ? plain : xor).resolveCsrfTokenValue(request, csrfToken);
    }
}
