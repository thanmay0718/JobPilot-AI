package com.placementpilot.backend.notification.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Production scheduler invoking {@link GmailDigestDeliveryService#runScheduledPass}.
 * Disabled by default; active only when {@code app.notifications.gmail.enabled=true}
 * and {@code app.notifications.gmail.job-alert-email-enabled=true}.
 */
@Component
@ConditionalOnProperty(
        name = {"app.notifications.gmail.enabled", "app.notifications.gmail.job-alert-email-enabled"},
        havingValue = "true"
)
public class GmailDigestScheduler {

    private static final Logger log = LoggerFactory.getLogger(GmailDigestScheduler.class);

    private final GmailDigestDeliveryService digestDeliveryService;
    private final GmailProperties properties;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public GmailDigestScheduler(GmailDigestDeliveryService digestDeliveryService, GmailProperties properties) {
        this.digestDeliveryService = digestDeliveryService;
        this.properties = properties;
    }

    @Scheduled(
            initialDelayString = "${app.notifications.gmail.digest-initial-delay-ms:180000}",
            fixedDelayString = "${app.notifications.gmail.digest-poll-interval-ms:900000}"
    )
    public void scheduledDigestRun() {
        if (!running.compareAndSet(false, true)) {
            log.debug("Skipping scheduled Gmail digest cycle because previous execution is still active");
            return;
        }
        try {
            List<GmailDigestDeliveryService.DigestRunResult> results =
                    digestDeliveryService.runScheduledPass(Instant.now(), Math.max(1, properties.getBatchSize()));
            if (!results.isEmpty()) {
                long sent = results.stream().filter(GmailDigestDeliveryService.DigestRunResult::providerAccepted).count();
                long dryRun = results.stream().filter(r -> r.executed() && r.dryRun()).count();
                log.info("Gmail digest pass completed users={} sent={} dryRunPrepared={}", results.size(), sent, dryRun);
            }
        } finally {
            running.set(false);
        }
    }
}
