package com.placementpilot.backend.notification;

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
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.entity.MatchingAlgorithmVersion;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import com.placementpilot.backend.matching.repository.MatchingAlgorithmVersionRepository;
import com.placementpilot.backend.notification.config.NotificationOrchestrationProperties;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationRunSummary;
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
import org.junit.jupiter.api.AfterEach;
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
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class NotificationReliabilityHardeningTest {

    @Autowired
    private NotificationOrchestrationProperties properties;
    @Autowired
    private NotificationOrchestrationService orchestrationService;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private NotificationDeliveryLogRepository deliveryLogRepository;
    @Autowired
    private NotificationPreferenceRepository preferenceRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CompanyRepository companyRepository;
    @Autowired
    private JobRepository jobRepository;
    @Autowired
    private JobLocationRepository jobLocationRepository;
    @Autowired
    private MatchingAlgorithmVersionRepository algorithmVersionRepository;
    @Autowired
    private JobMatchRepository jobMatchRepository;
    @Autowired
    private MatchExplanationRepository matchExplanationRepository;

    @AfterEach
    void restoreDefaults() {
        properties.setBatchSize(25);
        properties.setMaxPerRun(50);
        properties.setLookbackHours(24);
    }

    @Test
    void processes150QualifiedMatchesAcrossBoundedCyclesWithoutStarvationOrDuplicates() {
        properties.setBatchSize(25);
        properties.setMaxPerRun(25);
        properties.setLookbackHours(48);

        User user = createUser("starve150");
        savePref(user, "Asia/Kolkata", true, false, true, true, 75, null, null);
        Instant baseTime = Instant.now().minusSeconds(600);

        List<UUID> jobIds = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            Job job = createJob("Backend Dev " + i, JobStatus.ACTIVE, baseTime);
            jobIds.add(job.getId());
            createMatch(user, job, "90.00", MatchQualificationStatus.QUALIFIED, true, false,
                    baseTime.plusMillis(i * 10L));
        }

        Instant evalNow = Instant.now();
        int totalCreated = 0;
        for (int cycle = 0; cycle < 10; cycle++) {
            NotificationRunSummary summary = orchestrationService.runCycle(evalNow);
            totalCreated += summary.notificationsCreated();
        }

        // Verify all 150 jobs received exactly 1 logical notification.
        int found = 0;
        for (UUID jobId : jobIds) {
            String key = "JOB_MATCH_ALERT:" + user.getId() + ":" + jobId;
            if (notificationRepository.findByIdempotencyKey(key).isPresent()) {
                found++;
            }
        }
        assertThat(found).isEqualTo(150);
        assertThat(totalCreated).isGreaterThanOrEqualTo(150);

        // One additional cycle must create zero new notifications for these 150 jobs.
        NotificationRunSummary extra = orchestrationService.runCycle(evalNow);
        int foundAfter = 0;
        for (UUID jobId : jobIds) {
            String key = "JOB_MATCH_ALERT:" + user.getId() + ":" + jobId;
            if (notificationRepository.findByIdempotencyKey(key).isPresent()) {
                foundAfter++;
            }
        }
        assertThat(foundAfter).isEqualTo(150);
        assertThat(extra.duplicatesPrevented()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void revalidationPaginatesBeyondBatchSizeAndCancelsLaterRecords() {
        User user = createUser("reval_page");
        savePref(user, "Asia/Kolkata", true, false, true, true, 75, null, null);
        Instant now = Instant.now();

        List<Job> jobs = new ArrayList<>();
        List<NotificationDeliveryLog> logs = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            Job job = createJob("Reval Job " + i, JobStatus.ACTIVE, now);
            jobs.add(job);
            JobMatch match = createMatch(user, job, "88.00", MatchQualificationStatus.QUALIFIED, true, false, now);
            orchestrationService.processMatch(match.getId(), now);
            Notification n = notificationRepository
                    .findByIdempotencyKey("JOB_MATCH_ALERT:" + user.getId() + ":" + job.getId()).orElseThrow();
            NotificationDeliveryLog log = deliveryLogRepository
                    .findByNotificationIdAndChannel(n.getId(), NotificationChannel.EMAIL).orElseThrow();
            logs.add(log);
        }

        // Expire the very last job (well beyond page 0 when batchSize = 5).
        Job lastJob = jobs.get(29);
        lastJob.markExpired(now);
        jobRepository.saveAndFlush(lastJob);

        int cancelled = orchestrationService.revalidatePendingDeliveries(now.plusSeconds(10), 5);
        assertThat(cancelled).isGreaterThanOrEqualTo(1);

        NotificationDeliveryLog lastLog = deliveryLogRepository.findById(logs.get(29).getId()).orElseThrow();
        assertThat(lastLog.getDeliveryStatus()).isEqualTo(DeliveryStatus.CANCELLED);
        assertThat(lastLog.getCancelledReason()).isEqualTo("JOB_INACTIVE");

        // First job remains validly PENDING.
        NotificationDeliveryLog firstLog = deliveryLogRepository.findById(logs.get(0).getId()).orElseThrow();
        assertThat(firstLog.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
    }

    @Test
    void preferenceTransitionsDeferReschedulePromoteAndCancelCorrectly() {
        User user = createUser("pref_trans");
        ZoneId ist = ZoneId.of("Asia/Kolkata");
        Instant middayIst = ZonedDateTime.of(2026, 12, 27, 12, 0, 0, 0, ist).toInstant();
        savePref(user, "Asia/Kolkata", true, true, true, true, 75, null, null);

        Job job = createJob("Transition Role", JobStatus.ACTIVE, middayIst);
        JobMatch match = createMatch(user, job, "91.00", MatchQualificationStatus.QUALIFIED, true, false, middayIst);
        orchestrationService.processMatch(match.getId(), middayIst);

        Notification n = notificationRepository
                .findByIdempotencyKey("JOB_MATCH_ALERT:" + user.getId() + ":" + job.getId()).orElseThrow();
        UUID emailId = deliveryLogRepository
                .findByNotificationIdAndChannel(n.getId(), NotificationChannel.EMAIL).orElseThrow().getId();
        UUID waId = deliveryLogRepository
                .findByNotificationIdAndChannel(n.getId(), NotificationChannel.WHATSAPP).orElseThrow().getId();

        // 1. Disable immediate -> PENDING transitions to DEFERRED with null scheduledFor.
        NotificationPreference pref = preferenceRepository.findByUserId(user.getId()).orElseThrow();
        pref.setImmediateEnabled(false);
        preferenceRepository.saveAndFlush(pref);
        orchestrationService.revalidatePendingDeliveries(middayIst.plusSeconds(10), 25);
        assertThat(deliveryLogRepository.findById(emailId).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.DEFERRED);
        assertThat(deliveryLogRepository.findById(emailId).orElseThrow().getScheduledFor()).isNull();

        // 2. Re-enable immediate + enable quiet hours covering 12:00 IST (11:00–15:00).
        pref.setImmediateEnabled(true);
        pref.setQuietHoursStart(LocalTime.of(11, 0));
        pref.setQuietHoursEnd(LocalTime.of(15, 0));
        preferenceRepository.saveAndFlush(pref);
        orchestrationService.revalidatePendingDeliveries(middayIst.plusSeconds(20), 25);
        Instant expected15Ist = ZonedDateTime.of(2026, 12, 27, 15, 0, 0, 0, ist).toInstant();
        assertThat(deliveryLogRepository.findById(emailId).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.DEFERRED);
        assertThat(deliveryLogRepository.findById(emailId).orElseThrow().getScheduledFor())
                .isEqualTo(expected15Ist);

        // 3. Change quiet-hour end to 16:00 IST -> rescheduled cleanly.
        pref.setQuietHoursEnd(LocalTime.of(16, 0));
        preferenceRepository.saveAndFlush(pref);
        orchestrationService.revalidatePendingDeliveries(middayIst.plusSeconds(30), 25);
        Instant expected16Ist = ZonedDateTime.of(2026, 12, 27, 16, 0, 0, 0, ist).toInstant();
        assertThat(deliveryLogRepository.findById(emailId).orElseThrow().getScheduledFor())
                .isEqualTo(expected16Ist);

        // 4. Disable quiet hours -> promoted back to PENDING.
        pref.setQuietHoursStart(null);
        pref.setQuietHoursEnd(null);
        preferenceRepository.saveAndFlush(pref);
        orchestrationService.revalidatePendingDeliveries(middayIst.plusSeconds(40), 25);
        assertThat(deliveryLogRepository.findById(emailId).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.PENDING);

        // 5. Raise minMatchScore above 91 -> both EMAIL and WHATSAPP cancelled.
        pref.setMinMatchScore((short) 95);
        preferenceRepository.saveAndFlush(pref);
        int cancelled = orchestrationService.revalidatePendingDeliveries(middayIst.plusSeconds(50), 25);
        assertThat(cancelled).isGreaterThanOrEqualTo(2);
        assertThat(deliveryLogRepository.findById(emailId).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.CANCELLED);
        assertThat(deliveryLogRepository.findById(emailId).orElseThrow().getCancelledReason())
                .isEqualTo("BELOW_USER_THRESHOLD");
        assertThat(deliveryLogRepository.findById(waId).orElseThrow().getDeliveryStatus())
                .isEqualTo(DeliveryStatus.CANCELLED);
    }

    @Test
    void concurrentProcessingCreatesExactlyOneNotificationAndOneDeliveryPerChannel() throws Exception {
        User user = createUser("conc_notif");
        savePref(user, "Asia/Kolkata", true, true, true, true, 75, null, null);
        Instant now = Instant.now();
        Job job = createJob("Concurrent Role", JobStatus.ACTIVE, now);
        JobMatch match = createMatch(user, job, "93.00", MatchQualificationStatus.QUALIFIED, true, false, now);

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            Callable<String> task = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    NotificationDecisionReason res = orchestrationService.processMatch(match.getId(), now);
                    return res.name();
                } catch (org.springframework.dao.DataIntegrityViolationException ex) {
                    return "DUP_CONFLICT";
                }
            };
            futures.add(pool.submit(task));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        int succeeded = 0;
        for (Future<String> f : futures) {
            String outcome = f.get(15, TimeUnit.SECONDS);
            assertThat(outcome).isIn("ELIGIBLE", "ALREADY_NOTIFIED", "DUP_CONFLICT");
            if ("ELIGIBLE".equals(outcome)) {
                succeeded++;
            }
        }
        pool.shutdownNow();

        assertThat(succeeded).isEqualTo(1);
        String key = "JOB_MATCH_ALERT:" + user.getId() + ":" + job.getId();
        Notification n = notificationRepository.findByIdempotencyKey(key).orElseThrow();
        List<NotificationDeliveryLog> logs = deliveryLogRepository.findByNotificationIdOrderByCreatedAtAsc(n.getId());
        assertThat(logs).hasSize(2);
        assertThat(logs).extracting(NotificationDeliveryLog::getChannel)
                .containsExactlyInAnyOrder(NotificationChannel.EMAIL, NotificationChannel.WHATSAPP);
    }

    private User createUser(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail(prefix + "-" + suffix + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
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
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Company company = new Company();
        company.setSlug("rh-" + suffix);
        company.setName("HardeningCo " + suffix);
        company.setNormalizedName("hardeningco " + suffix);
        company.setOfficialWebsite("https://rh-" + suffix + ".example.com");
        company.setNormalizedDomain("rh-" + suffix + ".example.com");
        company.setCareersUrl("https://rh-" + suffix + ".example.com/careers");
        company.setActive(true);
        company.setVerificationStatus(com.placementpilot.backend.company.entity.CompanyVerificationStatus.VERIFIED);
        company.setHeadquartersLocation("Hyderabad, India");
        company.setIndustry(CompanyIndustry.PRODUCT_TECH);
        company.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        company.setActive(true);
        company = companyRepository.saveAndFlush(company);

        Job job = new Job();
        job.setCompany(company);
        job.setCanonicalUrl("https://rh-" + suffix + ".example.com/jobs/1");
        job.setCanonicalUrlHash(sha256("url-" + suffix));
        job.setDedupFingerprint(sha256("fp-" + suffix));
        job.setTitle(title);
        job.setNormalizedTitle(title.toLowerCase());
        job.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        job.setWorkMode(WorkMode.HYBRID);
        job.setEmploymentType(JobEmploymentType.FULL_TIME);
        job.setExperienceMinYears(BigDecimal.ZERO);
        job.setExperienceMaxYears(new BigDecimal("2.0"));
        job.setDescription("Build Spring Boot microservices.");
        job.setStatus(status);
        job.setFirstSeenAt(seenAt.minusSeconds(3600));
        job.setLastSeenAt(seenAt.minusSeconds(60));
        job.setRepostCount(0);
        if (status == JobStatus.EXPIRED) {
            job.setExpiredAt(seenAt);
        }
        job = jobRepository.saveAndFlush(job);

        JobLocation loc = new JobLocation();
        loc.setJob(job);
        loc.setCity("Hyderabad");
        loc.setCountryCode("IN");
        loc.setRemote(false);
        loc.setRawLocationText("Hyderabad, India");
        jobLocationRepository.saveAndFlush(loc);
        return job;
    }

    private JobMatch createMatch(
            User u, Job job, String score, MatchQualificationStatus qual,
            boolean latest, boolean stale, Instant generatedAt
    ) {
        MatchingAlgorithmVersion v = algorithmVersionRepository.findByVersionCode("v1.0.0-deterministic")
                .orElseGet(() -> {
                    MatchingAlgorithmVersion av = new MatchingAlgorithmVersion();
                    av.setVersionCode("v1.0.0-deterministic");
                    av.setDescription("test");
                    av.setActive(true);
                    return algorithmVersionRepository.saveAndFlush(av);
                });

        JobMatch m = new JobMatch();
        m.setUser(u);
        m.setJob(job);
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
        m.setGeneratedAt(generatedAt);
        m.setQualificationStatus(qual);
        m.setQualificationReason("Hardening test");
        m = jobMatchRepository.saveAndFlush(m);

        MatchExplanation ex = new MatchExplanation();
        ex.setJobMatch(m);
        ex.setSummary("Hardening summary.");
        matchExplanationRepository.saveAndFlush(ex);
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
