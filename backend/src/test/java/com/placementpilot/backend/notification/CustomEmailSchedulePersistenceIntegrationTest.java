package com.placementpilot.backend.notification;

import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceRequest;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.service.NotificationPreferenceService;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class CustomEmailSchedulePersistenceIntegrationTest {

    @Autowired private UserRepository userRepository;
    @Autowired private NotificationPreferenceService preferenceService;
    @Autowired private NotificationPreferenceRepository preferenceRepository;
    @Autowired private NotificationDeliveryLogRepository deliveryLogRepository;

    @Test
    void persistsFullCustomScheduleUpdatesVersionAndComputesNextExecution() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setEmail("sched-" + s + "@example.com");
        user.setPasswordHash("hashed");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setEmailVerified(true);
        user = userRepository.saveAndFlush(user);

        var saved = preferenceService.updatePreferences(user.getId(), new NotificationPreferenceRequest(
                "Asia/Kolkata",
                true,
                false,
                true,
                false,
                80,
                LocalTime.of(22, 0),
                LocalTime.of(7, 30),
                "CUSTOM_SCHEDULE",
                List.of("MON", "WED", "FRI"),
                List.of("08:30", "18:00"),
                3,
                95,
                2,
                2,
                false
        ));

        assertThat(saved.deliveryMode()).isEqualTo("CUSTOM_SCHEDULE");
        assertThat(saved.selectedDays()).containsExactly("MON", "WED", "FRI");
        assertThat(saved.deliveryTimes()).containsExactly("08:30", "18:00");
        assertThat(saved.digestSize()).isEqualTo(3);
        assertThat(saved.instantMinMatchScore()).isEqualTo(95);
        assertThat(saved.maxImmediatePerDay()).isEqualTo(2);
        assertThat(saved.maxDigestsPerDay()).isEqualTo(2);
        assertThat(saved.paused()).isFalse();
        assertThat(saved.nextExecutionAt()).isNotNull();
        assertThat(saved.nextExecutionLabel()).contains("IST");
        assertThat(saved.scheduleVersion()).isEqualTo(2);

        // Reload independently from DB
        var reloaded = preferenceService.getPreferences(user.getId());
        assertThat(reloaded.deliveryMode()).isEqualTo("CUSTOM_SCHEDULE");
        assertThat(reloaded.selectedDays()).containsExactly("MON", "WED", "FRI");
        assertThat(reloaded.deliveryTimes()).containsExactly("08:30", "18:00");
        assertThat(reloaded.digestSize()).isEqualTo(3);
        assertThat(reloaded.nextExecutionAt()).isEqualTo(saved.nextExecutionAt());

        // Pause clears nextExecutionAt and bumps scheduleVersion
        var paused = preferenceService.updatePreferences(user.getId(), new NotificationPreferenceRequest(
                "Asia/Kolkata", true, false, true, false, 80,
                LocalTime.of(22, 0), LocalTime.of(7, 30),
                "CUSTOM_SCHEDULE", List.of("MON", "WED", "FRI"), List.of("08:30", "18:00"),
                3, 95, 2, 2, true
        ));
        assertThat(paused.paused()).isTrue();
        assertThat(paused.nextExecutionAt()).isNull();
        assertThat(paused.scheduleVersion()).isEqualTo(3);

        // Independent SQL counters execute cleanly
        Instant since = Instant.now().minusSeconds(86400);
        assertThat(deliveryLogRepository.countImmediateMessagesSentSince(user.getId(), NotificationChannel.EMAIL, since)).isZero();
        assertThat(deliveryLogRepository.countDistinctDigestsSentSince(user.getId(), NotificationChannel.EMAIL, since)).isZero();
        assertThat(preferenceRepository.findByUserId(user.getId())).isPresent();
    }
}
