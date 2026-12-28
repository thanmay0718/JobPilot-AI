package com.placementpilot.backend.automation;

import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.AtsPlatform;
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
import com.placementpilot.backend.matching.service.AutoMatchingRunSummary;
import com.placementpilot.backend.matching.service.AutoMatchingService;
import com.placementpilot.backend.matching.service.JobMatchingService;
import com.placementpilot.backend.notification.config.NotificationOrchestrationProperties;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationRunSummary;
import com.placementpilot.backend.notification.email.EmailDeliveryWorkerService;
import com.placementpilot.backend.notification.email.EmailDeliveryWorkerService.EmailDeliveryRunSummary;
import com.placementpilot.backend.notification.email.GmailApiClient;
import com.placementpilot.backend.notification.email.GmailProperties;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.NotificationOrchestrationService;
import com.placementpilot.backend.profile.entity.ExperienceLevel;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseResult;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.ResumeParseResultRepository;
import com.placementpilot.backend.profile.entity.ResumeCollection;
import com.placementpilot.backend.profile.repository.ResumeCollectionRepository;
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
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * True connected end-to-end integration test executing the real production pipeline:
 * Raw provider payload -> JobCollectionService (normalize/dedup/persist)
 * -> AutoMatchingService (eligibility/fingerprint/AI score/qualify)
 * -> NotificationOrchestrationService (idempotent notification + EMAIL delivery log)
 * -> EmailDeliveryWorkerService (dry-run rendering with ZERO real emails sent).
 *
 * No canonical Job, JobMatch, Notification, or NotificationDeliveryLog row is manually seeded.
 */
@SpringBootTest
@ActiveProfiles("test")
class EndToEndAutomationPipelineIntegrationTest {

    @Autowired private JobCollectionService collectionService;
    @Autowired private AutoMatchingService autoMatchingService;
    @Autowired private JobMatchingService jobMatchingService;
    @Autowired private NotificationOrchestrationService notificationOrchestrationService;
    @Autowired private EmailDeliveryWorkerService emailDeliveryWorkerService;
    @Autowired private AutoMatchingProperties autoMatchingProperties;
    @Autowired private NotificationOrchestrationProperties notificationProperties;
    @Autowired private GmailProperties gmailProperties;

