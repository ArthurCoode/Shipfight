package io.github.arthurcoode.arena.api.error;

import org.springframework.http.HttpStatus;

/**
 * Erro de negócio com status HTTP e um {@code code} estável para o front-end tratar
 * (ex.: SUBMISSION_LATE). Vira um Problem Details (RFC 7807) no {@link ApiExceptionHandler}.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static ApiException notFound(String code, String detail) {
        return new ApiException(HttpStatus.NOT_FOUND, code, detail);
    }

    public static ApiException conflict(String code, String detail) {
        return new ApiException(HttpStatus.CONFLICT, code, detail);
    }
}
