package com.placementpilot.backend.automation;

import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.job.collection.JobCollectionResult;
import com.placementpilot.backend.job.collection.JobCollectionService;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import com.placementpilot.backend.matching.client.AiMatchingClient;
import com.placementpilot.backend.matching.client.AiMatchingClient.AiMatchResult;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScorePayload;
import com.placementpilot.backend.matching.dto.MatchDtos.FactorResultDto;
import com.placementpilot.backend.matching.dto.MatchDtos.SkillComparisonDto;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.service.AutoMatchingService;
import com.placementpilot.backend.notification.config.NotificationOrchestrationProperties;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceRequest;
import com.placementpilot.backend.notification.email.EmailDeliveryWorkerService;
import com.placementpilot.backend.notification.email.GmailApiClient;
import com.placementpilot.backend.notification.email.GmailApiClient.GmailSendResult;
import com.placementpilot.backend.notification.email.GmailApiClient.SendOutcome;
import com.placementpilot.backend.notification.email.GmailDigestDeliveryService;
import com.placementpilot.backend.notification.email.GmailProperties;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.NotificationOrchestrationService;
import com.placementpilot.backend.notification.service.NotificationPreferenceService;
import com.placementpilot.backend.profile.entity.ExperienceLevel;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeCollection;
import com.placementpilot.backend.profile.entity.ResumeParseResult;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.ResumeCollectionRepository;
import com.placementpilot.backend.profile.repository.ResumeParseResultRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.skill.entity.JobPreference;
import com.placementpilot.backend.skill.entity.PreferredLocation;
import com.placementpilot.backend.skill.entity.PreferredRole;
import com.placementpilot.backend.skill.entity.RemotePreference;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.skill.repository.PreferredLocationRepository;
import com.placementpilot.backend.skill.repository.PreferredRoleRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * Task 1.17.11.6 genuine full production workflow verification:
 * Raw Job Ingestion -> Normalization -> Matching -> Qualified Recommendation
 * -> Saved Candidate Schedule (real nextExecutionAt, ZERO overrides)
 * -> Notification Orchestration (automatic delivery_route selection, ZERO manual inserts)
 * -> Scheduler Execution (early=0, due=1, duplicate=0)
 * -> Instant Worker Execution (dispatches INSTANT only, never DIGEST)
 * -> Mock Gmail Acceptance -> Persistent Delivery Confirmation -> Duplicate Prevention.
 */
@SpringBootTest
@ActiveProfiles("test")
class FullProductionPipelineScheduleIntegrationTest {

    @Autowired private JobCollectionService collectionService;
    @Autowired private AutoMatchingService autoMatchingService;
    @Autowired private NotificationPreferenceService preferenceService;
    @Autowired private com.placementpilot.backend.notification.repository.NotificationPreferenceRepository preferenceRepository;
    @Autowired private NotificationOrchestrationService orchestrationService;
    @Autowired private GmailDigestDeliveryService digestDeliveryService;
    @Autowired private EmailDeliveryWorkerService emailWorkerService;
    @Autowired private AutoMatchingProperties autoMatchingProperties;
    @Autowired private NotificationOrchestrationProperties notificationProperties;
    @Autowired private GmailProperties gmailProperties;

    @Autowired private UserRepository userRepository;
    @Autowired private UserProfileRepository userProfileRepository;
    @Autowired private JobPreferenceRepository jobPreferenceRepository;
    @Autowired private PreferredRoleRepository preferredRoleRepository;
    @Autowired private PreferredLocationRepository preferredLocationRepository;
    @Autowired private ResumeRepository resumeRepository;
    @Autowired private ResumeCollectionRepository resumeCollectionRepository;
    @Autowired private ResumeParseResultRepository resumeParseResultRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private CompanySourceRepository companySourceRepository;
    @Autowired private JobSourceRepository jobSourceRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private JobMatchRepository jobMatchRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationDeliveryLogRepository deliveryLogRepository;

    @MockitoBean private AiMatchingClient aiMatchingClient;
    @MockitoBean private GmailApiClient gmailApiClient;

    @BeforeEach
    void setUp() {
        reset(aiMatchingClient, gmailApiClient);
        autoMatchingProperties.setBatchSize(25);
        autoMatchingProperties.setMaxEvaluationsPerRun(500);
        notificationProperties.setBatchSize(25);
        notificationProperties.setMaxPerRun(500);
        notificationProperties.setLookbackHours(24);
        gmailProperties.setEnabled(true);
        gmailProperties.setJobAlertEmailEnabled(true);
        gmailProperties.setLoginEmailEnabled(true);
        gmailProperties.setDryRun(false);
        gmailProperties.setClientId("mock-client-id");
        gmailProperties.setClientSecret("mock-client-secret");
        gmailProperties.setRefreshToken("mock-refresh-token");
        gmailProperties.setSenderAddress("alerts@jobpilot.local");
        gmailProperties.setSenderName("JobPilot AI");
        gmailProperties.setImmediateMinMatchScore(90);
        gmailProperties.setMaxImmediatePerDay(2);
        gmailProperties.setMaxDigestsPerDay(2);
        gmailProperties.setMaxOpeningsPerDigest(5);
        gmailProperties.setBatchSize(100);
        gmailProperties.setMaxPerRun(100);
    }

