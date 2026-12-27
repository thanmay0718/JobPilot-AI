package com.placementpilot.backend.job.collection.adapter;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.job.collection.ProviderRateLimiter;
import com.placementpilot.backend.job.entity.JobSource;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Registry of {@link JobSourceAdapter} implementations and factory for validated
 * {@link AdapterContext}s. Supports both company-specific ATS adapters (which require
 * a verified tenant identifier) and multi-company aggregator adapters (which do not).
 */
@Component
public class AdapterRegistry {

    private final Map<AtsPlatform, JobSourceAdapter> adaptersByPlatform = new EnumMap<>(AtsPlatform.class);
    private final Map<String, JobSourceAdapter> adaptersByCode = new LinkedHashMap<>();
    private final ProviderRateLimiter rateLimiter;

    public AdapterRegistry(List<JobSourceAdapter> adapters, ProviderRateLimiter rateLimiter) {
        for (JobSourceAdapter adapter : adapters) {
            if (adapter.platform() != null) {
                adaptersByPlatform.put(adapter.platform(), adapter);
            }
            adaptersByCode.put(normalizeCode(adapter.providerCode()), adapter);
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

    public Optional<JobSourceAdapter> forProviderCode(String providerCode) {
        if (providerCode == null || providerCode.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(adaptersByCode.get(normalizeCode(providerCode)));
    }

    public Collection<ProviderDescriptor> descriptors() {
        return adaptersByCode.values().stream()
                .map(JobSourceAdapter::descriptor)
                .toList();
    }

    /**
     * Builds a collection context. Company-specific ATS adapters require a linked
     * {@link CompanySource} with a verified tenant identifier; aggregator adapters
     * ({@link JobSourceAdapter#requiresCompanyTenant()} == false) do not.
     */
    public AdapterContext buildContext(JobSource jobSource, Instant collectedAt, int maxResponseBytes) {
        JobSourceAdapter adapter = forSource(jobSource).orElse(null);
        boolean requiresTenant = adapter == null || adapter.requiresCompanyTenant();
        CompanySource companySource = jobSource.getCompanySource();

        if (requiresTenant) {
            if (companySource == null) {
                throw new BusinessValidationException("Job source is not linked to a company source.");
            }
            String tenant = companySource.getAtsTenantIdentifier();
            if (tenant == null || tenant.isBlank()) {
                throw new BusinessValidationException("Company source has no verified ATS tenant identifier.");
            }
            return new AdapterContext(jobSource, tenant.trim(), collectedAt, maxResponseBytes, rateLimiter);
        }

        String optionalTenant = companySource != null && companySource.getAtsTenantIdentifier() != null
                ? companySource.getAtsTenantIdentifier().trim()
                : "";
        return new AdapterContext(jobSource, optionalTenant, collectedAt, maxResponseBytes, rateLimiter);
    }

    private static String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }
}
