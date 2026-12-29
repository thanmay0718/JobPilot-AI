package com.placementpilot.backend.notification.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.notification.config.NotificationOrchestrationProperties;
import com.placementpilot.backend.notification.dto.NotificationDtos.MarkAllReadResponse;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationResponse;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationSummaryResponse;
import com.placementpilot.backend.notification.dto.NotificationDtos.UnreadCountResponse;
import com.placementpilot.backend.notification.email.GmailProperties;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.entity.NotificationType;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.NotificationPriorityPolicy.PriorityBand;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Authenticated in-app notification retrieval and read-state management.
 * Respects disabled in-app notification preferences and strict user ownership.
 */
@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final ObjectMapper objectMapper;
    private NotificationPriorityPolicy priorityPolicy = new NotificationPriorityPolicy();
    private GmailProperties gmailProperties;
    private AutoMatchingProperties autoMatchingProperties;
    private NotificationOrchestrationProperties orchestrationProperties;
    private JobMatchRepository jobMatchRepository;

    public NotificationService(
            NotificationRepository notificationRepository,
            NotificationPreferenceRepository preferenceRepository,
            ObjectMapper objectMapper
    ) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.objectMapper = objectMapper;
    }

    @Autowired(required = false)
    public void setSummaryDependencies(NotificationPriorityPolicy priorityPolicy, GmailProperties gmailProperties) {
        if (priorityPolicy != null) {
            this.priorityPolicy = priorityPolicy;
        }
        this.gmailProperties = gmailProperties;
    }

    @Autowired(required = false)
    public void setAutomationStatusDependencies(
            AutoMatchingProperties autoMatchingProperties,
            NotificationOrchestrationProperties orchestrationProperties,
            JobMatchRepository jobMatchRepository
    ) {
        this.autoMatchingProperties = autoMatchingProperties;
        this.orchestrationProperties = orchestrationProperties;
        this.jobMatchRepository = jobMatchRepository;
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> listNotifications(UUID userId, Boolean unreadOnly, Pageable pageable) {
        return listNotifications(userId, unreadOnly, null, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> listNotifications(
            UUID userId,
            Boolean unreadOnly,
            String category,
            String query,
            Pageable pageable
    ) {
        if (!isInAppEnabled(userId)) {
            return Page.empty(pageable);
        }
        int pageSize = Math.min(Math.max(1, pageable.getPageSize()), 100);
        Pageable effective = PageRequest.of(
                Math.max(0, pageable.getPageNumber()),
                pageSize,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        );

        String cat = category == null ? "" : category.trim().toUpperCase(Locale.ROOT);
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);

        if (cat.isEmpty() || "ALL".equals(cat)) {
            if (q.isEmpty()) {
                Page<Notification> page;
                if (Boolean.TRUE.equals(unreadOnly)) {
                    page = notificationRepository.findByUserIdAndInAppVisibleTrueAndReadOrderByCreatedAtDescIdDesc(
                            userId, false, effective);
                } else if (Boolean.FALSE.equals(unreadOnly)) {
                    page = notificationRepository.findByUserIdAndInAppVisibleTrueAndReadOrderByCreatedAtDescIdDesc(
                            userId, true, effective);
                } else {
                    page = notificationRepository.findByUserIdAndInAppVisibleTrueOrderByCreatedAtDescIdDesc(
                            userId, effective);
                }
                return page.map(this::toResponse);
            }
        }

        Specification<Notification> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("user").get("id"), userId));
            predicates.add(cb.isTrue(root.get("inAppVisible")));
            if (unreadOnly != null) {
                predicates.add(cb.equal(root.get("read"), !unreadOnly));
            }
            if ("BEST_MATCHES".equals(cat) || "JOB_MATCH_ALERT".equals(cat)) {
                predicates.add(cb.equal(root.get("notificationType"), NotificationType.JOB_MATCH_ALERT));
            } else if ("CAREER_UPDATES".equals(cat) || "APPLICATION_UPDATE".equals(cat)) {
                predicates.add(cb.equal(root.get("notificationType"), NotificationType.APPLICATION_UPDATE));
            } else if ("ACCOUNT_SECURITY".equals(cat) || "SYSTEM_ALERT".equals(cat)) {
                predicates.add(cb.equal(root.get("notificationType"), NotificationType.SYSTEM_ALERT));
            }
            if (!q.isEmpty()) {
                String pattern = "%" + q + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(cb.coalesce(root.get("title"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("body"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return notificationRepository.findAll(spec, effective).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public NotificationSummaryResponse getSummary(UUID userId) {
        NotificationPreference pref = preferenceRepository.findByUserId(userId).orElse(null);
        boolean inAppEnabled = pref == null || pref.isInAppEnabled();
        boolean emailEnabled = pref == null || pref.isEmailEnabled();
        int minScore = pref != null && pref.getMinMatchScore() != null ? pref.getMinMatchScore().intValue() : 75;
        boolean serverJobAlerts = gmailProperties != null && gmailProperties.isEnabled() && gmailProperties.isJobAlertEmailEnabled();
        boolean serverDryRun = gmailProperties == null || gmailProperties.isDryRun();
        boolean autoMatchingEnabled = autoMatchingProperties != null && autoMatchingProperties.isEnabled();
        boolean orchestrationEnabled = orchestrationProperties != null && orchestrationProperties.isEnabled();
        long unnotifiedQualified = jobMatchRepository != null
                ? jobMatchRepository.countUnnotifiedActiveQualifiedForUser(userId, MatchQualificationStatus.QUALIFIED)
                : 0;
        int digestHourLocal = gmailProperties != null ? gmailProperties.getDigestHourLocal() : 9;
        int maxOpeningsPerDigest = gmailProperties != null ? gmailProperties.getMaxOpeningsPerDigest() : 5;
        int maxImmediatePerDay = gmailProperties != null ? gmailProperties.getMaxImmediatePerDay() : 2;

        if (!inAppEnabled) {
            return new NotificationSummaryResponse(0, 0, 0, 0, 0, 0, 0,
                    false, emailEnabled, serverJobAlerts, serverDryRun,
                    autoMatchingEnabled, orchestrationEnabled, unnotifiedQualified,
                    digestHourLocal, maxOpeningsPerDigest, maxImmediatePerDay, null);
        }

        long unread = notificationRepository.countByUserIdAndInAppVisibleTrueAndReadFalse(userId);
        long totalVisible = notificationRepository.countByUserIdAndInAppVisibleTrue(userId);
        long careerUpdates = notificationRepository.countByUserIdAndInAppVisibleTrueAndNotificationType(
                userId, NotificationType.APPLICATION_UPDATE);
        long securityUpdates = notificationRepository.countByUserIdAndInAppVisibleTrueAndNotificationType(
                userId, NotificationType.SYSTEM_ALERT);

        // Keyset-paginated scan across all visible JOB_MATCH_ALERT rows so totals are
        // exact for 0, 100, 1,000, or 10,000+ notifications with bounded heap usage.
        long exceptional = 0;
        long strong = 0;
        long good = 0;
        NotificationResponse spotlight = null;
        java.math.BigDecimal bestScore = null;
        Instant bestCreatedAt = null;

        Instant cursorTime = null;
        UUID cursorId = null;
        final int batchSize = 200;
        while (true) {
            List<Notification> batch = notificationRepository.findVisibleByTypeBefore(
                    userId,
                    NotificationType.JOB_MATCH_ALERT,
                    cursorTime,
                    cursorId,
                    PageRequest.of(0, batchSize)
            );
            if (batch.isEmpty()) {
                break;
            }
            for (Notification n : batch) {
                NotificationResponse item = toResponse(n);
                if (item.payload() == null || item.payload().matchScore() == null) {
                    continue;
                }
                java.math.BigDecimal score = item.payload().matchScore();
                PriorityBand band = priorityPolicy.classify(score, minScore);
                switch (band) {
                    case EXCEPTIONAL -> exceptional++;
                    case STRONG -> strong++;
                    case GOOD -> good++;
                    default -> {}
                }
                if (bestScore == null
                        || score.compareTo(bestScore) > 0
                        || (score.compareTo(bestScore) == 0 && item.createdAt().isAfter(bestCreatedAt))) {
                    bestScore = score;
                    bestCreatedAt = item.createdAt();
                    spotlight = item;
                }
            }
            if (batch.size() < batchSize) {
                break;
            }
            Notification last = batch.get(batch.size() - 1);
            cursorTime = last.getCreatedAt();
            cursorId = last.getId();
        }

        return new NotificationSummaryResponse(
                unread,
                totalVisible,
                exceptional,
                strong,
                good,
                careerUpdates,
                securityUpdates,
                true,
                emailEnabled,
                serverJobAlerts,
                serverDryRun,
                autoMatchingEnabled,
                orchestrationEnabled,
                unnotifiedQualified,
                digestHourLocal,
                maxOpeningsPerDigest,
                maxImmediatePerDay,
                spotlight
        );
    }

    @Transactional(readOnly = true)
    public NotificationResponse getNotification(UUID userId, UUID notificationId) {
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .filter(Notification::isInAppVisible)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found."));
        if (!isInAppEnabled(userId)) {
            throw new ResourceNotFoundException("Notification not found.");
        }
        return toResponse(notification);
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse getUnreadCount(UUID userId) {
        if (!isInAppEnabled(userId)) {
            return new UnreadCountResponse(0L);
        }
        return new UnreadCountResponse(notificationRepository.countByUserIdAndInAppVisibleTrueAndReadFalse(userId));
    }

    @Transactional
    public NotificationResponse markAsRead(UUID userId, UUID notificationId) {
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .filter(Notification::isInAppVisible)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found."));
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now());
            notification = notificationRepository.saveAndFlush(notification);
        }
        return toResponse(notification);
    }

    @Transactional
    public MarkAllReadResponse markAllAsRead(UUID userId) {
        int updated = notificationRepository.markAllVisibleAsRead(userId, Instant.now());
        return new MarkAllReadResponse(updated);
    }

    private boolean isInAppEnabled(UUID userId) {
        return preferenceRepository.findByUserId(userId)
                .map(NotificationPreference::isInAppEnabled)
                .orElse(true);
    }

    private NotificationResponse toResponse(Notification n) {
        NotificationPayload payload = null;
        if (n.getPayloadJson() != null && !n.getPayloadJson().isBlank()) {
            try {
                payload = objectMapper.readValue(n.getPayloadJson(), NotificationPayload.class);
            } catch (Exception ignored) {
                payload = null;
            }
        }
        return new NotificationResponse(
                n.getId(),
                n.getJobMatch() != null ? n.getJobMatch().getId() : null,
                n.getJob() != null ? n.getJob().getId() : null,
                n.getNotificationType().name(),
                n.getTitle(),
                n.getBody(),
                n.isRead(),
                n.getReadAt(),
                n.getCreatedAt(),
                payload
        );
    }
}
