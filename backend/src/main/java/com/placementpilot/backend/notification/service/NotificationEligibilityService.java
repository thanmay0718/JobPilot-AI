package com.placementpilot.backend.notification.service;

import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService.RoleClassification;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService.RoleFamily;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.skill.entity.JobPreference;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Centralized notification eligibility evaluator.
 * Combines account status, job lifecycle, match freshness/qualification,
 * threshold precedence, enabled channels, and idempotency keys.
 */
@Service
public class NotificationEligibilityService {

    private final NotificationRepository notificationRepository;
    private final JobPreferenceRepository jobPreferenceRepository;
    private final AutoMatchingProperties autoMatchingProperties;
    private ApplicationRepository applicationRepository;
    private RoleClassificationService roleClassificationService;

    public NotificationEligibilityService(
            NotificationRepository notificationRepository,
            JobPreferenceRepository jobPreferenceRepository,
            AutoMatchingProperties autoMatchingProperties
    ) {
        this.notificationRepository = notificationRepository;
        this.jobPreferenceRepository = jobPreferenceRepository;
        this.autoMatchingProperties = autoMatchingProperties;
    }

    @Autowired(required = false)
    public void setExtendedDependencies(
            ApplicationRepository applicationRepository,
            RoleClassificationService roleClassificationService
    ) {
        this.applicationRepository = applicationRepository;
        this.roleClassificationService = roleClassificationService;
    }

    /**
     * Canonical deterministic idempotency key for a logical job match alert.
     * Deliberately uses {@code (userId, jobId, repostCount)} — never {@code jobMatchId} —
     * so resume re-parsing, score updates, or algorithm changes never cause repeat alerts.
     */
    public String buildNotificationIdempotencyKey(UUID userId, Job job) {
        int repostCount = job != null && job.getRepostCount() != null ? job.getRepostCount() : 0;
        if (repostCount > 0) {
            return "JOB_MATCH_ALERT:" + userId + ":" + job.getId() + ":R" + repostCount;
        }
        return "JOB_MATCH_ALERT:" + userId + ":" + job.getId();
    }

    public String buildChannelIdempotencyKey(String notificationIdempotencyKey, NotificationChannel channel) {
        return notificationIdempotencyKey + ":" + channel.name();
    }

    /**
     * Explicit threshold precedence:
     * <ol>
     *   <li>{@link NotificationPreference#getMinMatchScore()} (if row exists and &gt; 0)</li>
     *   <li>{@link JobPreference#getMinMatchScore()} (fallback if set and &gt; 0)</li>
     *   <li>{@link AutoMatchingProperties#getDefaultMinMatchScore()} (global default: 75)</li>
     * </ol>
     */
    public int resolveEffectiveMinScore(UUID userId, NotificationPreference notifPref) {
        if (notifPref != null && notifPref.getMinMatchScore() != null) {
            return notifPref.getMinMatchScore().intValue();
        }
        JobPreference jobPref = jobPreferenceRepository.findByUserId(userId).orElse(null);
        if (jobPref != null && jobPref.getMinMatchScore() != null && jobPref.getMinMatchScore() >= 0) {
            return jobPref.getMinMatchScore().intValue();
        }
        return autoMatchingProperties.getDefaultMinMatchScore();
    }