    private UUID createdUserId;

    @AfterEach
    void tearDown() {
        if (createdUserId != null) {
            preferenceRepository.findByUserId(createdUserId).ifPresent(p -> {
                p.setPaused(true);
                p.setNextExecutionAt(null);
                preferenceRepository.saveAndFlush(p);
            });
            createdUserId = null;
        }
        gmailProperties.setEnabled(false);
        gmailProperties.setJobAlertEmailEnabled(false);
        gmailProperties.setDryRun(true);
        gmailProperties.setClientId("");
        gmailProperties.setClientSecret("");
        gmailProperties.setRefreshToken("");
        gmailProperties.setRecipientAllowlist(List.of());
    }

    @Test
    void endToEndProductionPipelineRoutesSchedulesAndDeliversWithoutManualDbOverrides() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Instant t0 = Instant.now();

        User user = seedSyntheticCandidate(s);
        createdUserId = user.getId();
        JobSource source = seedVerifiedGreenhouseSource(s);
        gmailProperties.setRecipientAllowlist(List.of(user.getEmail()));

        // Save real candidate HYBRID schedule via production service.
        // Do NOT manually override nextExecutionAt!
        var savedPref = preferenceService.updatePreferences(user.getId(), new NotificationPreferenceRequest(
                "Asia/Kolkata", true, false, true, true, 75,
                LocalTime.of(22, 0), LocalTime.of(7, 0),
                "HYBRID",
                List.of("MON", "TUE", "WED", "THU", "FRI", "SAT"),
                List.of("08:00", "18:00"),
                5, 90, 2, 2, false
        ));
        Instant computedNextSlot = savedPref.nextExecutionAt();
        assertThat(computedNextSlot).isNotNull().isAfter(t0);

        // Mock only external Gmail HTTP client.
        AtomicInteger msgSeq = new AtomicInteger(0);
        List<String> capturedRawMimes = new ArrayList<>();
        when(gmailApiClient.sendRawMessage(anyString())).thenAnswer(inv -> {
            capturedRawMimes.add(inv.getArgument(0));
            return new GmailSendResult(SendOutcome.ACCEPTED, "prod-msg-" + msgSeq.incrementAndGet(), null, null, null);
        });

        // 1. Ingest TWO raw provider jobs through JobCollectionService:
        //    - Job A (scored 95% -> expected auto-route: INSTANT)
        //    - Job B (scored 84% -> expected auto-route: DIGEST)
        RawJobPayload rawA = new RawJobPayload(
                "gh-a-" + s, "Java Backend Engineer", null,
                "Entry-level Java Spring Boot REST API engineer in Hyderabad.",
                List.of("Hyderabad, India"), "HYBRID", "FULL_TIME", "Engineering", "Backend",
                "https://boards.greenhouse.io/prod-" + s + "/jobs/a?utm_source=x",
                "https://boards.greenhouse.io/prod-" + s + "/jobs/a",
                t0.minusSeconds(120), "{\"id\":\"gh-a-" + s + "\"}"
        );
        RawJobPayload rawB = new RawJobPayload(
                "gh-b-" + s, "Software Engineer", null,
                "Entry-level software engineer working with Java and PostgreSQL in Hyderabad.",
                List.of("Hyderabad, India"), "HYBRID", "FULL_TIME", "Engineering", "Platform",
                "https://boards.greenhouse.io/prod-" + s + "/jobs/b?utm_source=x",
                "https://boards.greenhouse.io/prod-" + s + "/jobs/b",
                t0.minusSeconds(60), "{\"id\":\"gh-b-" + s + "\"}"
        );

        JobCollectionResult collected = collectionService.processSuccessfulFetch(
                source.getId(), source.getCompanySource().getId(), null, List.of(rawA, rawB), t0);
        assertThat(collected.newJobs()).isEqualTo(2);
        assertThat(collected.recordsFailed()).isZero();

        List<Job> jobs = jobRepository.findAll().stream()
                .filter(j -> j.getCompany().getId().equals(source.getCompanySource().getCompany().getId()))
                .toList();
        Job jobA = jobs.stream().filter(j -> j.getTitle().equals("Java Backend Engineer")).findFirst().orElseThrow();
        Job jobB = jobs.stream().filter(j -> j.getTitle().equals("Software Engineer")).findFirst().orElseThrow();

