package com.placementpilot.backend.notification.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.notification.dto.NotificationDtos.MarkAllReadResponse;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationResponse;
import com.placementpilot.backend.notification.dto.NotificationDtos.UnreadCountResponse;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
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

    public NotificationService(
            NotificationRepository notificationRepository,
            NotificationPreferenceRepository preferenceRepository,
            ObjectMapper objectMapper
    ) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> listNotifications(UUID userId, Boolean unreadOnly, Pageable pageable) {
        if (!isInAppEnabled(userId)) {
            return Page.empty(pageable);
        }
        Page<Notification> page;
        if (Boolean.TRUE.equals(unreadOnly)) {
            page = notificationRepository.findByUserIdAndInAppVisibleTrueAndReadOrderByCreatedAtDescIdDesc(
                    userId, false, pageable);
        } else if (Boolean.FALSE.equals(unreadOnly)) {
            page = notificationRepository.findByUserIdAndInAppVisibleTrueAndReadOrderByCreatedAtDescIdDesc(
                    userId, true, pageable);
        } else {
            page = notificationRepository.findByUserIdAndInAppVisibleTrueOrderByCreatedAtDescIdDesc(
                    userId, pageable);
        }
        return page.map(this::toResponse);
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
