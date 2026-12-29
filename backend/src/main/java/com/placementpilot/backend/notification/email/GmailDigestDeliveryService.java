package com.placementpilot.backend.notification.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer.RenderedEmail;
import com.placementpilot.backend.notification.email.GmailApiClient.GmailSendResult;
import com.placementpilot.backend.notification.email.GmailApiClient.SendOutcome;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.service.CustomScheduleCalculator;
import com.placementpilot.backend.notification.service.CustomScheduleCalculator.DeliveryMode;
import com.placementpilot.backend.notification.service.CustomScheduleCalculator.ScheduleConfig;
import com.placementpilot.backend.notification.service.NotificationEligibilityService;
import com.placementpilot.backend.notification.service.NotificationPreferenceService;
import com.placementpilot.backend.notification.service.QuietHoursEvaluator;
import com.placementpilot.backend.notification.service.QuietHoursEvaluator.QuietHoursEvaluation;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * End-to-end daily digest delivery coordinator wiring {@link EmailTemplateRenderer#renderDigest}
 * to the existing Gmail OAuth infrastructure with strict per-day distinct-message caps,
 * candidate-local digest hour enforcement, quiet hours, atomic claiming, pre-dispatch
 * revalidation, empty-digest suppression, and non-transactional HTTP dispatch.
 */
@Service
public class GmailDigestDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(GmailDigestDeliveryService.class);

    public record DigestRunResult(
            boolean executed,
            boolean dryRun,
            int candidatesInspected,
            int includedInDigest,
            int skippedIneligible,
            int skippedFrequencyCap,
            int skippedQuietHours,
            boolean providerAccepted,
            String reason
    ) {
    }

    private final GmailProperties properties;
    private final NotificationDeliveryLogRepository deliveryLogRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;
    private final NotificationEligibilityService eligibilityService;
    private final QuietHoursEvaluator quietHoursEvaluator;
    private final EmailTemplateRenderer templateRenderer;
    private final GmailApiClient gmailApiClient;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate tx;
    private final String frontendBaseUrl;
    private final String workerId;
    private final CustomScheduleCalculator scheduleCalculator = new CustomScheduleCalculator();

    public GmailDigestDeliveryService(
            GmailProperties properties,
            NotificationDeliveryLogRepository deliveryLogRepository,
            NotificationPreferenceRepository preferenceRepository,
            UserRepository userRepository,
            NotificationEligibilityService eligibilityService,
            QuietHoursEvaluator quietHoursEvaluator,
            EmailTemplateRenderer templateRenderer,
            GmailApiClient gmailApiClient,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager,
            @Value("${app.frontend.base-url:http://localhost:5173}") String frontendBaseUrl
    ) {
        this.properties = properties;
        this.deliveryLogRepository = deliveryLogRepository;
        this.preferenceRepository = preferenceRepository;
        this.userRepository = userRepository;
        this.eligibilityService = eligibilityService;
        this.quietHoursEvaluator = quietHoursEvaluator;
        this.templateRenderer = templateRenderer;
        this.gmailApiClient = gmailApiClient;
        this.objectMapper = objectMapper;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.frontendBaseUrl = frontendBaseUrl;
        this.workerId = "digest-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * Runs a scheduled digest pass strictly for candidates whose persisted schedule slot
     * is due ({@code nextExecutionAt <= now}), enabled, unpaused, and atomically claimed.
     * Never falls back to processing unscheduled or unselected-day pending emails.
     */
    public List<DigestRunResult> runScheduledPass(Instant now, int maxUsers) {
        if (!properties.isEnabled() || !properties.isJobAlertEmailEnabled()) {
            return List.of();
        }
        List<UUID> dueUsers = tx.execute(status ->
                preferenceRepository.findDueScheduledUserIds(now, PageRequest.of(0, Math.max(1, maxUsers))));
        if (dueUsers == null || dueUsers.isEmpty()) {
            return List.of();
        }
        List<DigestRunResult> results = new ArrayList<>(dueUsers.size());
        for (UUID uid : dueUsers) {
            boolean claimed = tryClaimDueSlot(uid, now);
            if (!claimed) {
                continue;
            }
            DigestRunResult res = processDigestForUser(uid, now, false);
            if (res.providerAccepted()) {
                tx.executeWithoutResult(status -> preferenceRepository.findByUserId(uid).ifPresent(pref -> {
                    pref.setLastSuccessfulDeliveryAt(now);
                    preferenceRepository.save(pref);
                }));
            }
            results.add(res);
        }
        return results;
    }

    private boolean tryClaimDueSlot(UUID userId, Instant now) {
        Boolean claimed = tx.execute(status -> {
            NotificationPreference pref = preferenceRepository.findByUserId(userId).orElse(null);
            if (pref == null || pref.isPaused() || !pref.isEmailEnabled()
                    || pref.getNextExecutionAt() == null || pref.getNextExecutionAt().isAfter(now)) {
                return false;
            }
            DeliveryMode mode;
            try {
                mode = DeliveryMode.valueOf(pref.getDeliveryMode());
            } catch (Exception ex) {
                return false;
            }
            if (mode != DeliveryMode.DAILY_DIGEST && mode != DeliveryMode.CUSTOM_SCHEDULE && mode != DeliveryMode.HYBRID) {
                return false;
            }
            Instant nextSlot;
            try {
                ScheduleConfig cfg = new ScheduleConfig(
                        mode,
                        pref.getTimezone(),
                        NotificationPreferenceService.toDayEnums(NotificationPreferenceService.parseDaysList(pref.getSelectedDays())),
                        NotificationPreferenceService.toLocalTimes(NotificationPreferenceService.parseTimesList(pref.getDeliveryTimes())),
                        pref.getQuietHoursStart(),
                        pref.getQuietHoursEnd()
                );
                nextSlot = scheduleCalculator.nextExecutionAt(cfg, now);
            } catch (Exception ex) {
                return false;
            }
            Integer expectedVersion = pref.getScheduleVersion() != null ? pref.getScheduleVersion() : 1;
            return preferenceRepository.tryClaimScheduleSlot(userId, expectedVersion, now, nextSlot) > 0;
        });
        return Boolean.TRUE.equals(claimed);
    }

    public DigestRunResult processDigestForUser(UUID userId, Instant now) {
        return processDigestForUser(userId, now, false);
    }

    public DigestRunResult processDigestForUser(UUID userId, Instant now, boolean enforceDigestHour) {
        if (!properties.isEnabled() || !properties.isJobAlertEmailEnabled()) {
            return new DigestRunResult(false, properties.isDryRun(), 0, 0, 0, 0, 0, false, "GMAIL_JOB_ALERTS_DISABLED");
        }

        record PreparedDigest(
                String recipientEmail,
                List<UUID> deliveryIds,
                List<NotificationPayload> payloads,
                int inspected,
                int skippedIneligible,
                String skipReason
        ) {
        }

        PreparedDigest prepared = tx.execute(status -> {
            User user = userRepository.findById(userId).orElse(null);
            if (user == null || !user.isEmailVerified()) {
                return new PreparedDigest(null, List.of(), List.of(), 0, 0, "UNVERIFIED_OR_MISSING_USER");
            }
            String email = user.getEmail();
            if (!properties.isDryRun() && !isAllowlisted(email)) {
                return new PreparedDigest(email, List.of(), List.of(), 0, 0, "RECIPIENT_NOT_ALLOWLISTED");
            }

            NotificationPreference pref = preferenceRepository.findByUserId(userId).orElse(null);
            if (pref != null && (!pref.isEmailEnabled() || pref.isPaused()
                    || "EMAIL_DISABLED".equals(pref.getDeliveryMode())
                    || "INSTANT".equals(pref.getDeliveryMode()))) {
                return new PreparedDigest(email, List.of(), List.of(), 0, 0, "EMAIL_CHANNEL_DISABLED");
            }

            ZoneId zone = ZoneId.of(pref != null && pref.getTimezone() != null
                    ? pref.getTimezone()
                    : NotificationPreference.DEFAULT_TIMEZONE);
            ZonedDateTime localNow = ZonedDateTime.ofInstant(now, zone);
            if (enforceDigestHour && localNow.getHour() < properties.getDigestHourLocal()) {
                return new PreparedDigest(email, List.of(), List.of(), 0, 0, "DIGEST_NOT_DUE");
            }

            QuietHoursEvaluation qh = quietHoursEvaluator.evaluate(pref, now);
            if (qh.inQuietHours()) {
                return new PreparedDigest(email, List.of(), List.of(), 0, 0, "QUIET_HOURS");
            }

            Instant startOfLocalDay = LocalDate.ofInstant(now, zone).atStartOfDay(zone).toInstant();
            // Count DISTINCT DIGEST logical IDs only so immediate alerts never consume the digest cap.
            long distinctDigestsToday = deliveryLogRepository.countDistinctDigestsSentSince(
                    userId,
                    NotificationChannel.EMAIL,
                    startOfLocalDay
            );
            int maxDigestsPerDay = pref != null && pref.getMaxDigestsPerDay() != null
                    ? Math.max(1, pref.getMaxDigestsPerDay().intValue())
                    : Math.max(1, properties.getMaxDigestsPerDay());
            if (distinctDigestsToday >= maxDigestsPerDay) {
                return new PreparedDigest(email, List.of(), List.of(), 0, 0, "DAILY_FREQUENCY_CAP_REACHED");
            }

            int maxOpenings = pref != null && pref.getDigestSize() != null
                    ? Math.max(1, Math.min(pref.getDigestSize().intValue(), 10))
                    : Math.max(1, Math.min(properties.getMaxOpeningsPerDigest(), 10));
            int effectiveMinScore = eligibilityService.resolveEffectiveMinScore(userId, pref);
            // Query is already ordered by matchScore DESC at the database level so high-scoring
            // openings beyond the first 50 oldest records are never missed.
            List<NotificationDeliveryLog> pending = deliveryLogRepository
                    .findPendingJobAlertEmailDeliveriesForUser(userId, now, PageRequest.of(0, 100));

            if (pending.isEmpty()) {
                return new PreparedDigest(email, List.of(), List.of(), 0, 0, "NO_PENDING_DELIVERIES");
            }

            Map<UUID, NotificationPayload> byJobId = new LinkedHashMap<>();
            Map<UUID, UUID> deliveryByJobId = new LinkedHashMap<>();
            int ineligible = 0;

            for (NotificationDeliveryLog d : pending) {
                Notification n = d.getNotification();
                if (n == null || n.getJob() == null || n.getJobMatch() == null) {
                    ineligible++;
                    cancelDelivery(d, "MISSING_REFERENCE");
                    continue;
                }
                Job job = n.getJob();
                JobMatch match = n.getJobMatch();
                if (job.getStatus() != JobStatus.ACTIVE || job.isEligibleForExpiration(now)) {
                    ineligible++;
                    cancelDelivery(d, job.getStatus() != JobStatus.ACTIVE ? "JOB_INACTIVE" : "JOB_EXPIRED");
                    continue;
                }
                if (!match.isLatest() || match.isStale() || match.getQualificationStatus() != MatchQualificationStatus.QUALIFIED) {
                    ineligible++;
                    cancelDelivery(d, match.isStale() ? "MATCH_STALE" : "MATCH_NOT_QUALIFIED");
                    continue;
                }
                BigDecimal score = match.getMatchScore() != null ? match.getMatchScore() : BigDecimal.ZERO;
                if (score.compareTo(BigDecimal.valueOf(effectiveMinScore)) < 0) {
                    ineligible++;
                    cancelDelivery(d, "BELOW_USER_THRESHOLD");
                    continue;
                }
                if (byJobId.containsKey(job.getId())) {
                    ineligible++;
                    continue;
                }
                NotificationPayload payload = readPayload(n.getPayloadJson());
                if (payload == null || EmailTemplateRenderer.sanitizeHttpUrl(payload.applicationUrl()) == null) {
                    ineligible++;
                    cancelDelivery(d, "INVALID_JOB_URL");
                    continue;
                }
                byJobId.put(job.getId(), payload);
                deliveryByJobId.put(job.getId(), d.getId());
            }

            List<Map.Entry<UUID, NotificationPayload>> ranked = byJobId.entrySet().stream()
                    .sorted(Comparator
                            .comparing((Map.Entry<UUID, NotificationPayload> e) ->
                                    e.getValue().matchScore() != null ? e.getValue().matchScore() : BigDecimal.ZERO)
                            .reversed()
                            .thenComparing(e -> e.getKey().toString()))
                    .limit(maxOpenings)
                    .toList();

            List<UUID> selectedDeliveryIds = new ArrayList<>();
            List<NotificationPayload> selectedPayloads = new ArrayList<>();
            for (var entry : ranked) {
                UUID dId = deliveryByJobId.get(entry.getKey());
                if (properties.isDryRun()) {
                    selectedDeliveryIds.add(dId);
                    selectedPayloads.add(entry.getValue());
                } else if (deliveryLogRepository.tryClaimDeliveryByRoutes(dId, workerId, now, List.of("DIGEST")) > 0) {
                    selectedDeliveryIds.add(dId);
                    selectedPayloads.add(entry.getValue());
                }
            }

            if (selectedDeliveryIds.isEmpty()) {
                return new PreparedDigest(email, List.of(), List.of(), pending.size(), ineligible, "NO_ELIGIBLE_OPENINGS");
            }

            return new PreparedDigest(email, selectedDeliveryIds, selectedPayloads, pending.size(), ineligible, null);
        });

        if (prepared == null) {
            return new DigestRunResult(false, properties.isDryRun(), 0, 0, 0, 0, 0, false, "PREPARE_FAILED");
        }
        if (prepared.skipReason() != null) {
            return new DigestRunResult(
                    false,
                    properties.isDryRun(),
                    prepared.inspected(),
                    0,
                    prepared.skippedIneligible(),
                    "DAILY_FREQUENCY_CAP_REACHED".equals(prepared.skipReason()) ? 1 : 0,
                    "QUIET_HOURS".equals(prepared.skipReason()) ? 1 : 0,
                    false,
                    prepared.skipReason()
            );
        }

        Optional<RenderedEmail> renderedOpt = templateRenderer.renderDigest(
                prepared.payloads(),
                prepared.recipientEmail(),
                properties.getSenderAddress(),
                properties.getSenderName(),
                frontendBaseUrl
        );
        if (renderedOpt.isEmpty()) {
            return new DigestRunResult(false, properties.isDryRun(), prepared.inspected(), 0, prepared.skippedIneligible(), 0, 0, false, "EMPTY_DIGEST_SUPPRESSED");
        }

        if (properties.isDryRun()) {
            log.info("Gmail digest dry-run prepared userId={} openings={}", userId, prepared.payloads().size());
            return new DigestRunResult(true, true, prepared.inspected(), prepared.payloads().size(), prepared.skippedIneligible(), 0, 0, false, "DRY_RUN_PREPARED");
        }

        // Record submissionStartedAt before external Gmail API call so crash recovery
        // classifies ambiguous outcomes safely instead of blindly retrying duplicates.
        tx.executeWithoutResult(status -> {
            for (UUID deliveryId : prepared.deliveryIds()) {
                deliveryLogRepository.findById(deliveryId).ifPresent(d -> {
                    d.setSubmissionStartedAt(now);
                    deliveryLogRepository.save(d);
                });
            }
        });

        // External Gmail HTTP call strictly outside any database transaction.
        GmailSendResult sendResult = gmailApiClient.sendRawMessage(renderedOpt.get().base64UrlRawMime());
        boolean accepted = sendResult.outcome() == SendOutcome.ACCEPTED;

        UUID logicalDigestId = UUID.randomUUID();
        tx.executeWithoutResult(status -> {
            for (UUID deliveryId : prepared.deliveryIds()) {
                deliveryLogRepository.findById(deliveryId).ifPresent(d -> {
                    if (accepted) {
                        d.setDeliveryStatus(DeliveryStatus.SENT);
                        d.setDeliveryRoute("DIGEST");
                        d.setLogicalDigestId(logicalDigestId);
                        d.setProviderMessageId(sendResult.providerMessageId());
                        d.setSentAt(now);
                        d.setLockedAt(null);
                        d.setLockedBy(null);
                    } else if (sendResult.outcome() == SendOutcome.AMBIGUOUS_OUTCOME) {
                        d.setDeliveryStatus(DeliveryStatus.UNKNOWN_OUTCOME);
                        d.setErrorCode(sendResult.errorCode());
                        d.setErrorMessage(sendResult.errorMessage());
                        d.setLockedAt(null);
                        d.setLockedBy(null);
                    } else {
                        d.setDeliveryStatus(DeliveryStatus.FAILED);
                        d.setErrorCode(sendResult.errorCode());
                        d.setErrorMessage(sendResult.errorMessage());
                        d.setLockedAt(null);
                        d.setLockedBy(null);
                    }
                    deliveryLogRepository.save(d);
                });
            }
        });

        return new DigestRunResult(
                true,
                false,
                prepared.inspected(),
                prepared.payloads().size(),
                prepared.skippedIneligible(),
                0,
                0,
                accepted,
                accepted ? "SENT" : sendResult.outcome().name()
        );
    }

    private void cancelDelivery(NotificationDeliveryLog d, String reason) {
        d.setDeliveryStatus(DeliveryStatus.CANCELLED);
        d.setCancelledReason(reason);
        d.setLockedAt(null);
        d.setLockedBy(null);
        deliveryLogRepository.save(d);
    }

    private boolean isAllowlisted(String email) {
        if (email == null || properties.getRecipientAllowlist() == null || properties.getRecipientAllowlist().isEmpty()) {
            return false;
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return properties.getRecipientAllowlist().stream()
                .filter(a -> a != null && !a.isBlank())
                .anyMatch(a -> a.trim().toLowerCase(Locale.ROOT).equals(normalized));
    }

    private NotificationPayload readPayload(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, NotificationPayload.class);
        } catch (Exception ex) {
            return null;
        }
    }
}
