package io.github.arthurcoode.arena.api.events;

import java.util.UUID;

/**
 * Algo mudou numa partida. Publicado DENTRO da transação; entregue ao SSE só DEPOIS do commit
 * ({@link MatchEventRelay}). Assim o navegador nunca vê um estado que acabou desfeito.
 *
 * @param event   nome do evento SSE (seção 14.4), ex.: "round.started"
 * @param userId  quem recebe; {@code null} = todos os jogadores. O que é de um jogador (submissão,
 *                avaliação, placar) NUNCA vai com null: no duelo o adversário receberia.
 * @param payload dados do evento; {@code null} = só o snapshot ({@code match.state})
 */
public record MatchChanged(UUID matchId, Long userId, String event, Object payload) {

    public static MatchChanged state(UUID matchId) {
        return new MatchChanged(matchId, null, null, null);
    }

    public static MatchChanged toAll(UUID matchId, String event, Object payload) {
        return new MatchChanged(matchId, null, event, payload);
    }

    public static MatchChanged toPlayer(UUID matchId, long userId, String event, Object payload) {
        return new MatchChanged(matchId, userId, event, payload);
    }
}