        // 2. Evaluate both jobs through AutoMatchingService (mocking only AI scoring boundary).
        when(aiMatchingClient.scoreMatch(any())).thenAnswer(inv -> {
            String title = inv.getArgument(0, com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScoreRequest.class)
                    .job().title();
            BigDecimal score = title.contains("Backend") ? new BigDecimal("95.00") : new BigDecimal("84.00");
            return AiMatchResult.success(new AiMatchScorePayload(
                    "v1.0.0-deterministic", score, score, new BigDecimal("100.00"), new BigDecimal("100.00"),
                    "HIGH", "MATCHED", "MATCHED", "MATCHED", "UNKNOWN",
                    new SkillComparisonDto(List.of("Java", "Spring Boot"), List.of("Docker"), List.of(), List.of("Kubernetes")),
                    List.of(new FactorResultDto("SKILLS", 55.0, "MATCHED", score.doubleValue(), "Matched required skills.")),
                    List.of(), "Strong deterministic match.", "Matched Java, Spring Boot", "Missing Docker", "Experience MATCHED"
            ));
        });

        assertThat(autoMatchingService.evaluatePair(user.getId(), jobA.getId(), new AutoMatchingService.Counters()))
                .isEqualTo(AutoMatchingService.Outcome.CALCULATED);
        assertThat(autoMatchingService.evaluatePair(user.getId(), jobB.getId(), new AutoMatchingService.Counters()))
                .isEqualTo(AutoMatchingService.Outcome.CALCULATED);

        JobMatch matchA = jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(user.getId(), jobA.getId()).orElseThrow();
        JobMatch matchB = jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(user.getId(), jobB.getId()).orElseThrow();
        assertThat(matchA.getQualificationStatus()).isEqualTo(MatchQualificationStatus.QUALIFIED);
        assertThat(matchB.getQualificationStatus()).isEqualTo(MatchQualificationStatus.QUALIFIED);

        // 3. Run NotificationOrchestrationService (ZERO manual Notification/DeliveryLog inserts).
        orchestrationService.runCycle(t0);

        Notification notifA = notificationRepository
                .findByIdempotencyKey("JOB_MATCH_ALERT:" + user.getId() + ":" + jobA.getId()).orElseThrow();
        Notification notifB = notificationRepository
                .findByIdempotencyKey("JOB_MATCH_ALERT:" + user.getId() + ":" + jobB.getId()).orElseThrow();
        NotificationDeliveryLog logA = deliveryLogRepository
                .findByNotificationIdAndChannel(notifA.getId(), NotificationChannel.EMAIL).orElseThrow();
        NotificationDeliveryLog logB = deliveryLogRepository
                .findByNotificationIdAndChannel(notifB.getId(), NotificationChannel.EMAIL).orElseThrow();

