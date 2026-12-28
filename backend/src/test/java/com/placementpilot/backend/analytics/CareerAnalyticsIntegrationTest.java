package com.placementpilot.backend.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.application.entity.ApplicationEvent;
import com.placementpilot.backend.application.entity.ApplicationActorType;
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
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.WorkMode;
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
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeCollection;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.repository.ResumeCollectionRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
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
class CareerAnalyticsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private ApplicationEventRepository eventRepository;
    @Autowired private ApplicationInterviewRoundRepository roundRepository;
    @Autowired private ResumeRepository resumeRepository;
    @Autowired private ResumeCollectionRepository resumeCollectionRepository;
    @Autowired private MatchingAlgorithmVersionRepository algoRepo;
    @Autowired private JobMatchRepository matchRepo;
    @Autowired private MatchExplanationRepository explanationRepo;
    @Autowired private NotificationPreferenceRepository prefRepo;

    @Test
    void emptyDatasetReturnsSafeZeroesWithoutErrors() throws Exception {
        User u = createUser("empty_an");
        CustomUserDetails p = new CustomUserDetails(u, List.of("ROLE_USER"));

        mockMvc.perform(get("/api/v1/analytics/overview").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmittedInPeriod").value(0))
                .andExpect(jsonPath("$.totalSubmittedAllTime").value(0))
                .andExpect(jsonPath("$.offerAcceptanceRate").value(0));

        mockMvc.perform(get("/api/v1/analytics/applications").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmittedInPeriod").value(0));

        mockMvc.perform(get("/api/v1/analytics/interviews").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRounds").value(0));

        mockMvc.perform(get("/api/v1/analytics/skills").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analyzedJobsCount").value(0));
    }

    @Test
    void deterministic100ApplicationFixtureComputesExactRatesAndNoStageInference() throws Exception {
        User u = createUser("fixture100");
        User other = createUser("fixture_other");
        CustomUserDetails p = new CustomUserDetails(u, List.of("ROLE_USER"));
        CustomUserDetails otherP = new CustomUserDetails(other, List.of("ROLE_USER"));

        Company company = createCompany("FixtureCorp");
        Instant now = Instant.now().minus(1, ChronoUnit.DAYS);

        // 100 submitted applications:
        // 0..29  => explicitly SHORTLISTED (30)
        // 10..29 => explicitly INTERVIEW (20)
        // 20..29 => OFFER (10): 4 OFFER_ACCEPTED, 2 OFFER_DECLINED, 4 undecided OFFER
        // Notice 0..9 stay shortlisted; we also ensure no inferred shortlist on direct offer.
        for (int i = 0; i < 100; i++) {
            Job job = createJob(company, "Engineer " + i);
            ApplicationStatus finalStatus = ApplicationStatus.SUBMITTED;
            if (i < 10) finalStatus = ApplicationStatus.SHORTLISTED;
            else if (i < 20) finalStatus = ApplicationStatus.INTERVIEW;
            else if (i < 24) finalStatus = ApplicationStatus.OFFER_ACCEPTED;
            else if (i < 26) finalStatus = ApplicationStatus.OFFER_DECLINED;
            else if (i < 30) finalStatus = ApplicationStatus.OFFER;

            Application app = createApplication(u, job, finalStatus, now.minus(i % 10, ChronoUnit.DAYS),
                    i == 0 ? BigDecimal.ZERO : (i < 50 ? BigDecimal.valueOf(80) : null),
                    i < 4 ? "Backend v1" : null);

            recordEvent(app, null, ApplicationStatus.SUBMITTED, now.minus(10, ChronoUnit.DAYS));
            if (i < 30) {
                recordEvent(app, ApplicationStatus.SUBMITTED, ApplicationStatus.SHORTLISTED, now.minus(8, ChronoUnit.DAYS));
            }
            if (i >= 10 && i < 30) {
                recordEvent(app, ApplicationStatus.SHORTLISTED, ApplicationStatus.INTERVIEW, now.minus(5, ChronoUnit.DAYS));
            }
            if (i >= 20 && i < 30) {
                recordEvent(app, ApplicationStatus.INTERVIEW, ApplicationStatus.OFFER, now.minus(3, ChronoUnit.DAYS));
            }
            if (i >= 20 && i < 24) {
                recordEvent(app, ApplicationStatus.OFFER, ApplicationStatus.OFFER_ACCEPTED, now.minus(1, ChronoUnit.DAYS));
            }
            if (i >= 24 && i < 26) {
                recordEvent(app, ApplicationStatus.OFFER, ApplicationStatus.OFFER_DECLINED, now.minus(1, ChronoUnit.DAYS));
            }
        }

        // Cross-user isolation: other user sees zero
        mockMvc.perform(get("/api/v1/analytics/overview").param("range", "all_time").with(user(otherP)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmittedAllTime").value(0));

        // Verify exact ADR-026 rates
        mockMvc.perform(get("/api/v1/analytics/overview").param("range", "all_time").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmittedAllTime").value(100))
                .andExpect(jsonPath("$.offersAccepted").value(4))
                .andExpect(jsonPath("$.offersDeclined").value(2))
                .andExpect(jsonPath("$.undecidedOffers").value(4))
                .andExpect(jsonPath("$.offerAcceptanceRate").value(66.67))
                .andExpect(jsonPath("$.milestones[1].count").value(30)) // SHORTLISTED
                .andExpect(jsonPath("$.milestones[1].rate").value(30.0))
                .andExpect(jsonPath("$.milestones[3].count").value(20)) // INTERVIEW
                .andExpect(jsonPath("$.milestones[3].rate").value(20.0))
                .andExpect(jsonPath("$.milestones[4].count").value(10)) // OFFER
                .andExpect(jsonPath("$.milestones[4].rate").value(10.0));

        // Average match score preserves valid 0.00% and excludes NULL:
        // (0 + 49 * 80) / 50 = 78.40
        mockMvc.perform(get("/api/v1/analytics/overview").param("range", "all_time").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis[6].currentValue").value(78.4))
                .andExpect(jsonPath("$.kpis[6].denominator").value(50));

        // Resume performance preserves deleted snapshot names and groups unattributed as "Not recorded"
        mockMvc.perform(get("/api/v1/analytics/resumes").param("range", "all_time").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unattributedApplications").value(96))
                .andExpect(jsonPath("$.versions[?(@.displayName=='Backend v1')].deleted").value(true))
                .andExpect(jsonPath("$.versions[?(@.displayName=='Backend v1')].lowSampleWarning").value(true))
                .andExpect(jsonPath("$.versions[?(@.displayName=='Not recorded')].unattributed").value(true));
    }

    @Test
    void directOfferDoesNotInflateShortlistOrInterviewRatesAndValidatesBadFilters() throws Exception {
        User u = createUser("direct_offer");
        CustomUserDetails p = new CustomUserDetails(u, List.of("ROLE_USER"));
        Company c = createCompany("DirectOfferCo");
        Job j = createJob(c, "Staff Engineer");
        Instant now = Instant.now().minus(1, ChronoUnit.DAYS);

        Application app = createApplication(u, j, ApplicationStatus.OFFER, now, BigDecimal.valueOf(92), null);
        recordEvent(app, null, ApplicationStatus.SUBMITTED, now);
        recordEvent(app, ApplicationStatus.SUBMITTED, ApplicationStatus.OFFER, now.plusSeconds(60));

        mockMvc.perform(get("/api/v1/analytics/overview").param("range", "all_time").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.milestones[1].count").value(0)) // SHORTLISTED not inferred
                .andExpect(jsonPath("$.milestones[3].count").value(0)) // INTERVIEW not inferred
                .andExpect(jsonPath("$.milestones[4].count").value(1)); // OFFER explicit

        // Invalid range & reversed custom range rejected with 400
        mockMvc.perform(get("/api/v1/analytics/overview").param("range", "bogus").with(user(p)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/analytics/overview")
                        .param("range", "custom")
                        .param("from", "2026-12-10")
                        .param("to", "2026-12-01")
                        .with(user(p)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void interviewRoundsDistinguishedFromApplicationsAndSkillAliasesPreventJavaCollision() throws Exception {
        User u = createUser("skill_int");
        CustomUserDetails p = new CustomUserDetails(u, List.of("ROLE_USER"));
        NotificationPreference pref = new NotificationPreference();
        pref.setUser(u);
        pref.setTimezone("America/New_York");
        prefRepo.save(pref);

        Company c = createCompany("TechCorp");
        Job j1 = createJob(c, "Java Backend");
        Job j2 = createJob(c, "Full Stack");
        Instant now = Instant.now().minus(2, ChronoUnit.DAYS);

        Application app = createApplication(u, j1, ApplicationStatus.INTERVIEW, now, BigDecimal.valueOf(85), null);
        // 2 rounds on 1 application
        createRound(app, 1, InterviewRoundType.CODING_ASSESSMENT, InterviewRoundStatus.COMPLETED, now);
        createRound(app, 2, InterviewRoundType.TECHNICAL_INTERVIEW, InterviewRoundStatus.SCHEDULED, now.plus(3, ChronoUnit.DAYS));

        mockMvc.perform(get("/api/v1/analytics/interviews").param("range", "30d").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filters.timezone").value("America/New_York"))
                .andExpect(jsonPath("$.totalRounds").value(2))
                .andExpect(jsonPath("$.completedRounds").value(1))
                .andExpect(jsonPath("$.upcomingInterviews").value(1))
                .andExpect(jsonPath("$.assessmentsCompleted").value(1));

        // Skill aliases: Java vs JavaScript strictly separate, deduplicated inside same job
        MatchingAlgorithmVersion algo = algoRepo.findByVersionCode("v1.0.0-deterministic").orElseGet(() -> {
            MatchingAlgorithmVersion v = new MatchingAlgorithmVersion();
            v.setVersionCode("v1.0.0-deterministic");
            v.setDescription("test");
            v.setActive(true);
            return algoRepo.saveAndFlush(v);
        });
        saveMatchWithSkills(u, j1, algo, List.of("java", "Core Java"), List.of("javascript", "js"), List.of(), List.of("docker"));
        saveMatchWithSkills(u, j2, algo, List.of("Java"), List.of("Docker"), List.of(), List.of());

        mockMvc.perform(get("/api/v1/analytics/skills").param("range", "all_time").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analyzedJobsCount").value(2))
                .andExpect(jsonPath("$.mostRequestedSkills[?(@.skillName=='Java')].requiredByJobs").value(2))
                .andExpect(jsonPath("$.mostRequestedSkills[?(@.skillName=='JavaScript')].requiredByJobs").value(1))
                .andExpect(jsonPath("$.missingRequiredSkills", hasSize(2)));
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
        c.setSlug("an-" + s);
        c.setName(name);
        c.setNormalizedName(name.toLowerCase() + "_" + s);
        c.setOfficialWebsite("https://an-" + s + ".example.com");
        c.setNormalizedDomain("an-" + s + ".example.com");
        c.setCareersUrl("https://an-" + s + ".example.com/careers");
        c.setHeadquartersLocation("Bengaluru, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        return companyRepository.saveAndFlush(c);
    }

    private Job createJob(Company company, String title) {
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
        j.setWorkMode(WorkMode.HYBRID);
        j.setStatus(JobStatus.ACTIVE);
        j.setFirstSeenAt(Instant.now());
        j.setLastSeenAt(Instant.now());
        j.setRepostCount(0);
        return jobRepository.saveAndFlush(j);
    }

    private Application createApplication(
            User u, Job job, ApplicationStatus status, Instant appliedAt, BigDecimal score, String snapshotResumeName
    ) {
        Application a = new Application();
        a.setUser(u);
        a.setJob(job);
        a.setApplicationUrl(job.getCanonicalUrl());
        a.setStatus(status);
        a.setAppliedAt(appliedAt);
        a.setSnapshotJobTitle(job.getTitle());
        a.setSnapshotCompanyName(job.getCompany().getName());
        a.setSnapshotMatchScore(score);
        a.setSnapshotResumeName(snapshotResumeName);
        return applicationRepository.saveAndFlush(a);
    }

    private void recordEvent(Application app, ApplicationStatus from, ApplicationStatus to, Instant at) {
        ApplicationEvent ev = new ApplicationEvent();
        ev.setApplication(app);
        ev.setFromStatus(from);
        ev.setToStatus(to);
        ev.setActorType(ApplicationActorType.USER);
        ev.setOccurredAt(at);
        eventRepository.save(ev);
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
        r.setTimezone("America/New_York");
        roundRepository.save(r);
    }

    private void saveMatchWithSkills(
            User u, Job j, MatchingAlgorithmVersion algo,
            List<String> matchedReq, List<String> missingReq,
            List<String> matchedPref, List<String> missingPref
    ) throws Exception {
        JobMatch m = new JobMatch();
        m.setUser(u);
        m.setJob(j);
        m.setAlgorithmVersion(algo);
        m.setMatchScore(BigDecimal.valueOf(70));
        m.setSkillMatchScore(BigDecimal.valueOf(70));
        m.setRoleRelevanceScore(BigDecimal.valueOf(70));
        m.setConfidenceLevel("MEDIUM");
        m.setDataCompletenessScore(BigDecimal.valueOf(80));
        m.setLocationCompatible(true);
        m.setGraduationEligible(true);
        m.setExperienceCompatible(true);
        m.setLatest(true);
        m.setStale(false);
        m.setGeneratedAt(Instant.now());
        m.setQualificationStatus(MatchQualificationStatus.QUALIFIED);
        m = matchRepo.save(m);

        MatchExplanation ex = new MatchExplanation();
        ex.setJobMatch(m);
        ex.setSummary("Summary");
        ex.setDetailsJson(objectMapper.writeValueAsString(new MatchDetailsPayload(
                "MATCH", "MATCH", "MATCH", "UNKNOWN",
                new SkillComparisonDto(matchedReq, missingReq, matchedPref, missingPref),
                List.of(), List.of(), List.of()
        )));
        explanationRepo.save(ex);
    }

    private static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
