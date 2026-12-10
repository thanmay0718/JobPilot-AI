package com.placementpilot.backend.matching.repository;

import com.placementpilot.backend.matching.entity.MatchingAlgorithmVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MatchingAlgorithmVersionRepository extends JpaRepository<MatchingAlgorithmVersion, UUID> {

    Optional<MatchingAlgorithmVersion> findByVersionCode(String versionCode);

    Optional<MatchingAlgorithmVersion> findFirstByActiveTrueOrderByCreatedAtDesc();
}
