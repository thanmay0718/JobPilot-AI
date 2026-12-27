package com.placementpilot.backend.notification.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceRequest;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceResponse;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Manages authenticated user notification preferences with strict validation
 * and single-row-per-user semantics.
 */
@Service
public class NotificationPreferenceService {

    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;

    public NotificationPreferenceService(
            NotificationPreferenceRepository preferenceRepository,
            UserRepository userRepository
    ) {
        this.preferenceRepository = preferenceRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public NotificationPreferenceResponse getPreferences(UUID userId) {
        NotificationPreference pref = preferenceRepository.findByUserId(userId).orElse(null);
        if (pref == null) {
            return new NotificationPreferenceResponse(
                    NotificationPreference.DEFAULT_TIMEZONE,
                    true,
                    false,
                    true,
                    true,
                    75,
                    null,
                    null
            );
        }
        return toResponse(pref);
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

        pref.setTimezone(request.timezone().trim());
        pref.setEmailEnabled(request.emailEnabled());
        pref.setWhatsappEnabled(request.whatsappEnabled());
        pref.setInAppEnabled(request.inAppEnabled());
        pref.setImmediateEnabled(request.immediateEnabled());
        pref.setMinMatchScore(request.minMatchScore().shortValue());
        pref.setQuietHoursStart(request.quietHoursStart());
        pref.setQuietHoursEnd(request.quietHoursEnd());

        NotificationPreference saved = preferenceRepository.saveAndFlush(pref);
        return toResponse(saved);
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

    private static NotificationPreferenceResponse toResponse(NotificationPreference pref) {
        return new NotificationPreferenceResponse(
                pref.getTimezone(),
                pref.isEmailEnabled(),
                pref.isWhatsappEnabled(),
                pref.isInAppEnabled(),
                pref.isImmediateEnabled(),
                pref.getMinMatchScore() != null ? pref.getMinMatchScore().intValue() : 75,
                pref.getQuietHoursStart(),
                pref.getQuietHoursEnd()
        );
    }
}
