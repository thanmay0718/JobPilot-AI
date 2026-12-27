package com.placementpilot.backend.matching.repository;

import com.placementpilot.backend.matching.entity.JobMatch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobMatchRepository extends JpaRepository<JobMatch, UUID> {

    Optional<JobMatch> findByIdAndUserId(UUID id, UUID userId);

    Optional<JobMatch> findByUserIdAndJobIdAndLatestTrue(UUID userId, UUID jobId);

    Page<JobMatch> findByUserIdAndLatestTrueOrderByMatchScoreDesc(UUID userId, Pageable pageable);

    Page<JobMatch> findByUserIdAndLatestTrueAndMatchScoreGreaterThanEqualOrderByMatchScoreDesc(
            UUID userId,
            BigDecimal minScore,
            Pageable pageable
    );

    List<JobMatch> findByUserIdAndJobIdOrderByGeneratedAtDesc(UUID userId, UUID jobId);

    Page<JobMatch> findByLatestTrueAndStaleTrue(Pageable pageable);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("UPDATE JobMatch m SET m.stale = true WHERE m.user.id = :userId AND m.latest = true AND m.stale = false")
    int markLatestStaleByUserId(@Param("userId") UUID userId);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("UPDATE JobMatch m SET m.stale = true WHERE m.job.id = :jobId AND m.latest = true AND m.stale = false")
    int markLatestStaleByJobId(@Param("jobId") UUID jobId);
}
