package com.placementpilot.backend.job.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Registry of job discovery source adapters (ATS platforms, career pages, approved feeds).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "job_sources")
public class JobSource extends BaseAuditEntity {

    @Column(name = "source_code", nullable = false, length = 60, unique = true)
    private String sourceCode;

    @Column(name = "source_name", nullable = false, length = 150)
    private String sourceName;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_category", nullable = false, length = 30)
    private JobSourceCategory sourceCategory;

    @Column(name = "base_url", length = 500)
    private String baseUrl;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_source_id")
    private CompanySource companySource;

    @Enumerated(EnumType.STRING)
    @Column(name = "ats_platform", nullable = false, length = 40)
    private AtsPlatform atsPlatform = AtsPlatform.UNKNOWN;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 30)
    private JobSourceType sourceType = JobSourceType.UNKNOWN;

    @Column(name = "discovery_priority", nullable = false)
    private int discoveryPriority = 100;

    @Column(name = "rate_limit_per_minute", nullable = false)
    private int rateLimitPerMinute = 30;

    @Column(name = "concurrency_limit", nullable = false)
    private int concurrencyLimit = 1;

    @Column(name = "backoff_seconds", nullable = false)
    private int backoffSeconds = 60;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status", nullable = false, length = 30)
    private SourceHealthStatus healthStatus = SourceHealthStatus.UNKNOWN;

    @Column(name = "last_attempted_at")
    private Instant lastAttemptedAt;

    @Column(name = "last_success_at")
    private Instant lastSuccessAt;

    @Column(name = "last_failure_at")
    private Instant lastFailureAt;

    @Column(name = "failure_count", nullable = false)
    private int failureCount = 0;

    @Column(name = "consecutive_failure_count", nullable = false)
    private int consecutiveFailureCount = 0;

    @Column(name = "last_http_status")
    private Integer lastHttpStatus;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "last_response_duration_ms")
    private Long lastResponseDurationMs;

    @Column(name = "source_metadata", columnDefinition = "TEXT")
    private String sourceMetadata;
}
