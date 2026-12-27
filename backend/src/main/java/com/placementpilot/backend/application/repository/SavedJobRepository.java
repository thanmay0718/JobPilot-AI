package com.placementpilot.backend.application.repository;

import com.placementpilot.backend.application.entity.SavedJob;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SavedJobRepository extends JpaRepository<SavedJob, UUID> {

    Optional<SavedJob> findByUserIdAndJobId(UUID userId, UUID jobId);

    boolean existsByUserIdAndJobId(UUID userId, UUID jobId);

    Page<SavedJob> findByUserIdOrderBySavedAtDesc(UUID userId, Pageable pageable);

    long countByUserId(UUID userId);

    void deleteByUserIdAndJobId(UUID userId, UUID jobId);
}
