package io.github.arthurcoode.arena.api.events;

import io.github.arthurcoode.arena.api.error.TooManyRequestsException;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * As conexões SSE abertas, por partida e jogador (seção 14.4).
 *
 * <p>O SSE é uma OTIMIZAÇÃO, não a fonte da verdade: se um evento se perder (conexão caiu,
 * instância diferente da API), o cliente se recupera com {@code GET /api/matches/{id}}.
 * Por isso este barramento é só em memória.
 */
@Component
public class MatchEventBus {

    /** O navegador reconecta sozinho quando a conexão expira (EventSource). */
    private static final Duration EMITTER_TIMEOUT = Duration.ofMinutes(30);

    private record Connection(long userId, SseEmitter emitter) {
    }

    private final Map<UUID, List<Connection>> connections = new ConcurrentHashMap<>();

    /** Abas demais de um usuário esgotariam as conexões do servidor. */
    static final int MAX_PER_USER = 10;

    /** {@code synchronized}: contar e adicionar precisam ser um passo só. */
    public synchronized SseEmitter subscribe(UUID matchId, long userId) {
        long open = connections.values().stream().flatMap(List::stream).filter(c -> c.userId() == userId).count();
        if (open >= MAX_PER_USER) {
            throw new TooManyRequestsException("TOO_MANY_STREAMS", "muitas abas abertas nesta conta", 15);
        }
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT.toMillis());
        Connection connection = new Connection(userId, emitter);
        // add dentro do compute: senão a lista poderia ser removida (vazia) entre criar e adicionar.
        connections.compute(matchId, (id, current) -> {
            List<Connection> list = current == null ? new CopyOnWriteArrayList<>() : current;
            list.add(connection);
            return list;
        });
        Runnable remove = () -> connections.computeIfPresent(matchId, (id, current) -> {
            current.remove(connection);
            return current.isEmpty() ? null : current;
        });
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(error -> remove.run());
        return emitter;
    }

    /** Logout: encerra os streams do usuário. Outra sessão dele reconecta sozinha, se ainda for válida. */
    public void disconnect(long userId) {
        connections.values().stream().flatMap(List::stream).filter(c -> c.userId() == userId)
                .forEach(c -> c.emitter().complete());
    }

    /** Jogadores com conexão aberta nesta partida. */
    public Set<Long> connectedUsers(UUID matchId) {
        return connections.getOrDefault(matchId, List.of()).stream().map(Connection::userId).collect(Collectors.toSet());
    }

    /** Envia a UM jogador. Não existe "enviar à partida": quem chama decide o que cada um pode ver. */
    public void send(UUID matchId, long userId, String event, Object data) {
        for (Connection connection : connections.getOrDefault(matchId, List.of())) {
            if (connection.userId() != userId) {
                continue;
            }
            SseEmitter emitter = connection.emitter();
            try {
                emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                emitter.completeWithError(e); // conexão fechada pelo cliente
            }
        }
    }

    /** Heartbeat (comentário ": ping") a cada 15 s: mantém proxies e o navegador com a conexão viva. */
    @Scheduled(fixedRate = 15_000)
    public void heartbeat() {
        connections.forEach((matchId, list) -> list.forEach(connection -> {
            SseEmitter emitter = connection.emitter();
            try {
                emitter.send(SseEmitter.event().comment("ping"));
            } catch (IOException | IllegalStateException e) {
                emitter.completeWithError(e);
            }
        }));
    }

    public int connections(UUID matchId) {
        return connections.getOrDefault(matchId, List.of()).size();
    }
}
