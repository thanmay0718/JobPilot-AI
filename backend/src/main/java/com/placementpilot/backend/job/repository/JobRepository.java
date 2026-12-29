package com.placementpilot.backend.job.repository;

import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobRepository extends JpaRepository<Job, UUID>, JpaSpecificationExecutor<Job> {

    Optional<Job> findByCanonicalUrlHash(String canonicalUrlHash);

    List<Job> findByCompanyIdAndDedupFingerprint(UUID companyId, String dedupFingerprint);

    Page<Job> findByStatusOrderByPostedAtDesc(JobStatus status, Pageable pageable);

    Page<Job> findByStatusAndRoleCategory(JobStatus status, RoleCategory roleCategory, Pageable pageable);

    List<Job> findByStatusAndLastSeenAtBefore(JobStatus status, Instant staleCutoff);

    List<Job> findByStatusAndApplicationDeadlineBefore(JobStatus status, Instant deadlineCutoff);

    List<Job> findByStatus(JobStatus status);

    List<Job> findByCompanyIdAndStatus(UUID companyId, JobStatus status);

    long countByCompanyIdAndStatus(UUID companyId, JobStatus status);

    long countByStatus(JobStatus status);
}
