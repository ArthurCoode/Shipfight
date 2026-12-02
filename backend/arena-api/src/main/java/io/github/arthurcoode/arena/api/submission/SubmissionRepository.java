package io.github.arthurcoode.arena.api.submission;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

public interface SubmissionRepository extends JpaRepository<SubmissionEntity, Long> {

    long countByMatchIdAndUserIdAndRoundNumberAndStatusIn(UUID matchId, Long userId, Integer roundNumber,
                                                          Collection<SubmissionEntity.Status> statuses);

    /** ADR 0020: jobs ainda na fila de submissões anteriores da mesma rodada não valem mais nada. */
    @Modifying
    @Query(value = """
            UPDATE evaluation_jobs SET status = 'CANCELLED', finished_at = :now
            WHERE status = 'PENDING'
              AND submission_id IN (SELECT id FROM submissions
                                    WHERE match_id = :matchId AND user_id = :userId
                                      AND round_number = :round AND id <> :keep
                                    AND status = (SELECT status FROM submissions WHERE id = :keep))
            """, nativeQuery = true)
    int cancelPendingJobs(@Param("matchId") UUID matchId, @Param("userId") Long userId, @Param("round") int round,
                          @Param("keep") Long keepSubmissionId, @Param("now") Instant now);

    @Modifying
    @Query(value = "INSERT INTO evaluation_jobs (submission_id, status, created_at, priority) VALUES (:submissionId, 'PENDING', :now, :priority)",
            nativeQuery = true)
    void enqueue(@Param("submissionId") Long submissionId, @Param("now") Instant now, @Param("priority") int priority);
}
