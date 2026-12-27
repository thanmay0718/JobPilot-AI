package com.placementpilot.backend.notification.service;

import com.placementpilot.backend.notification.entity.NotificationPreference;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Timezone-aware quiet-hours evaluator using UTC persisted instants and user-local IANA zones.
 * Quiet window is inclusive at start and exclusive at end: {@code [start, end)}.
 */
@Component
public class QuietHoursEvaluator {

    private final Clock clock;

    public QuietHoursEvaluator() {
        this(Clock.systemUTC());
    }

    public QuietHoursEvaluator(Clock clock) {
        this.clock = clock;
    }

    public QuietHoursEvaluation evaluate(NotificationPreference pref) {
        return evaluate(pref, Instant.now(clock));
    }

    public QuietHoursEvaluation evaluate(NotificationPreference pref, Instant utcInstant) {
        if (pref == null) {
            return new QuietHoursEvaluation(false, null);
        }
        LocalTime start = pref.getQuietHoursStart();
        LocalTime end = pref.getQuietHoursEnd();
        if (start == null || end == null || start.equals(end)) {
            return new QuietHoursEvaluation(false, null);
        }

        ZoneId zone = ZoneId.of(pref.getTimezone());
        ZonedDateTime localZdt = ZonedDateTime.ofInstant(utcInstant, zone);
        LocalTime localTime = localZdt.toLocalTime();
        LocalDate localDate = localZdt.toLocalDate();

        boolean inQuietHours;
        LocalDate resumeDate;

        if (start.isBefore(end)) {
            // Same-day window, e.g., 13:00 to 15:00
            inQuietHours = !localTime.isBefore(start) && localTime.isBefore(end);
            resumeDate = localDate;
        } else {
            // Overnight window crossing midnight, e.g., 22:00 to 07:00
            inQuietHours = !localTime.isBefore(start) || localTime.isBefore(end);
            resumeDate = !localTime.isBefore(start) ? localDate.plusDays(1) : localDate;
        }

        if (!inQuietHours) {
            return new QuietHoursEvaluation(false, null);
        }

        // Convert next allowed local end time back to UTC instant safely (handles DST transitions via ZoneId).
        ZonedDateTime resumeZdt = ZonedDateTime.of(resumeDate, end, zone);
        return new QuietHoursEvaluation(true, resumeZdt.toInstant());
    }

    public record QuietHoursEvaluation(
            boolean inQuietHours,
            Instant nextAllowedUtcInstant
    ) {
    }
}
