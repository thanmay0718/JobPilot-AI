package com.placementpilot.backend.notification;

import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.service.QuietHoursEvaluator;
import com.placementpilot.backend.notification.service.QuietHoursEvaluator.QuietHoursEvaluation;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class QuietHoursEvaluatorTest {

    private final QuietHoursEvaluator evaluator = new QuietHoursEvaluator();

    private NotificationPreference pref(String zone, LocalTime start, LocalTime end) {
        NotificationPreference p = new NotificationPreference();
        p.setTimezone(zone);
        p.setQuietHoursStart(start);
        p.setQuietHoursEnd(end);
        return p;
    }

    @Test
    void overnightQuietHoursInAsiaKolkata() {
        NotificationPreference p = pref("Asia/Kolkata", LocalTime.of(22, 0), LocalTime.of(7, 0));
        ZoneId ist = ZoneId.of("Asia/Kolkata");

        // 23:30 IST -> inside quiet hours, resume next day 07:00 IST
        Instant lateNight = ZonedDateTime.of(2026, 12, 27, 23, 30, 0, 0, ist).toInstant();
        QuietHoursEvaluation eval1 = evaluator.evaluate(p, lateNight);
        assertThat(eval1.inQuietHours()).isTrue();
        assertThat(eval1.nextAllowedUtcInstant())
                .isEqualTo(ZonedDateTime.of(2026, 12, 28, 7, 0, 0, 0, ist).toInstant());

        // 06:00 IST -> inside quiet hours, resume same day 07:00 IST
        Instant earlyMorning = ZonedDateTime.of(2026, 12, 28, 6, 0, 0, 0, ist).toInstant();
        QuietHoursEvaluation eval2 = evaluator.evaluate(p, earlyMorning);
        assertThat(eval2.inQuietHours()).isTrue();
        assertThat(eval2.nextAllowedUtcInstant())
                .isEqualTo(ZonedDateTime.of(2026, 12, 28, 7, 0, 0, 0, ist).toInstant());
    }

    @Test
    void quietHoursStartIsInclusiveAndEndIsExclusive() {
        NotificationPreference p = pref("Asia/Kolkata", LocalTime.of(22, 0), LocalTime.of(7, 0));
        ZoneId ist = ZoneId.of("Asia/Kolkata");

        Instant exactStart = ZonedDateTime.of(2026, 12, 27, 22, 0, 0, 0, ist).toInstant();
        assertThat(evaluator.evaluate(p, exactStart).inQuietHours()).isTrue();

        Instant exactEnd = ZonedDateTime.of(2026, 12, 28, 7, 0, 0, 0, ist).toInstant();
        assertThat(evaluator.evaluate(p, exactEnd).inQuietHours()).isFalse();
    }

    @Test
    void sameDayQuietHoursAndNoQuietHours() {
        NotificationPreference sameDay = pref("UTC", LocalTime.of(13, 0), LocalTime.of(15, 0));
        assertThat(evaluator.evaluate(sameDay, Instant.parse("2026-12-27T14:00:00Z")).inQuietHours()).isTrue();
        assertThat(evaluator.evaluate(sameDay, Instant.parse("2026-12-27T14:00:00Z")).nextAllowedUtcInstant())
                .isEqualTo(Instant.parse("2026-12-27T15:00:00Z"));
        assertThat(evaluator.evaluate(sameDay, Instant.parse("2026-12-27T16:00:00Z")).inQuietHours()).isFalse();

        NotificationPreference none = pref("Asia/Kolkata", null, null);
        assertThat(evaluator.evaluate(none, Instant.parse("2026-12-27T18:00:00Z")).inQuietHours()).isFalse();
    }

    @Test
    void respectsDifferentUserTimezone() {
        NotificationPreference ny = pref("America/New_York", LocalTime.of(22, 0), LocalTime.of(7, 0));
        // 2026-12-27T04:00:00Z == 2026-12-26 23:00 EST -> inside quiet hours in NY
        QuietHoursEvaluation eval = evaluator.evaluate(ny, Instant.parse("2026-12-27T04:00:00Z"));
        assertThat(eval.inQuietHours()).isTrue();
        assertThat(eval.nextAllowedUtcInstant()).isEqualTo(Instant.parse("2026-12-27T12:00:00Z"));
    }
}