        // Automatic route selection verified!
        assertThat(logA.getDeliveryRoute()).isEqualTo("INSTANT");
        assertThat(logA.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(logB.getDeliveryRoute()).isEqualTo("DIGEST");
        assertThat(logB.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);

        // 4. Early scheduler pass (1 minute before real computedNextSlot) -> ZERO digests sent!
        assertThat(digestDeliveryService.runScheduledPass(computedNextSlot.minusSeconds(60), 10)).isEmpty();
        assertThat(msgSeq.get()).isZero();

        // 5. Instant worker dispatches ONLY jobA (INSTANT), never jobB (DIGEST).
        // +1h from either 08:00 IST or 18:00 IST is always outside 22:00-07:00 quiet hours.
        Instant daytimeNow = computedNextSlot.plusSeconds(3600);
        var instRun = emailWorkerService.runCycle(daytimeNow);
        assertThat(instRun.accepted()).isEqualTo(1);
        assertThat(deliveryLogRepository.findById(logA.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.SENT);
        assertThat(deliveryLogRepository.findById(logB.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.PENDING);

        // 6. Scheduler pass at REAL computedNextSlot -> sends EXACTLY ONE digest containing jobB only.
        var digestRun = digestDeliveryService.runScheduledPass(computedNextSlot, 10);
        assertThat(digestRun).hasSize(1);
        assertThat(digestRun.get(0).providerAccepted()).isTrue();
        assertThat(digestRun.get(0).includedInDigest()).isEqualTo(1);
        assertThat(deliveryLogRepository.findById(logB.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.SENT);
        assertThat(deliveryLogRepository.findById(logB.getId()).orElseThrow().getLogicalDigestId()).isNotNull();

        // 7. Re-running scheduler 1 minute later and re-running orchestration -> ZERO duplicates.
        assertThat(digestDeliveryService.runScheduledPass(computedNextSlot.plusSeconds(60), 10)).isEmpty();
        orchestrationService.runCycle(computedNextSlot.plusSeconds(60));
        assertThat(msgSeq.get()).isEqualTo(2);
        assertThat(capturedRawMimes).hasSize(2);
    }

    private User seedSyntheticCandidate(String s) {
        User u = new User();
        u.setEmail("prod-e2e-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        u.setEmailVerifiedAt(Instant.now());
        u = userRepository.saveAndFlush(u);

        UserProfile p = new UserProfile();
        p.setUser(u);
        p.setFullName("Synthetic Candidate " + s);
        p.setExperienceLevel(ExperienceLevel.FRESHER);
        p.setTotalExperienceYears(BigDecimal.ZERO);
        p.setGraduationYear((short) 2027);
        userProfileRepository.saveAndFlush(p);

        JobPreference jp = new JobPreference();
        jp.setUser(u);
        jp.setMinMatchScore((short) 75);
        jp.setRemotePreference(RemotePreference.ANY);
        jobPreferenceRepository.saveAndFlush(jp);

        PreferredRole role = new PreferredRole();
        role.setUser(u);
        role.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        role.setPriorityRank((short) 1);
        preferredRoleRepository.saveAndFlush(role);

        PreferredLocation loc = new PreferredLocation();
        loc.setUser(u);
        loc.setCity("Hyderabad");
        loc.setState("Telangana");
        loc.setCountryCode("IN");
        preferredLocationRepository.saveAndFlush(loc);

        ResumeCollection col = new ResumeCollection();
        col.setUser(u);
        col.setDisplayName("Main Resume");
        col.setNextVersionNumber(2);
        col = resumeCollectionRepository.saveAndFlush(col);

        Resume r = new Resume();
        r.setUser(u);
        r.setCollection(col);
        r.setVersionNumber(1);
        r.setDisplayName("Main Resume");
        r.setFileName("resume.pdf");
        r.setContentType("application/pdf");
        r.setFileSizeBytes(2048L);
        r.setStorageProvider(ResumeStorageProvider.LOCAL);
        r.setStorageKey("resumes/" + s + ".pdf");
        r.setChecksumSha256(sha256("resume-" + s));
        r.setUploadedAt(Instant.now());
        r.setPrimary(true);
        r.setParseStatus(ResumeParseStatus.PARSED);
        r.setParsedAt(Instant.now());
        r = resumeRepository.saveAndFlush(r);

        ResumeParseResult pr = new ResumeParseResult();
        pr.setResume(r);
        pr.setParserVersion("1.0.0");
        pr.setParseStatus(ResumeParseStatus.PARSED);
        pr.setDetectedFormat("PDF");
        pr.setOverallConfidence("HIGH");
        pr.setTotalExperienceMonths(0);
        pr.setExperienceDurationStatus("COMPUTED");
        pr.setParsedPayloadJson("{\"skills\":[{\"name\":\"Java\",\"normalizedName\":\"java\"},{\"name\":\"Spring Boot\",\"normalizedName\":\"spring boot\"},{\"name\":\"PostgreSQL\",\"normalizedName\":\"postgresql\"}]}");
        pr.setWarningsJson("[]");
        pr.setParsedAt(Instant.now());
        resumeParseResultRepository.saveAndFlush(pr);

        return u;
    }

    private JobSource seedVerifiedGreenhouseSource(String s) {
        Company c = new Company();
        c.setSlug("prod-" + s);
        c.setName("ProdCo " + s);
        c.setNormalizedName("prodco " + s);
        c.setOfficialWebsite("https://prod-" + s + ".example.com");
        c.setNormalizedDomain("prod-" + s + ".example.com");
        c.setCareersUrl("https://prod-" + s + ".example.com/careers");
        c.setHeadquartersLocation("Hyderabad, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        c.setVerificationStatus(CompanyVerificationStatus.VERIFIED);
        c = companyRepository.saveAndFlush(c);

        CompanySource cs = new CompanySource();
        cs.setCompany(c);
        cs.setAtsPlatform(com.placementpilot.backend.company.entity.AtsPlatform.GREENHOUSE);
        cs.setAtsTenantIdentifier("prod-" + s);
        cs.setSourceUrl("https://boards.greenhouse.io/prod-" + s);
        cs.setActive(true);
        cs = companySourceRepository.saveAndFlush(cs);

        JobSource js = new JobSource();
        js.setCompanySource(cs);
        js.setSourceCode("GH_PROD_" + s.toUpperCase());
        js.setSourceName("Prod Greenhouse " + s);
        js.setSourceCategory(JobSourceCategory.ATS_PLATFORM);
        js.setAtsPlatform(com.placementpilot.backend.company.entity.AtsPlatform.GREENHOUSE);
        js.setBaseUrl("https://boards-api.greenhouse.io/v1/boards/prod-" + s);
        js.setActive(true);
        js.setRateLimitPerMinute(60);
        return jobSourceRepository.saveAndFlush(js);
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
