package com.placementpilot.backend.notification.repository;

import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationDeliveryLogRepository extends JpaRepository<NotificationDeliveryLog, UUID> {

    Optional<NotificationDeliveryLog> findByIdempotencyKey(String idempotencyKey);

    List<NotificationDeliveryLog> findByNotificationIdOrderByCreatedAtAsc(UUID notificationId);

    Page<NotificationDeliveryLog> findByDeliveryStatusAndNextRetryAtBefore(
            DeliveryStatus deliveryStatus,
            Instant cutoff,
            Pageable pageable
    );
}
