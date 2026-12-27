package com.placementpilot.backend.matching.scheduler;

import com.placementpilot.backend.matching.service.AutoMatchingRunSummary;
import com.placementpilot.backend.matching.service.AutoMatchingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Periodic scheduler for automatic job matching.
 * Disabled by default; enable with {@code app.matching.auto.enabled=true}.
 * Uses an in-process guard to prevent overlapping executions within a single instance.
 */
@Component
@ConditionalOnProperty(name = "app.matching.auto.enabled", havingValue = "true")
public class AutoMatchingScheduler {

    private static final Logger log = LoggerFactory.getLogger(AutoMatchingScheduler.class);

    private final AutoMatchingService autoMatchingService;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public AutoMatchingScheduler(AutoMatchingService autoMatchingService) {
        this.autoMatchingService = autoMatchingService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        int recovered = autoMatchingService.recoverStaleProcessing();
        if (recovered > 0) {
            log.info("Startup recovery reset {} stale PROCESSING auto-match evaluations", recovered);
        }
    }

    @Scheduled(
            initialDelayString = "${app.matching.auto.initial-delay-ms:60000}",
            fixedDelayString = "${app.matching.auto.poll-interval-ms:300000}"
    )
    public void scheduledRun() {
        if (!running.compareAndSet(false, true)) {
            log.debug("Skipping scheduled auto-matching cycle because previous execution is still running");
            return;
        }
        try {
            AutoMatchingRunSummary summary = autoMatchingService.runCycle();
            log.info("Scheduled auto-matching cycle completed candidates={} jobs={} eligible={} calculated={} qualified={} unchangedSkipped={} ineligibleSkipped={} staleReEvaluated={} failed={} retries={} obsoleteDiscarded={} recovered={} durationMs={}",
                    summary.candidatesEvaluated(),
                    summary.jobsEvaluated(),
                    summary.eligibleCombinations(),
                    summary.matchesCalculated(),
                    summary.qualifiedMatches(),
                    summary.unchangedSkipped(),
                    summary.ineligibleSkipped(),
                    summary.staleReEvaluated(),
                    summary.failedEvaluations(),
                    summary.retriesScheduled(),
                    summary.obsoleteDiscarded(),
                    summary.staleProcessingRecovered(),
                    summary.durationMs());
        } finally {
            running.set(false);
        }
    }
}
