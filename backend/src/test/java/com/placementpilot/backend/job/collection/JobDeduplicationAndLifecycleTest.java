package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.job.collection.http.ProviderHttpClient;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import com.placementpilot.backend.job.collection.lifecycle.JobLifecycleService;
import com.placementpilot.backend.job.entity.CollectionRunStatus;
import com.placementpilot.backend.job.entity.CollectionRunTrigger;
import com.placementpilot.backend.job.entity.DedupDecision;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSourceRecordRepository;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class JobDeduplicationAndLifecycleTest {

    @Autowired
    private JobCollectionService jobCollectionService;

    @Autowired
    private JobCollectionOrchestrator orchestrator;

    @Autowired
    private JobLifecycleService lifecycleService;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private CompanySourceRepository companySourceRepository;

    @Autowired
    private JobSourceRepository jobSourceRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobSourceRecordRepository jobSourceRecordRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ApplicationRepository applicationRepository;

    @MockitoBean
    private ProviderHttpClient providerHttpClient;

    @Test
    void differentRequisitionsOnOneBoardStaySeparateAndReplayKeepsIdentity() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Company company = createCompany("board-" + suffix, "Board " + suffix);
        JobSource board = createJobSource(company, AtsPlatform.GREENHOUSE, "gh-board-" + suffix);
        String base = "https://example.com/" + suffix + "/jobs/";
        var a = payload("a", "Software Engineer", "Bengaluru, India", base + "1?utm_source=feed");
        var b = payload("b", "Software Engineer", "Bengaluru, India", base + "2");
        var start = Instant.now().minusSeconds(100);
        var first = jobCollectionService.processSuccessfulFetch(board.getId(),
                board.getCompanySource().getId(), null, List.of(a, b), start);
        assertThat(first.newJobs()).isEqualTo(2);
        var firstId = jobSourceRecordRepository.findByJobSourceIdAndExternalJobId(board.getId(), "a")
                .orElseThrow().getJob().getId();
        var secondId = jobSourceRecordRepository.findByJobSourceIdAndExternalJobId(board.getId(), "b")
                .orElseThrow().getJob().getId();
        assertThat(firstId).isNotEqualTo(secondId);
        var tracked = payload("a", "Software Engineer", "Bengaluru, India", base + "1?utm_source=new");
        var replay = jobCollectionService.processSuccessfulFetch(board.getId(),
                board.getCompanySource().getId(), null, List.of(b, tracked), start.plusSeconds(60));
        assertThat(replay.newJobs()).isZero();
        assertThat(replay.recordsFailed()).isZero();
        assertThat(jobSourceRecordRepository.findByJobSourceIdAndExternalJobId(board.getId(), "a")
                .orElseThrow().getJob().getId()).isEqualTo(firstId);
        assertThat(jobSourceRecordRepository.findByJobSourceIdAndExternalJobId(board.getId(), "b")
                .orElseThrow().getJob().getId()).isEqualTo(secondId);
    }

    @Test
    void exactExternalIdAndCrossSourceDeduplicationAndDifferentLocations() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Company companyA = createCompany("alpha-" + suffix, "Alpha " + suffix);
        Company companyB = createCompany("beta-" + suffix, "Beta " + suffix);

        JobSource ghA = createJobSource(companyA, AtsPlatform.GREENHOUSE, "gh-a-" + suffix);
        JobSource leverA = createJobSource(companyA, AtsPlatform.LEVER, "lev-a-" + suffix);
        JobSource ghB = createJobSource(companyB, AtsPlatform.GREENHOUSE, "gh-b-" + suffix);

        Instant t1 = Instant.now().minus(2, ChronoUnit.HOURS);
        RawJobPayload p1 = payload("ext-1", "Software Engineer", "Bengaluru, India", "https://boards.greenhouse.io/a/jobs/1");
        JobCollectionResult r1 = jobCollectionService.processSuccessfulFetch(
                ghA.getId(), ghA.getCompanySource().getId(), null, List.of(p1), t1);
        assertThat(r1.newJobs()).isEqualTo(1);

        // Level 1: same source + same external id -> SAME_SOURCE_OBSERVATION
        Instant t2 = Instant.now().minus(1, ChronoUnit.HOURS);
        JobCollectionResult r2 = jobCollectionService.processSuccessfulFetch(
                ghA.getId(), ghA.getCompanySource().getId(), null, List.of(p1), t2);
        assertThat(r2.recordsUpdated()).isEqualTo(1);
        assertThat(r2.newJobs()).isZero();
        JobSourceRecord rec1 = jobSourceRecordRepository
                .findByJobSourceIdAndExternalJobId(ghA.getId(), "ext-1").orElseThrow();
        assertThat(rec1.getDedupDecision()).isEqualTo(DedupDecision.SAME_SOURCE_OBSERVATION);
        Job job1 = jobRepository.findById(rec1.getJob().getId()).orElseThrow();
        assertThat(job1.getLastSeenAt()).isAfterOrEqualTo(t2.minusMillis(1));

        // Level 2/3: different source, same company, same title & overlapping location -> EXISTING_JOB_UPDATED
        RawJobPayload pCross = payload("lev-1", "Software Engineer", "Bengaluru, India", "https://jobs.lever.co/a/lev-1");
        JobCollectionResult rCross = jobCollectionService.processSuccessfulFetch(
                leverA.getId(), leverA.getCompanySource().getId(), null, List.of(pCross), t2);
        assertThat(rCross.recordsUpdated()).isEqualTo(1);
        assertThat(rCross.newJobs()).isZero();
        JobSourceRecord recCross = jobSourceRecordRepository
                .findByJobSourceIdAndExternalJobId(leverA.getId(), "lev-1").orElseThrow();
        assertThat(recCross.getDedupDecision()).isEqualTo(DedupDecision.EXISTING_JOB_UPDATED);
        assertThat(recCross.getJob().getId()).isEqualTo(rec1.getJob().getId());

        // Same company, same title, DIFFERENT location -> POSSIBLE_DUPLICATE (separate canonical job, flagged)
        RawJobPayload pDiffLoc = payload("lev-2", "Software Engineer", "Hyderabad, India", "https://jobs.lever.co/a/lev-2");
        JobCollectionResult rDiffLoc = jobCollectionService.processSuccessfulFetch(
                leverA.getId(), leverA.getCompanySource().getId(), null, List.of(pDiffLoc), t2);
        assertThat(rDiffLoc.newJobs()).isEqualTo(1);
        assertThat(rDiffLoc.duplicatesFlagged()).isEqualTo(1);
        JobSourceRecord recDiffLoc = jobSourceRecordRepository
                .findByJobSourceIdAndExternalJobId(leverA.getId(), "lev-2").orElseThrow();
        assertThat(recDiffLoc.getDedupDecision()).isEqualTo(DedupDecision.POSSIBLE_DUPLICATE);
        assertThat(recDiffLoc.getJob().getId()).isNotEqualTo(rec1.getJob().getId());

        // Different company, same title & location -> NEW_JOB (never merged across companies)
        RawJobPayload pOtherCo = payload("ext-b1", "Software Engineer", "Bengaluru, India", "https://boards.greenhouse.io/b/jobs/1");
        JobCollectionResult rOtherCo = jobCollectionService.processSuccessfulFetch(
                ghB.getId(), ghB.getCompanySource().getId(), null, List.of(pOtherCo), t2);
        assertThat(rOtherCo.newJobs()).isEqualTo(1);
        assertThat(rOtherCo.duplicatesFlagged()).isZero();
    }

    @Test
    void repostingRestoresExpiredJobAndPreservesApplicationsAndHistory() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Company company = createCompany("repost-" + suffix, "Repost " + suffix);
        JobSource gh = createJobSource(company, AtsPlatform.GREENHOUSE, "gh-rep-" + suffix);

        Instant oldSeen = Instant.now().minus(80, ChronoUnit.HOURS);
        RawJobPayload p1 = payload("rep-1", "Java Backend Developer", "Pune, India",
                "https://boards.greenhouse.io/rep/jobs/1-" + suffix);
        jobCollectionService.processSuccessfulFetch(
                gh.getId(), gh.getCompanySource().getId(), null, List.of(p1), oldSeen);

        Job job = jobSourceRecordRepository
                .findByJobSourceIdAndExternalJobId(gh.getId(), "rep-1")
                .orElseThrow().getJob();

        // Create an Application linked to this job
        User user = new User();
        user.setEmail("applicant-" + suffix + "@example.com");
        user.setPasswordHash("$2a$12$dummyhashdummyhashdummyhashdummyhashdummyhashdummyha");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user = userRepository.save(user);

        Application app = new Application();
        app.setUser(user);
        app.setJob(job);
        app.setApplicationUrl("https://boards.greenhouse.io/rep/jobs/1/apply");
        app.setStatus(ApplicationStatus.SUBMITTED);
        app = applicationRepository.save(app);

        // Expire stale jobs (80h > 72h)
        int expired = lifecycleService.expireStaleJobs(Instant.now());
        assertThat(expired).isGreaterThanOrEqualTo(1);

        Job expiredJob = jobRepository.findById(job.getId()).orElseThrow();
        assertThat(expiredJob.getStatus()).isEqualTo(JobStatus.EXPIRED);
        assertThat(expiredJob.getExpiredAt()).isNotNull();

        // Application remains intact
        assertThat(applicationRepository.findById(app.getId())).isPresent();

        // Re-observe job -> reposted!
        Instant now = Instant.now();
        JobCollectionResult repostRes = jobCollectionService.processSuccessfulFetch(
                gh.getId(), gh.getCompanySource().getId(), null, List.of(p1), now);
        assertThat(repostRes.repostedJobs()).isEqualTo(1);

        Job restoredJob = jobRepository.findById(job.getId()).orElseThrow();
        assertThat(restoredJob.getStatus()).isEqualTo(JobStatus.ACTIVE);
        assertThat(restoredJob.getExpiredAt()).isNull();
        assertThat(restoredJob.getRepostCount()).isEqualTo(1);
        assertThat(restoredJob.getLastRepostedAt()).isNotNull();
    }

    @Test
    void failedAndPartialRunsNeverExpireJobsOrUpdateLastSeenAt() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Company company = createCompany("fail-" + suffix, "Fail " + suffix);
        JobSource lever = createJobSource(company, AtsPlatform.LEVER, "lev-fail-" + suffix);

        Instant initialSeen = Instant.now().minus(10, ChronoUnit.HOURS);
        RawJobPayload p1 = payload("lev-keep-1", "Full Stack Developer", "Remote",
                "https://jobs.lever.co/fail-" + suffix + "/1");
        jobCollectionService.processSuccessfulFetch(
                lever.getId(), lever.getCompanySource().getId(), null, List.of(p1), initialSeen);

        Job jobBefore = jobRepository.findById(jobSourceRecordRepository
                .findByJobSourceIdAndExternalJobId(lever.getId(), "lev-keep-1")
                .orElseThrow().getJob().getId()).orElseThrow();

        // Simulate timeout / 500 failure via orchestrator
        when(providerHttpClient.get(any(URI.class), anyInt()))
                .thenThrow(new SocketTimeoutException("read timeout"));

        JobCollectionRun failedRun = orchestrator.collectSourceSync(lever.getId(), CollectionRunTrigger.MANUAL);
        assertThat(failedRun.getStatus()).isEqualTo(CollectionRunStatus.FAILED);

        Job jobAfter = jobRepository.findById(jobBefore.getId()).orElseThrow();
        assertThat(jobAfter.getStatus()).isEqualTo(JobStatus.ACTIVE);
        assertThat(jobAfter.getLastSeenAt()).isEqualTo(jobBefore.getLastSeenAt());
    }

    @Test
    void concurrentIngestionDoesNotCreateDuplicateCanonicalJobs() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Company company = createCompany("conc-" + suffix, "Conc " + suffix);
        JobSource gh1 = createJobSource(company, AtsPlatform.GREENHOUSE, "gh-c1-" + suffix);
        JobSource gh2 = createJobSource(company, AtsPlatform.GREENHOUSE, "gh-c2-" + suffix);

        String sharedUrl = "https://boards.greenhouse.io/conc-" + suffix + "/jobs/777";
        RawJobPayload p1 = payload("c-1", "Graduate Engineer Trainee", "Bengaluru, India", sharedUrl);
        RawJobPayload p2 = payload("c-2", "Graduate Engineer Trainee", "Bengaluru, India", sharedUrl);

        Instant now = Instant.now();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<JobCollectionResult> f1 = pool.submit((Callable<JobCollectionResult>) () ->
                    jobCollectionService.processSuccessfulFetch(gh1.getId(), gh1.getCompanySource().getId(), null, List.of(p1), now));
            Future<JobCollectionResult> f2 = pool.submit((Callable<JobCollectionResult>) () ->
                    jobCollectionService.processSuccessfulFetch(gh2.getId(), gh2.getCompanySource().getId(), null, List.of(p2), now));
            f1.get();
            f2.get();
        } finally {
            pool.shutdownNow();
        }

        List<Job> companyJobs = jobRepository.findAll().stream()
                .filter(j -> j.getCompany().getId().equals(company.getId()))
                .toList();
        assertThat(companyJobs).hasSize(1);
    }

    @Test
    void concurrentSameSourceSameExternalIdProducesSingleRecordAndJob() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Company company = createCompany("same-" + suffix, "Same " + suffix);
        JobSource gh = createJobSource(company, AtsPlatform.GREENHOUSE, "gh-same-" + suffix);

        RawJobPayload p = payload("same-ext-1", "SDE I", "Bengaluru, India",
                "https://boards.greenhouse.io/same-" + suffix + "/jobs/1");
        Instant now = Instant.now();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<JobCollectionResult> f1 = pool.submit((Callable<JobCollectionResult>) () ->
                    jobCollectionService.processSuccessfulFetch(gh.getId(), gh.getCompanySource().getId(), null, List.of(p), now));
            Future<JobCollectionResult> f2 = pool.submit((Callable<JobCollectionResult>) () ->
                    jobCollectionService.processSuccessfulFetch(gh.getId(), gh.getCompanySource().getId(), null, List.of(p), now));
            f1.get();
            f2.get();
        } finally {
            pool.shutdownNow();
        }

        assertThat(jobSourceRecordRepository.findByJobSourceIdAndExternalJobId(gh.getId(), "same-ext-1")).isPresent();
        List<Job> companyJobs = jobRepository.findAll().stream()
                .filter(j -> j.getCompany().getId().equals(company.getId()))
                .toList();
        assertThat(companyJobs).hasSize(1);
    }

    @Test
    void midPaginationFailureMarksRunFailedReflectsSourceHealthAndNeverExpiresUnseenJobs() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Company company = createCompany("page-" + suffix, "Page " + suffix);
        JobSource lever = createJobSource(company, AtsPlatform.LEVER, "lev-page-" + suffix);

        Instant initialSeen = Instant.now().minus(5, ChronoUnit.HOURS);
        RawJobPayload existing = payload("lev-unseen-1", "Java Backend Developer", "Bengaluru, India",
                "https://jobs.lever.co/page-" + suffix + "/unseen-1");
        jobCollectionService.processSuccessfulFetch(
                lever.getId(), lever.getCompanySource().getId(), null, List.of(existing), initialSeen);

        Job unseenJobBefore = jobRepository.findById(jobSourceRecordRepository
                .findByJobSourceIdAndExternalJobId(lever.getId(), "lev-unseen-1")
                .orElseThrow().getJob().getId()).orElseThrow();

        // Page 1 returns 100 postings; page 2 fails with HTTP 429
        StringBuilder page1 = new StringBuilder("[");
        for (int i = 0; i < 100; i++) {
            if (i > 0) page1.append(',');
            page1.append("""
                    {
                      "id": "lev-p-%d",
                      "text": "Software Engineer %d",
                      "hostedUrl": "https://jobs.lever.co/page-%s/p-%d"
                    }
                    """.formatted(i, i, suffix, i));
        }
        page1.append("]");

        when(providerHttpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, page1.toString(), 20L))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(429, "rate limited", 15L));

        JobCollectionRun run = orchestrator.collectSourceSync(lever.getId(), CollectionRunTrigger.MANUAL);
        assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.FAILED);
        assertThat(run.getErrorCategory()).isEqualTo(CollectionErrorCategories.RATE_LIMITED);

        JobSource updatedSource = jobSourceRepository.findById(lever.getId()).orElseThrow();
        assertThat(updatedSource.getConsecutiveFailureCount()).isEqualTo(1);
        assertThat(updatedSource.getLastHttpStatus()).isEqualTo(429);

        Job unseenJobAfter = jobRepository.findById(unseenJobBefore.getId()).orElseThrow();
        assertThat(unseenJobAfter.getStatus()).isEqualTo(JobStatus.ACTIVE);
        assertThat(unseenJobAfter.getLastSeenAt()).isEqualTo(unseenJobBefore.getLastSeenAt());
    }

    @Test
    void completeValidEmptyResponseMarksSourceRecordsInactiveWithoutExpiringJobs() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Company company = createCompany("empty-" + suffix, "Empty " + suffix);
        JobSource gh = createJobSource(company, AtsPlatform.GREENHOUSE, "gh-empty-" + suffix);

        Instant initialSeen = Instant.now().minus(2, ChronoUnit.HOURS);
        RawJobPayload p1 = payload("empty-1", "SDE II", "Pune, India",
                "https://boards.greenhouse.io/empty-" + suffix + "/jobs/1");
        jobCollectionService.processSuccessfulFetch(
                gh.getId(), gh.getCompanySource().getId(), null, List.of(p1), initialSeen);

        when(providerHttpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, "{\"jobs\":[]}", 10L));

        JobCollectionRun run = orchestrator.collectSourceSync(gh.getId(), CollectionRunTrigger.MANUAL);
        assertThat(run.getStatus()).isEqualTo(CollectionRunStatus.COMPLETED);
        assertThat(run.getRecordsMarkedInactive()).isEqualTo(1);

        JobSourceRecord rec = jobSourceRecordRepository
                .findByJobSourceIdAndExternalJobId(gh.getId(), "empty-1").orElseThrow();
        assertThat(rec.isActiveAtSource()).isFalse();

        Job job = jobRepository.findById(rec.getJob().getId()).orElseThrow();
        assertThat(job.getStatus()).isEqualTo(JobStatus.ACTIVE);
    }

    private Company createCompany(String slug, String name) {
        Company c = new Company();
        c.setSlug(slug);
        c.setName(name);
        c.setNormalizedName(name.toLowerCase());
        c.setOfficialWebsite("https://" + slug + ".example.com");
        c.setNormalizedDomain(slug + ".example.com");
        c.setIndustry(com.placementpilot.backend.company.entity.CompanyIndustry.values()[0]);
        c.setHeadquartersLocation("Bengaluru, India");
        c.setCountryCode("IN");
        c.setCompanySizeCategory(CompanySizeCategory.STARTUP);
        c.setVerificationStatus(CompanyVerificationStatus.VERIFIED);
        return companyRepository.save(c);
    }

    private JobSource createJobSource(Company company, AtsPlatform platform, String code) {
        CompanySource cs = new CompanySource();
        cs.setCompany(company);
        cs.setJobSourceType(JobSourceType.ATS_API);
        cs.setAtsPlatform(platform);
        cs.setSourceUrl("https://example.com/" + code);
        cs.setAtsTenantIdentifier("tenant-" + code.replaceAll("[^A-Za-z0-9_-]", ""));
        cs = companySourceRepository.save(cs);

        JobSource js = new JobSource();
        js.setSourceCode(code);
        js.setSourceName("Source " + code);
        js.setSourceCategory(JobSourceCategory.ATS_PLATFORM);
        js.setAtsPlatform(platform);
        js.setSourceType(JobSourceType.ATS_API);
        js.setCompanySource(cs);
        js.setActive(true);
        return jobSourceRepository.save(js);
    }

    private static RawJobPayload payload(String extId, String title, String location, String url) {
        return new RawJobPayload(
                extId,
                title,
                "<p>Role description for " + title + "</p>",
                null,
                List.of(location),
                "ONSITE",
                "FULL_TIME",
                "Engineering",
                null,
                url,
                url + "/apply",
                Instant.now().minus(1, ChronoUnit.DAYS),
                "{\"id\":\"" + extId + "\"}"
        );
    }
}
