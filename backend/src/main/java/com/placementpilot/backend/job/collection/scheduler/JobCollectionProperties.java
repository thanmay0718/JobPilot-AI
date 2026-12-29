package com.placementpilot.backend.job.collection.scheduler;

import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Configuration properties governing scheduled job collection, bounded retries,
 * response size caps, and staged platform rollout.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.discovery.collection")
public class JobCollectionProperties {
    private static final Set<String> PILOT = Set.of(
            "GREENHOUSE_GROWW", "GREENHOUSE_GLEANWORK", "ASHBY_AIPRISE",
            "ASHBY_COMMURE", "ASHBY_HEADOUT", "ASHBY_SARVAM");
    private boolean discoveryOnly;

    public boolean restricted() {
        return discoveryOnly || restrictToAllowedSources || (allowedSourceCodes != null && !allowedSourceCodes.isEmpty());
    }

    public boolean validPilot() {
        return restrictToAllowedSources && PILOT.equals(allowedSourceCodes);
    }

    public boolean allows(String code) {
        return !restricted() || (validPilot() && code != null && PILOT.contains(code));
    }

    public boolean matchesPilotTenant(String code, AtsPlatform platform, String tenant) {
        return validPilot() && platform != null && tenant != null && code != null && PILOT.contains(code)
                && code.equals(platform.name() + "_" + tenant.toUpperCase(java.util.Locale.ROOT));
    }

    public boolean ownsAllSources(List<JobSourceRecord> records) {
        return !records.isEmpty() && records.stream().allMatch(record ->
                record.getJobSource() != null && allows(record.getJobSource().getSourceCode()));
    }

    /**
     * Master switch for periodic background collection. Disabled by default so tests and
     * unconfigured environments never initiate outbound provider requests automatically.
     */
    private boolean schedulerEnabled = false;

    /**
     * Interval in milliseconds between scheduled collection cycles.
     */
    private long pollIntervalMs = 300_000L;

    /**
     * Interval in milliseconds between controlled 72-hour stale-job expiration sweeps.
     */
    private long expirationIntervalMs = 3_600_000L;

    /**
     * Maximum response body size in bytes accepted from any provider endpoint.
     */
    private int maxResponseBytes = 10 * 1024 * 1024;

    /**
     * Bounded retry count for transient network/5xx errors (never retried on 429 or 4xx).
     */
    private int maxRetries = 2;

    /**
     * Base delay in milliseconds for exponential backoff with jitter between retries.
     */
    private long retryBaseDelayMs = 1_000L;

    /**
     * Maximum number of concurrent source collection workers.
     */
    private int workerPoolSize = 4;

    /**
     * Stale-run timeout in minutes for recovering orphaned RUNNING collection runs.
     */
    private long staleRunTimeoutMinutes = 45L;

    /**
     * Whether periodic background recovery of stale RUNNING collection runs is enabled.
     */
    private boolean staleRunRecoveryEnabled = true;

    /**
     * Interval in milliseconds between periodic stale-run recovery sweeps.
     */
    private long staleRunRecoveryIntervalMs = 900_000L;

    /**
     * Rollout stage filter: only these ATS platforms are eligible for scheduled collection.
     */
    private Set<AtsPlatform> allowedPlatforms = EnumSet.of(
            AtsPlatform.GREENHOUSE,
            AtsPlatform.LEVER,
            AtsPlatform.ASHBY
    );

    /**
     * When true, scheduled collection fails closed to {@link #allowedSourceCodes} only.
     * Any enabled source outside the allowlist is skipped.
     */
    private boolean restrictToAllowedSources = false;

    /**
     * Explicit stable {@code job_sources.source_code} allowlist used when
     * {@link #restrictToAllowedSources} is true (or non-empty).
     */
    private Set<String> allowedSourceCodes = new java.util.LinkedHashSet<>();

    /**
     * Per-provider overrides keyed by provider code (e.g., GREENHOUSE, LEVER, ASHBY).
     * New providers default to disabled until explicitly enabled here.
     */
    private Map<String, ProviderSettings> providers = new LinkedHashMap<>();

    public ProviderSettings settingsFor(String providerCode) {
        if (providerCode == null || providerCode.isBlank()) {
            return new ProviderSettings();
        }
        ProviderSettings match = providers.get(providerCode.trim().toUpperCase(java.util.Locale.ROOT));
        if (match == null) {
            match = providers.get(providerCode.trim().toLowerCase(java.util.Locale.ROOT));
        }
        return match != null ? match : new ProviderSettings();
    }

    @Getter
    @Setter
    public static class ProviderSettings {
        private boolean enabled = false;
        private long pollIntervalMs = 300_000L;
        private int requestTimeoutMs = 15_000;
        private int maxResponseBytes = 10 * 1024 * 1024;
        private int maxPagesPerRun = 50;
        private int maxJobsPerRun = 500;
        private int rateLimitPerMinute = 30;
        private int maxRetries = 2;
        private long retryBaseDelayMs = 1_000L;
        private int maxConcurrentRequests = 1;
        private int priority = 10;
        private boolean authRequired = false;
        private List<String> allowedHosts = new ArrayList<>();
        private long failureCooldownSeconds = 300L;
    }
}
