package com.placementpilot.backend.notification.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.common.model.RoleCategory;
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
import com.placementpilot.backend.notification.email.GmailApiClient.GmailSendResult;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.entity.NotificationType;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.NotificationEligibilityService;
import com.placementpilot.backend.notification.service.NotificationOrchestrationService;
import com.placementpilot.backend.notification.service.NotificationService;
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
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class GmailDigestDeliveryIntegrationTest {

    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private MatchingAlgorithmVersionRepository algoRepository;
    @Autowired private JobMatchRepository jobMatchRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationDeliveryLogRepository deliveryLogRepository;
    @Autowired private NotificationPreferenceRepository preferenceRepository;
    @Autowired private NotificationEligibilityService eligibilityService;
    @Autowired private NotificationOrchestrationService orchestrationService;
    @Autowired private NotificationService notificationService;
    @Autowired private QuietHoursEvaluator quietHoursEvaluator;
    @Autowired private EmailTemplateRenderer templateRenderer;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PlatformTransactionManager txManager;

    @Test
    void digestServiceCapsToFiveHandlesAmbiguousAndEnforcesQuietHoursAndDailyCap() throws Exception {
        User user = createVerifiedUser();
        Company company = createVerifiedCompany();
        MatchingAlgorithmVersion algo = getOrCreateAlgo();

        // Create 7 pending job-alert email deliveries
        Instant baseTime = Instant.parse("2026-12-29T05:00:00Z"); // 10:30 AM IST
        for (int i = 0; i < 7; i++) {
            createPendingJobAlert(user, company, algo, 80 + i, baseTime.plusSeconds(i));
        }

        GmailApiClient mockClient = mock(GmailApiClient.class);
        when(mockClient.sendRawMessage(anyString()))
                .thenReturn(new GmailSendResult(GmailApiClient.SendOutcome.ACCEPTED, "msg-digest-1", null, null, null));

        GmailProperties props = new GmailProperties();
        props.setEnabled(true);
        props.setDryRun(false);
        props.setJobAlertEmailEnabled(true);
        props.setSenderAddress("noreply@example.com");
        props.setSenderName("JobPilot AI");
        props.setMaxOpeningsPerDigest(5);
        props.setMaxImmediatePerDay(2);
        props.setMaxDigestsPerDay(1);
        props.setRecipientAllowlist(List.of(user.getEmail()));

        GmailDigestDeliveryService digestService = new GmailDigestDeliveryService(
                props, deliveryLogRepository, preferenceRepository, userRepository,
                eligibilityService, quietHoursEvaluator, templateRenderer, mockClient,
                objectMapper, txManager, "http://localhost:5173"
        );

        // 1. Quiet hours block delivery
        NotificationPreference qh = new NotificationPreference();
        qh.setUser(user);
        qh.setTimezone("Asia/Kolkata");
        qh.setEmailEnabled(true);
        qh.setInAppEnabled(true);
        qh.setQuietHoursStart(LocalTime.of(22, 0));
        qh.setQuietHoursEnd(LocalTime.of(12, 0));
        qh.setMaxDigestsPerDay((short) 1);
        preferenceRepository.saveAndFlush(qh);

        var qhRes = digestService.processDigestForUser(user.getId(), baseTime);
        assertThat(qhRes.executed()).isFalse();
        assertThat(qhRes.reason()).isEqualTo("QUIET_HOURS");
        verify(mockClient, times(0)).sendRawMessage(anyString());

        // 2. Digest hour enforcement (local IST hour 06:30 < 09:00 -> DIGEST_NOT_DUE)
        Instant earlyMorningIst = Instant.parse("2026-12-29T01:00:00Z");
        qh.setQuietHoursStart(null);
        qh.setQuietHoursEnd(null);
        preferenceRepository.saveAndFlush(qh);
        var earlyRes = digestService.processDigestForUser(user.getId(), earlyMorningIst, true);
        assertThat(earlyRes.executed()).isFalse();
        assertThat(earlyRes.reason()).isEqualTo("DIGEST_NOT_DUE");
        verify(mockClient, times(0)).sendRawMessage(anyString());

        // 3. After digest hour -> sends exactly 1 digest containing top 5 openings (ranked by SQL score DESC)
        var sentRes = digestService.processDigestForUser(user.getId(), baseTime, true);
        assertThat(sentRes.executed()).isTrue();
        assertThat(sentRes.providerAccepted()).isTrue();
        assertThat(sentRes.includedInDigest()).isEqualTo(5);
        verify(mockClient, times(1)).sendRawMessage(anyString());

        // 4. Re-running hits daily distinct-digest cap (1 distinct providerMessageId >= maxDigestsPerDay=1)
        var capRes = digestService.processDigestForUser(user.getId(), baseTime.plusSeconds(60), true);
        assertThat(capRes.executed()).isFalse();
        assertThat(capRes.reason()).isEqualTo("DAILY_FREQUENCY_CAP_REACHED");
        verify(mockClient, times(1)).sendRawMessage(anyString());
    }

    @Test
    void reconcilePreviewAndInAppRecoveryCreateZeroEmailsAndPreventDuplicates() throws Exception {
        User user = createVerifiedUser();
        Company company = createVerifiedCompany();
        MatchingAlgorithmVersion algo = getOrCreateAlgo();
        Instant now = Instant.parse("2026-12-29T06:00:00Z");

        // Create 3 qualified matches with NO notification rows
        for (int i = 0; i < 3; i++) {
            String s = UUID.randomUUID().toString().substring(0, 8);
            Job j = new Job();
            j.setCompany(company);
            j.setCanonicalUrl("https://jobs.example.com/rec-" + s);
            j.setCanonicalUrlHash(UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""));
            j.setDedupFingerprint("fp-rec-" + s);
            j.setTitle("Software Engineer " + s);
            j.setNormalizedTitle("software engineer " + s);
            j.setDescription("Entry-level software engineering role with Java and Spring Boot.");
            j.setRoleCategory(RoleCategory.SDE_SOFTWARE_ENGINEER);
            j.setWorkMode(WorkMode.REMOTE);
            j.setEmploymentType(JobEmploymentType.FULL_TIME);
            j.setStatus(JobStatus.ACTIVE);
            j.setFirstSeenAt(now);
            j.setLastSeenAt(now);
            j = jobRepository.saveAndFlush(j);

            JobMatch m = new JobMatch();
            m.setUser(user);
            m.setJob(j);
            m.setAlgorithmVersion(algo);
            m.setMatchScore(BigDecimal.valueOf(85 + i));
            m.setSkillMatchScore(BigDecimal.valueOf(85 + i));
            m.setRoleRelevanceScore(BigDecimal.valueOf(100));
            m.setDataCompletenessScore(BigDecimal.valueOf(85));
            m.setConfidenceLevel("HIGH");
            m.setLatest(true);
            m.setStale(false);
            m.setGeneratedAt(now.plusSeconds(i));
            m.setQualificationStatus(MatchQualificationStatus.QUALIFIED);
            jobMatchRepository.saveAndFlush(m);
        }

        // Dry-run preview creates nothing
        var preview = orchestrationService.reconcileForUser(user.getId(), true, now, 50);
        assertThat(preview.dryRun()).isTrue();
        assertThat(preview.eligibleMissing()).isEqualTo(3);
        assertThat(preview.created()).isZero();
        assertThat(notificationRepository.countByUserIdAndInAppVisibleTrue(user.getId())).isZero();

        // Recovery creates 3 in-app notifications and ZERO email delivery logs
        var recovered = orchestrationService.reconcileForUser(user.getId(), false, now, 50);
        assertThat(recovered.created()).isEqualTo(3);
        assertThat(notificationRepository.countByUserIdAndInAppVisibleTrue(user.getId())).isEqualTo(3);
        assertThat(deliveryLogRepository.findPendingJobAlertEmailDeliveriesForUser(user.getId(), now, org.springframework.data.domain.PageRequest.of(0, 10))).isEmpty();

        // Second reconciliation is idempotent (0 created)
        var second = orchestrationService.reconcileForUser(user.getId(), false, now, 50);
        assertThat(second.inspected()).isZero();
        assertThat(second.created()).isZero();
    }

    @Test
    void summaryAggregatesAccuratelyAcrossMoreThan100Notifications() throws Exception {
        User user = createVerifiedUser();
        Company company = createVerifiedCompany();
        MatchingAlgorithmVersion algo = getOrCreateAlgo();

        Instant base = Instant.parse("2026-12-29T01:00:00Z");
        // Insert 125 notifications: 50 exceptional (92), 45 strong (84), 30 good (77)
        for (int i = 0; i < 125; i++) {
            int score = i < 50 ? 92 : i < 95 ? 84 : 77;
            createPendingJobAlert(user, company, algo, score, base.plusSeconds(i));
        }

        var summary = notificationService.getSummary(user.getId());
        assertThat(summary.totalVisible()).isEqualTo(125);
        assertThat(summary.exceptionalCount()).isEqualTo(50);
        assertThat(summary.strongCount()).isEqualTo(45);
        assertThat(summary.goodCount()).isEqualTo(30);
        assertThat(summary.topSpotlight()).isNotNull();
        assertThat(summary.topSpotlight().payload().matchScore()).isEqualByComparingTo("92");
    }

    private User createVerifiedUser() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail("digest-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        return userRepository.saveAndFlush(u);
    }

    private Company createVerifiedCompany() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug("dg-" + s);
        c.setName("DigestCo " + s);
        c.setNormalizedName("digestco " + s);
        c.setOfficialWebsite("https://dg-" + s + ".example.com");
        c.setNormalizedDomain("dg-" + s + ".example.com");
        c.setCareersUrl("https://dg-" + s + ".example.com/careers");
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

    private void createPendingJobAlert(User user, Company company, MatchingAlgorithmVersion algo, int score, Instant when) throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Job j = new Job();
        j.setCompany(company);
        j.setCanonicalUrl("https://jobs.example.com/" + s);
        j.setCanonicalUrlHash(UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""));
        j.setDedupFingerprint("fp-" + s);
        j.setTitle("Software Engineer " + s);
        j.setNormalizedTitle("software engineer " + s);
        j.setDescription("Entry-level software engineering role with Java, Spring Boot, and REST APIs.");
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
                company.getName(),
                j.getTitle(),
                "Remote",
                "REMOTE",
                "0–1 yrs",
                BigDecimal.valueOf(score),
                "HIGH",
                List.of("Java", "Spring Boot"),
                List.of("Docker"),
                List.of(),
                j.getCanonicalUrl(),
                when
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
        d.setDeliveryRoute("DIGEST");
        d.setDeliveryStatus(DeliveryStatus.PENDING);
        d.setIdempotencyKey(n.getIdempotencyKey() + ":EMAIL");
        deliveryLogRepository.saveAndFlush(d);
    }
}
