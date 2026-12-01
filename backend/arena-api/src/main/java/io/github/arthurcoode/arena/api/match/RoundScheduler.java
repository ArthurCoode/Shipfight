package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.ArenaProperties;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.core.match.InvalidTransitionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * O relógio da partida (seção 12.1): a cada segundo, fecha as rodadas com prazo vencido e avança
 * as que terminaram de avaliar. O SERVIDOR controla o tempo; o cliente só exibe.
 *
 * <p>Seguro com várias instâncias da API: cada transição é idempotente e protegida pelo
 * {@code @Version}. Quem perde a disputa recebe um conflito, que é ignorado aqui.
 */
@Component
public class RoundScheduler {

    private static final Logger log = LoggerFactory.getLogger(RoundScheduler.class);

    private final MatchTransitions transitions;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final boolean enabled;

    public RoundScheduler(MatchTransitions transitions, JdbcTemplate jdbc, Clock clock,
                          @Value("${arena.scheduler.enabled:true}") boolean enabled) {
        this.transitions = transitions;
        this.jdbc = jdbc;
        this.clock = clock;
        this.enabled = enabled;
    }

    @Scheduled(fixedDelay = 1000)
    public void scheduled() {
        if (enabled) {
            tick();
        }
    }

    /** Uma passada do agendador. Público para os testes dirigirem o tempo passo a passo. */
    public void tick() {
        Timestamp now = Timestamp.from(clock.instant());
        List<UUID> expired = jdbc.queryForList("""
                SELECT m.id FROM matches m
                JOIN match_rounds r ON r.match_id = m.id AND r.number = m.current_round
                WHERE m.state = 'ROUND_ACTIVE' AND r.ends_at <= ?
                """, UUID.class, now);
        expired.forEach(id -> attempt(id, () -> transitions.closeRound(id)));

        List<UUID> evaluating = jdbc.queryForList("SELECT id FROM matches WHERE state = 'ROUND_EVALUATING'", UUID.class);
        evaluating.forEach(id -> attempt(id, () -> transitions.advanceIfReady(id)));

        List<UUID> stale = jdbc.queryForList(
                "SELECT id FROM matches WHERE state = 'CREATED' AND mode = 'DUEL' AND created_at <= ?", UUID.class,
                Timestamp.from(clock.instant().minus(ArenaProperties.ROOM_TTL)));
        stale.forEach(id -> attempt(id, () -> transitions.expireRoom(id)));
    }

    private void attempt(UUID matchId, Runnable transition) {
        try {
            transition.run();
        } catch (DataAccessException | InvalidTransitionException | ApiException e) {
            // ApiException: a versão do kit saiu do disco; uma partida assim não pode parar as outras.
            // Outra execução/instância avançou esta partida primeiro (@Version ou PK de match_rounds).
            log.debug("Transição da partida {} já feita por outra execução: {}", matchId, e.getMessage());
        }
    }
}
