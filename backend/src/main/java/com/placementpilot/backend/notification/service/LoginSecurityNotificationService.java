package com.placementpilot.backend.notification.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.notification.email.LoginEmailTemplateRenderer;
import com.placementpilot.backend.notification.email.LoginEmailTemplateRenderer.LoginEmailPayload;
import com.placementpilot.backend.notification.email.LoginSecurityEmailProperties;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.entity.NotificationType;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

/**
 * Enqueues a durable, idempotent EMAIL-only security notification after a distinct
 * interactive {@code POST /api/v1/auth/login} transaction commits.
 * Never blocks login on Gmail outages, never creates job/match records, and strictly
 * skips unverified or inactive accounts.
 */
@Service
public class LoginSecurityNotificationService {

    public static final String IDEMPOTENCY_PREFIX = "LOGIN_SUCCESS:";

    private static final Logger log = LoggerFactory.getLogger(LoginSecurityNotificationService.class);

    public record LoginSucceededEvent(
            UUID eventId,
            UUID userId,
            String fullName,
            Instant loginAt,
            String userAgent
    ) {
    }

    private final LoginSecurityEmailProperties properties;
    private final UserRepository userRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationDeliveryLogRepository deliveryLogRepository;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate requiresNewTx;

    public LoginSecurityNotificationService(
            LoginSecurityEmailProperties properties,
            UserRepository userRepository,
            NotificationPreferenceRepository preferenceRepository,
            NotificationRepository notificationRepository,
            NotificationDeliveryLogRepository deliveryLogRepository,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.preferenceRepository = preferenceRepository;
        this.notificationRepository = notificationRepository;
        this.deliveryLogRepository = deliveryLogRepository;
        this.objectMapper = objectMapper;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onLoginSucceeded(LoginSucceededEvent event) {
        if (!properties.isEnabled() || event == null || event.eventId() == null || event.userId() == null) {
            return;
        }
        try {
            enqueueIfEligible(event);
        } catch (Exception ex) {
            // Security notification persistence must never break a committed login.
            log.warn("Failed to enqueue login security notification for eventId={}", event.eventId());
        }
    }

    public boolean enqueueIfEligible(LoginSucceededEvent event) {
        Boolean created = requiresNewTx.execute(status -> {
            String key = IDEMPOTENCY_PREFIX + event.userId() + ":" + event.eventId();
            if (notificationRepository.existsByIdempotencyKey(key)) {
                return false;
            }
            User user = userRepository.findById(event.userId()).orElse(null);
            if (user == null
                    || user.getAccountStatus() != AccountStatus.ACTIVE
                    || user.getDeletedAt() != null
                    || !user.isEmailVerified()
                    || user.getEmail() == null
                    || user.getEmail().isBlank()) {
                return false;
            }

            NotificationPreference pref = preferenceRepository.findByUserId(user.getId()).orElse(null);
            String tz = pref != null && pref.getTimezone() != null && !pref.getTimezone().isBlank()
                    ? pref.getTimezone()
                    : NotificationPreference.DEFAULT_TIMEZONE;

            String firstName = extractFirstName(event.fullName());
            LoginEmailPayload payload = new LoginEmailPayload(
                    firstName,
                    event.loginAt() != null ? event.loginAt() : Instant.now(),
                    tz,
                    LoginEmailTemplateRenderer.deriveDeviceLabel(event.userAgent()),
                    LoginEmailTemplateRenderer.deriveBrowserLabel(event.userAgent()),
                    properties.getSecuritySettingsUrl()
            );

            Notification notification = new Notification();
            notification.setUser(user);
            notification.setNotificationType(NotificationType.SYSTEM_ALERT);
            notification.setInAppVisible(false); // Email-only security notice; never pollutes job alert feed.
            notification.setTitle("Successful sign-in to JobPilot AI");
            notification.setBody("Your JobPilot AI account was successfully accessed.");
            notification.setRead(true);
            notification.setIdempotencyKey(key);
            notification.setPayloadJson(writeJson(payload));
            notification = notificationRepository.saveAndFlush(notification);

            NotificationDeliveryLog delivery = new NotificationDeliveryLog();
            delivery.setNotification(notification);
            delivery.setChannel(NotificationChannel.EMAIL);
            delivery.setDeliveryRoute("TRANSACTIONAL");
            delivery.setDeliveryStatus(DeliveryStatus.PENDING);
            delivery.setAttemptCount((short) 0);
            delivery.setMaxAttempts((short) 3);
            delivery.setIdempotencyKey(key + ":EMAIL");
            deliveryLogRepository.saveAndFlush(delivery);
            return true;
        });
        return Boolean.TRUE.equals(created);
    }

    private static String extractFirstName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "there";
        String trimmed = fullName.trim();
        int space = trimmed.indexOf(' ');
        return space > 0 ? trimmed.substring(0, space) : trimmed;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize login notification payload", ex);
        }
    }
}
