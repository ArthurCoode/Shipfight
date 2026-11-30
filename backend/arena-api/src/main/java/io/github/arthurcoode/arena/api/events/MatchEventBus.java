package io.github.arthurcoode.arena.api.events;

import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * As conexões SSE abertas, por partida (seção 14.4).
 *
 * <p>O SSE é uma OTIMIZAÇÃO, não a fonte da verdade: se um evento se perder (conexão caiu,
 * instância diferente da API), o cliente se recupera com {@code GET /api/matches/{id}}.
 * Por isso este barramento é só em memória.
 */
@Component
public class MatchEventBus {

    /** O navegador reconecta sozinho quando a conexão expira (EventSource). */
    private static final Duration EMITTER_TIMEOUT = Duration.ofMinutes(30);

    private final Map<UUID, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID matchId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT.toMillis());
        List<SseEmitter> list = emitters.computeIfAbsent(matchId, id -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        Runnable remove = () -> {
            list.remove(emitter);
            emitters.computeIfPresent(matchId, (id, current) -> current.isEmpty() ? null : current);
        };
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(error -> remove.run());
        return emitter;
    }

    public void send(UUID matchId, String event, Object data) {
        for (SseEmitter emitter : emitters.getOrDefault(matchId, List.of())) {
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
        emitters.forEach((matchId, list) -> list.forEach(emitter -> {
            try {
                emitter.send(SseEmitter.event().comment("ping"));
            } catch (IOException | IllegalStateException e) {
                emitter.completeWithError(e);
            }
        }));
    }

    public int connections(UUID matchId) {
        return emitters.getOrDefault(matchId, List.of()).size();
    }
}
