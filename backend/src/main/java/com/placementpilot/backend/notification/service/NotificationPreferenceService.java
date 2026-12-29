package com.placementpilot.backend.notification.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceRequest;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceResponse;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.service.CustomScheduleCalculator.DeliveryMode;
import com.placementpilot.backend.notification.service.CustomScheduleCalculator.ScheduleConfig;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Manages authenticated user notification preferences with strict validation
 * and single-row-per-user semantics.
 */
@Service
public class NotificationPreferenceService {

    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;
    private CustomScheduleCalculator scheduleCalculator = new CustomScheduleCalculator();

    public NotificationPreferenceService(
            NotificationPreferenceRepository preferenceRepository,
            UserRepository userRepository
    ) {
        this.preferenceRepository = preferenceRepository;
        this.userRepository = userRepository;
    }

    @Autowired(required = false)
    public void setScheduleCalculator(CustomScheduleCalculator scheduleCalculator) {
        if (scheduleCalculator != null) {
            this.scheduleCalculator = scheduleCalculator;
        }
    }

    @Transactional(readOnly = true)
    public NotificationPreferenceResponse getPreferences(UUID userId) {
        NotificationPreference pref = preferenceRepository.findByUserId(userId).orElse(null);
        Instant now = Instant.now();
        if (pref == null) {
            ScheduleConfig defaultCfg = new ScheduleConfig(
                    DeliveryMode.HYBRID, NotificationPreference.DEFAULT_TIMEZONE,
                    EnumSet.allOf(DayOfWeek.class), List.of(LocalTime.of(9, 0)), null, null);
            Instant nextUtc = scheduleCalculator.nextExecutionAt(defaultCfg, now);
            return new NotificationPreferenceResponse(
                    NotificationPreference.DEFAULT_TIMEZONE,
                    true,
                    false,
                    true,
                    true,
                    75,
                    null,
                    null,
                    "HYBRID",
                    List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"),
                    List.of("09:00"),
                    5,
                    90,
                    2,
                    2,
                    false,
                    nextUtc,
                    scheduleCalculator.formatNextDeliveryLabel(nextUtc, NotificationPreference.DEFAULT_TIMEZONE, now),
                    null,
                    null,
                    1
            );
        }
        return toResponse(pref, now);
    }

    @Transactional
    public NotificationPreferenceResponse updatePreferences(UUID userId, NotificationPreferenceRequest request) {
        validateTimezone(request.timezone());
        validateQuietHours(request);

        User user = userRepository.getReferenceById(userId);
        NotificationPreference pref = preferenceRepository.findByUserId(userId)
                .orElseGet(() -> {
                    NotificationPreference created = new NotificationPreference();
                    created.setUser(user);
                    return created;
                });

        String modeRaw = request.deliveryMode() != null && !request.deliveryMode().isBlank()
                ? request.deliveryMode().trim().toUpperCase(Locale.ROOT)
                : (Boolean.FALSE.equals(request.emailEnabled()) ? "EMAIL_DISABLED"
                : Boolean.FALSE.equals(request.immediateEnabled()) ? "DAILY_DIGEST" : "HYBRID");
        DeliveryMode mode;
        try {
            mode = DeliveryMode.valueOf(modeRaw);
        } catch (IllegalArgumentException ex) {
            throw new BusinessValidationException("Invalid delivery mode: " + modeRaw);
        }

        List<String> daysList = request.selectedDays() != null && !request.selectedDays().isEmpty()
                ? request.selectedDays().stream().map(d -> d.trim().toUpperCase(Locale.ROOT)).distinct().toList()
                : parseDaysList(pref.getSelectedDays());
        List<String> timesList = request.deliveryTimes() != null && !request.deliveryTimes().isEmpty()
                ? request.deliveryTimes().stream().map(t -> t.trim().length() >= 5 ? t.trim().substring(0, 5) : t.trim()).distinct().toList()
                : parseTimesList(pref.getDeliveryTimes());

        Set<DayOfWeek> dayEnums = toDayEnums(daysList);
        List<LocalTime> timeEnums = toLocalTimes(timesList);

        try {
            scheduleCalculator.validate(new ScheduleConfig(
                    mode, request.timezone().trim(), dayEnums, timeEnums,
                    request.quietHoursStart(), request.quietHoursEnd()));
        } catch (IllegalArgumentException ex) {
            throw new BusinessValidationException(ex.getMessage());
        }

        int digestSize = request.digestSize() != null ? request.digestSize() : (pref.getDigestSize() != null ? pref.getDigestSize() : 5);
        if (digestSize != 3 && digestSize != 5 && digestSize != 10) {
            throw new BusinessValidationException("digestSize must be 3, 5, or 10.");
        }
        int instantMin = request.instantMinMatchScore() != null
                ? request.instantMinMatchScore()
                : (pref.getInstantMinMatchScore() != null ? pref.getInstantMinMatchScore() : 90);
        if (instantMin < 0 || instantMin > 100) {
            throw new BusinessValidationException("instantMinMatchScore must be between 0 and 100.");
        }
        int maxImm = request.maxImmediatePerDay() != null
                ? request.maxImmediatePerDay()
                : (pref.getMaxImmediatePerDay() != null ? pref.getMaxImmediatePerDay() : 2);
        if (maxImm < 0 || maxImm > 10) {
            throw new BusinessValidationException("maxImmediatePerDay must be between 0 and 10.");
        }
        int maxDig = request.maxDigestsPerDay() != null
                ? request.maxDigestsPerDay()
                : (pref.getMaxDigestsPerDay() != null ? pref.getMaxDigestsPerDay() : 2);
        if (maxDig < 0 || maxDig > 5) {
            throw new BusinessValidationException("maxDigestsPerDay must be between 0 and 5.");
        }
        boolean paused = request.paused() != null ? request.paused() : pref.isPaused();

        pref.setTimezone(request.timezone().trim());
        pref.setEmailEnabled(request.emailEnabled() && mode != DeliveryMode.EMAIL_DISABLED);
        pref.setWhatsappEnabled(request.whatsappEnabled());
        pref.setInAppEnabled(request.inAppEnabled());
        pref.setImmediateEnabled(mode == DeliveryMode.INSTANT || mode == DeliveryMode.HYBRID);
        pref.setMinMatchScore(request.minMatchScore().shortValue());
        pref.setQuietHoursStart(request.quietHoursStart());
        pref.setQuietHoursEnd(request.quietHoursEnd());
        pref.setDeliveryMode(mode.name());
        pref.setSelectedDays(String.join(",", daysList));
        pref.setDeliveryTimes(String.join(",", timesList));
        pref.setDigestSize((short) digestSize);
        pref.setInstantMinMatchScore((short) instantMin);
        pref.setMaxImmediatePerDay((short) maxImm);
        pref.setMaxDigestsPerDay((short) maxDig);
        pref.setPaused(paused);
        pref.setScheduleVersion((pref.getScheduleVersion() == null ? 0 : pref.getScheduleVersion()) + 1);

        Instant now = Instant.now();
        if (paused || !pref.isEmailEnabled() || mode == DeliveryMode.EMAIL_DISABLED || mode == DeliveryMode.INSTANT) {
            pref.setNextExecutionAt(null);
        } else {
            pref.setNextExecutionAt(scheduleCalculator.nextExecutionAt(
                    new ScheduleConfig(mode, pref.getTimezone(), dayEnums, timeEnums,
                            pref.getQuietHoursStart(), pref.getQuietHoursEnd()),
                    now
            ));
        }

        NotificationPreference saved = preferenceRepository.saveAndFlush(pref);
        return toResponse(saved, now);
    }

