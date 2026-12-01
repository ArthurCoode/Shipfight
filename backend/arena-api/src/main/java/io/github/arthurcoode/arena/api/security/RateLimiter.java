package io.github.arthurcoode.arena.api.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Token bucket por chave: cada chave tem {@code capacity} fichas, repostas aos poucos ao longo de
 * {@code period}. Em memória: basta para uma instância da API, como a sessão (ADR 0024).
 *
 * <p>A memória é limitada: passando do máximo de chaves, sai a usada há mais tempo. Sem isso, o
 * próprio limitador seria um jeito de derrubar o servidor.
 */
public final class RateLimiter {

    static final int MAX_KEYS = 50_000;

    private static final class Bucket {
        double tokens;
        Instant updated;
    }

    private final Clock clock;
    private final int capacity;
    private final double tokensPerSecond;
    private final Map<String, Bucket> buckets = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
            return size() > MAX_KEYS;
        }
    };

    public RateLimiter(Clock clock, int capacity, Duration period) {
        this.clock = clock;
        this.capacity = capacity;
        this.tokensPerSecond = capacity / (double) period.toSeconds();
    }

    public synchronized boolean tryAcquire(String key) {
        Bucket bucket = refill(key);
        if (bucket.tokens < 1) {
            return false;
        }
        bucket.tokens -= 1;
        return true;
    }

    /** Devolve uma ficha (ex.: a tentativa de login deu certo e não conta como falha). */
    public synchronized void refund(String key) {
        Bucket bucket = refill(key);
        bucket.tokens = Math.min(capacity, bucket.tokens + 1);
    }

    /** Segundos até haver uma ficha (header Retry-After); no mínimo 1. */
    public synchronized long retryAfterSeconds(String key) {
        return Math.max(1, (long) Math.ceil((1 - refill(key).tokens) / tokensPerSecond));
    }

    synchronized int size() {
        return buckets.size();
    }

    private Bucket refill(String key) {
        Instant now = clock.instant();
        Bucket bucket = buckets.get(key);
        if (bucket == null) {
            bucket = new Bucket();
            bucket.tokens = capacity;
            bucket.updated = now;
            buckets.put(key, bucket);
        }
        // Relógio que andou para trás não dá nem tira fichas.
        double elapsed = Math.max(0, Duration.between(bucket.updated, now).toMillis() / 1000.0);
        bucket.tokens = Math.min(capacity, bucket.tokens + elapsed * tokensPerSecond);
        bucket.updated = now;
        return bucket;
    }
}
