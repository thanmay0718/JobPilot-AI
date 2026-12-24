package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.discovery.health.SourceHealthService;
import com.placementpilot.backend.job.collection.adapter.AdapterRegistry;
import com.placementpilot.backend.job.collection.http.ProviderHttpClient;
import com.placementpilot.backend.job.collection.scheduler.JobCollectionProperties;
import com.placementpilot.backend.job.dto.JobSourceDtos.ProvisionJobSourcesResponse;
import com.placementpilot.backend.job.entity.CollectionRunStatus;
import com.placementpilot.backend.job.entity.CollectionRunTrigger;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import com.placementpilot.backend.job.repository.JobCollectionRunRepository;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import com.placementpilot.backend.job.service.JobSourceRegistryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;

import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class JobCollectionReliabilityTest {

    @Autowired
    private JobSourceRepository jobSourceRepository;

    @Autowired
    private JobCollectionRunRepository runRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private CompanySourceRepository companySourceRepository;

    @Autowired
    private AdapterRegistry adapterRegistry;

    @Autowired
    private ProviderRateLimiter rateLimiter;

    @Autowired
    private SourceHealthService sourceHealthService;

    @Autowired
    private JobCollectionRunService runService;

    @Autowired
    private JobCollectionProperties properties;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JobCollectionRecoveryService recoveryService;

    @Autowired
    private JobSourceRegistryService jobSourceRegistryService;

    @MockitoBean
    private ProviderHttpClient providerHttpClient;

    private final List<UUID> createdSourceIds = new ArrayList<>();

    @AfterEach
    void cleanupAndResetMocks() {
        for (UUID id : createdSourceIds) {
            jobSourceRepository.findById(id).ifPresent(js -> {
                js.setActive(false);
                jobSourceRepository.save(js);
            });
        }
        createdSourceIds.clear();
        Mockito.reset(providerHttpClient);
    }

    @Test
    void executorRejectionMarksRunFailedAndReleasesSourceLock() {
        JobSource source = createVerifiedJobSource("reject-" + UUID.randomUUID().toString().substring(0, 6),
                AtsPlatform.GREENHOUSE, "rejectboard", CareersVerificationStatus.VERIFIED);

        JobCollectionService mockCollectionService = mock(JobCollectionService.class);
        JobCollectionOrchestrator rejectingOrchestrator = new JobCollectionOrchestrator(
                jobSourceRepository,
                adapterRegistry,
                rateLimiter,
                sourceHealthService,
                mockCollectionService,
                runService,
                properties,
                transactionManager,
                new RejectingExecutorService()
        );

        assertThatThrownBy(() -> rejectingOrchestrator.triggerManualAsync(source.getId()))
                .isInstanceOf(RejectedExecutionException.class);

        assertThat(rejectingOrchestrator.isSourceRunning(source.getId())).isFalse();
        JobCollectionRun latest = runRepository.findTopByJobSourceIdOrderByStartedAtDesc(source.getId())
                .orElseThrow();
        assertThat(latest.getStatus()).isEqualTo(CollectionRunStatus.FAILED);
        assertThat(latest.getErrorCategory()).isEqualTo(CollectionErrorCategories.ENQUEUE_FAILED);
    }

    @Test
    void unexpectedRuntimeFailureInPersistenceMarksRunFailedAndReleasesLock() throws Exception {
        JobSource source = createVerifiedJobSource("boom-" + UUID.randomUUID().toString().substring(0, 6),
                AtsPlatform.GREENHOUSE, "boomboard", CareersVerificationStatus.VERIFIED);

        when(providerHttpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, "{\"jobs\":[]}", 10L));

        JobCollectionService failingCollectionService = mock(JobCollectionService.class);
        when(failingCollectionService.processSuccessfulFetch(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("Simulated DB write failure"));

        JobCollectionOrchestrator orchestrator = new JobCollectionOrchestrator(
                jobSourceRepository,
                adapterRegistry,
                rateLimiter,
                sourceHealthService,
                failingCollectionService,
                runService,
                properties,
                transactionManager
        );

        JobCollectionRun run = orchestrator.collectSourceSync(source.getId(), CollectionRunTrigger.MANUAL);
        assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.FAILED);
        assertThat(run.getErrorCategory()).isEqualTo(CollectionErrorCategories.UNEXPECTED_ERROR);
        assertThat(orchestrator.isSourceRunning(source.getId())).isFalse();
    }

    @Test
    void staleRunRecoveryMarksOldRunningRunsInterruptedWithoutTouchingFreshRuns() {
        JobSource staleSource = createVerifiedJobSource("stale-" + UUID.randomUUID().toString().substring(0, 6),
                AtsPlatform.GREENHOUSE, "staleboard", CareersVerificationStatus.VERIFIED);
        JobSource freshSource = createVerifiedJobSource("fresh-" + UUID.randomUUID().toString().substring(0, 6),
                AtsPlatform.GREENHOUSE, "freshboard", CareersVerificationStatus.VERIFIED);

        Instant now = Instant.now();
        JobCollectionRun staleRun = runService.startRun(
                staleSource.getId(), CollectionRunTrigger.MANUAL, now.minus(60, ChronoUnit.MINUTES));
        JobCollectionRun freshRun = runService.startRun(
                freshSource.getId(), CollectionRunTrigger.MANUAL, now.minus(5, ChronoUnit.MINUTES));

        int recovered = recoveryService.recoverStaleRuns(now);
        assertThat(recovered).isGreaterThanOrEqualTo(1);

        JobCollectionRun reloadedStale = runRepository.findById(staleRun.getId()).orElseThrow();
        JobCollectionRun reloadedFresh = runRepository.findById(freshRun.getId()).orElseThrow();

        assertThat(reloadedStale.getStatus()).isEqualTo(CollectionRunStatus.FAILED);
        assertThat(reloadedStale.getErrorCategory()).isEqualTo(CollectionErrorCategories.INTERRUPTED);
        assertThat(reloadedFresh.getStatus()).isEqualTo(CollectionRunStatus.RUNNING);

        // Startup recovery cleans up any remaining orphaned RUNNING rows under single-instance assumption
        int startupRecovered = recoveryService.recoverOrphanedRuns(now);
        assertThat(startupRecovered).isGreaterThanOrEqualTo(1);
        assertThat(runRepository.findById(freshRun.getId()).orElseThrow().getStatus())
                .isEqualTo(CollectionRunStatus.FAILED);
    }

    @Test
    void periodicStaleRunRecoveryRespectsEnableFlagAndRecoversStaleRuns() {
        assertThat(properties.getStaleRunRecoveryIntervalMs()).isEqualTo(900_000L);
        JobSource staleSource = createVerifiedJobSource("periodic-" + UUID.randomUUID().toString().substring(0, 6),
                AtsPlatform.GREENHOUSE, "periodicboard", CareersVerificationStatus.VERIFIED);

        Instant now = Instant.now();
        JobCollectionRun staleRun = runService.startRun(
                staleSource.getId(), CollectionRunTrigger.MANUAL, now.minus(60, ChronoUnit.MINUTES));

        boolean originalFlag = properties.isStaleRunRecoveryEnabled();
        try {
            properties.setStaleRunRecoveryEnabled(false);
            recoveryService.recoverStaleRunsPeriodically();
            assertThat(runRepository.findById(staleRun.getId()).orElseThrow().getStatus())
                    .isEqualTo(CollectionRunStatus.RUNNING);

            properties.setStaleRunRecoveryEnabled(true);
            recoveryService.recoverStaleRunsPeriodically();
            JobCollectionRun recovered = runRepository.findById(staleRun.getId()).orElseThrow();
            assertThat(recovered.getStatus()).isEqualTo(CollectionRunStatus.FAILED);
            assertThat(recovered.getErrorCategory()).isEqualTo(CollectionErrorCategories.INTERRUPTED);
        } finally {
            properties.setStaleRunRecoveryEnabled(originalFlag);
        }
    }

    @Test
    void provisionVerifiedSourcesIsIdempotentAndSkipsUnverifiedOrUnsupportedSources() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        CompanySource qualified = createCompanySource(
                "qual-" + suffix, AtsPlatform.ASHBY, "qualboard" + suffix,
                CompanyVerificationStatus.VERIFIED, CareersVerificationStatus.VERIFIED, true);
        createCompanySource(
                "unver-" + suffix, AtsPlatform.GREENHOUSE, "unverboard" + suffix,
                CompanyVerificationStatus.VERIFIED, CareersVerificationStatus.NOT_CHECKED, true);
        createCompanySource(
                "custom-" + suffix, AtsPlatform.CUSTOM, null,
                CompanyVerificationStatus.VERIFIED, CareersVerificationStatus.VERIFIED, true);

        ProvisionJobSourcesResponse first = jobSourceRegistryService.provisionVerifiedSources();
        assertThat(first.provisioned()).isGreaterThanOrEqualTo(1);
        JobSource provisionedSource = jobSourceRepository.findByCompanySourceId(qualified.getId()).orElseThrow();
        createdSourceIds.add(provisionedSource.getId());

        ProvisionJobSourcesResponse second = jobSourceRegistryService.provisionVerifiedSources();
        assertThat(second.provisioned()).isZero();
        assertThat(second.alreadyProvisioned()).isGreaterThanOrEqualTo(1);
    }

    private JobSource createVerifiedJobSource(
            String suffix, AtsPlatform platform, String tenant, CareersVerificationStatus csStatus) {
        CompanySource cs = createCompanySource(
                suffix, platform, tenant, CompanyVerificationStatus.VERIFIED, csStatus, true);
        JobSource js = new JobSource();
        js.setSourceCode(("TEST_" + suffix).toUpperCase());
        js.setSourceName("Test Source " + suffix);
        js.setSourceCategory(JobSourceCategory.ATS_PLATFORM);
        js.setBaseUrl(cs.getSourceUrl());
        js.setActive(true);
        js.setCompanySource(cs);
        js.setAtsPlatform(platform);
        js.setSourceType(JobSourceType.ATS_API);
        JobSource saved = jobSourceRepository.save(js);
        createdSourceIds.add(saved.getId());
        return saved;
    }

    private CompanySource createCompanySource(
            String suffix,
            AtsPlatform platform,
            String tenant,
            CompanyVerificationStatus companyStatus,
            CareersVerificationStatus sourceStatus,
            boolean active
    ) {
        Company company = new Company();
        company.setSlug("comp-" + suffix);
        company.setName("Company " + suffix);
        company.setNormalizedName("company " + suffix);
        company.setOfficialWebsite("https://example-" + suffix + ".com");
        company.setNormalizedDomain("example-" + suffix + ".com");
        company.setIndustry(CompanyIndustry.PRODUCT_TECH);
        company.setCountryCode("IN");
        company.setHeadquartersLocation("Bengaluru, IN");
        company.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        company.setVerificationStatus(companyStatus);
        company.setActive(active);
        company = companyRepository.save(company);

        CompanySource cs = new CompanySource();
        cs.setCompany(company);
        cs.setAtsPlatform(platform);
        cs.setAtsTenantIdentifier(tenant);
        cs.setJobSourceType(JobSourceType.ATS_API);
        cs.setSourceUrl("https://boards.example.com/" + suffix);
        cs.setPrimary(true);
        cs.setActive(active);
        cs.setVerificationStatus(sourceStatus);
        return companySourceRepository.save(cs);
    }

    private static final class RejectingExecutorService extends AbstractExecutorService {
        @Override
        public void execute(Runnable command) {
            throw new RejectedExecutionException("Worker queue full");
        }

        @Override public void shutdown() {}
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
    }
}
