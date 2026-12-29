package com.placementpilot.backend.job.repository;

import com.placementpilot.backend.job.entity.DedupDecision;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobSourceRecordRepository extends JpaRepository<JobSourceRecord, UUID> {

    Optional<JobSourceRecord> findByJobSourceIdAndExternalJobId(UUID jobSourceId, String externalJobId);

    List<JobSourceRecord> findByJobId(UUID jobId);

    boolean existsByJobIdAndJobSourceId(UUID jobId, UUID jobSourceId);

    List<JobSourceRecord> findByCollectionRunId(UUID collectionRunId);

    Page<JobSourceRecord> findByDedupDecisionInOrderByCollectedAtDesc(
            Collection<DedupDecision> decisions, Pageable pageable);

    @Modifying
    @Query("UPDATE JobSourceRecord r SET r.activeAtSource = false, r.updatedAt = :now "
            + "WHERE r.jobSource.id = :jobSourceId AND r.lastSeenAt < :cutoff")
    int markRecordsInactiveNotSeenSince(@Param("jobSourceId") UUID jobSourceId,
                                        @Param("cutoff") Instant cutoff,
                                        @Param("now") Instant now);
}
