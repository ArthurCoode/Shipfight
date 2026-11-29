package io.github.arthurcoode.arena.core.submission;

import io.github.arthurcoode.arena.core.ArenaException;

/**
 * Submissão recusada na validação, ANTES de qualquer execução (seção 11.3).
 *
 * <p>O {@code code} é estável (vai para {@code submissions.reject_reason} na Etapa 3) e é o
 * mesmo do avaliador Python: TOO_LARGE, INVALID_ZIP, INVALID_PATH, SYMLINK, DUPLICATE_ENTRY,
 * EMPTY, MISSING_MAIN, TOO_MANY_FILES, EXTENSION_NOT_ALLOWED, UNCOMPRESSED_TOO_LARGE.
 */
public class SubmissionRejectedException extends ArenaException {

    private final String code;

    public SubmissionRejectedException(String code, String message) {
        super(code + ": " + message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
