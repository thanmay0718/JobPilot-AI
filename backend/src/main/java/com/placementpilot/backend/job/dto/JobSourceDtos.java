package com.placementpilot.backend.job.dto;

import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * DTOs for the JobSource registry and health inspection APIs.
 */
public final class JobSourceDtos {

    private JobSourceDtos() {
    }

    public record JobSourceRequest(
            @NotBlank(message = "Source code is required")
            @Size(max = 60)
            String sourceCode,

            @NotBlank(message = "Source name is required")
            @Size(max = 150)
            String sourceName,

            @NotNull(message = "Source category is required")
            JobSourceCategory sourceCategory,

            @Size(max = 500)
            String baseUrl,

            UUID companySourceId,

            @NotNull(message = "ATS platform is required")
            AtsPlatform atsPlatform,

            @NotNull(message = "Source type is required")
            JobSourceType sourceType,

            @Min(1) @Max(1000)
            Integer discoveryPriority,

            @Min(1) @Max(600)
            Integer rateLimitPerMinute,

            @Min(1) @Max(20)
            Integer concurrencyLimit,

            @Min(5) @Max(86400)
            Integer backoffSeconds,

            @Size(max = 2000)
            String sourceMetadata
    ) {
    }

    public record JobSourceResponse(
            UUID id,
            String sourceCode,
            String sourceName,
            JobSourceCategory sourceCategory,
            String baseUrl,
            boolean active,
            UUID companySourceId,
            AtsPlatform atsPlatform,
            JobSourceType sourceType,
            int discoveryPriority,
            int rateLimitPerMinute,
            int concurrencyLimit,
            int backoffSeconds,
            SourceHealthStatus healthStatus,
            Instant lastAttemptedAt,
            Instant lastSuccessAt,
            Instant lastFailureAt,
            int failureCount,
            int consecutiveFailureCount,
            Integer lastHttpStatus,
            String lastError,
            Long lastResponseDurationMs,
            String sourceMetadata,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record JobSourceHealthSummary(
            UUID id,
            String sourceCode,
            String sourceName,
            AtsPlatform atsPlatform,
            boolean active,
            SourceHealthStatus healthStatus,
            int failureCount,
            int consecutiveFailureCount,
            Integer lastHttpStatus,
            String lastError,
            Instant lastAttemptedAt,
            Instant lastSuccessAt,
            Instant lastFailureAt,
            Long lastResponseDurationMs
    ) {
    }

    public record ProvisionJobSourcesResponse(
            int totalEvaluated,
            int provisioned,
            int alreadyProvisioned,
            int skippedIneligible,
            List<JobSourceResponse> createdSources
    ) {
    }
}