    public EligibilityDecision evaluate(
            JobMatch match,
            User user,
            Job job,
            NotificationPreference pref,
            Instant now
    ) {
        if (user == null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            return EligibilityDecision.reject(NotificationDecisionReason.USER_INACTIVE);
        }
        if (job == null || job.getStatus() != JobStatus.ACTIVE) {
            return EligibilityDecision.reject(NotificationDecisionReason.JOB_INACTIVE);
        }
        if (job.isEligibleForExpiration(now)) {
            return EligibilityDecision.reject(NotificationDecisionReason.JOB_EXPIRED);
        }
        if (job.getCompany() != null && (!job.getCompany().isActive()
                || (job.getCompany().getVerificationStatus() != null
                && job.getCompany().getVerificationStatus() != CompanyVerificationStatus.VERIFIED))) {
            return EligibilityDecision.reject(NotificationDecisionReason.COMPANY_UNVERIFIED);
        }
        if (EmailTemplateRenderer.sanitizeHttpUrl(job.getCanonicalUrl()) == null) {
            return EligibilityDecision.reject(NotificationDecisionReason.INVALID_JOB_URL);
        }
        if (match == null) {
            return EligibilityDecision.reject(NotificationDecisionReason.INSUFFICIENT_DATA);
        }
        if (match.getResume() != null && match.getResume().getParseStatus() != null
                && match.getResume().getParseStatus() != ResumeParseStatus.PARSED) {
            return EligibilityDecision.reject(NotificationDecisionReason.RESUME_NOT_PARSED);
        }
        if (!match.isLatest()) {
            return EligibilityDecision.reject(NotificationDecisionReason.MATCH_NOT_LATEST);
        }
        if (match.isStale()) {
            return EligibilityDecision.reject(NotificationDecisionReason.MATCH_STALE);
        }
        if (match.getQualificationStatus() != MatchQualificationStatus.QUALIFIED) {
            return EligibilityDecision.reject(NotificationDecisionReason.MATCH_NOT_QUALIFIED);
        }
        if (roleClassificationService != null && job.getTitle() != null && !job.getTitle().isBlank()) {
            RoleClassification rc = roleClassificationService.classify(job.getTitle());
            if (rc.family() == RoleFamily.NON_ENGINEERING || rc.family() == RoleFamily.ENGINEERING_MANAGEMENT) {
                return EligibilityDecision.reject(NotificationDecisionReason.ROLE_OR_ELIGIBILITY_MISMATCH);
            }
        }
        if (applicationRepository != null && applicationRepository.existsByUserIdAndJobId(user.getId(), job.getId())) {
            return EligibilityDecision.reject(NotificationDecisionReason.ALREADY_APPLIED);
        }

        int effectiveMinScore = resolveEffectiveMinScore(user.getId(), pref);
        BigDecimal score = match.getMatchScore() != null ? match.getMatchScore() : BigDecimal.ZERO;
        if (score.compareTo(BigDecimal.valueOf(effectiveMinScore)) < 0) {
            return EligibilityDecision.reject(NotificationDecisionReason.BELOW_USER_THRESHOLD);
        }

        Set<NotificationChannel> enabledChannels = resolveEnabledChannels(pref);
        if (enabledChannels.isEmpty()) {
            return EligibilityDecision.reject(NotificationDecisionReason.CHANNEL_DISABLED);
        }

        String idempotencyKey = buildNotificationIdempotencyKey(user.getId(), job);
        if (notificationRepository.existsByIdempotencyKey(idempotencyKey)) {
            return EligibilityDecision.reject(NotificationDecisionReason.ALREADY_NOTIFIED);
        }

        return new EligibilityDecision(true, NotificationDecisionReason.ELIGIBLE, idempotencyKey, enabledChannels);
    }

    public Set<NotificationChannel> resolveEnabledChannels(NotificationPreference pref) {
        Set<NotificationChannel> channels = EnumSet.noneOf(NotificationChannel.class);
        if (pref == null) {
            // Default V11 policy: email=true, whatsapp=false, in_app=true.
            channels.add(NotificationChannel.EMAIL);
            channels.add(NotificationChannel.IN_APP);
            return channels;
        }
        if (pref.isEmailEnabled()) {
            channels.add(NotificationChannel.EMAIL);
        }
        if (pref.isWhatsappEnabled()) {
            channels.add(NotificationChannel.WHATSAPP);
        }
        if (pref.isInAppEnabled()) {
            channels.add(NotificationChannel.IN_APP);
        }
        return channels;
    }

    public record EligibilityDecision(
            boolean eligible,
            NotificationDecisionReason reason,
            String idempotencyKey,
            Set<NotificationChannel> enabledChannels
    ) {
        public static EligibilityDecision reject(NotificationDecisionReason reason) {
            return new EligibilityDecision(false, reason, null, Set.of());
        }
    }
}
