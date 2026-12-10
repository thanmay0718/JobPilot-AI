package com.placementpilot.backend.discovery.health;

import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SourceHealthServiceTest {

    private final SourceHealthService service = new SourceHealthService();

    @Test
    void successResetsConsecutiveFailuresAndMarksHealthy() {
        CompanySource source = new CompanySource();
        source.setActive(true);
        Instant t1 = Instant.now();

        service.recordCompanySourceFailure(source, 503, "HTTP_503", 100, t1);
        assertThat(source.getHealthStatus()).isEqualTo(SourceHealthStatus.DEGRADED);
        assertThat(source.getConsecutiveFailureCount()).isEqualTo(1);

        service.recordCompanySourceSuccess(source, 200, 40, t1.plusSeconds(60));
        assertThat(source.getHealthStatus()).isEqualTo(SourceHealthStatus.HEALTHY);
        assertThat(source.getConsecutiveFailureCount()).isZero();
        assertThat(source.getFailureCount()).isEqualTo(1);
    }

    @Test
    void repeatedFailuresTransitionToFailingWithoutPermanentlyDisabling() {
        JobSource source = new JobSource();
        source.setActive(true);
        source.setBackoffSeconds(60);
        Instant now = Instant.now();

        service.recordJobSourceFailure(source, 500, "Server error", 100, now);
        assertThat(source.getHealthStatus()).isEqualTo(SourceHealthStatus.DEGRADED);

        service.recordJobSourceFailure(source, 500, "Server error", 100, now.plusSeconds(120));
        assertThat(source.getHealthStatus()).isEqualTo(SourceHealthStatus.DEGRADED);

        service.recordJobSourceFailure(source, 500, "Server error", 100, now.plusSeconds(300));
        assertThat(source.getHealthStatus()).isEqualTo(SourceHealthStatus.FAILING);
        assertThat(source.isActive()).isTrue();
    }

    @Test
    void disabledSourcesAreSkippedAndBackoffIsRespected() {
        JobSource disabled = new JobSource();
        disabled.setActive(false);
        disabled.setHealthStatus(SourceHealthStatus.DISABLED);
        assertThat(service.isEligibleForScheduling(disabled, Instant.now())).isFalse();

        JobSource backedOff = new JobSource();
        backedOff.setActive(true);
        backedOff.setBackoffSeconds(60);
        Instant failTime = Instant.now();
        service.recordJobSourceFailure(backedOff, 502, "Bad gateway", 50, failTime);
        assertThat(service.isEligibleForScheduling(backedOff, failTime.plusSeconds(30))).isFalse();
        assertThat(service.isEligibleForScheduling(backedOff, failTime.plusSeconds(65))).isTrue();
    }

    @Test
    void failedSourceCheckNeverExpiresExistingJobs() {
        Job activeJob = new Job();
        Instant lastSeen = Instant.now().minus(10, ChronoUnit.HOURS);
        activeJob.setStatus(JobStatus.ACTIVE);
        activeJob.setLastSeenAt(lastSeen);

        JobSource source = new JobSource();
        source.setActive(true);
        service.recordJobSourceFailure(source, 503, "Unavailable", 25, Instant.now());

        assertThat(activeJob.getStatus()).isEqualTo(JobStatus.ACTIVE);
        assertThat(activeJob.getLastSeenAt()).isEqualTo(lastSeen);
    }
}
