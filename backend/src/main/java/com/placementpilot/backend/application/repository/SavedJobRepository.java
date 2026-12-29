package com.placementpilot.backend.application.repository;

import com.placementpilot.backend.application.entity.SavedJob;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SavedJobRepository extends JpaRepository<SavedJob, UUID>, JpaSpecificationExecutor<SavedJob> {

    Optional<SavedJob> findByUserIdAndJobId(UUID userId, UUID jobId);

    boolean existsByUserIdAndJobId(UUID userId, UUID jobId);

    Page<SavedJob> findByUserIdOrderBySavedAtDesc(UUID userId, Pageable pageable);

    @Query("SELECT s.job.id FROM SavedJob s WHERE s.user.id = :userId AND s.job.id IN :jobIds")
    List<UUID> findSavedJobIdsIn(@Param("userId") UUID userId, @Param("jobIds") Collection<UUID> jobIds);

    long countByUserId(UUID userId);

    long countByUserIdAndJobCompanyId(UUID userId, UUID companyId);

    void deleteByUserIdAndJobId(UUID userId, UUID jobId);
}
