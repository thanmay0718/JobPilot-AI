package com.placementpilot.backend.job.repository;

import com.placementpilot.backend.job.entity.CollectionRunStatus;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobCollectionRunRepository extends JpaRepository<JobCollectionRun, UUID> {

    Page<JobCollectionRun> findAllByOrderByStartedAtDesc(Pageable pageable);

    Page<JobCollectionRun> findByJobSourceIdOrderByStartedAtDesc(UUID jobSourceId, Pageable pageable);

    Page<JobCollectionRun> findByStatusOrderByStartedAtDesc(CollectionRunStatus status, Pageable pageable);

    Page<JobCollectionRun> findByJobSourceIdAndStatusOrderByStartedAtDesc(
            UUID jobSourceId, CollectionRunStatus status, Pageable pageable);

    Optional<JobCollectionRun> findTopByJobSourceIdOrderByStartedAtDesc(UUID jobSourceId);

    List<JobCollectionRun> findByStatus(CollectionRunStatus status);

    List<JobCollectionRun> findByStatusAndStartedAtBefore(CollectionRunStatus status, Instant cutoff);
}
