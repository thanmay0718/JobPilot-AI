package com.placementpilot.backend.notification.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchDetailsPayload;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import com.placementpilot.backend.notification.config.NotificationOrchestrationProperties;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationRunSummary;
import com.placementpilot.backend.notification.dto.NotificationDtos.ReconciliationResult;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.entity.NotificationType;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.NotificationContentBuilder.BuiltNotification;
import com.placementpilot.backend.notification.service.NotificationEligibilityService.EligibilityDecision;
import com.placementpilot.backend.notification.service.QuietHoursEvaluator.QuietHoursEvaluation;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Orchestrates conversion of qualified job matches into deduplicated logical
 * notifications and channel-specific delivery records.
 *
 * <p>No external Gmail or WhatsApp messages are dispatched by this service.</p>
 * <p>Each match is processed in an isolated {@code REQUIRES_NEW} transaction so a
 * duplicate constraint conflict or unexpected error never rolls back unrelated records.</p>
 */
@Service
public class NotificationOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationOrchestrationService.class);

    private final NotificationOrchestrationProperties properties;
    private final JobMatchRepository jobMatchRepository;
    private final MatchExplanationRepository matchExplanationRepository;
    private final JobLocationRepository jobLocationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationDeliveryLogRepository deliveryLogRepository;
    private final NotificationEligibilityService eligibilityService;
    private final NotificationContentBuilder contentBuilder;
    private final QuietHoursEvaluator quietHoursEvaluator;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate requiresNewTx;
    private final AtomicReference<ScanCursor> rollingCursor = new AtomicReference<>(ScanCursor.START);

    private record ScanCursor(Instant time, UUID id) {
        static final ScanCursor START = new ScanCursor(null, null);
    }

    public NotificationOrchestrationService(
            NotificationOrchestrationProperties properties,
            JobMatchRepository jobMatchRepository,
            MatchExplanationRepository matchExplanationRepository,
            JobLocationRepository jobLocationRepository,
            NotificationPreferenceRepository preferenceRepository,
            NotificationRepository notificationRepository,
            NotificationDeliveryLogRepository deliveryLogRepository,
            NotificationEligibilityService eligibilityService,
            NotificationContentBuilder contentBuilder,
            QuietHoursEvaluator quietHoursEvaluator,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.properties = properties;
        this.jobMatchRepository = jobMatchRepository;
        this.matchExplanationRepository = matchExplanationRepository;
        this.jobLocationRepository = jobLocationRepository;
        this.preferenceRepository = preferenceRepository;
        this.notificationRepository = notificationRepository;
        this.deliveryLogRepository = deliveryLogRepository;
        this.eligibilityService = eligibilityService;
        this.contentBuilder = contentBuilder;
        this.quietHoursEvaluator = quietHoursEvaluator;
        this.objectMapper = objectMapper;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public NotificationRunSummary runCycle() {
        return runCycle(Instant.now());
    }

    public NotificationRunSummary runCycle(Instant now) {
        long startNanos = System.nanoTime();
        int batchSize = Math.max(1, properties.getBatchSize());
        int maxPerRun = Math.max(1, properties.getMaxPerRun());
        Instant lookbackCutoff = now.minus(Duration.ofHours(Math.max(1, properties.getLookbackHours())));

        Counters c = new Counters();

        // 1. Revalidate existing PENDING/DEFERRED deliveries before creating new work.
        c.pendingDeliveriesCancelled = revalidatePendingDeliveries(now, batchSize);

        // 2. Scan recent unnotified qualified matches using a bounded rolling keyset cursor
        //    so temporarily ineligible matches (e.g., CHANNEL_DISABLED) never permanently starve
        //    later eligible matches, and wrap around after reaching the end.
        int maxWork = maxPerRun;
        int maxInspected = Math.max(maxWork * 5, batchSize);
        int workDone = 0;
        ScanCursor startCursor = rollingCursor.get();
        Instant afterTime = startCursor.time();
        UUID afterId = startCursor.id();
        boolean reachedEnd = false;

        boolean wrappedOnce = false;
        while (workDone < maxWork && c.qualifiedMatchesInspected < maxInspected) {
            List<JobMatch> matches = jobMatchRepository.findUnnotifiedQualifiedMatchesAfter(
                    MatchQualificationStatus.QUALIFIED,
                    lookbackCutoff,
                    afterTime,
                    afterId,
                    PageRequest.of(0, batchSize)
            );
            if (matches.isEmpty()) {
                if ((afterTime != null || afterId != null) && !wrappedOnce) {
                    afterTime = null;
                    afterId = null;
                    wrappedOnce = true;
                    continue;
                }
                reachedEnd = true;
                break;
            }
            for (JobMatch match : matches) {
                if (workDone >= maxWork || c.qualifiedMatchesInspected >= maxInspected) {
                    break;
                }
                afterTime = match.getGeneratedAt();
                afterId = match.getId();
                c.qualifiedMatchesInspected++;
                try {
                    NotificationDecisionReason outcome = processMatch(match.getId(), now, c);
                    if (outcome == NotificationDecisionReason.ELIGIBLE) {
                        workDone++;
                    }
                } catch (DataIntegrityViolationException divEx) {
                    if (isDuplicateConstraintViolation(divEx)) {
                        c.duplicatesPrevented++;
                    } else {
                        c.failedAttempts++;
                        workDone++;
                        log.warn("Non-duplicate integrity violation processing notification matchId={}", match.getId());
                    }
                } catch (Exception ex) {
                    c.failedAttempts++;
                    workDone++;
                    log.warn("Failed processing notification for matchId={}", match.getId());
                }
            }
            if (matches.size() < batchSize) {
                if (startCursor.time() != null && !wrappedOnce && workDone < maxWork
                        && c.qualifiedMatchesInspected < maxInspected) {
                    afterTime = null;
                    afterId = null;
                    wrappedOnce = true;
                    continue;
                }
                reachedEnd = true;
                break;
            }
        }
        rollingCursor.set(reachedEnd ? ScanCursor.START : new ScanCursor(afterTime, afterId));

        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new NotificationRunSummary(
                c.qualifiedMatchesInspected,
                c.eligibleNotifications,
                c.notificationsCreated,
                c.duplicatesPrevented,
                c.emailDeliveriesPrepared,
                c.whatsappDeliveriesPrepared,
                c.inAppNotificationsCreated,
                c.quietHourDeferrals,
                c.disabledChannelsSkipped,
                c.staleMatchesSkipped,
                c.expiredJobsSkipped,
                c.pendingDeliveriesCancelled,
                c.failedAttempts,
                durationMs
        );
    }

    /**
     * Bounded, idempotent reconciliation for a single candidate's existing qualified
     * recommendations that do not yet have a logical notification.
     *
     * <p>Historical recovery strictly creates <b>in-app notifications only</b> (never
     * floods Gmail). Supports {@code dryRun=true} to preview counts safely.</p>
     */
    public ReconciliationResult reconcileForUser(UUID userId, boolean dryRun) {
        return reconcileForUser(userId, dryRun, Instant.now(), 200);
    }

    public ReconciliationResult reconcileForUser(UUID userId, boolean dryRun, Instant now, int maxToProcess) {
        int limit = Math.max(1, Math.min(maxToProcess, 500));
        int batchSize = 50;
        int inspected = 0;
        int eligibleMissing = 0;
        int created = 0;
        int alreadyNotified = 0;
        int ineligible = 0;
        int duplicatesPrevented = 0;

        Instant cursorTime = null;
        UUID cursorId = null;

        while (inspected < limit) {
            List<JobMatch> batch = jobMatchRepository.findUnnotifiedQualifiedMatchesForUserBefore(
                    userId,
                    MatchQualificationStatus.QUALIFIED,
                    cursorTime,
                    cursorId,
                    PageRequest.of(0, Math.min(batchSize, limit - inspected))
            );
            if (batch.isEmpty()) {
                break;
            }
            for (JobMatch match : batch) {
                cursorTime = match.getGeneratedAt();
                cursorId = match.getId();
                inspected++;
                try {
                    if (dryRun) {
                        NotificationDecisionReason reason = requiresNewTx.execute(status -> {
                            JobMatch m = jobMatchRepository.findById(match.getId()).orElse(null);
                            if (m == null) {
                                return NotificationDecisionReason.INSUFFICIENT_DATA;
                            }
                            NotificationPreference pref = preferenceRepository.findByUserId(userId).orElse(null);
                            return eligibilityService.evaluate(m, m.getUser(), m.getJob(), pref, now).reason();
                        });
                        if (reason == NotificationDecisionReason.ELIGIBLE) {
                            eligibleMissing++;
                        } else if (reason == NotificationDecisionReason.ALREADY_NOTIFIED) {
                            alreadyNotified++;
                        } else {
                            ineligible++;
                        }
                    } else {
                        NotificationDecisionReason reason = processInAppOnlyForReconcile(match.getId(), now);
                        if (reason == NotificationDecisionReason.ELIGIBLE) {
                            eligibleMissing++;
                            created++;
                        } else if (reason == NotificationDecisionReason.ALREADY_NOTIFIED) {
                            alreadyNotified++;
                        } else {
                            ineligible++;
                        }
                    }
                } catch (DataIntegrityViolationException ex) {
                    if (isDuplicateConstraintViolation(ex)) {
                        duplicatesPrevented++;
                    } else {
                        ineligible++;
                    }
                }
            }
            if (batch.size() < batchSize) {
                break;
            }
        }

        return new ReconciliationResult(dryRun, inspected, eligibleMissing, created, alreadyNotified, ineligible, duplicatesPrevented);
    }

    private NotificationDecisionReason processInAppOnlyForReconcile(UUID matchId, Instant now) {
        return requiresNewTx.execute(status -> {
            JobMatch match = jobMatchRepository.findById(matchId).orElse(null);
            if (match == null) {
                return NotificationDecisionReason.INSUFFICIENT_DATA;
            }
            User user = match.getUser();
            Job job = match.getJob();
            NotificationPreference pref = preferenceRepository.findByUserId(user.getId()).orElse(null);
            EligibilityDecision decision = eligibilityService.evaluate(match, user, job, pref, now);
            if (!decision.eligible()) {
                return decision.reason();
            }
            if (!decision.enabledChannels().contains(NotificationChannel.IN_APP)) {
                return NotificationDecisionReason.CHANNEL_DISABLED;
            }
            MatchExplanation explanation = matchExplanationRepository.findByJobMatchId(match.getId()).orElse(null);
            MatchDetailsPayload details = explanation != null
                    ? readJson(explanation.getDetailsJson(), MatchDetailsPayload.class)
                    : null;
            List<JobLocation> locations = jobLocationRepository.findByJobId(job.getId());
            BuiltNotification built = contentBuilder.build(match, job, locations, explanation, details);

            Notification notification = new Notification();
            notification.setUser(user);
            notification.setJobMatch(match);
            notification.setJob(job);
            notification.setNotificationType(NotificationType.JOB_MATCH_ALERT);
            notification.setTitle(built.title());
            notification.setBody(built.body());
            notification.setRead(false);
            notification.setInAppVisible(true);
            notification.setIdempotencyKey(decision.idempotencyKey());
            notification.setPayloadJson(writeJson(built.payload()));
            notificationRepository.saveAndFlush(notification);
            return NotificationDecisionReason.ELIGIBLE;
        });
    }

    /**
     * Processes a single match ID in its own {@code REQUIRES_NEW} transaction.
     */
    public NotificationDecisionReason processMatch(UUID matchId, Instant now) {
        return processMatch(matchId, now, new Counters());
    }

    private NotificationDecisionReason processMatch(UUID matchId, Instant now, Counters c) {
        return requiresNewTx.execute(status -> {
            JobMatch match = jobMatchRepository.findById(matchId).orElse(null);
            if (match == null) {
                return NotificationDecisionReason.INSUFFICIENT_DATA;
            }
            User user = match.getUser();
            Job job = match.getJob();
            NotificationPreference pref = preferenceRepository.findByUserId(user.getId()).orElse(null);

            EligibilityDecision decision = eligibilityService.evaluate(match, user, job, pref, now);
            if (!decision.eligible()) {
                if (decision.reason() == NotificationDecisionReason.ALREADY_NOTIFIED) {
                    NotificationDecisionReason recovered = tryRecoverExistingNotification(match, user, job, pref, now, c, status);
                    if (recovered == NotificationDecisionReason.ELIGIBLE) {
                        return NotificationDecisionReason.ELIGIBLE;
                    }
                }
                recordRejectionCounter(decision.reason(), c);
                return decision.reason();
            }

            c.eligibleNotifications++;
            Set<NotificationChannel> enabledChannels = decision.enabledChannels();
            boolean inAppEnabled = enabledChannels.contains(NotificationChannel.IN_APP);

            MatchExplanation explanation = matchExplanationRepository.findByJobMatchId(match.getId()).orElse(null);
            MatchDetailsPayload details = explanation != null
                    ? readJson(explanation.getDetailsJson(), MatchDetailsPayload.class)
                    : null;
            List<JobLocation> locations = jobLocationRepository.findByJobId(job.getId());

            BuiltNotification built = contentBuilder.build(match, job, locations, explanation, details);

            Notification notification = new Notification();
            notification.setUser(user);
            notification.setJobMatch(match);
            notification.setJob(job);
            notification.setNotificationType(NotificationType.JOB_MATCH_ALERT);
            notification.setTitle(built.title());
            notification.setBody(built.body());
            notification.setRead(false);
            notification.setInAppVisible(inAppEnabled);
            notification.setIdempotencyKey(decision.idempotencyKey());
            notification.setPayloadJson(writeJson(built.payload()));
            notification = notificationRepository.saveAndFlush(notification);
            c.notificationsCreated++;

            if (inAppEnabled) {
                c.inAppNotificationsCreated++;
            } else {
                c.disabledChannelsSkipped++;
            }

            QuietHoursEvaluation quietEval = quietHoursEvaluator.evaluate(pref, now);
            boolean immediateAllowed = pref == null || pref.isImmediateEnabled();

            // Prepare external channel delivery records only for enabled channels.
            prepareExternalChannel(notification, decision.idempotencyKey(), NotificationChannel.EMAIL,
                    enabledChannels.contains(NotificationChannel.EMAIL), pref, match, quietEval, immediateAllowed, c);
            prepareExternalChannel(notification, decision.idempotencyKey(), NotificationChannel.WHATSAPP,
                    enabledChannels.contains(NotificationChannel.WHATSAPP), pref, match, quietEval, immediateAllowed, c);

            return NotificationDecisionReason.ELIGIBLE;
        });
    }

    private void prepareExternalChannel(
            Notification notification,
            String notificationKey,
            NotificationChannel channel,
            boolean enabled,
            NotificationPreference pref,
            JobMatch match,
            QuietHoursEvaluation quietEval,
            boolean immediateAllowed,
            Counters c
    ) {
        if (!enabled) {
            c.disabledChannelsSkipped++;
            return;
        }
        String channelKey = eligibilityService.buildChannelIdempotencyKey(notificationKey, channel);
        if (deliveryLogRepository.findByIdempotencyKey(channelKey).isPresent()) {
            c.duplicatesPrevented++;
            return;
        }

        String deliveryRoute = "INSTANT";
        boolean isDigestRoute = false;
        if (channel == NotificationChannel.EMAIL) {
            String mode = pref != null && pref.getDeliveryMode() != null ? pref.getDeliveryMode() : "HYBRID";
            if ("EMAIL_DISABLED".equals(mode)) {
                c.disabledChannelsSkipped++;
                return;
            }
            int effectiveMin = eligibilityService.resolveEffectiveMinScore(notification.getUser().getId(), pref);
            int instantMin = Math.max(
                    effectiveMin,
                    pref != null && pref.getInstantMinMatchScore() != null ? pref.getInstantMinMatchScore().intValue() : 90
            );
            java.math.BigDecimal score = match != null && match.getMatchScore() != null
                    ? match.getMatchScore() : java.math.BigDecimal.ZERO;
            boolean exceptional = score.compareTo(java.math.BigDecimal.valueOf(instantMin)) >= 0;

            if ("DAILY_DIGEST".equals(mode) || "CUSTOM_SCHEDULE".equals(mode)) {
                deliveryRoute = "DIGEST";
                isDigestRoute = true;
            } else if ("HYBRID".equals(mode)) {
                if (immediateAllowed && exceptional) {
                    deliveryRoute = "INSTANT";
                } else {
                    deliveryRoute = "DIGEST";
                    isDigestRoute = true;
                }
            } else if ("INSTANT".equals(mode)) {
                if (!exceptional) {
                    c.disabledChannelsSkipped++;
                    return;
                }
                deliveryRoute = "INSTANT";
            }
        }

        NotificationDeliveryLog logEntry = new NotificationDeliveryLog();
        logEntry.setNotification(notification);
        logEntry.setChannel(channel);
        logEntry.setDeliveryRoute(deliveryRoute);
        logEntry.setAttemptCount((short) 0);
        logEntry.setMaxAttempts((short) 3);
        logEntry.setIdempotencyKey(channelKey);

        if (isDigestRoute) {
            // DIGEST rows stay PENDING so GmailDigestDeliveryService discovers them at the candidate's slot.
            logEntry.setDeliveryStatus(DeliveryStatus.PENDING);
            logEntry.setScheduledFor(null);
        } else if (!immediateAllowed) {
            logEntry.setDeliveryStatus(DeliveryStatus.DEFERRED);
            logEntry.setScheduledFor(null);
            c.quietHourDeferrals++;
        } else if (quietEval.inQuietHours()) {
            logEntry.setDeliveryStatus(DeliveryStatus.DEFERRED);
            logEntry.setScheduledFor(quietEval.nextAllowedUtcInstant());
            c.quietHourDeferrals++;
        } else {
            logEntry.setDeliveryStatus(DeliveryStatus.PENDING);
            logEntry.setScheduledFor(null);
        }

        deliveryLogRepository.saveAndFlush(logEntry);
        if (channel == NotificationChannel.EMAIL) {
            c.emailDeliveriesPrepared++;
        } else if (channel == NotificationChannel.WHATSAPP) {
            c.whatsappDeliveriesPrepared++;
        }
    }

    /**
     * Safely recovers and refreshes an existing logical notification when a fresh qualified
     * match supersedes a stale match AND the existing delivery has never been claimed,
     * attempted, or submitted (fail closed on SENT, PROCESSING, UNKNOWN_OUTCOME, or non-stale
     * cancellations). Preserves notification identity, idempotency key, and read/unread state.
     */
    private NotificationDecisionReason tryRecoverExistingNotification(
            JobMatch newMatch,
            User user,
            Job job,
            NotificationPreference pref,
            Instant now,
            Counters c,
            org.springframework.transaction.TransactionStatus txStatus
    ) {
        String key = eligibilityService.buildNotificationIdempotencyKey(user.getId(), job);
        Notification existing = notificationRepository.findByIdempotencyKey(key).orElse(null);
        if (existing == null) {
            return NotificationDecisionReason.ALREADY_NOTIFIED;
        }
        if (!existing.getUser().getId().equals(user.getId())
                || existing.getJob() == null
                || !existing.getJob().getId().equals(job.getId())) {
            return NotificationDecisionReason.ALREADY_NOTIFIED;
        }
        if (existing.getJobMatch() != null && existing.getJobMatch().getId().equals(newMatch.getId())) {
            return NotificationDecisionReason.ALREADY_NOTIFIED;
        }

        List<NotificationDeliveryLog> deliveries = deliveryLogRepository
                .findByNotificationIdOrderByCreatedAtAsc(existing.getId());

        // Fail closed: if ANY delivery was ever sent, submitted, claimed, or has unknown outcome,
        // never rewrite the notification payload or automatically resend.
        for (NotificationDeliveryLog d : deliveries) {
            if (d.getDeliveryStatus() == DeliveryStatus.SENT
                    || d.getDeliveryStatus() == DeliveryStatus.PROCESSING
                    || d.getDeliveryStatus() == DeliveryStatus.UNKNOWN_OUTCOME
                    || d.getDeliveryStatus() == DeliveryStatus.DEAD_LETTER
                    || d.getAttemptCount() > 0
                    || d.getSubmissionStartedAt() != null
                    || d.getSentAt() != null
                    || d.getProviderMessageId() != null) {
                return NotificationDecisionReason.ALREADY_NOTIFIED;
            }
        }

        Set<NotificationChannel> enabledChannels = eligibilityService.resolveEnabledChannels(pref);
        if (enabledChannels.isEmpty()) {
            return NotificationDecisionReason.CHANNEL_DISABLED;
        }

        QuietHoursEvaluation quietEval = quietHoursEvaluator.evaluate(pref, now);
        boolean immediateAllowed = pref == null || pref.isImmediateEnabled();
        DeliveryStatus targetStatus = (!immediateAllowed || quietEval.inQuietHours())
                ? DeliveryStatus.DEFERRED
                : DeliveryStatus.PENDING;
        Instant scheduledFor = (!immediateAllowed || !quietEval.inQuietHours())
                ? null
                : quietEval.nextAllowedUtcInstant();

        int recoveredDeliveries = 0;
        int attemptedRecoveries = 0;
        for (NotificationDeliveryLog d : deliveries) {
            if (!enabledChannels.contains(d.getChannel())) {
                c.disabledChannelsSkipped++;
                continue;
            }
            if (isRecoverableStatus(d)) {
                attemptedRecoveries++;
                int updated = deliveryLogRepository.tryRecoverUnsentDelivery(d.getId(), targetStatus, scheduledFor);
                if (updated == 0) {
                    // Concurrent worker claimed/submitted/modified this delivery after we read it.
                    // Roll back any earlier channel updates in this TX and never overwrite the payload.
                    txStatus.setRollbackOnly();
                    return NotificationDecisionReason.ALREADY_NOTIFIED;
                }
                recoveredDeliveries++;
                if (targetStatus == DeliveryStatus.DEFERRED) {
                    c.quietHourDeferrals++;
                }
                if (d.getChannel() == NotificationChannel.EMAIL) {
                    c.emailDeliveriesPrepared++;
                } else if (d.getChannel() == NotificationChannel.WHATSAPP) {
                    c.whatsappDeliveriesPrepared++;
                }
            }
        }

        // Fail closed when external deliveries exist but none could be safely recovered.
        if (!deliveries.isEmpty() && attemptedRecoveries == 0) {
            return NotificationDecisionReason.ALREADY_NOTIFIED;
        }
        if (!deliveries.isEmpty() && recoveredDeliveries == 0) {
            txStatus.setRollbackOnly();
            return NotificationDecisionReason.ALREADY_NOTIFIED;
        }

        // Refresh notification snapshot with the latest qualified match while preserving read/unread state.
        MatchExplanation explanation = matchExplanationRepository.findByJobMatchId(newMatch.getId()).orElse(null);
        MatchDetailsPayload details = explanation != null
                ? readJson(explanation.getDetailsJson(), MatchDetailsPayload.class)
                : null;
        List<JobLocation> locations = jobLocationRepository.findByJobId(job.getId());
        BuiltNotification built = contentBuilder.build(newMatch, job, locations, explanation, details);

        existing.setJobMatch(newMatch);
        existing.setTitle(built.title());
        existing.setBody(built.body());
        existing.setPayloadJson(writeJson(built.payload()));
        existing.setInAppVisible(enabledChannels.contains(NotificationChannel.IN_APP));
        notificationRepository.saveAndFlush(existing);

        return NotificationDecisionReason.ELIGIBLE;
    }

    private static boolean isRecoverableStatus(NotificationDeliveryLog d) {
        return d.getDeliveryStatus() == DeliveryStatus.PENDING
                || d.getDeliveryStatus() == DeliveryStatus.DEFERRED
                || (d.getDeliveryStatus() == DeliveryStatus.CANCELLED
                    && "MATCH_STALE".equals(d.getCancelledReason()));
    }

    /**
     * Keyset-paginated revalidation across all PENDING and DEFERRED delivery records in
     * bounded batches so unchanged pending rows never block later records from being
     * cancelled, deferred, rescheduled, or promoted.
     */
    public int revalidatePendingDeliveries(Instant now, int batchSize) {
        int pageSize = Math.max(1, batchSize);
        int totalCancelled = 0;
        Instant afterTime = null;
        UUID afterId = null;
        List<DeliveryStatus> activeStatuses = List.of(DeliveryStatus.PENDING, DeliveryStatus.DEFERRED);

        while (true) {
            final Instant cursorTime = afterTime;
            final UUID cursorId = afterId;
            PageRevalidationResult result = requiresNewTx.execute(status -> {
                List<NotificationDeliveryLog> batch = deliveryLogRepository.findByStatusesAfter(
                        activeStatuses, cursorTime, cursorId, PageRequest.of(0, pageSize));
                if (batch.isEmpty()) {
                    return new PageRevalidationResult(0, 0, null, null);
                }
                int cancelledInBatch = 0;
                Instant lastTime = null;
                UUID lastId = null;

                for (NotificationDeliveryLog entry : batch) {
                    lastTime = entry.getCreatedAt();
                    lastId = entry.getId();

                    Notification notification = entry.getNotification();
                    User user = notification.getUser();
                    Job job = notification.getJob();
                    JobMatch match = notification.getJobMatch();
                    NotificationPreference pref = preferenceRepository.findByUserId(user.getId()).orElse(null);

                    String cancelReason = findCancellationReason(notification, user, job, match, entry.getChannel(), pref, now);
                    if (cancelReason != null) {
                        entry.setDeliveryStatus(DeliveryStatus.CANCELLED);
                        entry.setCancelledReason(cancelReason);
                        entry.setScheduledFor(null);
                        deliveryLogRepository.save(entry);
                        cancelledInBatch++;
                        continue;
                    }

                    if ("DIGEST".equals(entry.getDeliveryRoute())) {
                        // DIGEST deliveries remain PENDING for the scheduled digest service
                        // and are never demoted to indefinite DEFERRED by immediate-delivery flags.
                        if (entry.getDeliveryStatus() != DeliveryStatus.PENDING || entry.getScheduledFor() != null) {
                            entry.setDeliveryStatus(DeliveryStatus.PENDING);
                            entry.setScheduledFor(null);
                            deliveryLogRepository.save(entry);
                        }
                        continue;
                    }

                    if ("TRANSACTIONAL".equals(entry.getDeliveryRoute())) {
                        continue;
                    }

                    boolean immediateAllowed = pref == null || pref.isImmediateEnabled();
                    QuietHoursEvaluation quietEval = quietHoursEvaluator.evaluate(pref, now);

                    if (!immediateAllowed) {
                        // Immediate disabled: defer indefinitely without discarding or inventing digest timing.
                        if (entry.getDeliveryStatus() != DeliveryStatus.DEFERRED || entry.getScheduledFor() != null) {
                            entry.setDeliveryStatus(DeliveryStatus.DEFERRED);
                            entry.setScheduledFor(null);
                            deliveryLogRepository.save(entry);
                        }
                    } else if (quietEval.inQuietHours()) {
                        // Currently in quiet hours: defer/reschedule to next allowed UTC instant.
                        if (entry.getDeliveryStatus() != DeliveryStatus.DEFERRED
                                || !quietEval.nextAllowedUtcInstant().equals(entry.getScheduledFor())) {
                            entry.setDeliveryStatus(DeliveryStatus.DEFERRED);
                            entry.setScheduledFor(quietEval.nextAllowedUtcInstant());
                            deliveryLogRepository.save(entry);
                        }
                    } else if (entry.getDeliveryStatus() == DeliveryStatus.DEFERRED) {
                        // Outside quiet hours and immediate enabled: promote to PENDING.
                        entry.setDeliveryStatus(DeliveryStatus.PENDING);
                        entry.setScheduledFor(null);
                        deliveryLogRepository.save(entry);
                    }
                }
                return new PageRevalidationResult(batch.size(), cancelledInBatch, lastTime, lastId);
            });

            if (result == null || result.processedCount() == 0) {
                break;
            }
            totalCancelled += result.cancelledCount();
            afterTime = result.lastTime();
            afterId = result.lastId();
            if (result.processedCount() < pageSize) {
                break;
            }
        }
        return totalCancelled;
    }

    private record PageRevalidationResult(
            int processedCount,
            int cancelledCount,
            Instant lastTime,
            UUID lastId
    ) {
    }

    private static boolean isDuplicateConstraintViolation(DataIntegrityViolationException ex) {
        Throwable cur = ex;
        while (cur != null) {
            String msg = cur.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(java.util.Locale.ROOT);
                if (lower.contains("uq_notifications_idempotency_key")
                        || lower.contains("uq_notification_delivery_idempotency_key")
                        || lower.contains("uq_notification_delivery_notif_channel")
                        || lower.contains("duplicate key")
                        || lower.contains("unique index or primary key violation")) {
                    return true;
                }
            }
            cur = cur.getCause();
        }
        return false;
    }

    private String findCancellationReason(
            Notification notification,
            User user,
            Job job,
            JobMatch match,
            NotificationChannel channel,
            NotificationPreference pref,
            Instant now
    ) {
        if (user == null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            return "USER_INACTIVE";
        }
        // Email-only login security notifications do NOT require a Job, JobMatch, or job threshold.
        if (notification != null
                && notification.getNotificationType() == com.placementpilot.backend.notification.entity.NotificationType.SYSTEM_ALERT
                && notification.getIdempotencyKey() != null
                && notification.getIdempotencyKey().startsWith(LoginSecurityNotificationService.IDEMPOTENCY_PREFIX)) {
            if (!user.isEmailVerified() || user.getEmail() == null || user.getEmail().isBlank()) {
                return "EMAIL_UNVERIFIED";
            }
            return null;
        }
        if (job == null || job.getStatus() != JobStatus.ACTIVE) {
            return "JOB_INACTIVE";
        }
        if (job.isEligibleForExpiration(now)) {
            return "JOB_EXPIRED";
        }
        if (!eligibilityService.resolveEnabledChannels(pref).contains(channel)) {
            return "CHANNEL_DISABLED";
        }
        if (match != null && match.isStale()) {
            return "MATCH_STALE";
        }
        if (match != null && match.getMatchScore() != null) {
            int minScore = eligibilityService.resolveEffectiveMinScore(user.getId(), pref);
            if (match.getMatchScore().compareTo(java.math.BigDecimal.valueOf(minScore)) < 0) {
                return "BELOW_USER_THRESHOLD";
            }
        }
        return null;
    }

    private static void recordRejectionCounter(NotificationDecisionReason reason, Counters c) {
        switch (reason) {
            case ALREADY_NOTIFIED -> c.duplicatesPrevented++;
            case MATCH_STALE, MATCH_NOT_LATEST -> c.staleMatchesSkipped++;
            case JOB_EXPIRED, JOB_INACTIVE -> c.expiredJobsSkipped++;
            case CHANNEL_DISABLED -> c.disabledChannelsSkipped++;
            default -> {
            }
        }
    }

    private String writeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private <T> T readJson(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            return null;
        }
    }

    private static class Counters {
        int qualifiedMatchesInspected;
        int eligibleNotifications;
        int notificationsCreated;
        int duplicatesPrevented;
        int emailDeliveriesPrepared;
        int whatsappDeliveriesPrepared;
        int inAppNotificationsCreated;
        int quietHourDeferrals;
        int disabledChannelsSkipped;
        int staleMatchesSkipped;
        int expiredJobsSkipped;
        int pendingDeliveriesCancelled;
        int failedAttempts;
    }
}
