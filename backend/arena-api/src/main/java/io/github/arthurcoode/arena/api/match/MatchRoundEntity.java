package io.github.arthurcoode.arena.api.match;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** Início e prazo de uma rodada, definidos pelo relógio do servidor. */
@Entity
@Table(name = "match_rounds")
public class MatchRoundEntity {

    @Embeddable
    public record Id(@Column(name = "match_id") UUID matchId, @Column(name = "number") Integer number)
            implements Serializable {
    }

    @EmbeddedId
    private Id id;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    protected MatchRoundEntity() {
        // JPA
    }

    public MatchRoundEntity(UUID matchId, int number, Instant startsAt, Instant endsAt) {
        this.id = new Id(matchId, number);
        this.startsAt = startsAt;
        this.endsAt = endsAt;
    }

    public int getNumber() {
        return id.number();
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }
}
