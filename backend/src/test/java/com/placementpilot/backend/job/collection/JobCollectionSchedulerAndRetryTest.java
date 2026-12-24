package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceConflictException;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.discovery.health.SourceHealthService;
import com.placementpilot.backend.job.collection.http.ProviderHttpClient;
import com.placementpilot.backend.job.collection.scheduler.JobDiscoveryScheduler;
import com.placementpilot.backend.job.entity.CollectionRunStatus;
import com.placementpilot.backend.job.entity.CollectionRunTrigger;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class JobCollectionSchedulerAndRetryTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private JobCollectionOrchestrator orchestrator;

    @Autowired
    private SourceHealthService sourceHealthService;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private CompanySourceRepository companySourceRepository;

    @Autowired
    private JobSourceRepository jobSourceRepository;

    @MockitoBean
    private ProviderHttpClient providerHttpClient;

    @BeforeEach
    void clearMockInvocations() {
        Mockito.clearInvocations(providerHttpClient);
    }

    @Test
    void schedulerIsDisabledByDefaultInTestProfile() {
        assertThat(applicationContext.getBeansOfType(JobDiscoveryScheduler.class)).isEmpty();
    }

    @Test
    void disabledSourceIsRejectedOnManualTriggerAndSkippedInScheduledCycle() {
        JobSource disabled = createSource("disabled-" + UUID.randomUUID().toString().substring(0, 6), false);

        assertThatThrownBy(() -> orchestrator.triggerManualAsync(disabled.getId()))
                .isInstanceOf(BusinessValidationException.class);

        List<JobCollectionRun> scheduledRuns = orchestrator.runScheduledCycle(Instant.now());
        assertThat(scheduledRuns).noneMatch(r -> r.getJobSource().getId().equals(disabled.getId()));
    }

    @Test
    void retriesTransientTimeoutAndDoesNotRetryRateLimit429() throws Exception {
        JobSource source = createSource("retry-" + UUID.randomUUID().toString().substring(0, 6), true);

        // 2 timeouts then success (maxRetries=2 -> 3 attempts)
        when(providerHttpClient.get(any(URI.class), anyInt()))
                .thenThrow(new SocketTimeoutException("timeout 1"))
                .thenThrow(new SocketTimeoutException("timeout 2"))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, "{\"jobs\":[]}", 10L));

        JobCollectionRun run = orchestrator.collectSourceSync(source.getId(), CollectionRunTrigger.MANUAL);
        assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.COMPLETED);
        verify(providerHttpClient, times(3)).get(any(URI.class), anyInt());

        // 429 must NOT be retried
        JobSource rateLimitedSource = createSource("rl-" + UUID.randomUUID().toString().substring(0, 6), true);
        when(providerHttpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(429, "rate limited", 10L));

        JobCollectionRun rlRun = orchestrator.collectSourceSync(rateLimitedSource.getId(), CollectionRunTrigger.MANUAL);
        assertThat(rlRun.getStatus()).isEqualTo(CollectionRunStatus.FAILED);
        assertThat(rlRun.getErrorCategory()).isEqualTo(CollectionErrorCategories.RATE_LIMITED);
    }

    @Test
    void backoffWindowSkipsSourceInScheduledCycle() {
        JobSource source = createSource("backoff-" + UUID.randomUUID().toString().substring(0, 6), true);
        Instant now = Instant.now();
        sourceHealthService.recordJobSourceFailure(source, 500, "HTTP_500", 100L, now);
        jobSourceRepository.save(source);

        assertThat(sourceHealthService.isEligibleForScheduling(source, now.plusSeconds(10))).isFalse();
        assertThat(sourceHealthService.isEligibleForScheduling(source, now.plusSeconds(120))).isTrue();
    }

    @Test
    void rateLimiterEnforcesMinimumInterval() throws InterruptedException {
        ProviderRateLimiter limiter = new ProviderRateLimiter();
        long start = System.nanoTime();
        limiter.acquire(AtsPlatform.GREENHOUSE, 1200); // 50ms interval
        limiter.acquire(AtsPlatform.GREENHOUSE, 1200);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
        assertThat(elapsedMs).isGreaterThanOrEqualTo(35L);
    }

    @Test
    void overlappingManualExecutionIsRejected() throws Exception {
        JobSource source = createSource("overlap-" + UUID.randomUUID().toString().substring(0, 6), true);
        when(providerHttpClient.get(any(URI.class), anyInt())).thenAnswer(inv -> {
            Thread.sleep(300);
            return new ProviderHttpClient.ProviderHttpResponse(200, "{\"jobs\":[]}", 300L);
        });

        JobCollectionRun first = orchestrator.triggerManualAsync(source.getId());
        assertThat(first.getStatus()).isEqualTo(CollectionRunStatus.RUNNING);

        assertThatThrownBy(() -> orchestrator.triggerManualAsync(source.getId()))
                .isInstanceOf(ResourceConflictException.class);

        // Wait for background run to finish cleanly
        Thread.sleep(500);
    }

    private JobSource createSource(String code, boolean active) {
        Company c = new Company();
        c.setSlug("co-" + code);
        c.setName("Co " + code);
        c.setNormalizedName(("Co " + code).toLowerCase());
        c.setOfficialWebsite("https://" + code + ".example.com");
        c.setNormalizedDomain(code + ".example.com");
        c.setIndustry(com.placementpilot.backend.company.entity.CompanyIndustry.values()[0]);
        c.setHeadquartersLocation("Bengaluru, India");
        c.setCountryCode("IN");
        c.setCompanySizeCategory(CompanySizeCategory.STARTUP);
        c.setVerificationStatus(CompanyVerificationStatus.VERIFIED);
        c = companyRepository.save(c);

        CompanySource cs = new CompanySource();
        cs.setCompany(c);
        cs.setJobSourceType(JobSourceType.ATS_API);
        cs.setAtsPlatform(AtsPlatform.GREENHOUSE);
        cs.setSourceUrl("https://boards.greenhouse.io/" + code);
        cs.setAtsTenantIdentifier("tenant-" + code.replaceAll("[^A-Za-z0-9_-]", ""));
        cs = companySourceRepository.save(cs);

        JobSource js = new JobSource();
        js.setSourceCode(code);
        js.setSourceName("Source " + code);
        js.setSourceCategory(JobSourceCategory.ATS_PLATFORM);
        js.setAtsPlatform(AtsPlatform.GREENHOUSE);
        js.setSourceType(JobSourceType.ATS_API);
        js.setCompanySource(cs);
        js.setActive(active);
        js.setRateLimitPerMinute(6000);
        return jobSourceRepository.save(js);
    }
}
