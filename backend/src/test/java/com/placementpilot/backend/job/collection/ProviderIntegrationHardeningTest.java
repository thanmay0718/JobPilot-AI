package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.job.collection.ingestion.CompanyResolutionService;
import com.placementpilot.backend.job.collection.ingestion.CompanyResolutionService.ResolutionStatus;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import com.placementpilot.backend.job.collection.scheduler.JobCollectionProperties;
import com.placementpilot.backend.job.entity.CollectionRunTrigger;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSourceRecordRepository;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ProviderIntegrationHardeningTest {

    @Autowired
    private JobCollectionOrchestrator orchestrator;
    @Autowired
    private JobCollectionService collectionService;
    @Autowired
    private JobCollectionProperties properties;
    @Autowired
    private CompanyResolutionService companyResolutionService;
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

    @AfterEach
    void tearDown() {
        properties.getProviders().clear();
    }

    @Test
    void disabledProviderBlocksManualAndScheduledCollection() {
        Company company = createCompany("dis", CompanyVerificationStatus.VERIFIED);
        CompanySource cs = createCompanySource(company, AtsPlatform.GREENHOUSE, "dis-board");
        JobSource js = createJobSource(cs, AtsPlatform.GREENHOUSE, JobSourceCategory.ATS_PLATFORM);

        JobCollectionProperties.ProviderSettings settings = new JobCollectionProperties.ProviderSettings();
        settings.setEnabled(false);
        properties.getProviders().put("GREENHOUSE", settings);

        assertThatThrownBy(() -> orchestrator.collectSourceSync(js.getId(), CollectionRunTrigger.MANUAL))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("disabled via configuration");

        List<com.placementpilot.backend.job.entity.JobCollectionRun> scheduled = orchestrator.runScheduledCycle(Instant.now());
        assertThat(scheduled).noneMatch(r -> r.getJobSource().getId().equals(js.getId()));
    }

    @Test
    void sourceAuthorityEnforcedRegardlessOfDiscoveryOrder() {
        Instant now = Instant.now();

        // Order A: Official career portal FIRST, aggregator SECOND.
        Company cA = createCompany("orderA", CompanyVerificationStatus.VERIFIED);
        JobSource portalA = createJobSource(createCompanySource(cA, AtsPlatform.GREENHOUSE, "a-portal"),
                AtsPlatform.GREENHOUSE, JobSourceCategory.COMPANY_CAREER_PAGE);
        JobSource aggA = createJobSource(createCompanySource(cA, AtsPlatform.LEVER, "a-agg"),
                AtsPlatform.LEVER, JobSourceCategory.AGGREGATOR);

        collectionService.processSuccessfulFetch(portalA.getId(), portalA.getCompanySource().getId(), null,
                List.of(raw("p-1", "Java Backend Developer",
                        "Official detailed description from company portal.",
                        "Hyderabad, India", "https://careers.ordera.example/jobs/1")), now);
        collectionService.processSuccessfulFetch(aggA.getId(), aggA.getCompanySource().getId(), null,
                List.of(raw("a-1", "Java Backend Developer",
                        "Short scraped aggregator snippet.",
                        "Hyderabad, India", "https://agg.example/redirect/ordera-1?utm_source=agg")), now.plusSeconds(60));

        List<Job> jobsA = jobRepository.findAll().stream()
                .filter(j -> j.getCompany().getId().equals(cA.getId())).toList();
        assertThat(jobsA).hasSize(1);
        assertThat(jobsA.get(0).getCanonicalUrl()).isEqualTo("https://careers.ordera.example/jobs/1");
        assertThat(jobsA.get(0).getDescription()).contains("Official detailed description");
        assertThat(jobSourceRecordRepository.findByJobId(jobsA.get(0).getId())).hasSize(2);

        // Order B: Aggregator FIRST, official career portal SECOND.
        Company cB = createCompany("orderB", CompanyVerificationStatus.VERIFIED);
        JobSource aggB = createJobSource(createCompanySource(cB, AtsPlatform.LEVER, "b-agg"),
                AtsPlatform.LEVER, JobSourceCategory.AGGREGATOR);
        JobSource portalB = createJobSource(createCompanySource(cB, AtsPlatform.GREENHOUSE, "b-portal"),
                AtsPlatform.GREENHOUSE, JobSourceCategory.COMPANY_CAREER_PAGE);

        collectionService.processSuccessfulFetch(aggB.getId(), aggB.getCompanySource().getId(), null,
                List.of(raw("a-2", "Java Backend Developer",
                        "Short scraped aggregator snippet.",
                        "Bengaluru, India", "https://agg.example/redirect/orderb-2")), now);
        collectionService.processSuccessfulFetch(portalB.getId(), portalB.getCompanySource().getId(), null,
                List.of(raw("p-2", "Java Backend Developer",
                        "Official detailed description from company portal.",
                        "Bengaluru, India", "https://careers.orderb.example/jobs/2")), now.plusSeconds(60));

        List<Job> jobsB = jobRepository.findAll().stream()
                .filter(j -> j.getCompany().getId().equals(cB.getId())).toList();
        assertThat(jobsB).hasSize(1);
        assertThat(jobsB.get(0).getCanonicalUrl()).isEqualTo("https://careers.orderb.example/jobs/2");
        assertThat(jobsB.get(0).getDescription()).contains("Official detailed description");
        assertThat(jobSourceRecordRepository.findByJobId(jobsB.get(0).getId())).hasSize(2);
    }

    @Test
    void threeProvidersMergeIntoOneJobAndDifferentLocationCreatesSeparateFlaggedJob() {
        Instant now = Instant.now();
        Company company = createCompany("tri", CompanyVerificationStatus.VERIFIED);
        JobSource portal = createJobSource(createCompanySource(company, AtsPlatform.GREENHOUSE, "tri-p"),
                AtsPlatform.GREENHOUSE, JobSourceCategory.COMPANY_CAREER_PAGE);
        JobSource ats = createJobSource(createCompanySource(company, AtsPlatform.ASHBY, "tri-a"),
                AtsPlatform.ASHBY, JobSourceCategory.ATS_PLATFORM);
        JobSource agg = createJobSource(createCompanySource(company, AtsPlatform.LEVER, "tri-g"),
                AtsPlatform.LEVER, JobSourceCategory.AGGREGATOR);

        collectionService.processSuccessfulFetch(portal.getId(), portal.getCompanySource().getId(), null,
                List.of(raw("p-1", "Java Backend Engineer", "Official role desc", "Hyderabad, India",
                        "https://careers.tri.example/jobs/1")), now);
        collectionService.processSuccessfulFetch(ats.getId(), ats.getCompanySource().getId(), null,
                List.of(raw("a-1", "Java Backend Engineer", "ATS role desc", "Hyderabad, India",
                        "https://jobs.ashbyhq.com/tri/1")), now.plusSeconds(10));
        collectionService.processSuccessfulFetch(agg.getId(), agg.getCompanySource().getId(), null,
                List.of(raw("g-1", "Java Backend Engineer", "Agg desc", "Hyderabad, India",
                        "https://agg.example/tri/1?utm_source=feed")), now.plusSeconds(20));

        // Same title & company but DIFFERENT location (Chennai vs Hyderabad) -> MUST NOT merge silently.
        collectionService.processSuccessfulFetch(ats.getId(), ats.getCompanySource().getId(), null,
                List.of(raw("a-2", "Java Backend Engineer", "Chennai role desc", "Chennai, India",
                        "https://jobs.ashbyhq.com/tri/2")), now.plusSeconds(30));

        List<Job> jobs = jobRepository.findAll().stream()
                .filter(j -> j.getCompany().getId().equals(company.getId())).toList();
        assertThat(jobs).hasSize(2);

        Job hydJob = jobs.stream().filter(j -> j.getCanonicalUrl().contains("careers.tri.example")).findFirst().orElseThrow();
        List<JobSourceRecord> hydObs = jobSourceRecordRepository.findByJobId(hydJob.getId());
        assertThat(hydObs).hasSize(3);

        // Reposting an expired job reopens it with repostCount == 1.
        hydJob.markExpired(now.plusSeconds(40));
        jobRepository.saveAndFlush(hydJob);
        collectionService.processSuccessfulFetch(portal.getId(), portal.getCompanySource().getId(), null,
                List.of(raw("p-1", "Java Backend Engineer", "Official role desc", "Hyderabad, India",
                        "https://careers.tri.example/jobs/1")), now.plusSeconds(50));
        Job reopened = jobRepository.findById(hydJob.getId()).orElseThrow();
        assertThat(reopened.getStatus()).isEqualTo(JobStatus.ACTIVE);
        assertThat(reopened.getRepostCount()).isEqualTo(1);
    }

    @Test
    void companyResolutionHandlesVerifiedUnknownAndAmbiguousCompaniesSafely() {
        Company v1 = createCompany("res-v1", CompanyVerificationStatus.VERIFIED);
        Company pending = createCompany("res-pend", CompanyVerificationStatus.PENDING_VERIFICATION);

        assertThat(companyResolutionService.resolve(null, v1.getNormalizedDomain()).isResolved()).isTrue();
        assertThat(companyResolutionService.resolve(v1.getName(), null).company().getId()).isEqualTo(v1.getId());
        assertThat(companyResolutionService.resolve(pending.getName(), pending.getNormalizedDomain()).status())
                .isEqualTo(ResolutionStatus.UNKNOWN_COMPANY);
        assertThat(companyResolutionService.resolve("Nonexistent Corp XYZ", "nonexistent-xyz.example").status())
                .isEqualTo(ResolutionStatus.UNKNOWN_COMPANY);
    }

    private RawJobPayload raw(String extId, String title, String desc, String loc, String url) {
        return new RawJobPayload(extId, title, null, desc, List.of(loc),
                "HYBRID", "FULL_TIME", "Engineering", "Backend", url, url, Instant.now(), "{\"id\":\"" + extId + "\"}");
    }

    private Company createCompany(String prefix, CompanyVerificationStatus status) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug(prefix + "-" + s);
        c.setName(prefix + " Co " + s);
        c.setNormalizedName((prefix + " co " + s).toLowerCase());
        c.setOfficialWebsite("https://" + prefix + "-" + s + ".example.com");
        c.setNormalizedDomain((prefix + "-" + s + ".example.com").toLowerCase());
        c.setCareersUrl("https://" + prefix + "-" + s + ".example.com/careers");
        c.setHeadquartersLocation("Hyderabad, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setVerificationStatus(status);
        c.setActive(true);
        return companyRepository.saveAndFlush(c);
    }

    private CompanySource createCompanySource(Company c, AtsPlatform platform, String tenant) {
        CompanySource cs = new CompanySource();
        cs.setCompany(c);
        cs.setAtsPlatform(platform);
        cs.setAtsTenantIdentifier(tenant);
        cs.setSourceUrl("https://boards.example.com/" + tenant);
        cs.setActive(true);
        return companySourceRepository.saveAndFlush(cs);
    }

    private JobSource createJobSource(CompanySource cs, AtsPlatform platform, JobSourceCategory category) {
        String s = UUID.randomUUID().toString().substring(0, 6);
        JobSource js = new JobSource();
        js.setCompanySource(cs);
        js.setSourceCode(platform.name() + "_" + s);
        js.setSourceName("Source " + s);
        js.setSourceCategory(category);
        js.setAtsPlatform(platform);
        js.setBaseUrl("https://boards.example.com/" + s);
        js.setActive(true);
        js.setRateLimitPerMinute(60);
        return jobSourceRepository.saveAndFlush(js);
    }
}
