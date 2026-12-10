package com.placementpilot.backend.matching.repository;

import com.placementpilot.backend.matching.entity.JobMatch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobMatchRepository extends JpaRepository<JobMatch, UUID> {

    Optional<JobMatch> findByUserIdAndJobIdAndLatestTrue(UUID userId, UUID jobId);

    Page<JobMatch> findByUserIdAndLatestTrueOrderByMatchScoreDesc(UUID userId, Pageable pageable);

    List<JobMatch> findByUserIdAndJobIdOrderByGeneratedAtDesc(UUID userId, UUID jobId);

    Page<JobMatch> findByLatestTrueAndStaleTrue(Pageable pageable);
}
