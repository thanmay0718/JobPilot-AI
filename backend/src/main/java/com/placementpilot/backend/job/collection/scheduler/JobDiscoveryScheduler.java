package com.placementpilot.backend.job.collection.scheduler;

import com.placementpilot.backend.job.collection.JobCollectionOrchestrator;
import com.placementpilot.backend.job.collection.lifecycle.JobLifecycleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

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

    public JobDiscoveryScheduler(
            JobCollectionOrchestrator orchestrator,
            JobLifecycleService lifecycleService
    ) {
        this.orchestrator = orchestrator;
        this.lifecycleService = lifecycleService;
    }

    @Scheduled(fixedDelayString = "${app.discovery.collection.poll-interval-ms:300000}")
    public void scheduledCollection() {
        Instant now = Instant.now();
        log.debug("Starting scheduled job collection cycle at {}", now);
        orchestrator.runScheduledCycle(now);
    }

    @Scheduled(fixedDelayString = "${app.discovery.collection.expiration-interval-ms:3600000}")
    public void scheduledExpirationSweep() {
        Instant now = Instant.now();
        int expired = lifecycleService.expireStaleJobs(now);
        if (expired > 0) {
            log.info("Scheduled expiration sweep marked {} jobs as EXPIRED", expired);
        }
    }
}
