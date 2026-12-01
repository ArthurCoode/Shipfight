package io.github.arthurcoode.arena.api.security;

import io.github.arthurcoode.arena.api.error.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Força bruta no login, em três limites de FALHAS a cada 15 min: conta+IP (5, adivinhar a senha de
 * alguém), IP (20, testar uma senha em muitas contas) e conta (50, ataque distribuído). O limite
 * da conta é folgado de propósito: baixo, ele deixaria qualquer um trancar a conta dos outros.
 *
 * <p>A ficha é gasta ANTES de conferir a senha e devolvida no sucesso. Contar só depois deixaria
 * muitas tentativas simultâneas passarem juntas.
 */
@Component
public class LoginGuard {

    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final boolean enabled;
    private final RateLimiter byAccountAndIp;
    private final RateLimiter byIp;
    private final RateLimiter byAccount;
    private final RateLimiter registrations;

    public LoginGuard(Clock clock, @Value("${arena.rate-limit.enabled:true}") boolean enabled) {
        this.enabled = enabled;
        this.byAccountAndIp = new RateLimiter(clock, 5, WINDOW);
        this.byIp = new RateLimiter(clock, 20, WINDOW);
        this.byAccount = new RateLimiter(clock, 50, WINDOW);
        this.registrations = new RateLimiter(clock, 10, Duration.ofHours(1));
    }

    private Map<RateLimiter, String> keys(String email, String ip) {
        String account = email.strip().toLowerCase(Locale.ROOT);
        return Map.of(byAccountAndIp, ip + " " + account, byIp, ip, byAccount, account);
    }

    public void beforeLogin(String email, String ip) {
        if (!enabled) {
            return;
        }
        List<Map.Entry<RateLimiter, String>> acquired = new ArrayList<>();
        for (Map.Entry<RateLimiter, String> entry : keys(email, ip).entrySet()) {
            if (!entry.getKey().tryAcquire(entry.getValue())) {
                acquired.forEach(a -> a.getKey().refund(a.getValue()));
                throw new TooManyRequestsException("TOO_MANY_LOGIN_ATTEMPTS", "muitas tentativas de login; aguarde",
                        entry.getKey().retryAfterSeconds(entry.getValue()));
            }
            acquired.add(entry);
        }
    }

    public void loginSucceeded(String email, String ip) {
        if (enabled) {
            keys(email, ip).forEach(RateLimiter::refund);
        }
    }

    public void beforeRegister(String ip) {
        if (enabled && !registrations.tryAcquire(ip)) {
            throw new TooManyRequestsException("TOO_MANY_REGISTRATIONS", "muitos cadastros deste endereço; aguarde",
                    registrations.retryAfterSeconds(ip));
        }
    }
}
