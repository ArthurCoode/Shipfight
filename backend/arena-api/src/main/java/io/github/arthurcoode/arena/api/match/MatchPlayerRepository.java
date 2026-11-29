package io.github.arthurcoode.arena.api.match;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MatchPlayerRepository extends JpaRepository<MatchPlayerEntity, MatchPlayerEntity.Id> {

    /**
     * {@code SELECT ... FOR UPDATE} na linha do jogador: serializa as submissões do MESMO jogador
     * na MESMA partida. Sem isso, duas requisições simultâneas veriam 9 submissões e as duas
     * passariam do limite de 10.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM MatchPlayerEntity p WHERE p.id = :id")
    Optional<MatchPlayerEntity> lockById(@Param("id") MatchPlayerEntity.Id id);
}
