package com.placementpilot.backend.notification.email;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.entity.MatchingAlgorithmVersion;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchingAlgorithmVersionRepository;
import com.placementpilot.backend.notification.config.NotificationOrchestrationProperties;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationRunSummary;
import com.placementpilot.backend.notification.email.EmailDeliveryWorkerService.EmailDeliveryRunSummary;
import com.placementpilot.backend.notification.email.GmailApiClient.GmailSendResult;
import com.placementpilot.backend.notification.email.GmailApiClient.SendOutcome;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.entity.NotificationType;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.NotificationOrchestrationService;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class EmailDeliveryWorkerIntegrationTest {

    @Autowired
    private ApplicationContext context;
    @Autowired
    private GmailProperties gmailProperties;
    @Autowired
    private EmailDeliveryWorkerService workerService;
    @Autowired
    private NotificationOrchestrationService orchestrationService;
    @Autowired
    private NotificationOrchestrationProperties orchProperties;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CompanyRepository companyRepository;
    @Autowired
    private JobRepository jobRepository;
    @Autowired
    private MatchingAlgorithmVersionRepository algoRepo;
    @Autowired
    private JobMatchRepository matchRepo;
    @Autowired
    private NotificationPreferenceRepository prefRepo;
    @Autowired
    private NotificationRepository notifRepo;
    @Autowired
    private NotificationDeliveryLogRepository deliveryRepo;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private GmailApiClient gmailApiClient;

    @BeforeEach
    void setUp() {
        reset(gmailApiClient);
        gmailProperties.setEnabled(false);
        gmailProperties.setDryRun(true);
        gmailProperties.setVerificationEmailEnabled(false);
        gmailProperties.setLoginEmailEnabled(false);
        gmailProperties.setJobAlertEmailEnabled(true);
        gmailProperties.setClientId("test-client");
        gmailProperties.setClientSecret("test-secret");
        gmailProperties.setRefreshToken("test-refresh");
        gmailProperties.setSenderAddress("alerts@jobpilot.local");
        gmailProperties.setRecipientAllowlist(List.of());
        gmailProperties.setBatchSize(500);
        gmailProperties.setMaxPerRun(500);
    }

    @AfterEach
    void tearDown() {
        gmailProperties.setEnabled(false);
        gmailProperties.setDryRun(true);
        gmailProperties.setVerificationEmailEnabled(false);
        gmailProperties.setLoginEmailEnabled(false);
        gmailProperties.setJobAlertEmailEnabled(false);
        gmailProperties.setRecipientAllowlist(List.of());
        gmailProperties.setBatchSize(10);
        gmailProperties.setMaxPerRun(10);
        orchProperties.setBatchSize(25);
        orchProperties.setMaxPerRun(50);
    }

    @Test
    void schedulerDisabledByDefaultAndDisabledModeMakesNoCalls() {
        assertThat(context.getBeansOfType(EmailDeliveryScheduler.class)).isEmpty();
        EmailDeliveryRunSummary s = workerService.runCycle();
        assertThat(s.inspected()).isZero();
        verifyNoInteractions(gmailApiClient);
    }

    @Test
    void dryRunPreparesWithoutCallingGmailOrMarkingSentOrConsumingAttempts() throws Exception {
        User u = createUser("dryrun", true);
        gmailProperties.setEnabled(true);
        gmailProperties.setDryRun(true);
        gmailProperties.setJobAlertEmailEnabled(true);
        gmailProperties.setRecipientAllowlist(List.of(u.getEmail()));
        savePref(u, true, false, true);
        NotificationDeliveryLog emailLog = createPendingDelivery(u, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);

        EmailDeliveryRunSummary s = workerService.runCycle(Instant.now());
        assertThat(s.prepared()).isGreaterThanOrEqualTo(1);
        assertThat(s.accepted()).isZero();
        verifyNoInteractions(gmailApiClient);

        NotificationDeliveryLog after = deliveryRepo.findById(emailLog.getId()).orElseThrow();
        assertThat(after.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(after.getAttemptCount()).isZero();
    }

    @Test
    void liveModePersistsAcceptedMessageIdAndLeavesWhatsAppUntouched() throws Exception {
        gmailProperties.setEnabled(true);
        gmailProperties.setDryRun(false);
        User u = createUser("liveok", true);
        savePref(u, true, true, true);
        gmailProperties.setRecipientAllowlist(List.of(u.getEmail()));
        NotificationDeliveryLog emailLog = createPendingDelivery(u, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);
        NotificationDeliveryLog waLog = createSiblingChannel(emailLog.getNotification(), NotificationChannel.WHATSAPP);

        when(gmailApiClient.sendRawMessage(anyString()))
                .thenReturn(new GmailSendResult(SendOutcome.ACCEPTED, "gmail-msg-123", null, null, null));

        EmailDeliveryRunSummary s = workerService.runCycle(Instant.now());
        assertThat(s.accepted()).isGreaterThanOrEqualTo(1);
        verify(gmailApiClient, times(1)).sendRawMessage(anyString());

        NotificationDeliveryLog after = deliveryRepo.findById(emailLog.getId()).orElseThrow();
        assertThat(after.getDeliveryStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(after.getProviderMessageId()).isEqualTo("gmail-msg-123");
        assertThat(after.getSentAt()).isNotNull();

        assertThat(deliveryRepo.findById(waLog.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.PENDING);
    }

    @Test
    void unverifiedEmailAndNonAllowlistedRecipientAreCancelledWithoutCallingGmail() throws Exception {
        gmailProperties.setEnabled(true);
        gmailProperties.setDryRun(false);

        User unverified = createUser("unver", false);
        savePref(unverified, true, false, true);
        NotificationDeliveryLog unvLog = createPendingDelivery(unverified, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);

        User verifiedNotAllowed = createUser("notallow", true);
        savePref(verifiedNotAllowed, true, false, true);
        NotificationDeliveryLog notAllowLog = createPendingDelivery(verifiedNotAllowed, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);
        gmailProperties.setRecipientAllowlist(List.of("only-allowed@example.com"));

        workerService.runCycle(Instant.now());
        verifyNoInteractions(gmailApiClient);

        assertThat(deliveryRepo.findById(unvLog.getId()).orElseThrow().getCancelledReason()).isEqualTo("EMAIL_UNVERIFIED");
        assertThat(deliveryRepo.findById(notAllowLog.getId()).orElseThrow().getCancelledReason()).isEqualTo("RECIPIENT_NOT_ALLOWLISTED");
    }

    @Test
    void handlesRateLimitRetryExhaustionAndAmbiguousTimeoutSafely() throws Exception {
        gmailProperties.setEnabled(true);
        gmailProperties.setDryRun(false);

        User u = createUser("retry", true);
        savePref(u, true, false, true);
        gmailProperties.setRecipientAllowlist(List.of(u.getEmail()));
        NotificationDeliveryLog rlLog = createPendingDelivery(u, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);

        when(gmailApiClient.sendRawMessage(anyString()))
                .thenReturn(new GmailSendResult(SendOutcome.RATE_LIMITED, null, "GMAIL_RATE_LIMITED", "429", 120L));
        workerService.runCycle(Instant.now());

        NotificationDeliveryLog afterRl = deliveryRepo.findById(rlLog.getId()).orElseThrow();
        assertThat(afterRl.getDeliveryStatus()).isEqualTo(DeliveryStatus.RETRY_SCHEDULED);
        assertThat(afterRl.getNextRetryAt()).isAfter(Instant.now().plusSeconds(60));

        // Ambiguous timeout -> UNKNOWN_OUTCOME (never blindly retried).
        NotificationDeliveryLog ambLog = createPendingDelivery(u, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);
        when(gmailApiClient.sendRawMessage(anyString()))
                .thenReturn(new GmailSendResult(SendOutcome.AMBIGUOUS_OUTCOME, null, "GMAIL_TIMEOUT_AFTER_SUBMIT", "timeout", null));
        workerService.runCycle(Instant.now());

        assertThat(deliveryRepo.findById(ambLog.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.UNKNOWN_OUTCOME);

        // Exhausted retries -> DEAD_LETTER.
        NotificationDeliveryLog dlLog = createPendingDelivery(u, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);
        dlLog.setAttemptCount((short) 2);
        dlLog.setMaxAttempts((short) 3);
        deliveryRepo.saveAndFlush(dlLog);
        when(gmailApiClient.sendRawMessage(anyString()))
                .thenReturn(new GmailSendResult(SendOutcome.RETRYABLE_FAILURE, null, "GMAIL_HTTP_503", "503", null));
        workerService.runCycle(Instant.now());

        assertThat(deliveryRepo.findById(dlLog.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.DEAD_LETTER);
    }

    @Test
    void recoversStaleSubmittedToUnknownAndUnsubmittedToPending() throws Exception {
        User u = createUser("staleclaim", true);
        savePref(u, true, false, true);
        Instant oldLock = Instant.now().minusSeconds(3600);

        NotificationDeliveryLog submitted = createPendingDelivery(u, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);
        submitted.setDeliveryStatus(DeliveryStatus.PROCESSING);
        submitted.setLockedAt(oldLock);
        submitted.setLockedBy("crashed-1");
        submitted.setSubmissionStartedAt(oldLock.plusSeconds(5));
        deliveryRepo.saveAndFlush(submitted);

        NotificationDeliveryLog unsubmitted = createPendingDelivery(u, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);
        unsubmitted.setDeliveryStatus(DeliveryStatus.PROCESSING);
        unsubmitted.setLockedAt(oldLock);
        unsubmitted.setLockedBy("crashed-2");
        unsubmitted.setAttemptCount((short) 1);
        unsubmitted.setSubmissionStartedAt(null);
        deliveryRepo.saveAndFlush(unsubmitted);

        workerService.recoverStaleClaims(Instant.now());

        assertThat(deliveryRepo.findById(submitted.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.UNKNOWN_OUTCOME);
        NotificationDeliveryLog afterUnsub = deliveryRepo.findById(unsubmitted.getId()).orElseThrow();
        assertThat(afterUnsub.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(afterUnsub.getAttemptCount()).isZero();
    }

    @Test
    void concurrentWorkersClaimAndSendOnlyOnce() throws Exception {
        gmailProperties.setEnabled(true);
        gmailProperties.setDryRun(false);
        User u = createUser("concmail", true);
        savePref(u, true, false, true);
        gmailProperties.setRecipientAllowlist(List.of(u.getEmail()));
        NotificationDeliveryLog emailLog = createPendingDelivery(u, NotificationChannel.EMAIL, JobStatus.ACTIVE, false);

        when(gmailApiClient.sendRawMessage(anyString())).thenAnswer(inv -> {
            Thread.sleep(50);
            return new GmailSendResult(SendOutcome.ACCEPTED, "gmail-conc-1", null, null, null);
        });

        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<EmailDeliveryRunSummary>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return workerService.runCycle(Instant.now());
            }));
        }
        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        for (Future<EmailDeliveryRunSummary> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        verify(gmailApiClient, times(1)).sendRawMessage(anyString());
        assertThat(deliveryRepo.findById(emailLog.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.SENT);
    }

    @Test
    void mixedEligibilityRollingCursorPreventsStarvationAfter125DisabledMatches() {
        orchProperties.setBatchSize(25);
        orchProperties.setMaxPerRun(25);
        orchProperties.setLookbackHours(48);

        User disabledUser = createUser("mixed_dis", true);
        savePref(disabledUser, false, false, false);
        User eligibleUser = createUser("mixed_ok", true);
        savePref(eligibleUser, true, false, true);

        Instant base = Instant.now().minusSeconds(600);
        for (int i = 0; i < 125; i++) {
            Job j = createJob("Disabled Job " + i, JobStatus.ACTIVE, base);
            createMatch(disabledUser, j, "90.00", MatchQualificationStatus.QUALIFIED, base.plusMillis(i * 5L));
        }
        List<UUID> eligibleJobIds = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            Job j = createJob("Eligible Job " + i, JobStatus.ACTIVE, base);
            eligibleJobIds.add(j.getId());
            createMatch(eligibleUser, j, "92.00", MatchQualificationStatus.QUALIFIED, base.plusMillis(1000L + i * 5L));
        }

        // First cycle hits maxInspected=125 on disabled matches and advances rolling cursor.
        // Second cycle continues past those 125 and processes all 25 eligible matches!
        NotificationRunSummary run1 = orchestrationService.runCycle(Instant.now());
        NotificationRunSummary run2 = orchestrationService.runCycle(Instant.now());
        assertThat(run1.notificationsCreated() + run2.notificationsCreated()).isGreaterThanOrEqualTo(25);

        long found = eligibleJobIds.stream()
                .filter(id -> notifRepo.findByIdempotencyKey("JOB_MATCH_ALERT:" + eligibleUser.getId() + ":" + id).isPresent())
                .count();
        assertThat(found).isEqualTo(25);
    }

    private NotificationDeliveryLog createPendingDelivery(User u, NotificationChannel ch, JobStatus status, boolean stale) throws Exception {
        Job job = createJob("Java Backend Developer", status, Instant.now());
        JobMatch match = createMatch(u, job, "91.00", MatchQualificationStatus.QUALIFIED, Instant.now());
        if (stale) {
            match.setStale(true);
            matchRepo.saveAndFlush(match);
        }
        NotificationPayload payload = new NotificationPayload(
                "Acme Tech", "Java Backend Developer", "Hyderabad", "HYBRID", "0-2 yrs",
                new BigDecimal("91.00"), "HIGH", List.of("Java"), List.of(), List.of(),
                "https://boards.greenhouse.io/acme/jobs/1", Instant.now()
        );
        Notification n = new Notification();
        n.setUser(u);
        n.setJob(job);
        n.setJobMatch(match);
        n.setNotificationType(NotificationType.JOB_MATCH_ALERT);
        n.setTitle("91% Match");
        n.setBody("Body");
        n.setInAppVisible(true);
        n.setIdempotencyKey("JOB_MATCH_ALERT:" + u.getId() + ":" + job.getId());
        n.setPayloadJson(objectMapper.writeValueAsString(payload));
        n = notifRepo.saveAndFlush(n);

        NotificationDeliveryLog d = new NotificationDeliveryLog();
        d.setNotification(n);
        d.setChannel(ch);
        d.setDeliveryStatus(DeliveryStatus.PENDING);
        d.setAttemptCount((short) 0);
        d.setMaxAttempts((short) 3);
        d.setIdempotencyKey(n.getIdempotencyKey() + ":" + ch.name());
        return deliveryRepo.saveAndFlush(d);
    }

    private NotificationDeliveryLog createSiblingChannel(Notification n, NotificationChannel ch) {
        NotificationDeliveryLog d = new NotificationDeliveryLog();
        d.setNotification(n);
        d.setChannel(ch);
        d.setDeliveryStatus(DeliveryStatus.PENDING);
        d.setAttemptCount((short) 0);
        d.setMaxAttempts((short) 3);
        d.setIdempotencyKey(n.getIdempotencyKey() + ":" + ch.name());
        return deliveryRepo.saveAndFlush(d);
    }

    private User createUser(String prefix, boolean emailVerified) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail(prefix + "-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(emailVerified);
        if (emailVerified) u.setEmailVerifiedAt(Instant.now());
        return userRepository.saveAndFlush(u);
    }

    private void savePref(User u, boolean email, boolean wa, boolean inApp) {
        NotificationPreference p = new NotificationPreference();
        p.setUser(u);
        p.setTimezone("Asia/Kolkata");
        p.setEmailEnabled(email);
        p.setWhatsappEnabled(wa);
        p.setInAppEnabled(inApp);
        p.setImmediateEnabled(true);
        p.setMinMatchScore((short) 75);
        prefRepo.saveAndFlush(p);
    }

    private Job createJob(String title, JobStatus status, Instant seenAt) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug("gm-" + s);
        c.setName("GmailTestCo " + s);
        c.setNormalizedName("gmailtestco " + s);
        c.setOfficialWebsite("https://gm-" + s + ".example.com");
        c.setNormalizedDomain("gm-" + s + ".example.com");
        c.setCareersUrl("https://gm-" + s + ".example.com/careers");
        c.setActive(true);
        c.setVerificationStatus(com.placementpilot.backend.company.entity.CompanyVerificationStatus.VERIFIED);
        c.setHeadquartersLocation("Hyderabad, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        c = companyRepository.saveAndFlush(c);

        Job j = new Job();
        j.setCompany(c);
        j.setCanonicalUrl("https://gm-" + s + ".example.com/jobs/1");
        j.setCanonicalUrlHash(sha256("u-" + s));
        j.setDedupFingerprint(sha256("f-" + s));
        j.setTitle(title);
        j.setNormalizedTitle(title.toLowerCase());
        j.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        j.setWorkMode(WorkMode.HYBRID);
        j.setEmploymentType(JobEmploymentType.FULL_TIME);
        j.setDescription("Build APIs.");
        j.setStatus(status);
        j.setFirstSeenAt(seenAt.minusSeconds(3600));
        j.setLastSeenAt(seenAt.minusSeconds(60));
        j.setRepostCount(0);
        return jobRepository.saveAndFlush(j);
    }

    private JobMatch createMatch(User u, Job j, String score, MatchQualificationStatus qual, Instant genAt) {
        MatchingAlgorithmVersion v = algoRepo.findByVersionCode("v1.0.0-deterministic")
                .orElseGet(() -> {
                    MatchingAlgorithmVersion av = new MatchingAlgorithmVersion();
                    av.setVersionCode("v1.0.0-deterministic");
                    av.setDescription("test");
                    av.setActive(true);
                    return algoRepo.saveAndFlush(av);
                });
        JobMatch m = new JobMatch();
        m.setUser(u);
        m.setJob(j);
        m.setAlgorithmVersion(v);
        m.setMatchScore(new BigDecimal(score));
        m.setSkillMatchScore(new BigDecimal(score));
        m.setRoleRelevanceScore(new BigDecimal("100.00"));
        m.setDataCompletenessScore(new BigDecimal("100.00"));
        m.setConfidenceLevel("HIGH");
        m.setLocationCompatible(true);
        m.setGraduationEligible(true);
        m.setExperienceCompatible(true);
        m.setLatest(true);
        m.setStale(false);
        m.setGeneratedAt(genAt);
        m.setQualificationStatus(qual);
        m.setQualificationReason("test");
        return matchRepo.saveAndFlush(m);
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
