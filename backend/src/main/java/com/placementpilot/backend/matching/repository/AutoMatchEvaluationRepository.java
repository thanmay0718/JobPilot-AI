package com.placementpilot.backend.matching.repository;

import com.placementpilot.backend.matching.entity.AutoMatchEvaluation;
import com.placementpilot.backend.matching.entity.AutoMatchEvaluationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AutoMatchEvaluationRepository extends JpaRepository<AutoMatchEvaluation, UUID> {

    Optional<AutoMatchEvaluation> findByUserIdAndJobId(UUID userId, UUID jobId);

    Page<AutoMatchEvaluation> findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
            AutoMatchEvaluationStatus status,
            Instant now,
            Pageable pageable
    );

    List<AutoMatchEvaluation> findByStatusAndLockedAtBefore(
            AutoMatchEvaluationStatus status,
            Instant staleBefore
    );

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE AutoMatchEvaluation e
               SET e.status = com.placementpilot.backend.matching.entity.AutoMatchEvaluationStatus.RETRY_SCHEDULED,
                   e.nextRetryAt = :now,
                   e.lockedAt = null,
                   e.lastErrorCode = 'PROCESSING_TIMEOUT_RECOVERY',
                   e.lastErrorSummary = 'Recovered from stale PROCESSING state after timeout or restart.'
             WHERE e.status = com.placementpilot.backend.matching.entity.AutoMatchEvaluationStatus.PROCESSING
               AND e.lockedAt < :staleBefore
            """)
    int recoverStaleProcessing(@Param("staleBefore") Instant staleBefore, @Param("now") Instant now);
}
