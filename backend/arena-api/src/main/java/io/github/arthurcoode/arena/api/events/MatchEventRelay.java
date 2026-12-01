package io.github.arthurcoode.arena.api.events;

import io.github.arthurcoode.arena.api.match.MatchSnapshots;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Leva os {@link MatchChanged} ao SSE depois do commit. Todo evento vem acompanhado de um
 * {@code match.state} com o snapshot recém-lido do banco: o cliente pode simplesmente
 * substituir o estado local, sem tentar aplicar deltas.
 */
@Component
public class MatchEventRelay {

    private final MatchEventBus bus;
    private final MatchSnapshots snapshots;

    public MatchEventRelay(MatchEventBus bus, MatchSnapshots snapshots) {
        this.bus = bus;
        this.snapshots = snapshots;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void relay(MatchChanged change) {
        for (long userId : bus.connectedUsers(change.matchId())) {
            if (change.userId() != null && change.userId() != userId) {
                continue;
            }
            if (change.event() != null) {
                bus.send(change.matchId(), userId, change.event(), change.payload());
            }
            bus.send(change.matchId(), userId, "match.state", snapshots.load(change.matchId(), userId));
        }
    }
}
