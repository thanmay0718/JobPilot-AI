package com.placementpilot.backend.job.collection.scheduler;

import com.placementpilot.backend.job.collection.JobCollectionOrchestrator;
import com.placementpilot.backend.job.collection.lifecycle.JobLifecycleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.core.env.Environment;

/**
 * Controlled periodic scheduler for job discovery collection and 72-hour stale-job expiration.
 * Enabled only when {@code app.discovery.collection.scheduler-enabled=true}.
 */
@Component
@ConditionalOnProperty(name = "app.discovery.collection.scheduler-enabled", havingValue = "true")
public class JobDiscoveryScheduler {

    private static final Logger log = LoggerFactory.getLogger(JobDiscoveryScheduler.class);

    private final JobCollectionOrchestrator orchestrator;
    private final JobLifecycleService lifecycleService;
    private final JobCollectionProperties properties;
    private final AtomicBoolean started = new AtomicBoolean();

    public JobDiscoveryScheduler(
            JobCollectionOrchestrator orchestrator,
            JobLifecycleService lifecycleService,
            JobCollectionProperties properties, Environment environment
    ) {
        this.orchestrator = orchestrator;
        this.lifecycleService = lifecycleService;
        this.properties = properties;
        if (properties.restricted() && !properties.validPilot()) {
            throw new IllegalStateException("Restricted discovery requires the exact six approved sources");
        }
        if (properties.isDiscoveryOnly()) {
            for (String key : new String[]{"app.matching.auto.enabled", "app.notifications.orchestration.enabled",
                    "app.notifications.gmail.enabled", "app.notifications.gmail.verification-email-enabled",
                    "app.notifications.gmail.login-email-enabled", "app.notifications.gmail.job-alert-email-enabled",
                    "app.notifications.login-email.enabled"}) {
                if (environment.getProperty(key, Boolean.class, true)) {
                    throw new IllegalStateException("Discovery-only requires disabled " + key);
                }
            }
            if (properties.isStaleRunRecoveryEnabled()
                    || !environment.getProperty("app.notifications.gmail.dry-run", Boolean.class, false)) {
                throw new IllegalStateException("Discovery-only requires Gmail dry-run and disabled recovery");
            }
        }
        log.info("Discovery restricted={} oneCycle={} sources={}", properties.restricted(),
                properties.isDiscoveryOnly(), properties.getAllowedSourceCodes());
    }

    @Scheduled(fixedDelayString = "${app.discovery.collection.poll-interval-ms:300000}")
    public void scheduledCollection() {
        if (properties.isDiscoveryOnly() && !started.compareAndSet(false, true)) return;
        Instant now = Instant.now();
        log.debug("Starting scheduled job collection cycle at {}", now);
        var runs = orchestrator.runScheduledCycle(now);
        if (properties.isDiscoveryOnly()) {
            int expired = lifecycleService.expireStaleJobs(Instant.now());
            log.info("Discovery-only cycle ended: runs={} expired={} automatic repeats disabled", runs.size(), expired);
        }
    }

    @Scheduled(fixedDelayString = "${app.discovery.collection.expiration-interval-ms:3600000}")
    public void scheduledExpirationSweep() {
        if (properties.isDiscoveryOnly()) return;
        Instant now = Instant.now();
        int expired = lifecycleService.expireStaleJobs(now);
        if (expired > 0) {
            log.info("Scheduled expiration sweep marked {} jobs as EXPIRED", expired);
        }
    }
}
