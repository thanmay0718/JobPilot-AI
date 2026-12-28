package com.placementpilot.backend.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.application.entity.ApplicationActorType;
import com.placementpilot.backend.application.entity.ApplicationEvent;
import com.placementpilot.backend.application.entity.ApplicationInterviewRound;
import com.placementpilot.backend.application.entity.InterviewMode;
import com.placementpilot.backend.application.entity.InterviewRoundStatus;
import com.placementpilot.backend.application.entity.InterviewRoundType;
import com.placementpilot.backend.application.repository.ApplicationEventRepository;
import com.placementpilot.backend.application.repository.ApplicationInterviewRoundRepository;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchDetailsPayload;
import com.placementpilot.backend.matching.dto.MatchDtos.SkillComparisonDto;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.entity.MatchingAlgorithmVersion;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import com.placementpilot.backend.matching.repository.MatchingAlgorithmVersionRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.security.CustomUserDetails;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CareerAnalyticsAccuracyAndScaleIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private JobLocationRepository jobLocationRepository;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private ApplicationEventRepository eventRepository;
    @Autowired private ApplicationInterviewRoundRepository roundRepository;
    @Autowired private MatchingAlgorithmVersionRepository algoRepo;
    @Autowired private JobMatchRepository matchRepo;
    @Autowired private MatchExplanationRepository explanationRepo;

    @Test
    void skillIntelligenceExcludesStaleAndInactiveJobsAndKeepsBelowThresholdMatchesWithLocationAlias() throws Exception {
        User u = createUser("stale_skill");
        CustomUserDetails p = new CustomUserDetails(u, List.of("ROLE_USER"));
        Company c = createCompany("SkillCorp");
        MatchingAlgorithmVersion algo = getAlgo();

        // 1. Valid ACTIVE job, non-stale, BELOW_THRESHOLD (should BE included) in Bengaluru
        Job activeBelowThreshold = createJob(c, "Java Backend Developer", JobStatus.ACTIVE, WorkMode.HYBRID, "Bengaluru");
        saveMatch(u, activeBelowThreshold, algo, true, false, MatchQualificationStatus.BELOW_THRESHOLD,
                Instant.now().minus(2, ChronoUnit.DAYS), List.of("Java"), List.of("Kubernetes"), List.of(), List.of());

        // 2. ACTIVE job, latest=true, stale=true (MUST be excluded)
        Job staleJob = createJob(c, "Java Backend Developer", JobStatus.ACTIVE, WorkMode.HYBRID, "Bengaluru");
        saveMatch(u, staleJob, algo, true, true, MatchQualificationStatus.QUALIFIED,
                Instant.now().minus(2, ChronoUnit.DAYS), List.of(), List.of("LegacyStaleSkill"), List.of(), List.of());

        // 3. EXPIRED job, latest=true, stale=false (MUST be excluded)
        Job expiredJob = createJob(c, "Java Backend Developer", JobStatus.EXPIRED, WorkMode.HYBRID, "Bengaluru");
        saveMatch(u, expiredJob, algo, true, false, MatchQualificationStatus.QUALIFIED,
                Instant.now().minus(2, ChronoUnit.DAYS), List.of(), List.of("ExpiredJobSkill"), List.of(), List.of());

        // 4. Valid ACTIVE job in Hyderabad (should be filtered OUT when location=Bangalore)
        Job hydJob = createJob(c, "Java Backend Developer", JobStatus.ACTIVE, WorkMode.HYBRID, "Hyderabad");
        saveMatch(u, hydJob, algo, true, false, MatchQualificationStatus.QUALIFIED,
                Instant.now().minus(2, ChronoUnit.DAYS), List.of("Spring Boot"), List.of("Kafka"), List.of(), List.of());

        // 5. Valid ACTIVE job older than 30 days (should be filtered OUT on range=30d)
        Job oldMatchJob = createJob(c, "Java Backend Developer", JobStatus.ACTIVE, WorkMode.HYBRID, "Bengaluru");
        saveMatch(u, oldMatchJob, algo, true, false, MatchQualificationStatus.QUALIFIED,
                Instant.now().minus(60, ChronoUnit.DAYS), List.of(), List.of("OldSkill"), List.of(), List.of());

        // Combined filter: location=Bangalore matches Bengaluru alias, role=Backend, workMode=HYBRID, range=30d
        mockMvc.perform(get("/api/v1/analytics/skills")
                        .param("range", "30d")
                        .param("location", "Bangalore")
                        .param("role", "Backend")
                        .param("workMode", "HYBRID")
                        .with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analyzedJobsCount").value(1))
                .andExpect(jsonPath("$.missingRequiredSkills", hasSize(1)))
                .andExpect(jsonPath("$.missingRequiredSkills[0].skillName").value("Kubernetes"));
    }

    @Test
    void interviewReportingSeparatesHistoricalPeriodFromFutureUpcomingRounds() throws Exception {
        User u = createUser("int_period");
        CustomUserDetails p = new CustomUserDetails(u, List.of("ROLE_USER"));
        Company c = createCompany("PeriodCorp");
        Job j = createJob(c, "SDE", JobStatus.ACTIVE, WorkMode.REMOTE, "Bengaluru");

        Instant pastRoundTime = Instant.now().minus(5, ChronoUnit.DAYS);
        Instant futureRoundTime = Instant.now().plus(4, ChronoUnit.DAYS);
        Application app = createApplication(u, j, ApplicationStatus.INTERVIEW, Instant.now().minus(10, ChronoUnit.DAYS),
                BigDecimal.valueOf(80), "Bengaluru, India");

        createRound(app, 1, InterviewRoundType.CODING_ASSESSMENT, InterviewRoundStatus.COMPLETED, pastRoundTime);
        createRound(app, 2, InterviewRoundType.TECHNICAL_INTERVIEW, InterviewRoundStatus.SCHEDULED, futureRoundTime);

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        // Historical 30-day period ending today MUST count only 1 round inside period, while upcomingInterviews = 1!
        mockMvc.perform(get("/api/v1/analytics/interviews")
                        .param("range", "custom")
                        .param("from", today.minusDays(29).toString())
                        .param("to", today.toString())
                        .with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRounds").value(1))
                .andExpect(jsonPath("$.completedRounds").value(1))
                .andExpect(jsonPath("$.upcomingInterviews").value(1));
    }

    @Test
    void thousandApplicationSyntheticDatasetComputesExactAggregatesAndPaginates() throws Exception {
        User u = createUser("scale1000");
        CustomUserDetails p = new CustomUserDetails(u, List.of("ROLE_USER"));
        Company c1 = createCompany("ScaleAlpha");
        Company c2 = createCompany("ScaleBeta");
        Instant now = Instant.now().minus(1, ChronoUnit.DAYS);

        for (int i = 0; i < 1000; i++) {
            Company c = (i % 2 == 0) ? c1 : c2;
            Job j = createJob(c, "Backend Engineer " + i, JobStatus.ACTIVE, WorkMode.HYBRID, "Bengaluru");
            ApplicationStatus st = (i < 100) ? ApplicationStatus.INTERVIEW : ApplicationStatus.SUBMITTED;
            Application app = createApplication(u, j, st, now.minus(i % 20, ChronoUnit.DAYS),
                    BigDecimal.valueOf(75), "Bengaluru, India");
            recordEvent(app, null, ApplicationStatus.SUBMITTED, now.minus(20, ChronoUnit.DAYS));
            if (i < 100) {
                recordEvent(app, ApplicationStatus.SUBMITTED, ApplicationStatus.INTERVIEW, now.minus(10, ChronoUnit.DAYS));
                // Duplicate event must NOT inflate distinct milestone count
                recordEvent(app, ApplicationStatus.INTERVIEW, ApplicationStatus.INTERVIEW, now.minus(9, ChronoUnit.DAYS));
            }
        }

        long t0 = System.nanoTime();
        mockMvc.perform(get("/api/v1/analytics/overview").param("range", "all_time").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmittedAllTime").value(1000))
                .andExpect(jsonPath("$.milestones[3].count").value(100))
                .andExpect(jsonPath("$.milestones[3].rate").value(10.0));
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        System.out.println("[PERF H2] 1000-app overview executed in " + elapsedMs + " ms");

        mockMvc.perform(get("/api/v1/analytics/companies").param("range", "all_time").param("page", "0").param("size", "10").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCompanies").value(2))
                .andExpect(jsonPath("$.companies[0].submittedCount").value(500));
    }

    private MatchingAlgorithmVersion getAlgo() {
        return algoRepo.findByVersionCode("v1.0.0-deterministic").orElseGet(() -> {
            MatchingAlgorithmVersion v = new MatchingAlgorithmVersion();
            v.setVersionCode("v1.0.0-deterministic");
            v.setDescription("test");
            v.setActive(true);
            return algoRepo.saveAndFlush(v);
        });
    }

    private User createUser(String prefix) {
        User u = new User();
        u.setEmail(prefix + "_" + UUID.randomUUID() + "@jobpilot.test");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        u.setEmailVerifiedAt(Instant.now());
        return userRepository.saveAndFlush(u);
    }

    private Company createCompany(String name) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug("acc-" + s);
        c.setName(name);
        c.setNormalizedName(name.toLowerCase() + "_" + s);
        c.setOfficialWebsite("https://acc-" + s + ".example.com");
        c.setNormalizedDomain("acc-" + s + ".example.com");
        c.setCareersUrl("https://acc-" + s + ".example.com/careers");
        c.setHeadquartersLocation("Bengaluru, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        return companyRepository.saveAndFlush(c);
    }

    private Job createJob(Company company, String title, JobStatus status, WorkMode wm, String city) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Job j = new Job();
        j.setCompany(company);
        j.setTitle(title);
        j.setNormalizedTitle(title.toLowerCase());
        j.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        j.setDescription("Desc");
        j.setCanonicalUrl("https://example.com/jobs/" + s);
        j.setCanonicalUrlHash(sha256(j.getCanonicalUrl()));
        j.setDedupFingerprint(sha256(title + s));
        j.setEmploymentType(JobEmploymentType.FULL_TIME);
        j.setWorkMode(wm);
        j.setStatus(status);
        j.setFirstSeenAt(Instant.now());
        j.setLastSeenAt(Instant.now());
        j.setRepostCount(0);
        j = jobRepository.saveAndFlush(j);

        JobLocation loc = new JobLocation();
        loc.setJob(j);
        loc.setCity(city);
        loc.setCountryCode("IN");
        loc.setRemote(wm == WorkMode.REMOTE);
        loc.setRawLocationText(city + ", India");
        jobLocationRepository.saveAndFlush(loc);
        return j;
    }

    private Application createApplication(User u, Job job, ApplicationStatus status, Instant appliedAt, BigDecimal score, String loc) {
        Application a = new Application();
        a.setUser(u);
        a.setJob(job);
        a.setApplicationUrl(job.getCanonicalUrl());
        a.setStatus(status);
        a.setAppliedAt(appliedAt);
        a.setSnapshotJobTitle(job.getTitle());
        a.setSnapshotCompanyName(job.getCompany().getName());
        a.setSnapshotLocation(loc);
        a.setSnapshotMatchScore(score);
        return applicationRepository.saveAndFlush(a);
    }

    private void recordEvent(Application app, ApplicationStatus from, ApplicationStatus to, Instant at) {
        ApplicationEvent ev = new ApplicationEvent();
        ev.setApplication(app);
        ev.setFromStatus(from);
        ev.setToStatus(to);
        ev.setActorType(ApplicationActorType.USER);
        ev.setOccurredAt(at);
        eventRepository.saveAndFlush(ev);
    }

    private void createRound(Application app, int num, InterviewRoundType type, InterviewRoundStatus status, Instant at) {
        ApplicationInterviewRound r = new ApplicationInterviewRound();
        r.setApplication(app);
        r.setRoundNumber(num);
        r.setRoundType(type);
        r.setTitle("Round " + num);
        r.setStatus(status);
        r.setMode(InterviewMode.ONLINE);
        r.setScheduledAt(at);
        r.setTimezone("Asia/Kolkata");
        roundRepository.saveAndFlush(r);
    }

    private void saveMatch(
            User u, Job j, MatchingAlgorithmVersion algo, boolean latest, boolean stale,
            MatchQualificationStatus qual, Instant generatedAt,
            List<String> matchedReq, List<String> missingReq, List<String> matchedPref, List<String> missingPref
    ) throws Exception {
        JobMatch m = new JobMatch();
        m.setUser(u);
        m.setJob(j);
        m.setAlgorithmVersion(algo);
        m.setMatchScore(BigDecimal.valueOf(60));
        m.setSkillMatchScore(BigDecimal.valueOf(60));
        m.setRoleRelevanceScore(BigDecimal.valueOf(60));
        m.setConfidenceLevel("MEDIUM");
        m.setDataCompletenessScore(BigDecimal.valueOf(80));
        m.setLocationCompatible(true);
        m.setGraduationEligible(true);
        m.setExperienceCompatible(true);
        m.setLatest(latest);
        m.setStale(stale);
        m.setGeneratedAt(generatedAt);
        m.setQualificationStatus(qual);
        m = matchRepo.saveAndFlush(m);

        MatchExplanation ex = new MatchExplanation();
        ex.setJobMatch(m);
        ex.setSummary("Summary");
        ex.setDetailsJson(objectMapper.writeValueAsString(new MatchDetailsPayload(
                "MATCH", "MATCH", "MATCH", "UNKNOWN",
                new SkillComparisonDto(matchedReq, missingReq, matchedPref, missingPref),
                List.of(), List.of(), List.of()
        )));
        explanationRepo.saveAndFlush(ex);
    }

    private static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