    public static List<String> parseDaysList(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).map(s -> s.toUpperCase(Locale.ROOT)).toList();
    }

    public static List<String> parseTimesList(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of("09:00");
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public static Set<DayOfWeek> toDayEnums(List<String> codes) {
        Set<DayOfWeek> result = EnumSet.noneOf(DayOfWeek.class);
        for (String c : codes) {
            result.add(switch (c.trim().toUpperCase(Locale.ROOT)) {
                case "MON", "MONDAY" -> DayOfWeek.MONDAY;
                case "TUE", "TUESDAY" -> DayOfWeek.TUESDAY;
                case "WED", "WEDNESDAY" -> DayOfWeek.WEDNESDAY;
                case "THU", "THURSDAY" -> DayOfWeek.THURSDAY;
                case "FRI", "FRIDAY" -> DayOfWeek.FRIDAY;
                case "SAT", "SATURDAY" -> DayOfWeek.SATURDAY;
                case "SUN", "SUNDAY" -> DayOfWeek.SUNDAY;
                default -> throw new BusinessValidationException("Invalid weekday code: " + c);
            });
        }
        return result;
    }

    public static List<LocalTime> toLocalTimes(List<String> times) {
        try {
            return times.stream().map(LocalTime::parse).toList();
        } catch (DateTimeException ex) {
            throw new BusinessValidationException("Invalid delivery time format. Expected HH:mm.");
        }
    }

    private static void validateTimezone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            throw new BusinessValidationException("Timezone is required.");
        }
        try {
            ZoneId.of(timezone.trim());
        } catch (DateTimeException ex) {
            throw new BusinessValidationException("Invalid IANA timezone identifier: " + timezone);
        }
    }

    private static void validateQuietHours(NotificationPreferenceRequest request) {
        boolean hasStart = request.quietHoursStart() != null;
        boolean hasEnd = request.quietHoursEnd() != null;
        if (hasStart != hasEnd) {
            throw new BusinessValidationException(
                    "Both quietHoursStart and quietHoursEnd must be provided together, or both omitted.");
        }
    }

    private NotificationPreferenceResponse toResponse(NotificationPreference pref, Instant now) {
        Instant nextUtc = pref.getNextExecutionAt();
        String label = (!pref.isPaused() && pref.isEmailEnabled() && nextUtc != null)
                ? scheduleCalculator.formatNextDeliveryLabel(nextUtc, pref.getTimezone(), now)
                : null;
        return new NotificationPreferenceResponse(
                pref.getTimezone(),
                pref.isEmailEnabled(),
                pref.isWhatsappEnabled(),
                pref.isInAppEnabled(),
                pref.isImmediateEnabled(),
                pref.getMinMatchScore() != null ? pref.getMinMatchScore().intValue() : 75,
                pref.getQuietHoursStart(),
                pref.getQuietHoursEnd(),
                pref.getDeliveryMode() != null ? pref.getDeliveryMode() : "HYBRID",
                parseDaysList(pref.getSelectedDays()),
                parseTimesList(pref.getDeliveryTimes()),
                pref.getDigestSize() != null ? pref.getDigestSize().intValue() : 5,
                pref.getInstantMinMatchScore() != null ? pref.getInstantMinMatchScore().intValue() : 90,
                pref.getMaxImmediatePerDay() != null ? pref.getMaxImmediatePerDay().intValue() : 2,
                pref.getMaxDigestsPerDay() != null ? pref.getMaxDigestsPerDay().intValue() : 2,
                pref.isPaused(),
                nextUtc,
                label,
                pref.getLastSuccessfulDeliveryAt(),
                pref.getLastAttemptAt(),
                pref.getScheduleVersion() != null ? pref.getScheduleVersion() : 1
        );
    }
}
