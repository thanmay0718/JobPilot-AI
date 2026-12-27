package com.placementpilot.backend.notification.email;

import com.placementpilot.backend.notification.email.EmailDeliveryWorkerService.EmailDeliveryRunSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Periodic scheduler for Gmail email delivery.
 * Disabled by default; enable only with {@code app.notifications.gmail.enabled=true}.
 */
@Component
@ConditionalOnProperty(name = "app.notifications.gmail.enabled", havingValue = "true")
public class EmailDeliveryScheduler {

    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryScheduler.class);

    private final EmailDeliveryWorkerService workerService;
    private final GmailProperties properties;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public EmailDeliveryScheduler(EmailDeliveryWorkerService workerService, GmailProperties properties) {
        this.workerService = workerService;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        if (!properties.isDryRun()) {
            int recovered = workerService.recoverStaleClaims(Instant.now());
            if (recovered > 0) {
                log.info("Recovered {} stale PROCESSING email delivery claims on startup", recovered);
            }
        }
    }

    @Scheduled(
            initialDelayString = "${app.notifications.gmail.initial-delay-ms:120000}",
            fixedDelayString = "${app.notifications.gmail.poll-interval-ms:300000}"
    )
    public void scheduledRun() {
        if (!running.compareAndSet(false, true)) {
            log.debug("Skipping Gmail delivery cycle because previous execution is still active");
            return;
        }
        try {
            EmailDeliveryRunSummary s = workerService.runCycle();
            log.info("Gmail delivery cycle dryRun={} inspected={} claimed={} prepared={} deferred={} cancelled={} duplicates={} accepted={} retryable={} permanent={} ambiguous={} deadLetter={} durationMs={}",
                    properties.isDryRun(), s.inspected(), s.claimed(), s.prepared(), s.deferred(),
                    s.cancelled(), s.duplicatesPrevented(), s.accepted(), s.retryableFailures(),
                    s.permanentFailures(), s.ambiguousOutcomes(), s.deadLettered(), s.durationMs());
        } finally {
            running.set(false);
        }
    }
}
