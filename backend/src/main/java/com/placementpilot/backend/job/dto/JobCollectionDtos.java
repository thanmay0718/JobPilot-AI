package com.placementpilot.backend.job.dto;

import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import com.placementpilot.backend.job.entity.CollectionRunStatus;
import com.placementpilot.backend.job.entity.CollectionRunTrigger;
import com.placementpilot.backend.job.entity.DedupDecision;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.ProcessingStatus;
import com.placementpilot.backend.job.entity.WorkMode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * DTOs for job collection run observability, admin job inspection, and authenticated user job discovery.
 */
public final class JobCollectionDtos {

    private JobCollectionDtos() {
    }

    public record CollectionRunResponse(
            UUID id,
            UUID jobSourceId,
            String sourceCode,
            AtsPlatform platform,
            CollectionRunTrigger triggerType,
            CollectionRunStatus status,
            Instant startedAt,
            Instant finishedAt,
            int recordsCollected,
            int recordsCreated,
            int recordsUpdated,
            int recordsFailed,
            int duplicatesFlagged,
            int newJobs,
            int repostedJobs,
            int recordsMarkedInactive,
            String errorCategory,
            String errorSummary
    ) {
    }

    public record SourceCollectionStatusResponse(
            UUID jobSourceId,
            String sourceCode,
            String sourceName,
            AtsPlatform platform,
            boolean active,
            SourceHealthStatus healthStatus,
            boolean currentlyRunning,
            Instant lastAttemptedAt,
            Instant lastSuccessAt,
            Instant lastFailureAt,
            int consecutiveFailureCount,
            Integer lastHttpStatus,
            String lastError,
            CollectionRunResponse latestRun
    ) {
    }

    public record JobLocationResponse(
            String city,
            String state,
            String countryCode,
            boolean remote,
            String rawLocationText
    ) {
    }

    public record AdminJobResponse(
            UUID id,
            UUID companyId,
            String companyName,
            String title,
            String normalizedTitle,
            String canonicalUrl,
            RoleCategory roleCategory,
            WorkMode workMode,
            JobEmploymentType employmentType,
            JobStatus status,
            String description,
            Instant postedAt,
            Instant firstSeenAt,
            Instant lastSeenAt,
            Instant expiredAt,
            int repostCount,
            Instant lastRepostedAt,
            String dedupFingerprint,
            List<JobLocationResponse> locations
    ) {
    }

    public record JobObservationResponse(
            UUID id,
            UUID jobId,
            UUID jobSourceId,
            String sourceCode,
            UUID collectionRunId,
            String externalJobId,
            String originalUrl,
            String normalizedUrl,
            String contentHash,
            ProcessingStatus processingStatus,
            String processingErrorCategory,
            DedupDecision dedupDecision,
            String dedupEvidence,
            boolean activeAtSource,
            Instant collectedAt,
            Instant firstSeenAt,
            Instant lastSeenAt
    ) {
    }

    public record ExpireStaleResponse(
            int expiredCount,
            Instant evaluatedAt
    ) {
    }

    /**
     * Public-facing job summary for authenticated job seekers.
     * Never exposes raw payloads, internal error info, storage keys, or admin metadata.
     */
    public record PublicJobSummaryResponse(
            UUID id,
            UUID companyId,
            String companyName,
            String title,
            String canonicalUrl,
            RoleCategory roleCategory,
            WorkMode workMode,
            JobEmploymentType employmentType,
            JobStatus status,
            Instant postedAt,
            List<JobLocationResponse> locations
    ) {
    }

    public record PublicJobDetailResponse(
            UUID id,
            UUID companyId,
            String companyName,
            String title,
            String canonicalUrl,
            RoleCategory roleCategory,
            WorkMode workMode,
            JobEmploymentType employmentType,
            JobStatus status,
            String description,
            Instant postedAt,
            List<JobLocationResponse> locations
    ) {
    }

    public record JobFilterOptionsResponse(
            List<RoleCategory> roleCategories,
            List<JobEmploymentType> employmentTypes,
            List<WorkMode> workModes,
            List<JobStatus> statuses
    ) {
    }

    public enum EligibilityStatus {
        CONFIRMED,
        PARTIAL_UNKNOWN
    }

    /**
     * Personalized eligible job response for an authenticated candidate.
     * Distinguishes confirmed preference matches from unknown optional job attributes.
     */
    public record EligibleJobResponse(
            UUID id,
            UUID companyId,
            String companyName,
            String title,
            String canonicalUrl,
            RoleCategory roleCategory,
            WorkMode workMode,
            JobEmploymentType employmentType,
            JobStatus status,
            Instant postedAt,
            List<JobLocationResponse> locations,
            BigDecimal experienceMinYears,
            BigDecimal experienceMaxYears,
            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String salaryCurrency,
            EligibilityStatus eligibilityStatus,
            List<String> matchedCriteria,
            List<String> unknownCriteria
    ) {
    }
}
