package com.placementpilot.backend.notification.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer.RenderedEmail;
import com.placementpilot.backend.notification.email.LoginEmailTemplateRenderer.LoginEmailPayload;
import com.placementpilot.backend.notification.email.GmailApiClient.GmailSendResult;
import com.placementpilot.backend.notification.email.GmailApiClient.SendOutcome;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.entity.NotificationType;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.service.LoginSecurityNotificationService;
import com.placementpilot.backend.notification.service.NotificationEligibilityService;
import com.placementpilot.backend.notification.service.QuietHoursEvaluator;
import com.placementpilot.backend.notification.service.QuietHoursEvaluator.QuietHoursEvaluation;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Reliable, DB-claimed Gmail delivery worker.
 *
 * <p>Transaction boundaries:</p>
 * <ol>
 *   <li>Recover stale PROCESSING claims (submitted → UNKNOWN_OUTCOME, unsubmitted → PENDING).</li>
 *   <li>Claim eligible EMAIL delivery atomically via conditional UPDATE (skipped in DRY_RUN).</li>
 *   <li>Revalidate user, verified email, allowlist, preferences, quiet hours, job, and match.</li>
 *   <li>Mark {@code submissionStartedAt} in a short TX, then invoke Gmail API <b>outside</b> any TX.</li>
 *   <li>Persist provider outcome safely (never blindly retry AMBIGUOUS_OUTCOME).</li>
 * </ol>
 */
