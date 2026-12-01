package io.github.arthurcoode.arena.api.security;

import io.github.arthurcoode.arena.api.ApiTestSupport.MutableClock;
import io.github.arthurcoode.arena.api.error.TooManyRequestsException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateLimiterTest {

    private final MutableClock clock = new MutableClock();

    @Test
    void esgotaERepoeComOTempo() {
        RateLimiter limiter = new RateLimiter(clock, 30, Duration.ofMinutes(1));
        for (int i = 0; i < 30; i++) {
            assertThat(limiter.tryAcquire("a")).isTrue();
        }
        assertThat(limiter.tryAcquire("a")).isFalse();
        assertThat(limiter.tryAcquire("b")).as("cada chave tem a sua cota").isTrue();
        assertThat(limiter.retryAfterSeconds("a")).isEqualTo(2);
        clock.advance(Duration.ofSeconds(2));
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isFalse();
    }

    @Test
    void naoAcumulaAlemDaCapacidadeNemComRelogioParaTras() {
        RateLimiter limiter = new RateLimiter(clock, 2, Duration.ofMinutes(1));
        limiter.tryAcquire("a");
        clock.advance(Duration.ofDays(1));
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isTrue();
        clock.advance(Duration.ofDays(-1));
        assertThat(limiter.tryAcquire("a")).isFalse();
    }

    @Test
    void memoriaLimitada() {
        RateLimiter limiter = new RateLimiter(clock, 1, Duration.ofMinutes(1));
        for (int i = 0; i < RateLimiter.MAX_KEYS + 100; i++) {
            limiter.tryAcquire("k" + i);
        }
        assertThat(limiter.size()).isEqualTo(RateLimiter.MAX_KEYS);
    }

    @Test
    void ipv6ContaPorRede64() {
        assertThat(ClientIp.key("2001:db8:1:2::1")).isEqualTo(ClientIp.key("2001:db8:1:2:ffff::9"));
        assertThat(ClientIp.key("2001:db8:1:2::1")).isNotEqualTo(ClientIp.key("2001:db8:1:3::1"));
        assertThat(ClientIp.key("::ffff:10.0.0.1")).isEqualTo("10.0.0.1");
        assertThat(ClientIp.key("10.0.0.1")).isEqualTo("10.0.0.1");
    }

    private final LoginGuard guard = new LoginGuard(clock, true);

    private void fail(String email, String ip, int times) {
        for (int i = 0; i < times; i++) {
            guard.beforeLogin(email, ip);
        }
    }

    @Test
    void cincoFalhasNaMesmaContaEIp() {
        fail("a@x.dev", "1.1.1.1", 5);
        assertThatThrownBy(() -> guard.beforeLogin(" A@X.DEV ", "1.1.1.1")).isInstanceOf(TooManyRequestsException.class);
        assertThatCode(() -> guard.beforeLogin("a@x.dev", "2.2.2.2"))
                .as("a vítima, em outro IP, continua entrando").doesNotThrowAnyException();
        clock.advance(Duration.ofMinutes(3));
        assertThatCode(() -> guard.beforeLogin("a@x.dev", "1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void umaSenhaEmMuitasContasEsbarraNoIp() {
        for (int i = 0; i < 20; i++) {
            guard.beforeLogin("u" + i + "@x.dev", "1.1.1.1");
        }
        assertThatThrownBy(() -> guard.beforeLogin("novo@x.dev", "1.1.1.1")).isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void ataqueDistribuidoEsbarraNaConta() {
        for (int i = 0; i < 50; i++) {
            guard.beforeLogin("a@x.dev", "10.0.0." + i);
        }
        assertThatThrownBy(() -> guard.beforeLogin("a@x.dev", "10.0.1.1")).isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void sucessoNaoGastaATentativa() {
        for (int i = 0; i < 100; i++) {
            guard.beforeLogin("a@x.dev", "1.1.1.1");
            guard.loginSucceeded("a@x.dev", "1.1.1.1");
        }
        assertThatCode(() -> fail("a@x.dev", "1.1.1.1", 5)).doesNotThrowAnyException();
    }
}
