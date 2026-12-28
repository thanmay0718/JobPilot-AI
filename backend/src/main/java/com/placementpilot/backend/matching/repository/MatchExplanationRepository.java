package com.placementpilot.backend.matching.repository;

import com.placementpilot.backend.matching.entity.MatchExplanation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MatchExplanationRepository extends JpaRepository<MatchExplanation, UUID> {

    Optional<MatchExplanation> findByJobMatchId(UUID jobMatchId);

    @Query("SELECT me FROM MatchExplanation me WHERE me.jobMatch.id IN :jobMatchIds")
    List<MatchExplanation> findByJobMatchIdIn(@Param("jobMatchIds") Collection<UUID> jobMatchIds);
}
