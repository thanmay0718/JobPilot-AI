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
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.entity.MatchingAlgorithmVersion;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import com.placementpilot.backend.matching.repository.MatchingAlgorithmVersionRepository;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceRequest;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationRunSummary;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.scheduler.NotificationOrchestrationScheduler;
import com.placementpilot.backend.notification.service.NotificationDecisionReason;
import com.placementpilot.backend.notification.service.NotificationOrchestrationService;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.security.CustomUserDetails;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationOrchestrationIntegrationTest {

    @Autowired
    private ApplicationContext applicationContext;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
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

    @Test
    void schedulerBeanIsDisabledByDefault() {
        assertThat(applicationContext.getBeansOfType(NotificationOrchestrationScheduler.class)).isEmpty();
    }

    @Test
    void qualifiedMatchCreatesNotificationAndRespectsChannelsAndPreventsDuplicatesOnRescore() {
        User u = createUser("notif1");
        savePref(u, "Asia/Kolkata", true, true, true, true, 75, null, null);
        Job job = createJob("Java Backend Developer", JobStatus.ACTIVE, 0);
        JobMatch match1 = createMatch(u, job, "92.00", MatchQualificationStatus.QUALIFIED, true, false, Instant.now());

        NotificationDecisionReason r1 = orchestrationService.processMatch(match1.getId(), Instant.now());
        assertThat(r1).isEqualTo(NotificationDecisionReason.ELIGIBLE);

        String key = "JOB_MATCH_ALERT:" + u.getId() + ":" + job.getId();
        Notification n = notificationRepository.findByIdempotencyKey(key).orElseThrow();
        assertThat(n.isInAppVisible()).isTrue();
        List<NotificationDeliveryLog> logs = deliveryLogRepository.findByNotificationIdOrderByCreatedAtAsc(n.getId());
        assertThat(logs).extracting(NotificationDeliveryLog::getChannel)
                .containsExactlyInAnyOrder(NotificationChannel.EMAIL, NotificationChannel.WHATSAPP);
        assertThat(logs).allMatch(l -> l.getDeliveryStatus() == DeliveryStatus.PENDING);

        // Repeat with same match -> ALREADY_NOTIFIED.
        assertThat(orchestrationService.processMatch(match1.getId(), Instant.now()))
                .isEqualTo(NotificationDecisionReason.ALREADY_NOTIFIED);

        // Simulate resume re-parse -> new JobMatch ID with different score for SAME job while
        // deliveries are still provably unsent (PENDING, attemptCount=0).
        // Task 1.15.2: recovers/refreshes the existing logical notification without creating duplicates!
        match1.setLatest(false);
        jobMatchRepository.saveAndFlush(match1);
        JobMatch match2 = createMatch(u, job, "96.00", MatchQualificationStatus.QUALIFIED, true, false, Instant.now().plusSeconds(30));
        assertThat(orchestrationService.processMatch(match2.getId(), Instant.now()))
                .isEqualTo(NotificationDecisionReason.ELIGIBLE);
        Notification refreshed = notificationRepository.findById(n.getId()).orElseThrow();
        assertThat(refreshed.getJobMatch().getId()).isEqualTo(match2.getId());
        assertThat(deliveryLogRepository.findByNotificationIdOrderByCreatedAtAsc(n.getId())).hasSize(2);
    }

    @Test
    void skipsUnqualifiedStaleExpiredInactiveAndAllChannelsDisabled() {
        User active = createUser("skip_active");
        savePref(active, "Asia/Kolkata", true, false, true, true, 75, null, null);
        Job activeJob = createJob("Java Dev", JobStatus.ACTIVE, 0);
        Job expiredJob = createJob("Expired Java Dev", JobStatus.EXPIRED, 0);

        JobMatch unqualified = createMatch(active, activeJob, "95.00", MatchQualificationStatus.LOW_CONFIDENCE, true, false, Instant.now());
        JobMatch stale = createMatch(active, activeJob, "90.00", MatchQualificationStatus.QUALIFIED, false, true, Instant.now());
        JobMatch expired = createMatch(active, expiredJob, "90.00", MatchQualificationStatus.QUALIFIED, true, false, Instant.now());

        assertThat(orchestrationService.processMatch(unqualified.getId(), Instant.now()))
                .isEqualTo(NotificationDecisionReason.MATCH_NOT_QUALIFIED);
        assertThat(orchestrationService.processMatch(stale.getId(), Instant.now()))
                .isEqualTo(NotificationDecisionReason.MATCH_NOT_LATEST);
        assertThat(orchestrationService.processMatch(expired.getId(), Instant.now()))
                .isEqualTo(NotificationDecisionReason.JOB_INACTIVE);

        User allOff = createUser("skip_off");
        savePref(allOff, "Asia/Kolkata", false, false, false, true, 75, null, null);
        JobMatch mOff = createMatch(allOff, activeJob, "95.00", MatchQualificationStatus.QUALIFIED, true, false, Instant.now());
        assertThat(orchestrationService.processMatch(mOff.getId(), Instant.now()))
                .isEqualTo(NotificationDecisionReason.CHANNEL_DISABLED);

        User inactive = createUser("skip_inactive");
        inactive.setAccountStatus(AccountStatus.SUSPENDED);
        userRepository.saveAndFlush(inactive);
        JobMatch mInactive = createMatch(inactive, activeJob, "95.00", MatchQualificationStatus.QUALIFIED, true, false, Instant.now());
        assertThat(orchestrationService.processMatch(mInactive.getId(), Instant.now()))
                .isEqualTo(NotificationDecisionReason.USER_INACTIVE);
    }

    @Test
    void quietHoursDefersExternalChannelsAndRevalidationCancelsDisabledChannel() {
        User u = createUser("qh_user");
        savePref(u, "Asia/Kolkata", true, true, true, true, 75, LocalTime.of(22, 0), LocalTime.of(7, 0));
        Job job = createJob("Quiet Hours Job", JobStatus.ACTIVE, 0);
        JobMatch match = createMatch(u, job, "92.00", MatchQualificationStatus.QUALIFIED, true, false, Instant.now());

        ZoneId ist = ZoneId.of("Asia/Kolkata");
        Instant nightIst = ZonedDateTime.of(2026, 12, 27, 23, 30, 0, 0, ist).toInstant();
        Instant expectedResume = ZonedDateTime.of(2026, 12, 28, 7, 0, 0, 0, ist).toInstant();
        job.setFirstSeenAt(nightIst.minusSeconds(3600));
        job.setLastSeenAt(nightIst.minusSeconds(60));
        jobRepository.saveAndFlush(job);

        assertThat(orchestrationService.processMatch(match.getId(), nightIst))
                .isEqualTo(NotificationDecisionReason.ELIGIBLE);

        String key = "JOB_MATCH_ALERT:" + u.getId() + ":" + job.getId();
        Notification n = notificationRepository.findByIdempotencyKey(key).orElseThrow();
        List<NotificationDeliveryLog> logs = deliveryLogRepository.findByNotificationIdOrderByCreatedAtAsc(n.getId());
        assertThat(logs).allMatch(l -> l.getDeliveryStatus() == DeliveryStatus.DEFERRED);
        assertThat(logs).allMatch(l -> expectedResume.equals(l.getScheduledFor()));

        // User disables WhatsApp before quiet hours end -> revalidation cancels WHATSAPP, promotes EMAIL!
        NotificationPreference pref = preferenceRepository.findByUserId(u.getId()).orElseThrow();
        pref.setWhatsappEnabled(false);
        preferenceRepository.saveAndFlush(pref);

        int cancelled = orchestrationService.revalidatePendingDeliveries(expectedResume.plusSeconds(60), 50);
        assertThat(cancelled).isGreaterThanOrEqualTo(1);

        NotificationDeliveryLog email = deliveryLogRepository
                .findByNotificationIdAndChannel(n.getId(), NotificationChannel.EMAIL).orElseThrow();
        NotificationDeliveryLog wa = deliveryLogRepository
                .findByNotificationIdAndChannel(n.getId(), NotificationChannel.WHATSAPP).orElseThrow();
        assertThat(email.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(email.getScheduledFor()).isNull();
        assertThat(wa.getDeliveryStatus()).isEqualTo(DeliveryStatus.CANCELLED);
        assertThat(wa.getCancelledReason()).isEqualTo("CHANNEL_DISABLED");
    }

    @Test
    void apiEndpointsEnforceAuthOwnershipValidationAndIdempotentReadState() throws Exception {
        User u1 = createUser("api_u1");
        User u2 = createUser("api_u2");
        CustomUserDetails p1 = new CustomUserDetails(u1, List.of("ROLE_USER"));
        CustomUserDetails p2 = new CustomUserDetails(u2, List.of("ROLE_USER"));

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());

        // Invalid timezone -> 400
        NotificationPreferenceRequest badTz = new NotificationPreferenceRequest(
                "Invalid/Zone", true, false, true, true, 75, null, null);
        mockMvc.perform(put("/api/v1/notifications/preferences")
                        .with(user(p1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badTz)))
                .andExpect(status().isBadRequest());

        // Valid preferences -> 200
        NotificationPreferenceRequest valid = new NotificationPreferenceRequest(
                "Asia/Kolkata", true, true, true, true, 80, LocalTime.of(22, 0), LocalTime.of(7, 0));
        mockMvc.perform(put("/api/v1/notifications/preferences")
                        .with(user(p1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(valid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minMatchScore").value(80))
                .andExpect(jsonPath("$.whatsappEnabled").value(true));

        Job job = createJob("API Test Java Role", JobStatus.ACTIVE, 0);
        JobMatch match = createMatch(u1, job, "91.00", MatchQualificationStatus.QUALIFIED, true, false, Instant.now());
        orchestrationService.processMatch(match.getId(), Instant.now());
        Notification n = notificationRepository
                .findByIdempotencyKey("JOB_MATCH_ALERT:" + u1.getId() + ":" + job.getId()).orElseThrow();

        // Owner sees unread count 1 and notification
        mockMvc.perform(get("/api/v1/notifications/unread-count").with(user(p1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        // Cross-user access -> 404
        mockMvc.perform(get("/api/v1/notifications/" + n.getId()).with(user(p2)))
                .andExpect(status().isNotFound());

        // Invalid UUID -> 400
        mockMvc.perform(get("/api/v1/notifications/not-a-uuid").with(user(p1)))
                .andExpect(status().isBadRequest());

        // Idempotent mark-as-read
        mockMvc.perform(patch("/api/v1/notifications/" + n.getId() + "/read").with(user(p1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(patch("/api/v1/notifications/" + n.getId() + "/read").with(user(p1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(get("/api/v1/notifications/unread-count").with(user(p1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        // Mark all read idempotent
        mockMvc.perform(patch("/api/v1/notifications/read-all").with(user(p1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.markedCount").value(0));
    }

    @Test
    void runCycleRespectsLookbackWindowAndReportsCounters() {
        User u = createUser("cycle_u");
        savePref(u, "Asia/Kolkata", true, false, true, true, 75, null, null);
        Job oldJob = createJob("Old Qualified Job", JobStatus.ACTIVE, 0);
        createMatch(u, oldJob, "90.00", MatchQualificationStatus.QUALIFIED, true, false, Instant.now().minusSeconds(48 * 3600));

        NotificationRunSummary summary = orchestrationService.runCycle(Instant.now());
        assertThat(summary).isNotNull();
        assertThat(notificationRepository.findByIdempotencyKey("JOB_MATCH_ALERT:" + u.getId() + ":" + oldJob.getId()))
                .isEmpty();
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

    private Job createJob(String title, JobStatus status, int repostCount) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Company company = new Company();
        company.setSlug("nc-" + suffix);
        company.setName("NotifCo " + suffix);
        company.setNormalizedName("notifco " + suffix);
        company.setOfficialWebsite("https://nc-" + suffix + ".example.com");
        company.setNormalizedDomain("nc-" + suffix + ".example.com");
        company.setCareersUrl("https://nc-" + suffix + ".example.com/careers");
        company.setActive(true);
        company.setVerificationStatus(com.placementpilot.backend.company.entity.CompanyVerificationStatus.VERIFIED);
        company.setHeadquartersLocation("Hyderabad, India");
        company.setIndustry(CompanyIndustry.PRODUCT_TECH);
        company.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        company.setActive(true);
        company = companyRepository.saveAndFlush(company);

        Instant now = Instant.now();
        Job job = new Job();
        job.setCompany(company);
        job.setCanonicalUrl("https://nc-" + suffix + ".example.com/jobs/1");
        job.setCanonicalUrlHash(sha256("url-" + suffix));
        job.setDedupFingerprint(sha256("fp-" + suffix));
        job.setTitle(title);
        job.setNormalizedTitle(title.toLowerCase());
        job.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        job.setWorkMode(WorkMode.HYBRID);
        job.setEmploymentType(JobEmploymentType.FULL_TIME);
        job.setExperienceMinYears(BigDecimal.ZERO);
        job.setExperienceMaxYears(new BigDecimal("2.0"));
        job.setDescription("Build Spring Boot APIs.");
        job.setStatus(status);
        job.setFirstSeenAt(now.minusSeconds(3600));
        job.setLastSeenAt(now.minusSeconds(60));
        job.setRepostCount(repostCount);
        if (status == JobStatus.EXPIRED) {
            job.setExpiredAt(now.minusSeconds(30));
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
        m.setQualificationReason("Test qualification");
        m = jobMatchRepository.saveAndFlush(m);

        MatchExplanation ex = new MatchExplanation();
        ex.setJobMatch(m);
        ex.setSummary("Strong match summary.");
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
