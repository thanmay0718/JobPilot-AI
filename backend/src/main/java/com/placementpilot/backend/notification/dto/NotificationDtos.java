package com.placementpilot.backend.notification.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/**
 * Request and response DTOs for notification preferences and in-app notifications.
 * Internal delivery errors, provider credentials, and sensitive candidate PII are never exposed.
 */
public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationPreferenceRequest(
            @NotBlank(message = "Timezone is required.")
            String timezone,
            @NotNull(message = "emailEnabled is required.")
            Boolean emailEnabled,
            @NotNull(message = "whatsappEnabled is required.")
            Boolean whatsappEnabled,
            @NotNull(message = "inAppEnabled is required.")
            Boolean inAppEnabled,
            @NotNull(message = "immediateEnabled is required.")
            Boolean immediateEnabled,
            @NotNull(message = "minMatchScore is required.")
            @Min(value = 0, message = "minMatchScore must be between 0 and 100.")
            @Max(value = 100, message = "minMatchScore must be between 0 and 100.")
            Integer minMatchScore,
            LocalTime quietHoursStart,
            LocalTime quietHoursEnd,
            String deliveryMode,
            List<String> selectedDays,
            List<String> deliveryTimes,
            Integer digestSize,
            Integer instantMinMatchScore,
            Integer maxImmediatePerDay,
            Integer maxDigestsPerDay,
            Boolean paused
    ) {
        /** Backward-compatible constructor for legacy 8-field callers. */
        public NotificationPreferenceRequest(
                String timezone,
                Boolean emailEnabled,
                Boolean whatsappEnabled,
                Boolean inAppEnabled,
                Boolean immediateEnabled,
                Integer minMatchScore,
                LocalTime quietHoursStart,
                LocalTime quietHoursEnd
        ) {
            this(timezone, emailEnabled, whatsappEnabled, inAppEnabled, immediateEnabled,
                    minMatchScore, quietHoursStart, quietHoursEnd,
                    null, null, null, null, null, null, null, null);
        }
    }

    public record NotificationPreferenceResponse(
            String timezone,
            boolean emailEnabled,
            boolean whatsappEnabled,
            boolean inAppEnabled,
            boolean immediateEnabled,
            int minMatchScore,
            LocalTime quietHoursStart,
            LocalTime quietHoursEnd,
            String deliveryMode,
            List<String> selectedDays,
            List<String> deliveryTimes,
            int digestSize,
            int instantMinMatchScore,
            int maxImmediatePerDay,
            int maxDigestsPerDay,
            boolean paused,
            Instant nextExecutionAt,
            String nextExecutionLabel,
            Instant lastSuccessfulDeliveryAt,
            Instant lastAttemptAt,
            int scheduleVersion
    ) {
    }

    public record NotificationPayload(
            String companyName,
            String jobTitle,
            String location,
            String workMode,
            String experienceRequirement,
            BigDecimal matchScore,
            String confidenceLevel,
            List<String> matchedSkills,
            List<String> missingRequiredSkills,
            List<String> missingPreferredSkills,
            String applicationUrl,
            Instant jobPublishedAt
    ) {
    }

    public record NotificationResponse(
            UUID id,
            UUID jobMatchId,
            UUID jobId,
            String notificationType,
            String title,
            String body,
            boolean read,
            Instant readAt,
            Instant createdAt,
            NotificationPayload payload
    ) {
    }

    public record UnreadCountResponse(long unreadCount) {
    }

    public record MarkAllReadResponse(int markedCount) {
    }

    public record NotificationSummaryResponse(
            long unreadCount,
            long totalVisible,
            long exceptionalCount,
            long strongCount,
            long goodCount,
            long careerUpdatesCount,
            long accountSecurityCount,
            boolean inAppEnabled,
            boolean emailEnabled,
            boolean serverGmailJobAlertsEnabled,
            boolean serverGmailDryRun,
            boolean autoMatchingEnabled,
            boolean orchestrationEnabled,
            long qualifiedMatchesWithoutNotification,
            int digestHourLocal,
            int maxOpeningsPerDigest,
            int maxImmediatePerDay,
            NotificationResponse topSpotlight
    ) {
    }

    public record ReconciliationResult(
            boolean dryRun,
            int inspected,
            int eligibleMissing,
            int created,
            int alreadyNotified,
            int ineligible,
            int duplicatesPrevented
    ) {
    }

    public record NotificationRunSummary(
            int qualifiedMatchesInspected,
            int eligibleNotifications,
            int notificationsCreated,
            int duplicatesPrevented,
            int emailDeliveriesPrepared,
            int whatsappDeliveriesPrepared,
            int inAppNotificationsCreated,
            int quietHourDeferrals,
            int disabledChannelsSkipped,
            int staleMatchesSkipped,
            int expiredJobsSkipped,
            int pendingDeliveriesCancelled,
            int failedAttempts,
            long durationMs
    ) {
    }
}
