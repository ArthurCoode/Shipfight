package io.github.arthurcoode.arena.api.events;

import java.util.UUID;

/**
 * Algo mudou numa partida. Publicado DENTRO da transação; entregue ao SSE só DEPOIS do commit
 * ({@link MatchEventRelay}). Assim o navegador nunca vê um estado que acabou desfeito.
 *
 * @param event   nome do evento SSE (seção 14.4), ex.: "round.started"
 * @param payload dados do evento; {@code null} = só o snapshot ({@code match.state})
 */
public record MatchChanged(UUID matchId, String event, Object payload) {

    public static MatchChanged state(UUID matchId) {
        return new MatchChanged(matchId, null, null);
    }
}