    @Autowired private UserRepository userRepository;
    @Autowired private UserProfileRepository userProfileRepository;
    @Autowired private JobPreferenceRepository jobPreferenceRepository;
    @Autowired private PreferredRoleRepository preferredRoleRepository;
    @Autowired private PreferredLocationRepository preferredLocationRepository;
    @Autowired private NotificationPreferenceRepository notificationPreferenceRepository;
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
        gmailProperties.setDryRun(true);
        gmailProperties.setSenderAddress("alerts@jobpilot.local");
        gmailProperties.setBatchSize(100);
        gmailProperties.setMaxPerRun(100);
    }

    @AfterEach
    void tearDown() {
        gmailProperties.setEnabled(false);
        gmailProperties.setJobAlertEmailEnabled(false);
        gmailProperties.setDryRun(true);
        gmailProperties.setClientId("");
        gmailProperties.setClientSecret("");
        gmailProperties.setRefreshToken("");
        gmailProperties.setRecipientAllowlist(List.of());
    }

    @Test
    void fullConnectedPipelineFromIngestionToGmailDryRunIsIdempotentAndResilient() {
        Instant t0 = Instant.now();
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // Seed ONLY setup metadata: synthetic candidate, parsed resume, verified company & job source.
        User user = seedSyntheticCandidate(suffix);
        JobSource source = seedVerifiedGreenhouseSource(suffix);

        // Mock only external AI scoring boundary (never manually seed Job/JobMatch/Notification/DeliveryLog).
        when(aiMatchingClient.scoreMatch(any())).thenReturn(AiMatchResult.success(new AiMatchScorePayload(
                "v1.0.0-deterministic",
                new BigDecimal("94.50"),
                new BigDecimal("90.00"),
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                "HIGH",
                "MATCHED", "MATCHED", "MATCHED", "UNKNOWN",
                new SkillComparisonDto(List.of("Java", "Spring Boot", "PostgreSQL"), List.of("Docker"), List.of(), List.of()),
                List.of(new FactorResultDto("SKILLS", 55.0, "MATCHED", 90.0, "Matched required skills.")),
                List.of(),
                "Strong deterministic match.",
                "Required matched: Java, Spring Boot, PostgreSQL",
                "Required missing: Docker",
                "Experience: MATCHED | Location: MATCHED"
        )));

        // === CYCLE 1: Raw provider payload -> canonical job -> match -> notification -> Gmail dry-run ===
        RawJobPayload payload = new RawJobPayload(
                "gh-e2e-" + suffix,
                "Java Backend Developer",
                null,
                "Build Spring Boot REST APIs backed by PostgreSQL in Hyderabad.",
                List.of("Hyderabad, India"),
                "HYBRID",
                "FULL_TIME",
                "Engineering",
                "Platform",
                "https://boards.greenhouse.io/e2e-" + suffix + "/jobs/" + suffix + "?utm_source=test",
                "https://boards.greenhouse.io/e2e-" + suffix + "/jobs/" + suffix,
                t0.minusSeconds(300),
                "{\"id\":\"gh-e2e-" + suffix + "\"}"
        );

        JobCollectionResult collected1 = collectionService.processSuccessfulFetch(
                source.getId(), source.getCompanySource().getId(), null, List.of(payload), t0);
        assertThat(collected1.newJobs()).isEqualTo(1);
        assertThat(collected1.recordsFailed()).isZero();

        Job job = jobRepository.findAll().stream()
                .filter(j -> j.getCompany().getId().equals(source.getCompanySource().getCompany().getId()))
                .findFirst().orElseThrow();

        // Execute automatic matching directly on the discovered job (no manual match creation).
        AutoMatchingService.Counters matchCounters1 = new AutoMatchingService.Counters();
        AutoMatchingService.Outcome matchOutcome1 = autoMatchingService.evaluatePair(user.getId(), job.getId(), matchCounters1);
        assertThat(matchOutcome1).isEqualTo(AutoMatchingService.Outcome.CALCULATED);

        JobMatch match1 = jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(user.getId(), job.getId()).orElseThrow();
        assertThat(match1.getMatchScore()).isEqualByComparingTo("94.50");
        assertThat(match1.getQualificationStatus()).isEqualTo(MatchQualificationStatus.QUALIFIED);

        // Execute notification orchestration (no manual notification creation).
        NotificationRunSummary notifSum1 = notificationOrchestrationService.runCycle(t0);
        assertThat(notifSum1.notificationsCreated()).isGreaterThanOrEqualTo(1);

        String notifKey = "JOB_MATCH_ALERT:" + user.getId() + ":" + job.getId();
        Notification notification = notificationRepository.findByIdempotencyKey(notifKey).orElseThrow();
        NotificationDeliveryLog emailLog = deliveryLogRepository
                .findByNotificationIdAndChannel(notification.getId(), NotificationChannel.EMAIL).orElseThrow();
        assertThat(emailLog.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);

        // Execute Gmail worker in DRY_RUN mode (zero real emails sent).
        gmailProperties.setRecipientAllowlist(List.of(user.getEmail()));
        EmailDeliveryRunSummary drySum1 = emailDeliveryWorkerService.runCycle(t0);
        assertThat(drySum1.prepared()).isGreaterThanOrEqualTo(1);
        assertThat(drySum1.accepted()).isZero();
        verifyNoInteractions(gmailApiClient);
        assertThat(deliveryLogRepository.findById(emailLog.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.PENDING);
        assertThat(deliveryLogRepository.findById(emailLog.getId()).orElseThrow().getAttemptCount()).isZero();

        // === CYCLE 2: Repeat entire pipeline with identical payload -> ZERO duplicates ===
        JobCollectionResult collected2 = collectionService.processSuccessfulFetch(
                source.getId(), source.getCompanySource().getId(), null, List.of(payload), t0.plusSeconds(60));
        assertThat(collected2.newJobs()).isZero();
        assertThat(collected2.recordsUpdated()).isEqualTo(1);

        AutoMatchingService.Outcome matchOutcome2 = autoMatchingService.evaluatePair(
                user.getId(), job.getId(), new AutoMatchingService.Counters());
        assertThat(matchOutcome2).isEqualTo(AutoMatchingService.Outcome.SKIPPED_UNCHANGED);

        notificationOrchestrationService.runCycle(t0.plusSeconds(60));
        assertThat(jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(user.getId(), job.getId())).hasSize(1);
        assertThat(deliveryLogRepository.findByNotificationIdOrderByCreatedAtAsc(notification.getId())).hasSize(1);

        // === CYCLE 3: Resume re-parse -> match1 stale -> match2 (94.50%, missing Kubernetes) ===
        // First revalidate cancels stale pending delivery with MATCH_STALE so stale data is never sent.
        Resume resume = resumeRepository.findByUserIdAndPrimaryTrue(user.getId()).orElseThrow();
        ResumeParseResult pr = resumeParseResultRepository.findByResumeId(resume.getId()).orElseThrow();
        pr.setParsedAt(t0.plusSeconds(120));
        resumeParseResultRepository.saveAndFlush(pr);
        jobMatchingService.markStaleForUser(user.getId());

        when(aiMatchingClient.scoreMatch(any())).thenReturn(AiMatchResult.success(new AiMatchScorePayload(
                "v1.0.0-deterministic",
                new BigDecimal("96.00"),
                new BigDecimal("92.00"),
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                "HIGH",
                "MATCHED", "MATCHED", "MATCHED", "UNKNOWN",
                new SkillComparisonDto(List.of("Java", "Spring Boot", "PostgreSQL", "Docker"), List.of("Kubernetes"), List.of(), List.of()),
                List.of(new FactorResultDto("SKILLS", 55.0, "MATCHED", 92.0, "Matched required skills.")),
                List.of(),
                "Updated strong match after resume update.",
                "Required matched: Java, Spring Boot, PostgreSQL, Docker",
                "Required missing: Kubernetes",
                "Experience: MATCHED | Location: MATCHED"
        )));

        AutoMatchingService.Outcome matchOutcome3 = autoMatchingService.evaluatePair(
                user.getId(), job.getId(), new AutoMatchingService.Counters());
        assertThat(matchOutcome3).isEqualTo(AutoMatchingService.Outcome.CALCULATED);
        assertThat(jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(user.getId(), job.getId())).hasSize(2);

        // Stale pending delivery is cancelled first, then recovered for match2 in the SAME runCycle!
        // === CYCLE 4: Safe recovery refreshes existing notification & restores PENDING ===
        notificationOrchestrationService.runCycle(t0.plusSeconds(120));

        Notification recoveredNotif = notificationRepository.findByIdempotencyKey(notifKey).orElseThrow();
        assertThat(recoveredNotif.getId()).isEqualTo(notification.getId());
        assertThat(recoveredNotif.getTitle()).contains("96%");
        assertThat(recoveredNotif.getBody()).contains("Kubernetes").doesNotContain("Docker\n");
        assertThat(deliveryLogRepository.findByNotificationIdOrderByCreatedAtAsc(recoveredNotif.getId())).hasSize(1);

        NotificationDeliveryLog recoveredEmail = deliveryLogRepository.findById(emailLog.getId()).orElseThrow();
        assertThat(recoveredEmail.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(recoveredEmail.getCancelledReason()).isNull();
        assertThat(recoveredEmail.getAttemptCount()).isZero();

        // Dry-run executes against recovered PENDING delivery with zero real Gmail calls.
        EmailDeliveryRunSummary drySum2 = emailDeliveryWorkerService.runCycle(t0.plusSeconds(125));
        assertThat(drySum2.prepared()).isGreaterThanOrEqualTo(1);
        assertThat(drySum2.accepted()).isZero();
        verifyNoInteractions(gmailApiClient);

        // === CYCLE 5: Simulate Gmail acceptance -> resume updated again -> NEVER resend! ===
        gmailProperties.setDryRun(false);
        gmailProperties.setClientId("synthetic-e2e-client-id");
        gmailProperties.setClientSecret("synthetic-e2e-client-secret");
        gmailProperties.setRefreshToken("synthetic-e2e-refresh-token");
        gmailProperties.setRecipientAllowlist(List.of(user.getEmail()));
        when(gmailApiClient.sendRawMessage(any())).thenReturn(
                new GmailApiClient.GmailSendResult(GmailApiClient.SendOutcome.ACCEPTED, "gmail-e2e-msg-1", null, null, null));
        EmailDeliveryRunSummary liveSim = emailDeliveryWorkerService.runCycle(t0.plusSeconds(130));
        assertThat(liveSim.accepted()).isGreaterThanOrEqualTo(1);

        NotificationDeliveryLog sentLog = deliveryLogRepository.findById(emailLog.getId()).orElseThrow();
        assertThat(sentLog.getDeliveryStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(sentLog.getProviderMessageId()).isEqualTo("gmail-e2e-msg-1");
        assertThat(sentLog.getAttemptCount()).isEqualTo((short) 1);

        // Update resume a 3rd time -> match #3 created -> notification stays untouched & SENT.
        pr.setParsedAt(t0.plusSeconds(240));
        resumeParseResultRepository.saveAndFlush(pr);
        jobMatchingService.markStaleForUser(user.getId());
        autoMatchingService.evaluatePair(user.getId(), job.getId(), new AutoMatchingService.Counters());
        assertThat(jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(user.getId(), job.getId())).hasSize(3);

        notificationOrchestrationService.runCycle(t0.plusSeconds(240));
        NotificationDeliveryLog stillSent = deliveryLogRepository.findById(emailLog.getId()).orElseThrow();
        assertThat(stillSent.getDeliveryStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(stillSent.getProviderMessageId()).isEqualTo("gmail-e2e-msg-1");
        assertThat(stillSent.getAttemptCount()).isEqualTo((short) 1);
        assertThat(deliveryLogRepository.findByNotificationIdOrderByCreatedAtAsc(recoveredNotif.getId())).hasSize(1);
        gmailProperties.setRecipientAllowlist(List.of());
    }

    private User seedSyntheticCandidate(String suffix) {
        User u = new User();
        u.setEmail("e2e-" + suffix + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        u.setEmailVerifiedAt(Instant.now());
        u = userRepository.saveAndFlush(u);

        UserProfile profile = new UserProfile();
        profile.setUser(u);
        profile.setFullName("Synthetic Candidate");
        profile.setExperienceLevel(ExperienceLevel.FRESHER);
        profile.setTotalExperienceYears(BigDecimal.ZERO);
        profile.setGraduationYear((short) 2027);
        userProfileRepository.saveAndFlush(profile);

        JobPreference jp = new JobPreference();
        jp.setUser(u);
        jp.setRemotePreference(RemotePreference.ANY);
        jp.setMinMatchScore((short) 75);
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

        NotificationPreference np = new NotificationPreference();
        np.setUser(u);
        np.setTimezone("Asia/Kolkata");
        np.setEmailEnabled(true);
        np.setWhatsappEnabled(false);
        np.setInAppEnabled(true);
        np.setImmediateEnabled(true);
        np.setMinMatchScore((short) 75);
        notificationPreferenceRepository.saveAndFlush(np);

        ResumeCollection rc = new ResumeCollection();
        rc.setUser(u);
        rc.setDisplayName("synthetic_resume.pdf");
        rc.setNextVersionNumber(2);
        rc = resumeCollectionRepository.saveAndFlush(rc);

        Resume r = new Resume();
        r.setUser(u);
        r.setCollection(rc);
        r.setDisplayName("synthetic_resume.pdf");
        r.setVersionNumber(1);
        r.setFileName("synthetic_resume.pdf");
        r.setContentType("application/pdf");
        r.setFileSizeBytes(2048L);
        r.setStorageProvider(ResumeStorageProvider.LOCAL);
        r.setStorageKey("test/e2e-" + UUID.randomUUID() + ".pdf");
        r.setChecksumSha256(sha256("e2e-" + suffix));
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

    private JobSource seedVerifiedGreenhouseSource(String suffix) {
        Company c = new Company();
        c.setSlug("e2e-co-" + suffix);
        c.setName("E2E Tech " + suffix);
        c.setNormalizedName("e2e tech " + suffix);
        c.setOfficialWebsite("https://e2e-" + suffix + ".example.com");
        c.setNormalizedDomain("e2e-" + suffix + ".example.com");
        c.setCareersUrl("https://e2e-" + suffix + ".example.com/careers");
        c.setHeadquartersLocation("Hyderabad, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setVerificationStatus(CompanyVerificationStatus.VERIFIED);
        c.setActive(true);
        c = companyRepository.saveAndFlush(c);

        CompanySource cs = new CompanySource();
        cs.setCompany(c);
        cs.setAtsPlatform(AtsPlatform.GREENHOUSE);
        cs.setAtsTenantIdentifier("e2e-" + suffix);
        cs.setSourceUrl("https://boards.greenhouse.io/e2e-" + suffix);
        cs.setActive(true);
        cs = companySourceRepository.saveAndFlush(cs);

        JobSource js = new JobSource();
        js.setCompanySource(cs);
        js.setSourceCode("GH_E2E_" + suffix);
        js.setSourceName("Greenhouse E2E " + suffix);
        js.setSourceCategory(JobSourceCategory.ATS_PLATFORM);
        js.setAtsPlatform(AtsPlatform.GREENHOUSE);
        js.setBaseUrl("https://boards-api.greenhouse.io/v1/boards/e2e-" + suffix);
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
