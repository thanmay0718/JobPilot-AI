package com.placementpilot.backend.job.collection.scheduler;

import com.placementpilot.backend.company.entity.AtsPlatform;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.EnumSet;
import java.util.Set;

/**
 * Configuration properties governing scheduled job collection, bounded retries,
 * response size caps, and staged platform rollout.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.discovery.collection")
public class JobCollectionProperties {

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
}
