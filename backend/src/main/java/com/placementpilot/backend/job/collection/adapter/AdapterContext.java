package com.placementpilot.backend.job.collection.adapter;

import com.placementpilot.backend.job.collection.ProviderRateLimiter;
import com.placementpilot.backend.job.entity.JobSource;

import java.time.Instant;

/**
 * Everything a provider adapter needs for one collection execution. The tenant identifier is
 * resolved from the verified {@code company_sources.ats_tenant_identifier} — adapters never
 * infer or fabricate it.
 */
public record AdapterContext(
        JobSource jobSource,
        String tenantIdentifier,
        Instant collectedAt,
        int maxResponseBytes,
        ProviderRateLimiter rateLimiter) {

    /**
     * Blocks until the source's rate limit allows the next provider request.
     */
    public void acquireRequestPermission() throws InterruptedException {
        rateLimiter.acquire(jobSource.getAtsPlatform(), jobSource.getRateLimitPerMinute());
    }
}
