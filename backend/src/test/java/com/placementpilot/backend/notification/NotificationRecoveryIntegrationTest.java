package com.placementpilot.backend.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer.RenderedEmail;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.NotificationDecisionReason;
import com.placementpilot.backend.notification.service.NotificationOrchestrationService;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression suite for Task 1.15.2: safe recovery of provably unsent stale
 * notifications while strictly failing closed on SENT, PROCESSING, UNKNOWN_OUTCOME,
 * and non-stale cancellations.
 */
@SpringBootTest
@ActiveProfiles("test")
class NotificationRecoveryIntegrationTest {

    @Autowired private NotificationOrchestrationService orchestrationService;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationDeliveryLogRepository deliveryLogRepository;
    @Autowired private NotificationPreferenceRepository preferenceRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private JobLocationRepository jobLocationRepository;
    @Autowired private MatchingAlgorithmVersionRepository algoRepo;
    @Autowired private JobMatchRepository matchRepo;
    @Autowired private MatchExplanationRepository explanationRepo;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private org.springframework.transaction.support.TransactionTemplate transactionTemplate;
    private final EmailTemplateRenderer templateRenderer = new EmailTemplateRenderer();

    @Test
    void recoversMatchStaleCancelledDeliveryAndRefreshesHtmlAndPlainText() throws Exception {
        Instant t0 = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        User u = createUser("rec_stale");
        savePref(u, "Asia/Kolkata", true, false, true, true, 75, null, null);
        Job job = createJob("Java Backend Developer", JobStatus.ACTIVE, t0);

        JobMatch m1 = createMatch(u, job, "78.00", MatchQualificationStatus.QUALIFIED, false, true, t0,
                List.of("Java", "Spring Boot"), List.of("Docker", "Kubernetes"));
        // Temporarily mark latest+non-stale so Cycle 1 creates the notification.
        m1.setLatest(true);
        m1.setStale(false);
        matchRepo.saveAndFlush(m1);

        assertThat(orchestrationService.processMatch(m1.getId(), t0)).isEqualTo(NotificationDecisionReason.ELIGIBLE);
        String key = "JOB_MATCH_ALERT:" + u.getId() + ":" + job.getId();
        Notification n = notificationRepository.findByIdempotencyKey(key).orElseThrow();
        n.setRead(true);
        n.setReadAt(t0);
        notificationRepository.saveAndFlush(n);

        // Mark m1 stale and simulate revalidation cancelling the unsent delivery with MATCH_STALE.
        m1.setLatest(false);
        m1.setStale(true);
        matchRepo.saveAndFlush(m1);
        orchestrationService.revalidatePendingDeliveries(t0.plusSeconds(10), 50);

        NotificationDeliveryLog email = deliveryLogRepository
                .findByNotificationIdAndChannel(n.getId(), NotificationChannel.EMAIL).orElseThrow();
        assertThat(email.getDeliveryStatus()).isEqualTo(DeliveryStatus.CANCELLED);
        assertThat(email.getCancelledReason()).isEqualTo("MATCH_STALE");

        // Fresh qualified match arrives (94.50%, Docker matched, only Kubernetes missing).
        JobMatch m2 = createMatch(u, job, "94.50", MatchQualificationStatus.QUALIFIED, true, false, t0.plusSeconds(20),
                List.of("Java", "Spring Boot", "Docker"), List.of("Kubernetes"));
        assertThat(orchestrationService.processMatch(m2.getId(), t0.plusSeconds(25)))
                .isEqualTo(NotificationDecisionReason.ELIGIBLE);

        Notification refreshed = notificationRepository.findById(n.getId()).orElseThrow();
        assertThat(refreshed.getJobMatch().getId()).isEqualTo(m2.getId());
        assertThat(refreshed.isRead()).isTrue(); // read/unread state preserved!
        assertThat(refreshed.getReadAt()).isEqualTo(t0);

        NotificationPayload payload = objectMapper.readValue(refreshed.getPayloadJson(), NotificationPayload.class);
        assertThat(payload.matchScore()).isEqualByComparingTo("94.50");
        assertThat(payload.missingRequiredSkills()).containsExactly("Kubernetes");

        RenderedEmail rendered = templateRenderer.render(payload, u.getEmail(), "alerts@jobpilot.local", "JobPilot AI");
        assertThat(rendered.htmlBody()).contains("94.5%", "Kubernetes").doesNotContain("Docker, Kubernetes");
        assertThat(rendered.plainTextBody()).contains("94.5%", "Kubernetes").doesNotContain("Docker, Kubernetes");

        NotificationDeliveryLog recovered = deliveryLogRepository.findById(email.getId()).orElseThrow();
        assertThat(recovered.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(recovered.getCancelledReason()).isNull();
        assertThat(recovered.getAttemptCount()).isZero();
        assertThat(deliveryLogRepository.findByNotificationIdOrderByCreatedAtAsc(n.getId())).hasSize(1);
    }

    @Test
    void neverRecoversSentUnknownProcessingOrNonStaleCancelledDeliveries() {
        Instant t0 = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        User u = createUser("rec_failclosed");
        savePref(u, "Asia/Kolkata", true, false, true, true, 75, null, null);

        for (DeliveryStatus blocked : List.of(DeliveryStatus.SENT, DeliveryStatus.UNKNOWN_OUTCOME, DeliveryStatus.PROCESSING)) {
            Job job = createJob("Role " + blocked.name(), JobStatus.ACTIVE, t0);
            JobMatch m1 = createMatch(u, job, "80.00", MatchQualificationStatus.QUALIFIED, true, false, t0,
                    List.of("Java"), List.of("Docker"));
            orchestrationService.processMatch(m1.getId(), t0);

            Notification n = notificationRepository.findByIdempotencyKey("JOB_MATCH_ALERT:" + u.getId() + ":" + job.getId()).orElseThrow();
            NotificationDeliveryLog d = deliveryLogRepository
                    .findByNotificationIdAndChannel(n.getId(), NotificationChannel.EMAIL).orElseThrow();
            d.setDeliveryStatus(blocked);
            if (blocked == DeliveryStatus.SENT) {
                d.setAttemptCount((short) 1);
                d.setProviderMessageId("msg-" + job.getId());
                d.setSentAt(t0);
            } else if (blocked == DeliveryStatus.UNKNOWN_OUTCOME) {
                d.setAttemptCount((short) 1);
                d.setSubmissionStartedAt(t0);
            } else {
                d.setAttemptCount((short) 1);
                d.setLockedAt(t0);
                d.setLockedBy("active-worker");
            }
            deliveryLogRepository.saveAndFlush(d);

            m1.setLatest(false);
            m1.setStale(true);
            matchRepo.saveAndFlush(m1);
            JobMatch m2 = createMatch(u, job, "95.00", MatchQualificationStatus.QUALIFIED, true, false, t0.plusSeconds(10),
                    List.of("Java", "Docker"), List.of());

            assertThat(orchestrationService.processMatch(m2.getId(), t0.plusSeconds(15)))
                    .isEqualTo(NotificationDecisionReason.ALREADY_NOTIFIED);
            NotificationDeliveryLog after = deliveryLogRepository.findById(d.getId()).orElseThrow();
            assertThat(after.getDeliveryStatus()).isEqualTo(blocked);
            assertThat(notificationRepository.findById(n.getId()).orElseThrow().getJobMatch().getId()).isEqualTo(m1.getId());
        }

        // Non-stale cancellation (CHANNEL_DISABLED) must NEVER be recovered.
        Job jDis = createJob("Role Disabled Cancel", JobStatus.ACTIVE, t0);
        JobMatch md1 = createMatch(u, jDis, "80.00", MatchQualificationStatus.QUALIFIED, true, false, t0,
                List.of("Java"), List.of());
        orchestrationService.processMatch(md1.getId(), t0);
        Notification nDis = notificationRepository.findByIdempotencyKey("JOB_MATCH_ALERT:" + u.getId() + ":" + jDis.getId()).orElseThrow();
        NotificationDeliveryLog dDis = deliveryLogRepository
                .findByNotificationIdAndChannel(nDis.getId(), NotificationChannel.EMAIL).orElseThrow();
        dDis.setDeliveryStatus(DeliveryStatus.CANCELLED);
        dDis.setCancelledReason("CHANNEL_DISABLED");
        deliveryLogRepository.saveAndFlush(dDis);

        md1.setLatest(false);
        md1.setStale(true);
        matchRepo.saveAndFlush(md1);
        JobMatch md2 = createMatch(u, jDis, "95.00", MatchQualificationStatus.QUALIFIED, true, false, t0.plusSeconds(10),
                List.of("Java"), List.of());
        assertThat(orchestrationService.processMatch(md2.getId(), t0.plusSeconds(15)))
                .isEqualTo(NotificationDecisionReason.ALREADY_NOTIFIED);
        assertThat(deliveryLogRepository.findById(dDis.getId()).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.CANCELLED);
    }

    @Test
    void recoveryDuringQuietHoursDefersSafelyInUserTimezone() {
        ZoneId ist = ZoneId.of("Asia/Kolkata");
        Instant nightIst = ZonedDateTime.of(2026, 12, 27, 23, 30, 0, 0, ist).toInstant();
        Instant expectedResume = ZonedDateTime.of(2026, 12, 28, 7, 0, 0, 0, ist).toInstant();

        User u = createUser("rec_qh");
        savePref(u, "Asia/Kolkata", true, false, true, true, 75, LocalTime.of(22, 0), LocalTime.of(7, 0));
        Job job = createJob("Quiet Recovery Job", JobStatus.ACTIVE, nightIst);
        JobMatch m1 = createMatch(u, job, "80.00", MatchQualificationStatus.QUALIFIED, true, false, nightIst,
                List.of("Java"), List.of("Docker"));
        orchestrationService.processMatch(m1.getId(), nightIst);

        m1.setLatest(false);
        m1.setStale(true);
        matchRepo.saveAndFlush(m1);
        orchestrationService.revalidatePendingDeliveries(nightIst.plusSeconds(10), 50);

        JobMatch m2 = createMatch(u, job, "93.00", MatchQualificationStatus.QUALIFIED, true, false, nightIst.plusSeconds(20),
                List.of("Java", "Docker"), List.of());
        assertThat(orchestrationService.processMatch(m2.getId(), nightIst.plusSeconds(25)))
                .isEqualTo(NotificationDecisionReason.ELIGIBLE);

        Notification n = notificationRepository.findByIdempotencyKey("JOB_MATCH_ALERT:" + u.getId() + ":" + job.getId()).orElseThrow();
        NotificationDeliveryLog email = deliveryLogRepository
                .findByNotificationIdAndChannel(n.getId(), NotificationChannel.EMAIL).orElseThrow();
        assertThat(email.getDeliveryStatus()).isEqualTo(DeliveryStatus.DEFERRED);
        assertThat(email.getScheduledFor()).isEqualTo(expectedResume);
    }

    @Test
    void concurrentRecoveryAndClaimNeverOverwritesClaimedPayload() throws Exception {
        Instant t0 = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        User u = createUser("rec_race");
        savePref(u, "Asia/Kolkata", true, false, true, true, 75, null, null);
        Job job = createJob("Race Test Backend Role", JobStatus.ACTIVE, t0);

        JobMatch m1 = createMatch(u, job, "80.00", MatchQualificationStatus.QUALIFIED, true, false, t0,
                List.of("Java"), List.of("Docker"));
        assertThat(orchestrationService.processMatch(m1.getId(), t0)).isEqualTo(NotificationDecisionReason.ELIGIBLE);

        String key = "JOB_MATCH_ALERT:" + u.getId() + ":" + job.getId();
        Notification n = notificationRepository.findByIdempotencyKey(key).orElseThrow();
        NotificationDeliveryLog d = deliveryLogRepository
                .findByNotificationIdAndChannel(n.getId(), NotificationChannel.EMAIL).orElseThrow();

        m1.setLatest(false);
        m1.setStale(true);
        matchRepo.saveAndFlush(m1);

        JobMatch m2 = createMatch(u, job, "96.00", MatchQualificationStatus.QUALIFIED, true, false, t0.plusSeconds(15),
                List.of("Java", "Docker"), List.of());

        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Future<Integer> claimFuture = pool.submit(() -> {
                start.await();
                Integer res = transactionTemplate.execute(st ->
                        deliveryLogRepository.tryClaimDelivery(d.getId(), "race-worker", t0.plusSeconds(20)));
                return res == null ? 0 : res;
            });
            java.util.concurrent.Future<NotificationDecisionReason> recoverFuture = pool.submit(() -> {
                start.await();
                return orchestrationService.processMatch(m2.getId(), t0.plusSeconds(20));
            });
            start.countDown();

            int claimed = claimFuture.get(10, java.util.concurrent.TimeUnit.SECONDS);
            NotificationDecisionReason reason = recoverFuture.get(10, java.util.concurrent.TimeUnit.SECONDS);

            Notification afterNotif = notificationRepository.findById(n.getId()).orElseThrow();
            NotificationDeliveryLog afterLog = deliveryLogRepository.findById(d.getId()).orElseThrow();

            if (claimed == 1) {
                // Worker claimed the delivery: recovery MUST NOT overwrite notification payload or reset status.
                assertThat(reason).isEqualTo(NotificationDecisionReason.ALREADY_NOTIFIED);
                assertThat(afterLog.getDeliveryStatus()).isEqualTo(DeliveryStatus.PROCESSING);
                assertThat(afterNotif.getJobMatch().getId()).isEqualTo(m1.getId());
            } else {
                // Recovery won cleanly before claim.
                assertThat(reason).isEqualTo(NotificationDecisionReason.ELIGIBLE);
                assertThat(afterNotif.getJobMatch().getId()).isEqualTo(m2.getId());
                assertThat(afterLog.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void pureInAppNotificationStillRefreshesSafelyOnNewQualifiedMatch() {
        Instant t0 = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        User u = createUser("rec_inapp");
        savePref(u, "Asia/Kolkata", false, false, true, true, 75, null, null);
        Job job = createJob("InApp Only Role", JobStatus.ACTIVE, t0);

        JobMatch m1 = createMatch(u, job, "79.00", MatchQualificationStatus.QUALIFIED, true, false, t0,
                List.of("Java"), List.of("Spring"));
        assertThat(orchestrationService.processMatch(m1.getId(), t0)).isEqualTo(NotificationDecisionReason.ELIGIBLE);

        String key = "JOB_MATCH_ALERT:" + u.getId() + ":" + job.getId();
        Notification n = notificationRepository.findByIdempotencyKey(key).orElseThrow();
        assertThat(deliveryLogRepository.findByNotificationIdOrderByCreatedAtAsc(n.getId())).isEmpty();

        m1.setLatest(false);
        m1.setStale(true);
        matchRepo.saveAndFlush(m1);

        JobMatch m2 = createMatch(u, job, "91.00", MatchQualificationStatus.QUALIFIED, true, false, t0.plusSeconds(10),
                List.of("Java", "Spring"), List.of());
        assertThat(orchestrationService.processMatch(m2.getId(), t0.plusSeconds(15)))
                .isEqualTo(NotificationDecisionReason.ELIGIBLE);
        assertThat(notificationRepository.findById(n.getId()).orElseThrow().getJobMatch().getId()).isEqualTo(m2.getId());
    }

    private User createUser(String prefix) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail(prefix + "-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        u.setEmailVerifiedAt(Instant.now());
        return userRepository.saveAndFlush(u);
    }

    private void savePref(
            User u, String tz, boolean email, boolean wa, boolean inApp, boolean immediate,
            int minScore, LocalTime qs, LocalTime qe
    ) {
        NotificationPreference p = new NotificationPreference();
        p.setUser(u);
        p.setTimezone(tz);
        p.setEmailEnabled(email);
        p.setWhatsappEnabled(wa);
        p.setInAppEnabled(inApp);
        p.setImmediateEnabled(immediate);
        p.setMinMatchScore((short) minScore);
        p.setQuietHoursStart(qs);
        p.setQuietHoursEnd(qe);
        preferenceRepository.saveAndFlush(p);
    }

    private Job createJob(String title, JobStatus status, Instant seenAt) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug("rr-" + s);
        c.setName("RecoveryCo " + s);
        c.setNormalizedName("recoveryco " + s);
        c.setOfficialWebsite("https://rr-" + s + ".example.com");
        c.setNormalizedDomain("rr-" + s + ".example.com");
        c.setCareersUrl("https://rr-" + s + ".example.com/careers");
        c.setActive(true);
        c.setVerificationStatus(com.placementpilot.backend.company.entity.CompanyVerificationStatus.VERIFIED);
        c.setHeadquartersLocation("Hyderabad, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        c = companyRepository.saveAndFlush(c);

        Job j = new Job();
        j.setCompany(c);
        j.setCanonicalUrl("https://rr-" + s + ".example.com/jobs/1");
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
        j = jobRepository.saveAndFlush(j);

        JobLocation loc = new JobLocation();
        loc.setJob(j);
        loc.setCity("Hyderabad");
        loc.setCountryCode("IN");
        loc.setRemote(false);
        loc.setRawLocationText("Hyderabad, India");
        jobLocationRepository.saveAndFlush(loc);
        return j;
    }

    private JobMatch createMatch(
            User u, Job j, String score, MatchQualificationStatus qual,
            boolean latest, boolean stale, Instant genAt,
            List<String> matchedReq, List<String> missingReq
    ) {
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
        m.setLatest(latest);
        m.setStale(stale);
        m.setGeneratedAt(genAt);
        m.setQualificationStatus(qual);
        m.setQualificationReason("test");
        m = matchRepo.saveAndFlush(m);

        MatchDetailsPayload details = new MatchDetailsPayload(
                "MATCHED", "MATCHED", "MATCHED", "UNKNOWN",
                new SkillComparisonDto(matchedReq, missingReq, List.of(), List.of()),
                List.of(), List.of(), List.of("PARSED_RESUME")
        );
        MatchExplanation ex = new MatchExplanation();
        ex.setJobMatch(m);
        ex.setSummary("Score " + score);
        try {
            ex.setDetailsJson(objectMapper.writeValueAsString(details));
        } catch (Exception ignored) {
        }
        explanationRepo.saveAndFlush(ex);
        return m;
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
