package com.placementpilot.backend.job.collection.adapter;

import com.placementpilot.backend.company.entity.AtsPlatform;

/**
 * Metadata describing a registered {@link JobSourceAdapter} without leaking
 * provider-specific logic into orchestration or matching code.
 */
public record ProviderDescriptor(
        String providerCode,
        AtsPlatform platform,
        ProviderCategory category,
        boolean requiresCompanyTenant,
        int defaultPriority
) {
}