@Service
public class EmailDeliveryWorkerService {

    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryWorkerService.class);

    private final GmailProperties properties;
    private final NotificationDeliveryLogRepository deliveryLogRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final NotificationEligibilityService eligibilityService;
    private final QuietHoursEvaluator quietHoursEvaluator;
    private final EmailTemplateRenderer templateRenderer;
    private final LoginEmailTemplateRenderer loginEmailTemplateRenderer = new LoginEmailTemplateRenderer();
    private final GmailApiClient gmailApiClient;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate tx;
    private final String workerId;

    public EmailDeliveryWorkerService(
            GmailProperties properties,
            NotificationDeliveryLogRepository deliveryLogRepository,
            NotificationPreferenceRepository preferenceRepository,
            NotificationEligibilityService eligibilityService,
            QuietHoursEvaluator quietHoursEvaluator,
            EmailTemplateRenderer templateRenderer,
            GmailApiClient gmailApiClient,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.properties = properties;
        this.deliveryLogRepository = deliveryLogRepository;
        this.preferenceRepository = preferenceRepository;
        this.eligibilityService = eligibilityService;
        this.quietHoursEvaluator = quietHoursEvaluator;
        this.templateRenderer = templateRenderer;
        this.gmailApiClient = gmailApiClient;
        this.objectMapper = objectMapper;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.workerId = "worker-" + UUID.randomUUID().toString().substring(0, 8);
    }

    public EmailDeliveryRunSummary runCycle() {
        return runCycle(Instant.now());
    }

    public EmailDeliveryRunSummary runCycle(Instant now) {
        long startNanos = System.nanoTime();
        if (!properties.isEnabled()) {
            return EmailDeliveryRunSummary.disabled();
        }
        if (!properties.isLoginEmailEnabled() && !properties.isJobAlertEmailEnabled()) {
            return EmailDeliveryRunSummary.disabled();
        }
        if (!properties.isDryRun()) {
            properties.validateForLiveMode();
        }

        Counters c = new Counters();
        if (!properties.isDryRun()) {
            recoverStaleClaims(now);
        }

        int batchSize = Math.max(1, properties.getBatchSize());
        int maxPerRun = Math.max(1, properties.getMaxPerRun());
        int fetchLimit = Math.min(batchSize, maxPerRun);

        java.util.List<NotificationType> enabledTypes = new java.util.ArrayList<>(2);
        if (properties.isLoginEmailEnabled()) {
            enabledTypes.add(NotificationType.SYSTEM_ALERT);
        }
        if (properties.isJobAlertEmailEnabled()) {
            enabledTypes.add(NotificationType.JOB_MATCH_ALERT);
        }

        List<UUID> candidateIds = tx.execute(status -> {
            List<NotificationDeliveryLog> loaded = deliveryLogRepository.findClaimableDeliveriesByTypes(
                    NotificationChannel.EMAIL, enabledTypes, now, PageRequest.of(0, fetchLimit));
            if (loaded == null || loaded.isEmpty()) {
                return List.of();
            }
            List<UUID> ids = new java.util.ArrayList<>(loaded.size());
            for (NotificationDeliveryLog candidate : loaded) {
                if (isDeliveryTypeEnabled(candidate)) {
                    ids.add(candidate.getId());
                }
            }
            return ids;
        });

        if (candidateIds == null || candidateIds.isEmpty()) {
            return c.toSummary((System.nanoTime() - startNanos) / 1_000_000L);
        }

        for (UUID candidateId : candidateIds) {
            c.inspected++;
            try {
                if (properties.isDryRun()) {
                    processDryRun(candidateId, now, c);
                } else {
                    processLive(candidateId, now, c);
                }
            } catch (Exception ex) {
                c.retryableFailures++;
                log.warn("Unexpected error processing email deliveryId={}", candidateId);
            }
        }

        return c.toSummary((System.nanoTime() - startNanos) / 1_000_000L);
    }

    public int recoverStaleClaims(Instant now) {
        Instant staleBefore = now.minus(Duration.ofMinutes(Math.max(1, properties.getLeaseTimeoutMinutes())));
        Integer total = tx.execute(status -> {
            int unknown = deliveryLogRepository.recoverStaleSubmittedClaims(NotificationChannel.EMAIL, staleBefore);
            int reset = deliveryLogRepository.recoverStaleUnsubmittedClaims(NotificationChannel.EMAIL, staleBefore);
            return unknown + reset;
        });
        return total == null ? 0 : total;
    }

    private void processDryRun(UUID deliveryId, Instant now, Counters c) {
        tx.executeWithoutResult(status -> {
            NotificationDeliveryLog entry = deliveryLogRepository.findById(deliveryId).orElse(null);
            if (entry == null || entry.getChannel() != NotificationChannel.EMAIL) {
                return;
            }
            PreparationResult prep = prepareAndValidate(entry, now);
            if (prep.cancelReason() != null) {
                c.cancelled++;
                return;
            }
            if (prep.deferUntil() != null || prep.deferIndefinitely()) {
                c.deferred++;
                return;
            }
            // Dry-run renders HTML + plain-text without calling Gmail, marking SENT, or consuming attempts.
            c.prepared++;
        });
    }

    private void processLive(UUID deliveryId, Instant now, Counters c) {
        Integer claimed = tx.execute(status -> deliveryLogRepository.tryClaimDeliveryByRoutes(
                deliveryId, workerId, now, List.of("INSTANT", "TRANSACTIONAL")));
        if (claimed == null || claimed == 0) {
            c.duplicatesPrevented++;
            return;
        }
        c.claimed++;

        PreparationResult prep = tx.execute(status -> {
            NotificationDeliveryLog entry = deliveryLogRepository.findById(deliveryId).orElse(null);
            if (entry == null) {
                return PreparationResult.cancel("NOT_FOUND");
            }
            PreparationResult res = prepareAndValidate(entry, now);
            if (res.cancelReason() != null) {
                entry.setDeliveryStatus(DeliveryStatus.CANCELLED);
                entry.setCancelledReason(res.cancelReason());
                entry.setLockedAt(null);
                entry.setLockedBy(null);
                deliveryLogRepository.save(entry);
            } else if (res.rerouteToDigest()) {
                entry.setDeliveryRoute("DIGEST");
                entry.setDeliveryStatus(DeliveryStatus.PENDING);
                entry.setScheduledFor(null);
                entry.setLockedAt(null);
                entry.setLockedBy(null);
                deliveryLogRepository.save(entry);
            } else if (res.deferIndefinitely()) {
                entry.setDeliveryStatus(DeliveryStatus.DEFERRED);
                entry.setScheduledFor(null);
                entry.setLockedAt(null);
                entry.setLockedBy(null);
                deliveryLogRepository.save(entry);
            } else if (res.deferUntil() != null) {
                entry.setDeliveryStatus(DeliveryStatus.DEFERRED);
                entry.setScheduledFor(res.deferUntil());
                entry.setLockedAt(null);
                entry.setLockedBy(null);
                deliveryLogRepository.save(entry);
            } else {
                // Mark submissionStartedAt BEFORE calling Gmail so crash recovery knows it is ambiguous.
                entry.setSubmissionStartedAt(now);
                deliveryLogRepository.save(entry);
            }
            return res;
        });

        if (prep == null || prep.cancelReason() != null) {
            c.cancelled++;
            return;
        }
        if (prep.rerouteToDigest() || prep.deferIndefinitely() || prep.deferUntil() != null) {
            c.deferred++;
            return;
        }
        c.prepared++;

        // Execute Gmail HTTP call strictly OUTSIDE any database transaction.
        GmailSendResult sendResult = gmailApiClient.sendRawMessage(prep.renderedEmail().base64UrlRawMime());
        persistOutcome(deliveryId, sendResult, Instant.now(), c);
    }

    private PreparationResult prepareAndValidate(NotificationDeliveryLog entry, Instant now) {
        Notification notification = entry.getNotification();
        User user = notification.getUser();
        Job job = notification.getJob();
        JobMatch match = notification.getJobMatch();
        NotificationPreference pref = preferenceRepository.findByUserId(user.getId()).orElse(null);

        if (user == null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            return PreparationResult.cancel("USER_INACTIVE");
        }
        if (!user.isEmailVerified() || user.getEmail() == null || user.getEmail().isBlank()) {
            return PreparationResult.cancel("EMAIL_UNVERIFIED");
        }
        if (!isRecipientAllowed(user.getEmail())) {
            return PreparationResult.cancel("RECIPIENT_NOT_ALLOWLISTED");
        }

        // Security login notifications are independent of job/match/threshold/quiet-hours rules,
        // but must honor GMAIL_LOGIN_EMAIL_ENABLED even for previously queued rows.
        boolean isLoginEmail = isLoginSecurityNotification(notification);
        if (isLoginEmail) {
            if (!properties.isLoginEmailEnabled()) {
                return PreparationResult.deferIndefinite();
            }
            LoginEmailPayload loginPayload = parseLoginPayload(notification.getPayloadJson());
            if (loginPayload == null) {
                return PreparationResult.cancel("INVALID_PAYLOAD");
            }
            String senderAddr = properties.getSenderAddress().isBlank()
                    ? "noreply@jobpilot.local"
                    : properties.getSenderAddress();
            RenderedEmail rendered = loginEmailTemplateRenderer.render(
                    loginPayload, user.getEmail(), senderAddr, properties.getSenderName());
            return PreparationResult.ready(rendered);
        }

        // Job alert emails must explicitly honor GMAIL_JOB_ALERTS_ENABLED.
        if (!properties.isJobAlertEmailEnabled()) {
            return PreparationResult.deferIndefinite();
        }

        if (job == null || job.getStatus() != JobStatus.ACTIVE) {
            return PreparationResult.cancel("JOB_INACTIVE");
        }
        if (job.isEligibleForExpiration(now)) {
            return PreparationResult.cancel("JOB_EXPIRED");
        }
        if (!eligibilityService.resolveEnabledChannels(pref).contains(NotificationChannel.EMAIL)) {
            return PreparationResult.cancel("CHANNEL_DISABLED");
        }
        if (match != null && match.isStale()) {
            return PreparationResult.cancel("MATCH_STALE");
        }
        if (match != null && !match.isLatest()) {
            return PreparationResult.cancel("MATCH_NOT_LATEST");
        }
        if (match != null && match.getMatchScore() != null) {
            int minScore = eligibilityService.resolveEffectiveMinScore(user.getId(), pref);
            if (match.getMatchScore().compareTo(BigDecimal.valueOf(minScore)) < 0) {
                return PreparationResult.cancel("BELOW_USER_THRESHOLD");
            }
        }
        if (pref != null && pref.isPaused()) {
            return PreparationResult.deferIndefinite();
        }
            if (pref != null && ("DAILY_DIGEST".equals(pref.getDeliveryMode())
                    || "CUSTOM_SCHEDULE".equals(pref.getDeliveryMode()))) {
                return PreparationResult.rerouteDigest();
            }
        if (pref != null && (!pref.isImmediateEnabled()
                || "EMAIL_DISABLED".equals(pref.getDeliveryMode()))) {
            return PreparationResult.deferIndefinite();
        }
        // Enforce immediate exceptional-match threshold and independent INSTANT daily cap
        // only for JOB_MATCH_ALERT. Transactional verification & security emails are exempt.
        int effectiveImmediateMin = Math.max(
                properties.getImmediateMinMatchScore(),
                pref != null && pref.getInstantMinMatchScore() != null ? pref.getInstantMinMatchScore().intValue() : 90
        );
        if (match != null && match.getMatchScore() != null) {
            int minScore = eligibilityService.resolveEffectiveMinScore(user.getId(), pref);
            int immediateThreshold = Math.max(minScore, effectiveImmediateMin);
            if (match.getMatchScore().compareTo(BigDecimal.valueOf(immediateThreshold)) < 0) {
                if (pref != null && "HYBRID".equals(pref.getDeliveryMode())) {
                    return PreparationResult.rerouteDigest();
                }
                return PreparationResult.deferIndefinite();
            }
        }
        java.time.ZoneId userZone = java.time.ZoneId.of(
                pref != null && pref.getTimezone() != null ? pref.getTimezone() : NotificationPreference.DEFAULT_TIMEZONE);
        Instant startOfLocalDay = java.time.LocalDate.ofInstant(now, userZone).atStartOfDay(userZone).toInstant();
        int maxImmediate = pref != null && pref.getMaxImmediatePerDay() != null
                ? Math.min(pref.getMaxImmediatePerDay().intValue(), Math.max(1, properties.getMaxImmediatePerDay()))
                : Math.max(1, properties.getMaxImmediatePerDay());
        long sentImmediateToday = deliveryLogRepository.countImmediateMessagesSentSince(
                user.getId(), NotificationChannel.EMAIL, startOfLocalDay);
        if (sentImmediateToday >= maxImmediate) {
            if (pref != null && "HYBRID".equals(pref.getDeliveryMode())) {
                return PreparationResult.rerouteDigest();
            }
            return PreparationResult.deferUntil(java.time.LocalDate.ofInstant(now, userZone)
                    .plusDays(1).atStartOfDay(userZone).toInstant());
        }
        QuietHoursEvaluation qh = quietHoursEvaluator.evaluate(pref, now);
        if (qh.inQuietHours()) {
            return PreparationResult.deferUntil(qh.nextAllowedUtcInstant());
        }

        NotificationPayload payload = parsePayload(notification.getPayloadJson());
        if (payload == null) {
            return PreparationResult.cancel("INVALID_PAYLOAD");
        }
        String senderAddr = properties.getSenderAddress().isBlank()
                ? "noreply@jobpilot.local"
                : properties.getSenderAddress();
        RenderedEmail rendered = templateRenderer.render(payload, user.getEmail(), senderAddr, properties.getSenderName());
        return PreparationResult.ready(rendered);
    }

    private void persistOutcome(UUID deliveryId, GmailSendResult result, Instant now, Counters c) {
        tx.executeWithoutResult(status -> {
            NotificationDeliveryLog entry = deliveryLogRepository.findById(deliveryId).orElse(null);
            if (entry == null || entry.getDeliveryStatus() != DeliveryStatus.PROCESSING
                    || !workerId.equals(entry.getLockedBy())) {
                // Stale worker must never overwrite a newer delivery state.
                return;
            }
            entry.setLockedAt(null);
            entry.setLockedBy(null);

            switch (result.outcome()) {
                case ACCEPTED -> {
                    entry.setDeliveryStatus(DeliveryStatus.SENT);
                    entry.setProviderMessageId(result.providerMessageId());
                    entry.setSentAt(now);
                    entry.setNextRetryAt(null);
                    entry.setErrorCode(null);
                    entry.setErrorMessage(null);
                    c.accepted++;
                }
                case AMBIGUOUS_OUTCOME -> {
                    entry.setDeliveryStatus(DeliveryStatus.UNKNOWN_OUTCOME);
                    entry.setErrorCode(truncate(result.errorCode(), 60));
                    entry.setErrorMessage(result.errorMessage());
                    entry.setNextRetryAt(null);
                    c.ambiguous++;
                }
                case PERMANENT_FAILURE, AUTH_FAILURE -> {
                    entry.setDeliveryStatus(DeliveryStatus.FAILED);
                    entry.setErrorCode(truncate(result.errorCode(), 60));
                    entry.setErrorMessage(result.errorMessage());
                    entry.setNextRetryAt(null);
                    c.permanentFailures++;
                }
                case RETRYABLE_FAILURE, RATE_LIMITED -> {
                    entry.setSubmissionStartedAt(null);
                    int maxAttempts = Math.max(1, entry.getMaxAttempts() != null ? entry.getMaxAttempts() : properties.getMaxRetries());
                    if (entry.getAttemptCount() >= maxAttempts) {
                        entry.setDeliveryStatus(DeliveryStatus.DEAD_LETTER);
                        entry.setErrorCode(truncate(result.errorCode(), 60));
                        entry.setErrorMessage(result.errorMessage());
                        entry.setNextRetryAt(null);
                        c.deadLettered++;
                    } else {
                        long base = Math.max(1L, properties.getRetryBaseDelaySeconds());
                        long backoff = result.retryAfterSeconds() != null
                                ? result.retryAfterSeconds()
                                : base * (1L << Math.min(entry.getAttemptCount() - 1, 6));
                        entry.setDeliveryStatus(DeliveryStatus.RETRY_SCHEDULED);
                        entry.setNextRetryAt(now.plusSeconds(backoff));
                        entry.setErrorCode(truncate(result.errorCode(), 60));
                        entry.setErrorMessage(result.errorMessage());
                        c.retryableFailures++;
                    }
                }
            }
            deliveryLogRepository.save(entry);
        });
    }

    private boolean isDeliveryTypeEnabled(NotificationDeliveryLog entry) {
        if (entry == null || entry.getNotification() == null) {
            return false;
        }
        if (isLoginSecurityNotification(entry.getNotification())) {
            return properties.isLoginEmailEnabled();
        }
        return properties.isJobAlertEmailEnabled();
    }

    private static boolean isLoginSecurityNotification(Notification notification) {
        return notification != null
                && notification.getNotificationType() == NotificationType.SYSTEM_ALERT
                && notification.getIdempotencyKey() != null
                && notification.getIdempotencyKey().startsWith(LoginSecurityNotificationService.IDEMPOTENCY_PREFIX);
    }

    private boolean isRecipientAllowed(String email) {
        List<String> allowlist = properties.getRecipientAllowlist();
        if (allowlist == null || allowlist.isEmpty()) {
            return false; // Fail closed: live sends require an explicit recipient allowlist.
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return allowlist.stream()
                .filter(a -> a != null && !a.isBlank())
                .map(a -> a.trim().toLowerCase(Locale.ROOT))
                .anyMatch(normalized::equals);
    }

    private NotificationPayload parsePayload(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, NotificationPayload.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private LoginEmailPayload parseLoginPayload(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, LoginEmailPayload.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private static String truncate(String val, int max) {
        if (val == null || val.length() <= max) return val;
        return val.substring(0, max);
    }

    private record PreparationResult(
            RenderedEmail renderedEmail,
            String cancelReason,
            Instant deferUntil,
            boolean deferIndefinitely,
            boolean rerouteToDigest
    ) {
        static PreparationResult ready(RenderedEmail email) { return new PreparationResult(email, null, null, false, false); }
        static PreparationResult cancel(String reason) { return new PreparationResult(null, reason, null, false, false); }
        static PreparationResult deferUntil(Instant at) { return new PreparationResult(null, null, at, false, false); }
        static PreparationResult deferIndefinite() { return new PreparationResult(null, null, null, true, false); }
        static PreparationResult rerouteDigest() { return new PreparationResult(null, null, null, false, true); }
    }

    private static class Counters {
        int inspected, claimed, prepared, deferred, cancelled, duplicatesPrevented;
        int accepted, retryableFailures, permanentFailures, ambiguous, deadLettered;

        EmailDeliveryRunSummary toSummary(long durationMs) {
            return new EmailDeliveryRunSummary(inspected, claimed, prepared, deferred, cancelled,
                    duplicatesPrevented, accepted, retryableFailures, permanentFailures,
                    ambiguous, deadLettered, durationMs);
        }
    }

    public record EmailDeliveryRunSummary(
            int inspected,
            int claimed,
            int prepared,
            int deferred,
            int cancelled,
            int duplicatesPrevented,
            int accepted,
            int retryableFailures,
            int permanentFailures,
            int ambiguousOutcomes,
            int deadLettered,
            long durationMs
    ) {
        static EmailDeliveryRunSummary disabled() {
            return new EmailDeliveryRunSummary(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0L);
        }
    }
}
