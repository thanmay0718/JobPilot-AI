package com.placementpilot.backend.job.collection.adapter;

import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.job.entity.JobSource;

/**
 * Contract for a public job board provider adapter. Adapters fetch raw job listings,
 * handle pagination/rate limits/timeouts, and return structured {@link com.placementpilot.backend.job.collection.ingestion.RawJobPayload}s.
 * They never modify canonical job lifecycle state. Adding a provider means adding an
 * implementation of this interface — orchestration logic stays unchanged.
 */
public interface JobSourceAdapter {

    AtsPlatform platform();

    default String providerCode() {
        return platform() != null ? platform().name() : getClass().getSimpleName();
    }

    default ProviderCategory category() {
        return ProviderCategory.COMPANY_ATS;
    }

    /**
     * Company-specific ATS adapters require a verified {@code company_sources.ats_tenant_identifier}.
     * Multi-company aggregator adapters return {@code false} so no tenant is fabricated.
     */
    default boolean requiresCompanyTenant() {
        return category() == ProviderCategory.COMPANY_ATS;
    }

    default ProviderDescriptor descriptor() {
        return new ProviderDescriptor(
                providerCode(),
                platform(),
                category(),
                requiresCompanyTenant(),
                category().defaultPriority()
        );
    }

    default boolean supports(JobSource jobSource) {
        return jobSource.getAtsPlatform() == platform();
    }

    AdapterResult collect(AdapterContext context);
}
