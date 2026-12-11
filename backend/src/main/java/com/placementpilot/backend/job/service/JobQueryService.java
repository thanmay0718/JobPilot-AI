package com.placementpilot.backend.job.service;

import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.job.dto.JobCollectionDtos.AdminJobResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.JobFilterOptionsResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.JobLocationResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.JobObservationResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.PublicJobDetailResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.PublicJobSummaryResponse;
import com.placementpilot.backend.job.entity.DedupDecision;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSourceRecordRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Read-only query service for canonical jobs, locations, and source observations.
 * Batch-loads {@link JobLocation}s per page to avoid N+1 queries.
 */
@Service
@Transactional(readOnly = true)
public class JobQueryService {

    private static final List<DedupDecision> FLAGGED_DECISIONS = List.of(
            DedupDecision.POSSIBLE_DUPLICATE,
            DedupDecision.MANUAL_REVIEW_REQUIRED
    );

    private final JobRepository jobRepository;
    private final JobLocationRepository jobLocationRepository;
    private final JobSourceRecordRepository jobSourceRecordRepository;

    public JobQueryService(
            JobRepository jobRepository,
            JobLocationRepository jobLocationRepository,
            JobSourceRecordRepository jobSourceRecordRepository
    ) {
        this.jobRepository = jobRepository;
        this.jobLocationRepository = jobLocationRepository;
        this.jobSourceRecordRepository = jobSourceRecordRepository;
    }

    public Page<AdminJobResponse> searchAdminJobs(
            String query,
            UUID companyId,
            String location,
            JobEmploymentType employmentType,
            WorkMode workMode,
            JobStatus status,
            Instant postedAfter,
            Pageable pageable
    ) {
        Page<Job> page = jobRepository.findAll(
                buildSpec(query, companyId, location, employmentType, workMode, status, postedAfter),
                pageable
        );
        Map<UUID, List<JobLocationResponse>> locationsByJob = loadLocationsMap(page.getContent());
        return page.map(job -> toAdminResponse(job, locationsByJob.getOrDefault(job.getId(), List.of())));
    }

