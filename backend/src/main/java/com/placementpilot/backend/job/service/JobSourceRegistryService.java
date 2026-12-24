package com.placementpilot.backend.job.service;

import com.placementpilot.backend.common.exception.ResourceConflictException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.discovery.health.DiscoverySchedulingProperties;
import com.placementpilot.backend.discovery.verification.UrlSafetyValidator;
import com.placementpilot.backend.job.dto.JobSourceDtos.JobSourceHealthSummary;
import com.placementpilot.backend.job.dto.JobSourceDtos.JobSourceRequest;
import com.placementpilot.backend.job.dto.JobSourceDtos.JobSourceResponse;
import com.placementpilot.backend.job.dto.JobSourceDtos.ProvisionJobSourcesResponse;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Manages the JobSource registry and exposes source health & scheduling metadata.
 */
@Service
public class JobSourceRegistryService {

    private static final Set<AtsPlatform> SUPPORTED_COLLECTION_PLATFORMS = EnumSet.of(
            AtsPlatform.GREENHOUSE,
            AtsPlatform.LEVER,
            AtsPlatform.ASHBY
    );

    private final JobSourceRepository jobSourceRepository;
    private final CompanySourceRepository companySourceRepository;
    private final UrlSafetyValidator urlSafetyValidator;
    private final DiscoverySchedulingProperties schedulingProperties;

    public JobSourceRegistryService(
            JobSourceRepository jobSourceRepository,
            CompanySourceRepository companySourceRepository,
            UrlSafetyValidator urlSafetyValidator,
            DiscoverySchedulingProperties schedulingProperties
    ) {
        this.jobSourceRepository = jobSourceRepository;
        this.companySourceRepository = companySourceRepository;
        this.urlSafetyValidator = urlSafetyValidator;
        this.schedulingProperties = schedulingProperties;
    }

    @Transactional(readOnly = true)
    public Page<JobSourceResponse> list(Boolean active, SourceHealthStatus healthStatus, Pageable pageable) {
        if (healthStatus != null) {
            return jobSourceRepository.findByHealthStatus(healthStatus, pageable).map(JobSourceRegistryService::toResponse);
        }
        if (active != null) {
            return jobSourceRepository.findByActive(active, pageable).map(JobSourceRegistryService::toResponse);
        }
        return jobSourceRepository.findAll(pageable).map(JobSourceRegistryService::toResponse);
    }

    @Transactional(readOnly = true)
    public JobSourceResponse get(UUID id) {
        return toResponse(findJobSource(id));
    }

    @Transactional
    public JobSourceResponse create(JobSourceRequest request) {
        String sourceCode = request.sourceCode().trim().toUpperCase(Locale.ROOT);
        if (jobSourceRepository.findBySourceCode(sourceCode).isPresent()) {
            throw new ResourceConflictException("Job source already exists with code: " + sourceCode);
        }

        String baseUrl = (request.baseUrl() == null || request.baseUrl().isBlank())
                ? null
                : urlSafetyValidator.normalizeUrl(request.baseUrl());

        CompanySource companySource = null;
        if (request.companySourceId() != null) {
            companySource = companySourceRepository.findById(request.companySourceId())
                    .orElseThrow(() -> new ResourceNotFoundException("Referenced company source not found."));
        }

        JobSource entity = new JobSource();
        entity.setSourceCode(sourceCode);
        entity.setSourceName(request.sourceName().trim());
        entity.setSourceCategory(request.sourceCategory());
        entity.setBaseUrl(baseUrl);
        entity.setCompanySource(companySource);
        entity.setAtsPlatform(request.atsPlatform());
        entity.setSourceType(request.sourceType());
        entity.setDiscoveryPriority(request.discoveryPriority() != null ? request.discoveryPriority() : 100);
        entity.setRateLimitPerMinute(request.rateLimitPerMinute() != null
                ? request.rateLimitPerMinute()
                : schedulingProperties.getDefaultRateLimitPerMinute());
        entity.setConcurrencyLimit(request.concurrencyLimit() != null
                ? request.concurrencyLimit()
                : schedulingProperties.concurrencyLimitFor(request.atsPlatform()));
        entity.setBackoffSeconds(request.backoffSeconds() != null
                ? request.backoffSeconds()
                : schedulingProperties.getDefaultBackoffSeconds());
        entity.setSourceMetadata(request.sourceMetadata() == null ? null : request.sourceMetadata().trim());

        return toResponse(jobSourceRepository.save(entity));
    }

