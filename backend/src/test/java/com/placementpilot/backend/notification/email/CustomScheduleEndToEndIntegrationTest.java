package com.placementpilot.backend.notification.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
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
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceRequest;
import com.placementpilot.backend.notification.email.GmailApiClient.GmailSendResult;
import com.placementpilot.backend.notification.email.GmailApiClient.SendOutcome;
import com.placementpilot.backend.notification.email.LoginEmailTemplateRenderer.LoginEmailPayload;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.entity.NotificationType;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.LoginSecurityNotificationService;
import com.placementpilot.backend.notification.service.NotificationEligibilityService;
import com.placementpilot.backend.notification.service.NotificationPreferenceService;
import com.placementpilot.backend.notification.service.QuietHoursEvaluator;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Mandatory Task 1.17.11.5 end-to-end controllable-clock verification across
 * {@link GmailDigestDeliveryService}, {@link EmailDeliveryWorkerService},
 * {@link NotificationPreferenceService}, and real DB repositories.
 */
@SpringBootTest
@ActiveProfiles("test")
class CustomScheduleEndToEndIntegrationTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private MatchingAlgorithmVersionRepository algoRepository;
    @Autowired private JobMatchRepository jobMatchRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationDeliveryLogRepository deliveryLogRepository;
    @Autowired private NotificationPreferenceRepository preferenceRepository;
    @Autowired private NotificationPreferenceService preferenceService;
    @Autowired private NotificationEligibilityService eligibilityService;
    @Autowired private QuietHoursEvaluator quietHoursEvaluator;
    @Autowired private EmailTemplateRenderer templateRenderer;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PlatformTransactionManager txManager;

    private static Instant ist(int year, int month, int day, int hour, int minute) {
        return LocalDateTime.of(year, month, day, hour, minute).atZone(IST).toInstant();
    }

    @Test
    void exactTask117115ScheduleScenarioAndAllSafetyGuards() throws Exception {
        User user = createVerifiedUser();
        Company company = createVerifiedCompany();
        MatchingAlgorithmVersion algo = getOrCreateAlgo();

        AtomicInteger sentSeq = new AtomicInteger(0);
        GmailApiClient mockClient = mock(GmailApiClient.class);
        when(mockClient.sendRawMessage(anyString())).thenAnswer(inv ->
                new GmailSendResult(SendOutcome.ACCEPTED, "msg-" + sentSeq.incrementAndGet(), null, null, null));

        GmailProperties props = buildProps(user.getEmail(), true, false, true, true);
        GmailDigestDeliveryService digestService = new GmailDigestDeliveryService(
                props, deliveryLogRepository, preferenceRepository, userRepository,
                eligibilityService, quietHoursEvaluator, templateRenderer, mockClient,
                objectMapper, txManager, "http://localhost:5173"
        );
        EmailDeliveryWorkerService instantWorker = new EmailDeliveryWorkerService(
                props, deliveryLogRepository, preferenceRepository,
                eligibilityService, quietHoursEvaluator, templateRenderer, mockClient,
                objectMapper, txManager
        );

        // Configure exact candidate schedule: Mon-Sat, 08:00 & 18:00 IST, Hybrid,
        // immediate threshold 90%, max immediate 2, digest size 5, quiet hours 22:00-07:00
        preferenceService.updatePreferences(user.getId(), new NotificationPreferenceRequest(
                "Asia/Kolkata", true, false, true, true, 75,
                LocalTime.of(22, 0), LocalTime.of(7, 0),
                "HYBRID",
                List.of("MON", "TUE", "WED", "THU", "FRI", "SAT"),
                List.of("08:00", "18:00"),
                5, 90, 2, 2, false
        ));

        // Pin nextExecutionAt deterministically to Monday 2026-12-28 08:00 IST
        Instant mon0800 = ist(2026, 12, 28, 8, 0);
        pinNextExecution(user.getId(), mon0800);

        // Seed 3 digest-routed qualified opportunities before 08:00
        for (int i = 0; i < 3; i++) {
            createJobAlert(user, company, algo, 82 + i, "DIGEST", mon0800.minusSeconds(300 - i));
        }

        // 07:59 AM -> No scheduled email
        assertThat(digestService.runScheduledPass(ist(2026, 12, 28, 7, 59), 10)).isEmpty();
        assertThat(sentSeq.get()).isZero();

        // 08:00 AM -> One eligible morning digest
        var res0800 = digestService.runScheduledPass(mon0800, 10);
        assertThat(res0800).hasSize(1);
        assertThat(res0800.get(0).providerAccepted()).isTrue();
        assertThat(res0800.get(0).includedInDigest()).isEqualTo(3);
        assertThat(sentSeq.get()).isEqualTo(1);

        // 08:01 AM -> No duplicate
        assertThat(digestService.runScheduledPass(ist(2026, 12, 28, 8, 1), 10)).isEmpty();
        assertThat(sentSeq.get()).isEqualTo(1);

        // 11:00 AM -> No unscheduled digest (even with new DIGEST row waiting)
        createJobAlert(user, company, algo, 86, "DIGEST", ist(2026, 12, 28, 10, 30));
        assertThat(digestService.runScheduledPass(ist(2026, 12, 28, 11, 0), 10)).isEmpty();
        assertThat(sentSeq.get()).isEqualTo(1);

        // 01:00 PM -> Eligible exceptional immediate alert (94% >= 90%)
        // Note: DIGEST row created at 10:30 MUST NOT be consumed by instantWorker!
        NotificationDeliveryLog instantLog = createJobAlert(user, company, algo, 94, "INSTANT", ist(2026, 12, 28, 12, 55));
        var instSummary = instantWorker.runCycle(ist(2026, 12, 28, 13, 0));
        assertThat(instSummary.accepted()).isEqualTo(1);
        assertThat(sentSeq.get()).isEqualTo(2);
        assertThat(deliveryLogRepository.findById(instantLog.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.SENT);

        // 05:59 PM -> No evening digest
        assertThat(digestService.runScheduledPass(ist(2026, 12, 28, 17, 59), 10)).isEmpty();
        assertThat(sentSeq.get()).isEqualTo(2);

        // 06:00 PM -> One evening digest containing remaining new opportunity (excluding already-delivered morning & instant jobs)
        createJobAlert(user, company, algo, 88, "DIGEST", ist(2026, 12, 28, 16, 0));
        var res1800 = digestService.runScheduledPass(ist(2026, 12, 28, 18, 0), 10);
        assertThat(res1800).hasSize(1);
        assertThat(res1800.get(0).providerAccepted()).isTrue();
        assertThat(res1800.get(0).includedInDigest()).isEqualTo(2);
        assertThat(sentSeq.get()).isEqualTo(3);

        // 06:01 PM -> No duplicate
        assertThat(digestService.runScheduledPass(ist(2026, 12, 28, 18, 1), 10)).isEmpty();
        assertThat(sentSeq.get()).isEqualTo(3);

        // Independent accounting: 2 digests + 1 instant = exact separate counts
        Instant startOfDay = ist(2026, 12, 28, 0, 0);
        assertThat(deliveryLogRepository.countDistinctDigestsSentSince(user.getId(), NotificationChannel.EMAIL, startOfDay)).isEqualTo(2);
        assertThat(deliveryLogRepository.countImmediateMessagesSentSince(user.getId(), NotificationChannel.EMAIL, startOfDay)).isEqualTo(1);

        // 10:30 PM -> Quiet hours respected (no immediate dispatch, deferred)
        NotificationDeliveryLog qhInstant = createJobAlert(user, company, algo, 95, "INSTANT", ist(2026, 12, 28, 22, 25));
        var qhRes = instantWorker.runCycle(ist(2026, 12, 28, 22, 30));
        assertThat(qhRes.accepted()).isZero();
        assertThat(deliveryLogRepository.findById(qhInstant.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.DEFERRED);
        assertThat(sentSeq.get()).isEqualTo(3);

        // Sunday -> nextExecutionAt skips Sunday (next slot after Sat 18:00 must be Monday 08:00)
        Instant sat1800 = ist(2027, 1, 2, 18, 0);
        pinNextExecution(user.getId(), sat1800);
        createJobAlert(user, company, algo, 87, "DIGEST", sat1800.minusSeconds(60));
        digestService.runScheduledPass(sat1800, 10);
        assertThat(sentSeq.get()).isEqualTo(4);
        assertThat(digestService.runScheduledPass(ist(2027, 1, 3, 8, 0), 10)).isEmpty(); // Sunday
        assertThat(sentSeq.get()).isEqualTo(4);

        // Transactional login security email MUST still send independently even when paused!
        var paused = preferenceService.updatePreferences(user.getId(), new NotificationPreferenceRequest(
                "Asia/Kolkata", true, false, true, true, 75,
                LocalTime.of(22, 0), LocalTime.of(7, 0),
                "HYBRID",
                List.of("MON", "TUE", "WED", "THU", "FRI", "SAT"),
                List.of("08:00", "18:00"),
                5, 90, 2, 2, true
        ));
        assertThat(paused.paused()).isTrue();
        assertThat(paused.deliveryMode()).isEqualTo("HYBRID");
        assertThat(paused.selectedDays()).containsExactly("MON", "TUE", "WED", "THU", "FRI", "SAT");
        assertThat(paused.deliveryTimes()).containsExactly("08:00", "18:00");
        assertThat(paused.digestSize()).isEqualTo(5);
        assertThat(paused.nextExecutionAt()).isNull();

        // While paused: NO digest email even if due slot were attempted
        assertThat(digestService.runScheduledPass(ist(2027, 1, 4, 8, 0), 10)).isEmpty();
        assertThat(sentSeq.get()).isEqualTo(4);

        // Transactional login email sends while paused
        NotificationDeliveryLog loginLog = createLoginEmail(user, ist(2027, 1, 4, 8, 5));
        var loginSummary = instantWorker.runCycle(ist(2027, 1, 4, 8, 5));
        assertThat(loginSummary.accepted()).isEqualTo(1);
        assertThat(deliveryLogRepository.findById(loginLog.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.SENT);

        // Resume restores previous schedule mode/days/times/digestSize and recalculates nextExecutionAt
        var resumed = preferenceService.updatePreferences(user.getId(), new NotificationPreferenceRequest(
                "Asia/Kolkata", true, false, true, true, 75,
                LocalTime.of(22, 0), LocalTime.of(7, 0),
                paused.deliveryMode(), paused.selectedDays(), paused.deliveryTimes(),
                paused.digestSize(), paused.instantMinMatchScore(),
                paused.maxImmediatePerDay(), paused.maxDigestsPerDay(), false
        ));
        assertThat(resumed.paused()).isFalse();
        assertThat(resumed.deliveryMode()).isEqualTo("HYBRID");
        assertThat(resumed.selectedDays()).containsExactly("MON", "TUE", "WED", "THU", "FRI", "SAT");
        assertThat(resumed.deliveryTimes()).containsExactly("08:00", "18:00");
        assertThat(resumed.digestSize()).isEqualTo(5);
        assertThat(resumed.nextExecutionAt()).isNotNull();
    }

    @Test
    void concurrentSchedulersEmptyDigestDisabledGmailAndAmbiguousOutcomeAreSafe() throws Exception {
        User user = createVerifiedUser();
        Company company = createVerifiedCompany();
        MatchingAlgorithmVersion algo = getOrCreateAlgo();

        AtomicInteger sendCount = new AtomicInteger(0);
        GmailApiClient mockClient = mock(GmailApiClient.class);
        when(mockClient.sendRawMessage(anyString())).thenAnswer(inv -> {
            sendCount.incrementAndGet();
            return new GmailSendResult(SendOutcome.ACCEPTED, "conc-" + sendCount.get(), null, null, null);
        });

        GmailProperties props = buildProps(user.getEmail(), true, false, true, true);
        GmailDigestDeliveryService digestService = new GmailDigestDeliveryService(
                props, deliveryLogRepository, preferenceRepository, userRepository,
                eligibilityService, quietHoursEvaluator, templateRenderer, mockClient,
                objectMapper, txManager, "http://localhost:5173"
        );

        preferenceService.updatePreferences(user.getId(), new NotificationPreferenceRequest(
                "Asia/Kolkata", true, false, true, false, 75,
                null, null, "CUSTOM_SCHEDULE", List.of("MON"), List.of("09:00"),
                5, 90, 2, 2, false
        ));

        // 1. Empty digest suppression: due slot with zero pending jobs sends NO email
        Instant slot1 = ist(2027, 1, 11, 9, 0);
        pinNextExecution(user.getId(), slot1);
        var emptyRes = digestService.runScheduledPass(slot1, 10);
        assertThat(emptyRes).hasSize(1);
        assertThat(emptyRes.get(0).providerAccepted()).isFalse();
        assertThat(emptyRes.get(0).reason()).isEqualTo("NO_PENDING_DELIVERIES");
        assertThat(sendCount.get()).isZero();

        // 2. Concurrent scheduler executions on same slot -> EXACTLY ONE sends
        Instant slot2 = ist(2027, 1, 18, 9, 0);
        pinNextExecution(user.getId(), slot2);
        createJobAlert(user, company, algo, 85, "DIGEST", slot2.minusSeconds(60));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<List<GmailDigestDeliveryService.DigestRunResult>> task =
                    () -> digestService.runScheduledPass(slot2, 10);
            Future<List<GmailDigestDeliveryService.DigestRunResult>> f1 = pool.submit(task);
            Future<List<GmailDigestDeliveryService.DigestRunResult>> f2 = pool.submit(task);
            int totalExecuted = f1.get().size() + f2.get().size();
            assertThat(totalExecuted).isEqualTo(1);
            assertThat(sendCount.get()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }

        // 3. Disabled Gmail prevents dispatch
        GmailProperties disabledProps = buildProps(user.getEmail(), false, false, false, false);
        GmailDigestDeliveryService disabledDigest = new GmailDigestDeliveryService(
                disabledProps, deliveryLogRepository, preferenceRepository, userRepository,
                eligibilityService, quietHoursEvaluator, templateRenderer, mockClient,
                objectMapper, txManager, "http://localhost:5173"
        );
        Instant slot3 = ist(2027, 1, 25, 9, 0);
        pinNextExecution(user.getId(), slot3);
        createJobAlert(user, company, algo, 86, "DIGEST", slot3.minusSeconds(60));
        assertThat(disabledDigest.runScheduledPass(slot3, 10)).isEmpty();
        assertThat(sendCount.get()).isEqualTo(1);

        // 4. Ambiguous provider outcome -> UNKNOWN_OUTCOME (no duplicate retry)
        GmailApiClient ambigClient = mock(GmailApiClient.class);
        when(ambigClient.sendRawMessage(anyString()))
                .thenReturn(new GmailSendResult(SendOutcome.AMBIGUOUS_OUTCOME, null, "TIMEOUT", "socket timeout", null));
        GmailDigestDeliveryService ambigDigest = new GmailDigestDeliveryService(
                props, deliveryLogRepository, preferenceRepository, userRepository,
                eligibilityService, quietHoursEvaluator, templateRenderer, ambigClient,
                objectMapper, txManager, "http://localhost:5173"
        );
        NotificationDeliveryLog ambigLog = createJobAlert(user, company, algo, 88, "DIGEST", slot3.minusSeconds(30));
        var ambigRes = ambigDigest.runScheduledPass(slot3, 10);
        assertThat(ambigRes).hasSize(1);
        assertThat(ambigRes.get(0).providerAccepted()).isFalse();
        assertThat(deliveryLogRepository.findById(ambigLog.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.UNKNOWN_OUTCOME);
    }

    private void pinNextExecution(UUID userId, Instant at) {
        NotificationPreference pref = preferenceRepository.findByUserId(userId).orElseThrow();
        pref.setNextExecutionAt(at);
        preferenceRepository.saveAndFlush(pref);
    }

    private GmailProperties buildProps(String allowEmail, boolean enabled, boolean dryRun, boolean jobAlerts, boolean login) {
        GmailProperties p = new GmailProperties();
        p.setEnabled(enabled);
        p.setDryRun(dryRun);
        p.setJobAlertEmailEnabled(jobAlerts);
        p.setLoginEmailEnabled(login);
        p.setSenderAddress("noreply@example.com");
        p.setSenderName("JobPilot AI");
        p.setClientId("test-client-id");
        p.setClientSecret("test-client-secret");
        p.setRefreshToken("test-refresh-token");
        p.setMaxOpeningsPerDigest(5);
        p.setMaxImmediatePerDay(2);
        p.setMaxDigestsPerDay(2);
        p.setImmediateMinMatchScore(90);
        p.setRecipientAllowlist(List.of(allowEmail));
        return p;
    }

    private User createVerifiedUser() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail("e2e-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        return userRepository.saveAndFlush(u);
    }

    private Company createVerifiedCompany() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug("e2e-" + s);
        c.setName("E2ECo " + s);
        c.setNormalizedName("e2eco " + s);
        c.setOfficialWebsite("https://e2e-" + s + ".example.com");
        c.setNormalizedDomain("e2e-" + s + ".example.com");
        c.setCareersUrl("https://e2e-" + s + ".example.com/careers");
        c.setHeadquartersLocation("Hyderabad, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        c.setVerificationStatus(CompanyVerificationStatus.VERIFIED);
        return companyRepository.saveAndFlush(c);
    }

    private MatchingAlgorithmVersion getOrCreateAlgo() {
        return algoRepository.findByVersionCode("v1.0.0-deterministic")
                .orElseGet(() -> {
                    MatchingAlgorithmVersion v = new MatchingAlgorithmVersion();
                    v.setVersionCode("v1.0.0-deterministic");
                    v.setDescription("test");
                    v.setActive(true);
                    return algoRepository.saveAndFlush(v);
                });
    }

    private NotificationDeliveryLog createJobAlert(
            User user, Company company, MatchingAlgorithmVersion algo, int score, String route, Instant when
    ) throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Job j = new Job();
        j.setCompany(company);
        j.setCanonicalUrl("https://jobs.example.com/e2e-" + s);
        j.setCanonicalUrlHash(UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""));
        j.setDedupFingerprint("fp-e2e-" + s);
        j.setTitle("Software Engineer " + s);
        j.setNormalizedTitle("software engineer " + s);
        j.setDescription("Software engineering role with Java and Spring Boot.");
        j.setRoleCategory(RoleCategory.SDE_SOFTWARE_ENGINEER);
        j.setWorkMode(WorkMode.REMOTE);
        j.setEmploymentType(JobEmploymentType.FULL_TIME);
        j.setStatus(JobStatus.ACTIVE);
        j.setFirstSeenAt(when);
        j.setLastSeenAt(when);
        j = jobRepository.saveAndFlush(j);

        JobMatch m = new JobMatch();
        m.setUser(user);
        m.setJob(j);
        m.setAlgorithmVersion(algo);
        m.setMatchScore(BigDecimal.valueOf(score));
        m.setSkillMatchScore(BigDecimal.valueOf(score));
        m.setRoleRelevanceScore(BigDecimal.valueOf(100));
        m.setDataCompletenessScore(BigDecimal.valueOf(85));
        m.setConfidenceLevel("HIGH");
        m.setLatest(true);
        m.setStale(false);
        m.setGeneratedAt(when);
        m.setQualificationStatus(MatchQualificationStatus.QUALIFIED);
        m = jobMatchRepository.saveAndFlush(m);

        NotificationPayload payload = new NotificationPayload(
                company.getName(), j.getTitle(), "Remote", "REMOTE", "0–1 yrs",
                BigDecimal.valueOf(score), "HIGH", List.of("Java", "Spring Boot"),
                List.of("Docker"), List.of(), j.getCanonicalUrl(), when
        );

        Notification n = new Notification();
        n.setUser(user);
        n.setJob(j);
        n.setJobMatch(m);
        n.setNotificationType(NotificationType.JOB_MATCH_ALERT);
        n.setTitle(j.getTitle());
        n.setBody("Qualified match");
        n.setIdempotencyKey("JOB_MATCH_ALERT:" + user.getId() + ":" + j.getId());
        n.setInAppVisible(true);
        n.setPayloadJson(objectMapper.writeValueAsString(payload));
        n = notificationRepository.saveAndFlush(n);

        NotificationDeliveryLog d = new NotificationDeliveryLog();
        d.setNotification(n);
        d.setChannel(NotificationChannel.EMAIL);
        d.setDeliveryRoute(route);
        d.setDeliveryStatus(DeliveryStatus.PENDING);
        d.setIdempotencyKey(n.getIdempotencyKey() + ":EMAIL");
        return deliveryLogRepository.saveAndFlush(d);
    }

    private NotificationDeliveryLog createLoginEmail(User user, Instant when) throws Exception {
        String key = LoginSecurityNotificationService.IDEMPOTENCY_PREFIX + user.getId() + ":" + UUID.randomUUID();
        LoginEmailPayload payload = new LoginEmailPayload(
                "Candidate", when, "Asia/Kolkata", "Windows PC", "Chrome", "http://localhost:5173/settings"
        );
        Notification n = new Notification();
        n.setUser(user);
        n.setNotificationType(NotificationType.SYSTEM_ALERT);
        n.setInAppVisible(false);
        n.setTitle("Successful sign-in to JobPilot AI");
        n.setBody("Signed in");
        n.setRead(true);
        n.setIdempotencyKey(key);
        n.setPayloadJson(objectMapper.writeValueAsString(payload));
        n = notificationRepository.saveAndFlush(n);

        NotificationDeliveryLog d = new NotificationDeliveryLog();
        d.setNotification(n);
        d.setChannel(NotificationChannel.EMAIL);
        d.setDeliveryRoute("TRANSACTIONAL");
        d.setDeliveryStatus(DeliveryStatus.PENDING);
        d.setIdempotencyKey(key + ":EMAIL");
        return deliveryLogRepository.saveAndFlush(d);
    }
}
