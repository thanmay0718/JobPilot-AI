package com.placementpilot.backend.notification.scheduler;

import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationRunSummary;
import com.placementpilot.backend.notification.service.NotificationOrchestrationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Periodic scheduler for converting qualified job matches into deduplicated
 * notification and delivery-ready records.
 * Disabled by default; enable with {@code app.notifications.orchestration.enabled=true}.
 */
@Component
@ConditionalOnProperty(name = "app.notifications.orchestration.enabled", havingValue = "true")
public class NotificationOrchestrationScheduler {

    private static final Logger log = LoggerFactory.getLogger(NotificationOrchestrationScheduler.class);

    private final NotificationOrchestrationService orchestrationService;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public NotificationOrchestrationScheduler(NotificationOrchestrationService orchestrationService) {
        this.orchestrationService = orchestrationService;
    }

    @Scheduled(
            initialDelayString = "${app.notifications.orchestration.initial-delay-ms:90000}",
            fixedDelayString = "${app.notifications.orchestration.poll-interval-ms:300000}"
    )
    public void scheduledRun() {
        if (!running.compareAndSet(false, true)) {
            log.debug("Skipping notification orchestration cycle because previous run is still active");
            return;
        }
        try {
            NotificationRunSummary s = orchestrationService.runCycle();
            log.info("Notification orchestration completed inspected={} eligible={} created={} duplicatesPrevented={} email={} whatsapp={} inApp={} deferred={} disabledSkipped={} staleSkipped={} expiredSkipped={} cancelled={} failed={} durationMs={}",
                    s.qualifiedMatchesInspected(),
                    s.eligibleNotifications(),
                    s.notificationsCreated(),
                    s.duplicatesPrevented(),
                    s.emailDeliveriesPrepared(),
                    s.whatsappDeliveriesPrepared(),
                    s.inAppNotificationsCreated(),
                    s.quietHourDeferrals(),
                    s.disabledChannelsSkipped(),
                    s.staleMatchesSkipped(),
                    s.expiredJobsSkipped(),
                    s.pendingDeliveriesCancelled(),
                    s.failedAttempts(),
                    s.durationMs());
        } finally {
            running.set(false);
        }
    }
}
