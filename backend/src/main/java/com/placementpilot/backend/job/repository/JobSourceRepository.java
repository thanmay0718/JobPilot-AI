package com.placementpilot.backend.job.repository;

import com.placementpilot.backend.company.entity.SourceHealthStatus;
import com.placementpilot.backend.job.entity.JobSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobSourceRepository extends JpaRepository<JobSource, UUID> {

    Optional<JobSource> findBySourceCode(String sourceCode);

    Optional<JobSource> findByCompanySourceId(UUID companySourceId);

    List<JobSource> findByActiveTrueOrderByDiscoveryPriorityAsc();

    Page<JobSource> findByActive(boolean active, Pageable pageable);

    Page<JobSource> findByHealthStatus(SourceHealthStatus status, Pageable pageable);

    long countByActiveTrue();

    long countByHealthStatus(SourceHealthStatus status);
}
