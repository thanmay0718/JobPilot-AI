package com.placementpilot.backend;

import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.storage.LocalResumeStorageService;
import com.placementpilot.backend.profile.storage.StoredResumeObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.zone.ZoneRulesException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies domain rules for hybrid resume storage, 72-hour job expiration/reposting, and IANA timezones.
 */
class DomainRulesTest {

    @TempDir
    Path tempDir;

    @Test
    void localResumeStoragePersistsLoadsAndDeletesWithoutDatabaseBlobs() throws Exception {
        LocalResumeStorageService storageService = new LocalResumeStorageService(tempDir.toString());
        assertThat(storageService.provider()).isEqualTo(ResumeStorageProvider.LOCAL);

        byte[] content = "PlacementPilot Resume PDF Payload".getBytes(StandardCharsets.UTF_8);
        UUID userId = UUID.randomUUID();
        StoredResumeObject stored = storageService.store(userId, "my resume.pdf", new ByteArrayInputStream(content));

        assertThat(stored.storageProvider()).isEqualTo(ResumeStorageProvider.LOCAL);
        assertThat(stored.fileSizeBytes()).isEqualTo(content.length);
        assertThat(stored.checksumSha256()).hasSize(64);

        try (InputStream loaded = storageService.load(stored.storageKey())) {
            assertThat(loaded.readAllBytes()).isEqualTo(content);
        }

        storageService.delete(stored.storageKey());
        assertThat(tempDir.resolve(stored.storageKey())).doesNotExist();
    }

    @Test
    void jobExpirationUses72HourThresholdAndSeparatesRepostHistory() {
        Instant t0 = Instant.parse("2026-12-01T00:00:00Z");
        Job job = new Job();
        job.setStatus(JobStatus.ACTIVE);
        job.setFirstSeenAt(t0);
        job.setLastSeenAt(t0);

        // Routine observation on an already ACTIVE job must NOT increment repostCount
        Instant t1 = Instant.parse("2026-12-01T12:00:00Z");
        job.recordSuccessfulObservation(t1);
        assertThat(job.getLastSeenAt()).isEqualTo(t1);
        assertThat(job.getRepostCount()).isZero();
        assertThat(job.getLastRepostedAt()).isNull();

        // At 71h 59m after last successful observation -> not eligible for expiration
        assertThat(job.isEligibleForExpiration(t1.plusSeconds(72 * 3600L - 60))).isFalse();

        // At 72h 01m after last successful observation -> eligible for expiration
        Instant expireTime = t1.plusSeconds(72 * 3600L + 60);
        assertThat(job.isEligibleForExpiration(expireTime)).isTrue();
        job.markExpired(expireTime);
        assertThat(job.getStatus()).isEqualTo(JobStatus.EXPIRED);
        assertThat(job.getExpiredAt()).isEqualTo(expireTime);

        // Reappearing job retains canonical state, restores ACTIVE, increments repostCount, sets lastRepostedAt
        Instant repostTime = expireTime.plusSeconds(3600);
        job.recordSuccessfulObservation(repostTime);
        assertThat(job.getStatus()).isEqualTo(JobStatus.ACTIVE);
        assertThat(job.getExpiredAt()).isNull();
        assertThat(job.getRepostCount()).isEqualTo(1);
        assertThat(job.getLastRepostedAt()).isEqualTo(repostTime);
    }

    @Test
    void notificationPreferenceValidatesZoneIdAndEvaluatesQuietHoursInUserTimezone() {
        NotificationPreference pref = new NotificationPreference();
        assertThat(pref.getTimezone()).isEqualTo("Asia/Kolkata");
        assertThat(pref.resolveZoneId()).isEqualTo(ZoneId.of("Asia/Kolkata"));

        pref.setTimezone("America/New_York");
        assertThat(pref.resolveZoneId()).isEqualTo(ZoneId.of("America/New_York"));

        assertThatThrownBy(() -> pref.setTimezone("Mars/Olympus"))
                .isInstanceOf(ZoneRulesException.class);

        pref.setTimezone("Asia/Kolkata");
        pref.setQuietHoursStart(LocalTime.of(22, 0));
        pref.setQuietHoursEnd(LocalTime.of(7, 0));

        // 17:30 UTC == 23:00 IST (inside overnight quiet hours 22:00-07:00 IST)
        assertThat(pref.isWithinQuietHours(Instant.parse("2026-12-10T17:30:00Z"))).isTrue();
        // 04:30 UTC == 10:00 IST (outside quiet hours)
        assertThat(pref.isWithinQuietHours(Instant.parse("2026-12-10T04:30:00Z"))).isFalse();
    }
}
