package com.placementpilot.backend.matching.repository;

import com.placementpilot.backend.matching.entity.MatchExplanation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MatchExplanationRepository extends JpaRepository<MatchExplanation, UUID> {

    Optional<MatchExplanation> findByJobMatchId(UUID jobMatchId);
}