    public AdminJobResponse getAdminJob(UUID jobId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));
        List<JobLocationResponse> locations = jobLocationRepository.findByJobId(jobId).stream()
                .map(JobQueryService::toLocationResponse)
                .toList();
        return toAdminResponse(job, locations);
    }

    public List<JobObservationResponse> getJobObservations(UUID jobId) {
        if (!jobRepository.existsById(jobId)) {
            throw new ResourceNotFoundException("Job not found: " + jobId);
        }
        return jobSourceRecordRepository.findByJobId(jobId).stream()
                .map(JobQueryService::toObservationResponse)
                .toList();
    }

    public Page<JobObservationResponse> listFlaggedDuplicates(Pageable pageable) {
        return jobSourceRecordRepository.findByDedupDecisionInOrderByCollectedAtDesc(FLAGGED_DECISIONS, pageable)
                .map(JobQueryService::toObservationResponse);
    }

    public Page<PublicJobSummaryResponse> searchPublicJobs(
            String query,
            UUID companyId,
            String location,
            JobEmploymentType employmentType,
            WorkMode workMode,
            Instant postedAfter,
            Pageable pageable
    ) {
        Page<Job> page = jobRepository.findAll(
                buildSpec(query, companyId, location, employmentType, workMode, JobStatus.ACTIVE, postedAfter),
                pageable
        );
        Map<UUID, List<JobLocationResponse>> locationsByJob = loadLocationsMap(page.getContent());
        return page.map(job -> toPublicSummary(job, locationsByJob.getOrDefault(job.getId(), List.of())));
    }

    public PublicJobDetailResponse getPublicJob(UUID jobId) {
        Job job = jobRepository.findById(jobId)
                .filter(j -> j.getStatus() == JobStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Active job not found: " + jobId));
        List<JobLocationResponse> locations = jobLocationRepository.findByJobId(jobId).stream()
                .map(JobQueryService::toLocationResponse)
                .toList();
        return toPublicDetail(job, locations);
    }

    public JobFilterOptionsResponse getFilterOptions() {
        return new JobFilterOptionsResponse(
                Arrays.asList(RoleCategory.values()),
                Arrays.asList(JobEmploymentType.values()),
                Arrays.asList(WorkMode.values()),
                List.of(JobStatus.ACTIVE)
        );
    }

    private Specification<Job> buildSpec(
            String query,
            UUID companyId,
            String location,
            JobEmploymentType employmentType,
            WorkMode workMode,
            JobStatus status,
            Instant postedAfter
    ) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (companyId != null) {
                predicates.add(cb.equal(root.get("company").get("id"), companyId));
            }
            if (employmentType != null) {
                predicates.add(cb.equal(root.get("employmentType"), employmentType));
            }
            if (workMode != null) {
                predicates.add(cb.equal(root.get("workMode"), workMode));
            }
            if (postedAfter != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("postedAt"), postedAfter));
            }
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(root.get("normalizedTitle"), pattern));
            }
            if (location != null && !location.isBlank()) {
                String locPattern = "%" + location.trim().toLowerCase(Locale.ROOT) + "%";
                Subquery<UUID> sub = cq.subquery(UUID.class);
                Root<JobLocation> locRoot = sub.from(JobLocation.class);
                sub.select(locRoot.get("job").get("id"));
                sub.where(cb.and(
                        cb.equal(locRoot.get("job").get("id"), root.get("id")),
                        cb.or(
                                cb.like(cb.lower(locRoot.get("rawLocationText")), locPattern),
                                cb.like(cb.lower(locRoot.get("city")), locPattern),
                                cb.like(cb.lower(locRoot.get("state")), locPattern)
                        )
                ));
                predicates.add(cb.exists(sub));
            }
            // Fetch company eagerly when not a count query
            if (cq.getResultType() != Long.class && cq.getResultType() != long.class) {
                root.fetch("company", JoinType.INNER);
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private Map<UUID, List<JobLocationResponse>> loadLocationsMap(List<Job> jobs) {
        if (jobs.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = jobs.stream().map(Job::getId).toList();
        return jobLocationRepository.findByJobIdIn(ids).stream()
                .collect(Collectors.groupingBy(
                        loc -> loc.getJob().getId(),
                        Collectors.mapping(JobQueryService::toLocationResponse, Collectors.toList())
                ));
    }

    public AdminJobResponse toAdminResponse(Job job, List<JobLocationResponse> locations) {
        return new AdminJobResponse(
                job.getId(),
                job.getCompany().getId(),
                job.getCompany().getName(),
                job.getTitle(),
                job.getNormalizedTitle(),
                job.getCanonicalUrl(),
                job.getRoleCategory(),
                job.getWorkMode(),
                job.getEmploymentType(),
                job.getStatus(),
                job.getDescription(),
                job.getPostedAt(),
                job.getFirstSeenAt(),
                job.getLastSeenAt(),
                job.getExpiredAt(),
                job.getRepostCount() == null ? 0 : job.getRepostCount(),
                job.getLastRepostedAt(),
                job.getDedupFingerprint(),
                locations
        );
    }

    private static PublicJobSummaryResponse toPublicSummary(Job job, List<JobLocationResponse> locations) {
        return new PublicJobSummaryResponse(
                job.getId(),
                job.getCompany().getId(),
                job.getCompany().getName(),
                job.getTitle(),
                job.getCanonicalUrl(),
                job.getRoleCategory(),
                job.getWorkMode(),
                job.getEmploymentType(),
                job.getStatus(),
                job.getPostedAt(),
                locations
        );
    }

    private static PublicJobDetailResponse toPublicDetail(Job job, List<JobLocationResponse> locations) {
        return new PublicJobDetailResponse(
                job.getId(),
                job.getCompany().getId(),
                job.getCompany().getName(),
                job.getTitle(),
                job.getCanonicalUrl(),
                job.getRoleCategory(),
                job.getWorkMode(),
                job.getEmploymentType(),
                job.getStatus(),
                job.getDescription(),
                job.getPostedAt(),
                locations
        );
    }

    private static JobLocationResponse toLocationResponse(JobLocation loc) {
        return new JobLocationResponse(
                loc.getCity(),
                loc.getState(),
                loc.getCountryCode(),
                loc.isRemote(),
                loc.getRawLocationText()
        );
    }

    private static JobObservationResponse toObservationResponse(JobSourceRecord r) {
        return new JobObservationResponse(
                r.getId(),
                r.getJob().getId(),
                r.getJobSource().getId(),
                r.getJobSource().getSourceCode(),
                r.getCollectionRun() != null ? r.getCollectionRun().getId() : null,
                r.getExternalJobId(),
                r.getOriginalUrl(),
                r.getNormalizedUrl(),
                r.getContentHash(),
                r.getProcessingStatus(),
                r.getProcessingErrorCategory(),
                r.getDedupDecision(),
                r.getDedupEvidence(),
                r.isActiveAtSource(),
                r.getCollectedAt(),
                r.getFirstSeenAt(),
                r.getLastSeenAt()
        );
    }
}
