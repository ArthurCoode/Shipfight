package io.github.arthurcoode.arena.api.submission;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Toda submissão é gravada, inclusive LATE e REJECTED, para auditoria (seção 10.3). */
@Entity
@Table(name = "submissions")
public class SubmissionEntity {

    public enum Status { ACCEPTED, LATE, REJECTED, PRACTICE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "round_number", nullable = false)
    private Integer roundNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "reject_reason")
    private String rejectReason;

    @Column(nullable = false)
    private String sha256;

    @Column(name = "size_bytes", nullable = false)
    private Integer sizeBytes;

    @Column(nullable = false)
    private byte[] content;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected SubmissionEntity() {
        // JPA
    }

    public SubmissionEntity(UUID matchId, Long userId, int roundNumber, Status status, String rejectReason,
                            String sha256, byte[] content, Instant receivedAt) {
        this.matchId = matchId;
        this.userId = userId;
        this.roundNumber = roundNumber;
        this.status = status;
        this.rejectReason = rejectReason;
        this.sha256 = sha256;
        this.sizeBytes = content.length;
        this.content = content;
        this.receivedAt = receivedAt;
    }

    public Long getId() {
        return id;
    }

    public Status getStatus() {
        return status;
    }
}
