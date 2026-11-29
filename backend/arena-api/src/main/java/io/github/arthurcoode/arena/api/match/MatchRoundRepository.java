package io.github.arthurcoode.arena.api.match;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchRoundRepository extends JpaRepository<MatchRoundEntity, MatchRoundEntity.Id> {
}
