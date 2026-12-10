package com.placementpilot.backend.company.dto;

import com.placementpilot.backend.company.entity.AtsConfidenceLevel;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import com.placementpilot.backend.company.entity.CrawlStatus;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * DTOs for company career sources and their health/verification metadata.
 */
public final class CompanySourceDtos {

    private CompanySourceDtos() {
    }

    public record CompanySourceRequest(
            @NotNull(message = "ATS platform is required")
            AtsPlatform atsPlatform,

            @Size(max = 200)
            String atsTenantIdentifier,

            @NotNull(message = "Job source type is required")
            JobSourceType jobSourceType,

            @NotBlank(message = "Source URL is required")
            @Size(max = 1000)
            String sourceUrl,

            boolean primary,

            @Min(1)
            @Max(1000)
            Integer sourcePriority
    ) {
    }

    public record CompanySourceResponse(
            UUID id,
            UUID companyId,
            AtsPlatform atsPlatform,
            String atsTenantIdentifier,
            JobSourceType jobSourceType,
            String sourceUrl,
            boolean primary,
            boolean active,
            CareersVerificationStatus verificationStatus,
            SourceHealthStatus healthStatus,
            AtsConfidenceLevel atsConfidence,
            Short atsConfidenceScore,
            String atsEvidence,
            Instant lastCheckedAt,
            Instant lastSuccessAt,
            Instant lastFailureAt,
            int failureCount,
            int consecutiveFailureCount,
            Integer lastHttpStatus,
            String lastErrorCategory,
            Long lastResponseDurationMs,
            int sourcePriority,
            String sourceProvenance,
            Instant lastCrawledAt,
            CrawlStatus lastCrawlStatus,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record StatusToggleRequest(boolean active) {
    }
}
