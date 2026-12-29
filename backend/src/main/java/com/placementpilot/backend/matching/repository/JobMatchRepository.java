package com.placementpilot.backend.matching.repository;

import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobMatchRepository extends JpaRepository<JobMatch, UUID>, JpaSpecificationExecutor<JobMatch> {

    Optional<JobMatch> findByIdAndUserId(UUID id, UUID userId);

    Optional<JobMatch> findByUserIdAndJobIdAndLatestTrue(UUID userId, UUID jobId);

    Page<JobMatch> findByUserIdAndLatestTrueOrderByMatchScoreDesc(UUID userId, Pageable pageable);

    Page<JobMatch> findByUserIdAndLatestTrueAndMatchScoreGreaterThanEqualOrderByMatchScoreDesc(
            UUID userId,
            BigDecimal minScore,
            Pageable pageable
    );

    @Query("""
            SELECT COUNT(DISTINCT m.job.id)
              FROM JobMatch m
             WHERE m.user.id = :userId
               AND m.latest = true
               AND m.stale = false
               AND m.qualificationStatus = :status
               AND m.job.status = com.placementpilot.backend.job.entity.JobStatus.ACTIVE
            """)
    long countActiveQualifiedLatestMatches(
            @Param("userId") UUID userId,
            @Param("status") MatchQualificationStatus status
    );

    @Query("""
            SELECT COUNT(DISTINCT m.job.id)
              FROM JobMatch m
             WHERE m.user.id = :userId
               AND m.latest = true
               AND m.stale = false
               AND m.job.status = com.placementpilot.backend.job.entity.JobStatus.ACTIVE
            """)
    long countLatestActiveByUserId(@Param("userId") UUID userId);

    @Query("""
            SELECT COUNT(DISTINCT m.job.id)
              FROM JobMatch m
             WHERE m.user.id = :userId
               AND m.latest = true
               AND m.stale = false
               AND m.qualificationStatus = :status
               AND m.job.status = com.placementpilot.backend.job.entity.JobStatus.ACTIVE
            """)
    long countActiveLatestByUserIdAndStatus(
            @Param("userId") UUID userId,
            @Param("status") MatchQualificationStatus status
    );

    @Query("""
            SELECT COUNT(DISTINCT m.job.id)
              FROM JobMatch m
             WHERE m.user.id = :userId
               AND m.latest = true
               AND m.stale = true
               AND m.job.status = com.placementpilot.backend.job.entity.JobStatus.ACTIVE
            """)
    long countLatestStaleByUserId(@Param("userId") UUID userId);

    @Query("""
            SELECT m
              FROM JobMatch m
             WHERE m.user.id = :userId
               AND m.latest = true
               AND m.stale = false
               AND m.qualificationStatus = :status
               AND m.job.status = com.placementpilot.backend.job.entity.JobStatus.ACTIVE
             ORDER BY m.matchScore DESC, m.generatedAt DESC
            """)
    Page<JobMatch> findActiveQualifiedLatestMatches(
            @Param("userId") UUID userId,
            @Param("status") MatchQualificationStatus status,
            Pageable pageable
    );

    List<JobMatch> findByUserIdAndJobIdOrderByGeneratedAtDesc(UUID userId, UUID jobId);

    @Query("""
            SELECT m
              FROM JobMatch m
              JOIN FETCH m.job j
              JOIN FETCH j.company c
             WHERE m.user.id = :userId
               AND m.latest = true
               AND m.stale = false
               AND j.status = com.placementpilot.backend.job.entity.JobStatus.ACTIVE
             ORDER BY m.generatedAt DESC
            """)
    List<JobMatch> findAllCurrentEligibleWithJobAndCompanyByUserId(@Param("userId") UUID userId);

    @Query("""
            SELECT m
              FROM JobMatch m
              JOIN FETCH m.job j
              JOIN FETCH j.company c
             WHERE m.user.id = :userId
               AND m.latest = true
             ORDER BY m.generatedAt DESC
            """)
    List<JobMatch> findAllLatestWithJobAndCompanyByUserId(@Param("userId") UUID userId);

    Page<JobMatch> findByLatestTrueAndStaleTrue(Pageable pageable);

    Page<JobMatch> findByLatestTrueAndStaleFalseAndQualificationStatusAndGeneratedAtGreaterThanEqualOrderByGeneratedAtAsc(
            MatchQualificationStatus qualificationStatus,
            Instant since,
            Pageable pageable
    );

    @Query("""
            SELECT m FROM JobMatch m
             WHERE m.latest = true
               AND m.stale = false
               AND m.qualificationStatus = :status
               AND m.generatedAt >= :since
               AND (
                   :afterTime IS NULL
                   OR m.generatedAt > :afterTime
                   OR (m.generatedAt = :afterTime AND m.id > :afterId)
               )
               AND NOT EXISTS (
                   SELECT 1 FROM Notification n
                    WHERE n.jobMatch = m
               )
             ORDER BY m.generatedAt ASC, m.id ASC
            """)
    List<JobMatch> findUnnotifiedQualifiedMatchesAfter(
            @Param("status") MatchQualificationStatus status,
            @Param("since") Instant since,
            @Param("afterTime") Instant afterTime,
            @Param("afterId") UUID afterId,
            Pageable pageable
    );

    @Query("""
            SELECT COUNT(DISTINCT m.job.id)
              FROM JobMatch m
             WHERE m.user.id = :userId
               AND m.latest = true
               AND m.stale = false
               AND m.qualificationStatus = :status
               AND m.job.status = com.placementpilot.backend.job.entity.JobStatus.ACTIVE
               AND NOT EXISTS (
                   SELECT 1 FROM Notification n
                    WHERE n.jobMatch = m
               )
            """)
    long countUnnotifiedActiveQualifiedForUser(
            @Param("userId") UUID userId,
            @Param("status") MatchQualificationStatus status
    );

    @Query("""
            SELECT m FROM JobMatch m
             WHERE m.user.id = :userId
               AND m.latest = true
               AND m.stale = false
               AND m.qualificationStatus = :status
               AND m.job.status = com.placementpilot.backend.job.entity.JobStatus.ACTIVE
               AND (
                   :afterTime IS NULL
                   OR m.generatedAt < :afterTime
                   OR (m.generatedAt = :afterTime AND m.id < :afterId)
               )
               AND NOT EXISTS (
                   SELECT 1 FROM Notification n
                    WHERE n.jobMatch = m
               )
             ORDER BY m.generatedAt DESC, m.id DESC
            """)
    List<JobMatch> findUnnotifiedQualifiedMatchesForUserBefore(
            @Param("userId") UUID userId,
            @Param("status") MatchQualificationStatus status,
            @Param("afterTime") Instant afterTime,
            @Param("afterId") UUID afterId,
            Pageable pageable
    );

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("UPDATE JobMatch m SET m.stale = true WHERE m.user.id = :userId AND m.latest = true AND m.stale = false")
    int markLatestStaleByUserId(@Param("userId") UUID userId);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("UPDATE JobMatch m SET m.stale = true WHERE m.job.id = :jobId AND m.latest = true AND m.stale = false")
    int markLatestStaleByJobId(@Param("jobId") UUID jobId);
}
