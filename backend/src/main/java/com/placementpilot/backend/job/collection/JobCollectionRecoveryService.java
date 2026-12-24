package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.job.collection.scheduler.JobCollectionProperties;
import com.placementpilot.backend.job.entity.CollectionRunStatus;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import com.placementpilot.backend.job.repository.JobCollectionRunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Recovers orphaned {@code RUNNING} {@link JobCollectionRun} records left behind by
 * crashes, restarts, or stalled executions.
 *
 * <p><strong>Single-instance assumption:</strong> {@link JobCollectionOrchestrator} tracks
 * active runs in-memory via {@code activeSourceIds}, assuming a single backend instance in
 * Phase 1; this in-memory lock does not coordinate multiple backend instances.
 *
 * <p><strong>Recovery cadence:</strong> {@link #recoverOrphanedRunsOnStartup()} runs once at
 * startup ({@link ApplicationReadyEvent}), and {@link #recoverStaleRunsPeriodically()} runs
 * on {@code app.discovery.collection.stale-run-recovery-interval-ms} (default 15 minutes)
 * when {@code app.discovery.collection.stale-run-recovery-enabled=true}, recovering runs
 * older than {@code staleRunTimeoutMinutes} (default 45 minutes) that are not active in
 * {@code activeSourceIds}.
 */
@Service
public class JobCollectionRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(JobCollectionRecoveryService.class);

    private final JobCollectionRunRepository runRepository;
    private final JobCollectionOrchestrator orchestrator;
    private final JobCollectionProperties properties;

    public JobCollectionRecoveryService(
            JobCollectionRunRepository runRepository,
            JobCollectionOrchestrator orchestrator,
            JobCollectionProperties properties
    ) {
        this.runRepository = runRepository;
        this.orchestrator = orchestrator;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void recoverOrphanedRunsOnStartup() {
        int recovered = recoverOrphanedRuns(Instant.now());
        if (recovered > 0) {
            log.warn("Recovered {} orphaned RUNNING job collection run(s) on startup.", recovered);
        }
    }

    @Scheduled(
            initialDelayString = "${app.discovery.collection.stale-run-recovery-interval-ms:900000}",
            fixedDelayString = "${app.discovery.collection.stale-run-recovery-interval-ms:900000}"
    )
    @Transactional
    public void recoverStaleRunsPeriodically() {
        if (!properties.isStaleRunRecoveryEnabled()) {
            return;
        }
        int recovered = recoverStaleRuns(Instant.now());
        if (recovered > 0) {
            log.warn("Recovered {} stale RUNNING job collection run(s) during periodic sweep.", recovered);
        }
    }

    @Transactional
    public int recoverOrphanedRuns(Instant now) {
        List<JobCollectionRun> running = runRepository.findByStatus(CollectionRunStatus.RUNNING);
        return markInterrupted(running, now, "Collection run interrupted by backend restart.");
    }

    @Transactional
    public int recoverStaleRuns(Instant now) {
        long timeoutMinutes = Math.max(1L, properties.getStaleRunTimeoutMinutes());
        Instant cutoff = now.minus(Duration.ofMinutes(timeoutMinutes));
        List<JobCollectionRun> stale = runRepository.findByStatusAndStartedAtBefore(
                CollectionRunStatus.RUNNING, cutoff);
        return markInterrupted(stale, now,
                "Collection run exceeded stale-run timeout of " + timeoutMinutes + " minute(s).");
    }

    private int markInterrupted(List<JobCollectionRun> candidates, Instant finishedAt, String summary) {
        int recovered = 0;
        for (JobCollectionRun run : candidates) {
            UUID sourceId = run.getJobSource() != null ? run.getJobSource().getId() : null;
            if (sourceId != null && orchestrator.isSourceRunning(sourceId)) {
                continue;
            }
            run.setStatus(CollectionRunStatus.FAILED);
            run.setFinishedAt(finishedAt);
            run.setErrorCategory(CollectionErrorCategories.INTERRUPTED);
            run.setErrorSummary(summary);
            runRepository.save(run);
            recovered++;
        }
        return recovered;
    }
}
