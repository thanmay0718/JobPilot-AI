package com.placementpilot.backend.notification;

import com.placementpilot.backend.notification.service.CustomScheduleCalculator;
import com.placementpilot.backend.notification.service.CustomScheduleCalculator.DeliveryMode;
import com.placementpilot.backend.notification.service.CustomScheduleCalculator.ScheduleConfig;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CustomScheduleCalculatorTest {

    private final CustomScheduleCalculator calc = new CustomScheduleCalculator();

    @Test
    void computesNextDailyDigestAndCustomWeekdayAndWeekendTimes() {
        // Tuesday 2026-12-29 10:00 AM IST (04:30 UTC)
        Instant now = Instant.parse("2026-12-29T04:30:00Z");

        var dailyLaterToday = new ScheduleConfig(
                DeliveryMode.DAILY_DIGEST, "Asia/Kolkata", Set.of(), List.of(LocalTime.of(18, 0)), null, null);
        Instant nextToday = calc.nextExecutionAt(dailyLaterToday, now);
        assertThat(nextToday).isEqualTo(Instant.parse("2026-12-29T12:30:00Z"));
        assertThat(calc.formatNextDeliveryLabel(nextToday, "Asia/Kolkata", now)).isEqualTo("Today at 6:00 PM IST");

        var dailyTomorrow = new ScheduleConfig(
                DeliveryMode.DAILY_DIGEST, "Asia/Kolkata", Set.of(), List.of(LocalTime.of(9, 0)), null, null);
        Instant nextTomorrow = calc.nextExecutionAt(dailyTomorrow, now);
        assertThat(nextTomorrow).isEqualTo(Instant.parse("2026-12-30T03:30:00Z"));
        assertThat(calc.formatNextDeliveryLabel(nextTomorrow, "Asia/Kolkata", now)).isEqualTo("Tomorrow at 9:00 AM IST");

        var weekendOnly = new ScheduleConfig(
                DeliveryMode.CUSTOM_SCHEDULE, "Asia/Kolkata",
                EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
                List.of(LocalTime.of(10, 30)), null, null);
        Instant nextSat = calc.nextExecutionAt(weekendOnly, now);
        assertThat(nextSat).isEqualTo(Instant.parse("2027-01-02T05:00:00Z"));
    }

    @Test
    void rejectsDuplicateSlotsEmptyCustomDaysMoreThanTwoSlotsAndInvalidTimezone() {
        assertThatThrownBy(() -> calc.validate(new ScheduleConfig(
                DeliveryMode.DAILY_DIGEST, "Invalid/Zone", Set.of(), List.of(LocalTime.of(9, 0)), null, null)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> calc.validate(new ScheduleConfig(
                DeliveryMode.DAILY_DIGEST, "Asia/Kolkata", Set.of(),
                List.of(LocalTime.of(9, 0), LocalTime.of(9, 0)), null, null)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> calc.validate(new ScheduleConfig(
                DeliveryMode.DAILY_DIGEST, "Asia/Kolkata", Set.of(),
                List.of(LocalTime.of(8, 0), LocalTime.of(12, 0), LocalTime.of(18, 0)), null, null)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> calc.validate(new ScheduleConfig(
                DeliveryMode.CUSTOM_SCHEDULE, "Asia/Kolkata", Set.of(),
                List.of(LocalTime.of(9, 0)), null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void handlesQuietHoursConflictAndEmailDisabledAndInstantModes() {
        assertThat(calc.hasQuietHoursConflict(
                List.of(LocalTime.of(23, 0)), LocalTime.of(22, 0), LocalTime.of(8, 0))).isTrue();
        assertThat(calc.hasQuietHoursConflict(
                List.of(LocalTime.of(9, 0)), LocalTime.of(22, 0), LocalTime.of(8, 0))).isFalse();

        assertThat(calc.nextExecutionAt(new ScheduleConfig(
                DeliveryMode.EMAIL_DISABLED, "Asia/Kolkata", Set.of(), List.of(), null, null), Instant.now()))
                .isNull();
        assertThat(calc.nextExecutionAt(new ScheduleConfig(
                DeliveryMode.INSTANT, "Asia/Kolkata", Set.of(), List.of(), null, null), Instant.now()))
                .isNull();
    }

    @Test
    void handlesFallBackRepeatedDstHourDeterministicallyWithEarlierOffset() {
        // America/New_York fall-back: 2026-11-01 01:30 occurs twice (EDT -04:00 = 05:30Z, EST -05:00 = 06:30Z)
        Instant beforeFallback = Instant.parse("2026-11-01T04:00:00Z");
        var cfg = new ScheduleConfig(
                DeliveryMode.DAILY_DIGEST, "America/New_York", Set.of(), List.of(LocalTime.of(1, 30)), null, null);
        Instant next = calc.nextExecutionAt(cfg, beforeFallback);
        assertThat(next).isEqualTo(Instant.parse("2026-11-01T05:30:00Z"));
    }
}
