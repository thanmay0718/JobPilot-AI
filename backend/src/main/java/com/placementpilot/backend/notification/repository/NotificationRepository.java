package com.placementpilot.backend.notification.repository;

import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID>, JpaSpecificationExecutor<Notification> {

    Optional<Notification> findByIdempotencyKey(String idempotencyKey);

    Optional<Notification> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByIdempotencyKey(String idempotencyKey);

    Page<Notification> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Page<Notification> findByUserIdAndInAppVisibleTrueOrderByCreatedAtDescIdDesc(UUID userId, Pageable pageable);

    Page<Notification> findByUserIdAndInAppVisibleTrueAndReadOrderByCreatedAtDescIdDesc(
            UUID userId,
            boolean read,
            Pageable pageable
    );

    List<Notification> findTop100ByUserIdAndInAppVisibleTrueOrderByCreatedAtDescIdDesc(UUID userId);

    @Query("""
            SELECT n FROM Notification n
             WHERE n.user.id = :userId
               AND n.inAppVisible = true
               AND n.notificationType = :type
               AND (
                   :afterTime IS NULL
                   OR n.createdAt < :afterTime
                   OR (n.createdAt = :afterTime AND n.id < :afterId)
               )
             ORDER BY n.createdAt DESC, n.id DESC
            """)
    List<Notification> findVisibleByTypeBefore(
            @Param("userId") UUID userId,
            @Param("type") NotificationType type,
            @Param("afterTime") Instant afterTime,
            @Param("afterId") UUID afterId,
            Pageable pageable
    );

    long countByUserIdAndReadFalse(UUID userId);

    long countByUserIdAndInAppVisibleTrueAndReadFalse(UUID userId);

    long countByUserIdAndInAppVisibleTrue(UUID userId);

    long countByUserIdAndInAppVisibleTrueAndNotificationType(UUID userId, NotificationType notificationType);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE Notification n
               SET n.read = true,
                   n.readAt = :now
             WHERE n.user.id = :userId
               AND n.inAppVisible = true
               AND n.read = false
            """)
    int markAllVisibleAsRead(@Param("userId") UUID userId, @Param("now") Instant now);
}
