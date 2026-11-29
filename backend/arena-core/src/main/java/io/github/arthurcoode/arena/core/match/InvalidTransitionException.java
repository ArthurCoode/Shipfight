package io.github.arthurcoode.arena.core.match;

import io.github.arthurcoode.arena.core.ArenaException;

/** Evento que não faz sentido no estado atual (ex.: START numa partida já terminada). */
public class InvalidTransitionException extends ArenaException {

    public InvalidTransitionException(MatchStatus from, MatchEvent event) {
        super("transição inválida: " + event + " em " + from.state()
                + (from.currentRound() > 0 ? "(" + from.currentRound() + ")" : ""));
    }
}