    /**
     * Idempotently provisions collectable {@link JobSource} records for verified, active
     * {@link CompanySource}s on supported ATS platforms (Greenhouse, Lever, Ashby).
     */
    @Transactional
    public ProvisionJobSourcesResponse provisionVerifiedSources() {
        List<CompanySource> allSources = companySourceRepository.findAll();
        int totalEvaluated = 0;
        int provisioned = 0;
        int alreadyProvisioned = 0;
        int skippedIneligible = 0;
        List<JobSourceResponse> createdSources = new ArrayList<>();

        for (CompanySource cs : allSources) {
            totalEvaluated++;
            if (!isEligibleForProvisioning(cs)) {
                skippedIneligible++;
                continue;
            }
            if (jobSourceRepository.findByCompanySourceId(cs.getId()).isPresent()) {
                alreadyProvisioned++;
                continue;
            }

            String sourceCode = buildUniqueSourceCode(cs);
            JobSource entity = new JobSource();
            entity.setSourceCode(sourceCode);
            entity.setSourceName(buildSourceName(cs));
            entity.setSourceCategory(JobSourceCategory.ATS_PLATFORM);
            entity.setBaseUrl(cs.getSourceUrl());
            entity.setActive(true);
            entity.setCompanySource(cs);
            entity.setAtsPlatform(cs.getAtsPlatform());
            entity.setSourceType(cs.getJobSourceType());
            entity.setDiscoveryPriority(cs.getSourcePriority());
            entity.setRateLimitPerMinute(schedulingProperties.getDefaultRateLimitPerMinute());
            entity.setConcurrencyLimit(schedulingProperties.concurrencyLimitFor(cs.getAtsPlatform()));
            entity.setBackoffSeconds(schedulingProperties.getDefaultBackoffSeconds());

            createdSources.add(toResponse(jobSourceRepository.save(entity)));
            provisioned++;
        }

        return new ProvisionJobSourcesResponse(
                totalEvaluated,
                provisioned,
                alreadyProvisioned,
                skippedIneligible,
                createdSources
        );
    }

    private static boolean isEligibleForProvisioning(CompanySource cs) {
        if (cs == null || !cs.isActive()) {
            return false;
        }
        Company company = cs.getCompany();
        if (company == null || !company.isActive()
                || company.getVerificationStatus() != CompanyVerificationStatus.VERIFIED) {
            return false;
        }
        CareersVerificationStatus status = cs.getVerificationStatus();
        if (status != CareersVerificationStatus.VERIFIED && status != CareersVerificationStatus.REDIRECTED) {
            return false;
        }
        if (!SUPPORTED_COLLECTION_PLATFORMS.contains(cs.getAtsPlatform())) {
            return false;
        }
        return cs.getAtsTenantIdentifier() != null && !cs.getAtsTenantIdentifier().isBlank();
    }

    private String buildUniqueSourceCode(CompanySource cs) {
        String prefix = cs.getAtsPlatform().name() + "_";
        String sanitizedTenant = cs.getAtsTenantIdentifier().trim()
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (sanitizedTenant.isEmpty()) {
            sanitizedTenant = "SOURCE";
        }
        String candidate = prefix + sanitizedTenant;
        if (candidate.length() > 60) {
            candidate = candidate.substring(0, 60);
        }
        if (jobSourceRepository.findBySourceCode(candidate).isEmpty()) {
            return candidate;
        }
        String suffix = "_" + cs.getId().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        int maxBaseLen = 60 - suffix.length();
        String base = candidate.length() > maxBaseLen ? candidate.substring(0, maxBaseLen) : candidate;
        return base + suffix;
    }

    private static String buildSourceName(CompanySource cs) {
        String companyName = cs.getCompany().getName();
        String raw = companyName + " (" + cs.getAtsPlatform().name() + ")";
        return raw.length() > 150 ? raw.substring(0, 150) : raw;
    }

    @Transactional
    public JobSourceResponse updateStatus(UUID id, boolean active) {
        JobSource entity = findJobSource(id);
        entity.setActive(active);
        if (!active) {
            entity.setHealthStatus(SourceHealthStatus.DISABLED);
        } else if (entity.getHealthStatus() == SourceHealthStatus.DISABLED) {
            entity.setHealthStatus(entity.getConsecutiveFailureCount() > 0
                    ? SourceHealthStatus.DEGRADED
                    : SourceHealthStatus.UNKNOWN);
        }
        return toResponse(jobSourceRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<JobSourceHealthSummary> getHealthSummary() {
        return jobSourceRepository.findAll().stream()
                .map(js -> new JobSourceHealthSummary(
                        js.getId(),
                        js.getSourceCode(),
                        js.getSourceName(),
                        js.getAtsPlatform(),
                        js.isActive(),
                        js.getHealthStatus(),
                        js.getFailureCount(),
                        js.getConsecutiveFailureCount(),
                        js.getLastHttpStatus(),
                        js.getLastError(),
                        js.getLastAttemptedAt(),
                        js.getLastSuccessAt(),
                        js.getLastFailureAt(),
                        js.getLastResponseDurationMs()
                ))
                .toList();
    }

    private JobSource findJobSource(UUID id) {
        return jobSourceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job source not found."));
    }

    public static JobSourceResponse toResponse(JobSource js) {
        return new JobSourceResponse(
                js.getId(),
                js.getSourceCode(),
                js.getSourceName(),
                js.getSourceCategory(),
                js.getBaseUrl(),
                js.isActive(),
                js.getCompanySource() != null ? js.getCompanySource().getId() : null,
                js.getAtsPlatform(),
                js.getSourceType(),
                js.getDiscoveryPriority(),
                js.getRateLimitPerMinute(),
                js.getConcurrencyLimit(),
                js.getBackoffSeconds(),
                js.getHealthStatus(),
                js.getLastAttemptedAt(),
                js.getLastSuccessAt(),
                js.getLastFailureAt(),
                js.getFailureCount(),
                js.getConsecutiveFailureCount(),
                js.getLastHttpStatus(),
                js.getLastError(),
                js.getLastResponseDurationMs(),
                js.getSourceMetadata(),
                js.getCreatedAt(),
                js.getUpdatedAt()
        );
    }
}
