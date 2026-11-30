package io.github.arthurcoode.arena.core.feedback;

/**
 * Uma mensagem de feedback.
 *
 * @param caseName  caso a que se refere, ou {@code null} quando é sobre a avaliação inteira
 * @param caseRound rodada do caso, ou {@code null}
 */
public record FeedbackMessage(Type type, String caseName, Integer caseRound, String text) {

    /** Categorias, na ordem em que aparecem para o jogador. */
    public enum Type {
        ALL_PASSED,
        REGRESSION,
        TIMEOUT,
        INVALID_OUTPUT,
        CRASHED,
        RUNNER_ABORTED,
        HINT
    }
}
