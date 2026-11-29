package io.github.arthurcoode.arena.core.match;

/** Estados da partida (seção 12.1). */
public enum MatchState {
    CREATED,
    ROUND_ACTIVE,
    ROUND_EVALUATING,
    FINISHED,
    ABANDONED;

    public boolean isTerminal() {
        return this == FINISHED || this == ABANDONED;
    }
}
