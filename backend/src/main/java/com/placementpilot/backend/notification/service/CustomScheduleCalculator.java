package com.placementpilot.backend.notification.service;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Deterministic, timezone- and DST-aware scheduler calculator for candidate-specific
 * recommended job email schedules. Never applies to verification or security emails.
 *
 * <p>DST policy:</p>
 * <ul>
 *   <li><b>Nonexistent local time (spring-forward gap):</b> resolves to the first valid
 *       instant after the transition (JDK {@link ZonedDateTime#of(LocalDate, LocalTime, ZoneId)}).</li>
 *   <li><b>Repeated local time (fall-back overlap):</b> resolves strictly to the earlier
 *       offset ({@link ZonedDateTime#withEarlierOffsetAtOverlap()}) to avoid duplicate delivery.</li>
 * </ul>
 */
@Component
public class CustomScheduleCalculator {

    public enum DeliveryMode {
        INSTANT,
        DAILY_DIGEST,
        CUSTOM_SCHEDULE,
        HYBRID,
        EMAIL_DISABLED
    }

    public record ScheduleConfig(
            DeliveryMode mode,
            String timezone,
            Set<DayOfWeek> selectedDays,
            List<LocalTime> deliveryTimes,
            LocalTime quietHoursStart,
            LocalTime quietHoursEnd
    ) {
    }

    public static final int MAX_SLOTS_PER_DAY = 2;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH);

    private final Clock clock;

    public CustomScheduleCalculator() {
        this(Clock.systemUTC());
    }

    public CustomScheduleCalculator(Clock clock) {
        this.clock = clock;
    }

    public ZoneId parseValidZone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            throw new IllegalArgumentException("Timezone is required.");
        }
        try {
            return ZoneId.of(timezone.trim());
        } catch (DateTimeException ex) {
            throw new IllegalArgumentException("Invalid IANA timezone: " + timezone);
        }
    }

    public void validate(ScheduleConfig config) {
        if (config == null || config.mode() == null) {
            throw new IllegalArgumentException("Delivery mode is required.");
        }
        parseValidZone(config.timezone());
        if (config.mode() == DeliveryMode.EMAIL_DISABLED || config.mode() == DeliveryMode.INSTANT) {
            return;
        }
        List<LocalTime> times = config.deliveryTimes() == null ? List.of() : config.deliveryTimes();
        if (times.isEmpty()) {
            throw new IllegalArgumentException("At least one delivery time is required.");
        }
        if (times.size() > MAX_SLOTS_PER_DAY) {
            throw new IllegalArgumentException("At most " + MAX_SLOTS_PER_DAY + " delivery times per day are permitted.");
        }
        if (times.stream().distinct().count() != times.size()) {
            throw new IllegalArgumentException("Duplicate delivery times are not allowed.");
        }
        if (config.mode() == DeliveryMode.CUSTOM_SCHEDULE) {
            if (config.selectedDays() == null || config.selectedDays().isEmpty()) {
                throw new IllegalArgumentException("Select at least one delivery day for a custom schedule.");
            }
        }
    }

    public boolean hasQuietHoursConflict(List<LocalTime> times, LocalTime quietStart, LocalTime quietEnd) {
        if (times == null || times.isEmpty() || quietStart == null || quietEnd == null || quietStart.equals(quietEnd)) {
            return false;
        }
        for (LocalTime t : times) {
            if (isInQuietWindow(t, quietStart, quietEnd)) {
                return true;
            }
        }
        return false;
    }

    public boolean isInQuietWindow(LocalTime localTime, LocalTime start, LocalTime end) {
        if (localTime == null || start == null || end == null || start.equals(end)) {
            return false;
        }
        if (start.isBefore(end)) {
            return !localTime.isBefore(start) && localTime.isBefore(end);
        }
        return !localTime.isBefore(start) || localTime.isBefore(end);
    }

    /**
     * Computes the next UTC execution instant strictly after {@code nowUtc} for the
     * given schedule configuration. Returns {@code null} for {@code EMAIL_DISABLED},
     * {@code INSTANT}, or invalid/empty schedules.
     */
    public Instant nextExecutionAt(ScheduleConfig config, Instant nowUtc) {
        if (config == null || config.mode() == DeliveryMode.EMAIL_DISABLED || config.mode() == DeliveryMode.INSTANT) {
            return null;
        }
        validate(config);
        ZoneId zone = parseValidZone(config.timezone());
        Set<DayOfWeek> days = (config.mode() == DeliveryMode.DAILY_DIGEST || config.selectedDays() == null || config.selectedDays().isEmpty())
                ? EnumSet.allOf(DayOfWeek.class)
                : config.selectedDays();

        List<LocalTime> sortedTimes = config.deliveryTimes().stream()
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();

        Instant reference = nowUtc != null ? nowUtc : Instant.now(clock);
        LocalDate startDate = ZonedDateTime.ofInstant(reference, zone).toLocalDate();

        for (int offsetDays = 0; offsetDays <= 8; offsetDays++) {
            LocalDate date = startDate.plusDays(offsetDays);
            if (!days.contains(date.getDayOfWeek())) {
                continue;
            }
            for (LocalTime time : sortedTimes) {
                ZonedDateTime candidate = ZonedDateTime.of(date, time, zone).withEarlierOffsetAtOverlap();
                if (candidate.toInstant().isAfter(reference)) {
                    return candidate.toInstant();
                }
            }
        }
        return null;
    }

    public String formatNextDeliveryLabel(Instant nextUtc, String timezone, Instant nowUtc) {
        if (nextUtc == null) {
            return null;
        }
        ZoneId zone = parseValidZone(timezone);
        ZonedDateTime nextLocal = ZonedDateTime.ofInstant(nextUtc, zone);
        LocalDate today = ZonedDateTime.ofInstant(nowUtc != null ? nowUtc : Instant.now(clock), zone).toLocalDate();
        String timeText = nextLocal.toLocalTime().format(TIME_FMT);
        String zoneAbbr = zone.getId().equals("Asia/Kolkata")
                ? "IST"
                : nextLocal.format(DateTimeFormatter.ofPattern("z", Locale.ENGLISH));

        if (nextLocal.toLocalDate().equals(today)) {
            return "Today at " + timeText + " " + zoneAbbr;
        }
        if (nextLocal.toLocalDate().equals(today.plusDays(1))) {
            return "Tomorrow at " + timeText + " " + zoneAbbr;
        }
        return nextLocal.toLocalDate().format(DATE_FMT) + " at " + timeText + " " + zoneAbbr;
    }
}
