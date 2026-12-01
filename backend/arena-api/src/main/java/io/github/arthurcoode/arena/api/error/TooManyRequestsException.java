package io.github.arthurcoode.arena.api.error;

import org.springframework.http.HttpStatus;

/** 429 com {@code Retry-After}. */
public class TooManyRequestsException extends ApiException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(String code, String detail, long retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, code, detail);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
