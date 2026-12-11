package com.placementpilot.backend.job.collection.adapter;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.job.collection.ProviderRateLimiter;
import com.placementpilot.backend.job.entity.JobSource;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Registry of {@link JobSourceAdapter} implementations and factory for validated
 * {@link AdapterContext}s. A source without a verified provider tenant identifier is
 * never collected (no fabrication from company names).
 */
@Component
public class AdapterRegistry {

    private final Map<AtsPlatform, JobSourceAdapter> adaptersByPlatform = new EnumMap<>(AtsPlatform.class);
    private final ProviderRateLimiter rateLimiter;

    public AdapterRegistry(List<JobSourceAdapter> adapters, ProviderRateLimiter rateLimiter) {
        for (JobSourceAdapter adapter : adapters) {
            adaptersByPlatform.put(adapter.platform(), adapter);
        }
        this.rateLimiter = rateLimiter;
    }

    public Optional<JobSourceAdapter> forSource(JobSource jobSource) {
        JobSourceAdapter adapter = adaptersByPlatform.get(jobSource.getAtsPlatform());
        if (adapter == null || !adapter.supports(jobSource)) {
            return Optional.empty();
        }
        return Optional.of(adapter);
    }

    /**
     * Builds a collection context, or throws {@code BusinessValidationException} when the
     * source lacks a linked company source with a verified tenant identifier. Callers
     * translate this into a {@code CONFIGURATION_MISSING} run failure.
     */
    public AdapterContext buildContext(JobSource jobSource, Instant collectedAt, int maxResponseBytes) {
        CompanySource companySource = jobSource.getCompanySource();
        if (companySource == null) {
            throw new BusinessValidationException("Job source is not linked to a company source.");
        }
        String tenant = companySource.getAtsTenantIdentifier();
        if (tenant == null || tenant.isBlank()) {
            throw new BusinessValidationException("Company source has no verified ATS tenant identifier.");
        }
        return new AdapterContext(jobSource, tenant.trim(), collectedAt, maxResponseBytes, rateLimiter);
    }
}
