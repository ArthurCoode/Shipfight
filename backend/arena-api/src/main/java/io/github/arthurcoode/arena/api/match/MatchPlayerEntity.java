package io.github.arthurcoode.arena.api.match;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;

/** Quem joga a partida. É também a checagem de autorização: só jogadores da partida a acessam. */
@Entity
@Table(name = "match_players")
public class MatchPlayerEntity {

    @Embeddable
    public record Id(@Column(name = "match_id") UUID matchId, @Column(name = "user_id") Long userId)
            implements Serializable {
    }

    @EmbeddedId
    private Id id;

    @Column(name = "final_score")
    private BigDecimal finalScore;

    @Column(name = "result")
    private String result;

    protected MatchPlayerEntity() {
        // JPA
    }

    public MatchPlayerEntity(UUID matchId, Long userId) {
        this.id = new Id(matchId, userId);
    }

    public Id getId() {
        return id;
    }

    public void setResult(String result) {
        this.result = result;
    }
}
