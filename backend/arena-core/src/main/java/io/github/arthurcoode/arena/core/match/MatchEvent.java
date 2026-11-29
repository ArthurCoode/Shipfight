package io.github.arthurcoode.arena.core.match;

/** O que pode acontecer com uma partida. Quem dispara é sempre o servidor (o relógio é dele). */
public enum MatchEvent {
    /** O jogador iniciou a partida. */
    START,
    /** O prazo da rodada venceu (agendador). */
    ROUND_DEADLINE_REACHED,
    /** A avaliação da última submissão válida terminou. */
    EVALUATION_COMPLETED,
    /** A avaliação não terminou até {@code ends_at + 120 s}; a rodada fecha mesmo assim (ADR 0020). */
    EVALUATION_TIMED_OUT,
    /** O jogador desistiu. */
    ABANDON
}
