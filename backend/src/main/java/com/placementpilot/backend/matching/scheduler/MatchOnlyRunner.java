package com.placementpilot.backend.matching.scheduler;

import com.placementpilot.backend.matching.dto.MatchDtos.FindMyMatchesSummaryResponse;
import com.placementpilot.backend.matching.service.AutoMatchingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Opt-in, single-candidate matching runner used in controlled {@code -MatchOnly} mode.
 * Disabled by default; never runs for unrelated accounts and never dispatches notifications.
 */
@Component
@ConditionalOnProperty(name = "app.matching.match-only.enabled", havingValue = "true")
public class MatchOnlyRunner {

    private static final Logger log = LoggerFactory.getLogger(MatchOnlyRunner.class);

    private final AutoMatchingService autoMatchingService;
    private final String targetUserIdRaw;

    public MatchOnlyRunner(
            AutoMatchingService autoMatchingService,
            @Value("${app.matching.match-only.user-id:}") String targetUserIdRaw
    ) {
        this.autoMatchingService = autoMatchingService;
        this.targetUserIdRaw = targetUserIdRaw;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        if (targetUserIdRaw == null || targetUserIdRaw.isBlank()) {
            log.info("MatchOnlyRunner enabled without target user-id; waiting for authenticated manual trigger (/api/v1/matches/find-mine).");
            return;
        }
        UUID userId;
        try {
            userId = UUID.fromString(targetUserIdRaw.trim());
        } catch (IllegalArgumentException ex) {
            log.error("MatchOnlyRunner aborted: invalid app.matching.match-only.user-id format.");
            return;
        }
        log.info("MatchOnlyRunner starting bounded matching pass for configured candidate account.");
        try {
            FindMyMatchesSummaryResponse summary = autoMatchingService.runForUser(userId);
            log.info("MatchOnlyRunner completed evaluated={} qualified={} belowThreshold={} ineligible={} alreadyCurrent={} failed={} obsolete={} durationMs={}",
                    summary.evaluated(),
                    summary.qualified(),
                    summary.belowThreshold(),
                    summary.ineligible(),
                    summary.alreadyCurrent(),
                    summary.failed(),
                    summary.obsoleteDiscarded(),
                    summary.durationMs());
        } catch (Exception ex) {
            log.warn("MatchOnlyRunner finished with error: {}", ex.getMessage());
        }
    }
}
