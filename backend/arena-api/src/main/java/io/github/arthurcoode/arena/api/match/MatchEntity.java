package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.core.match.MatchState;
import io.github.arthurcoode.arena.core.match.MatchStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

/**
 * A partida no banco. A regra de transição NÃO mora aqui: ela é a {@link MatchStatus} do
 * arena-core (testada sem banco). Esta entidade só aplica o resultado.
 *
 * <p>{@code @Version}: duas execuções concorrentes (ex.: duas instâncias do agendador) leem a
 * mesma versão; a primeira a gravar incrementa, e a segunda recebe um erro de lock otimista em
 * vez de avançar a partida duas vezes (seção 12.1).
 */
@Entity
@Table(name = "matches")
public class MatchEntity {

    @Id
    private UUID id;

    @Column(name = "kit_version_id", nullable = false)
    private long kitVersionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MatchMode mode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Tier tier;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MatchState state;

    @Column(name = "current_round")
    private Integer currentRound;

    @Column(name = "ghost_run_id")
    private Long ghostRunId;

    @Column(name = "invite_code")
    private String inviteCode;

    @Column(name = "host_id")
    private Long hostId;

    /** Copiado do kit na criação: vale rating ou não, para sempre. */
    @Column(nullable = false)
    private boolean ranked;

    /** Linguagem desta partida: define starter, zip aceito, sandbox e grupo de rating. */
    @Column(nullable = false)
    private String language;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    /**
     * {@code Integer} e não {@code int}: com o id atribuído por nós (UUID), o Spring Data só sabe
     * que a entidade é nova pela versão nula. Com {@code int} ele tentaria um merge.
     */
    @Version
    private Integer version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected MatchEntity() {
        // JPA
    }

    public MatchEntity(UUID id, long kitVersionId, MatchMode mode, Tier tier, Language language, Instant createdAt) {
        this.id = id;
        this.kitVersionId = kitVersionId;
        this.mode = mode;
        this.tier = tier;
        this.language = language.id();
        this.state = MatchState.CREATED;
        this.createdAt = createdAt;
    }

    /** Abre a sala do duelo: link de convite, dono e se vale rating. */
    public void openDuel(String inviteCode, long hostId, boolean ranked) {
        this.inviteCode = inviteCode;
        this.hostId = hostId;
        this.ranked = ranked;
    }

    public Language getLanguage() {
        return Language.of(language);
    }

    public String getInviteCode() {
        return inviteCode;
    }

    public Long getHostId() {
        return hostId;
    }

    public boolean isRanked() {
        return ranked;
    }

    public MatchStatus status(int totalRounds) {
        return new MatchStatus(state, currentRound == null ? 0 : currentRound, totalRounds);
    }

    public void apply(MatchStatus status) {
        this.state = status.state();
        this.currentRound = status.currentRound() == 0 ? null : status.currentRound();
    }

    public void markStarted(Instant at) {
        this.startedAt = at;
    }

    public void markFinished(Instant at) {
        this.finishedAt = at;
    }

    public UUID getId() {
        return id;
    }

    public long getKitVersionId() {
        return kitVersionId;
    }

    public MatchMode getMode() {
        return mode;
    }

    public Tier getTier() {
        return tier;
    }

    public MatchState getState() {
        return state;
    }

    public Integer getCurrentRound() {
        return currentRound;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Integer getVersion() {
        return version;
    }

    public Long getGhostRunId() {
        return ghostRunId;
    }

    public void setGhostRunId(Long ghostRunId) {
        this.ghostRunId = ghostRunId;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
