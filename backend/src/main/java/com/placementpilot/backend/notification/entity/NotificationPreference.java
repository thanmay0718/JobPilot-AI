package com.placementpilot.backend.notification.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;

/**
 * Per-user notification channel, threshold, and IANA timezone preferences (1:1 with User).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "notification_preferences")
public class NotificationPreference extends BaseAuditEntity {

    public static final String DEFAULT_TIMEZONE = "Asia/Kolkata";

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone = DEFAULT_TIMEZONE;

    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled = true;

    @Column(name = "whatsapp_enabled", nullable = false)
    private boolean whatsappEnabled = false;

    @Column(name = "in_app_enabled", nullable = false)
    private boolean inAppEnabled = true;

    @Column(name = "immediate_enabled", nullable = false)
    private boolean immediateEnabled = true;

    @Column(name = "min_match_score", nullable = false)
    private Short minMatchScore = 75;

    @Column(name = "quiet_hours_start")
    private LocalTime quietHoursStart;

    @Column(name = "quiet_hours_end")
    private LocalTime quietHoursEnd;

    /**
     * Validates and sets an IANA timezone identifier using {@link ZoneId#of(String)}.
     */
    public void setTimezone(String timezone) {
        Objects.requireNonNull(timezone, "timezone must not be null");
        String normalized = timezone.trim();
        ZoneId.of(normalized);
        this.timezone = normalized;
    }

    /**
     * Resolves the configured IANA timezone as a {@link ZoneId}.
     */
    public ZoneId resolveZoneId() {
        return ZoneId.of(this.timezone);
    }

    /**
     * Evaluates whether a UTC instant falls within the user's configured quiet hours in their timezone.
     */
    public boolean isWithinQuietHours(java.time.Instant utcInstant) {
        if (quietHoursStart == null || quietHoursEnd == null) {
            return false;
        }
        LocalTime localTime = ZonedDateTime.ofInstant(utcInstant, resolveZoneId()).toLocalTime();
        if (quietHoursStart.equals(quietHoursEnd)) {
            return false;
        }
        if (quietHoursStart.isBefore(quietHoursEnd)) {
            return !localTime.isBefore(quietHoursStart) && localTime.isBefore(quietHoursEnd);
        }
        // Overnight quiet window (e.g., 22:00 to 07:00)
        return !localTime.isBefore(quietHoursStart) || localTime.isBefore(quietHoursEnd);
    }

    @Override
    @PrePersist
    protected void onPrePersist() {
        super.onPrePersist();
        ZoneId.of(this.timezone);
    }

    @Override
    @PreUpdate
    protected void onPreUpdate() {
        super.onPreUpdate();
        ZoneId.of(this.timezone);
    }
}
