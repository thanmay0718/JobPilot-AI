package com.placementpilot.backend.notification;

import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.NotificationDecisionReason;
import com.placementpilot.backend.notification.service.NotificationEligibilityService;
import com.placementpilot.backend.notification.service.NotificationPriorityPolicy;
import com.placementpilot.backend.notification.service.NotificationPriorityPolicy.PriorityBand;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NotificationPolicyAndDigestTest {

    @Test
    void priorityPolicyMapsScoreBandsAndHonorsExplicitThreshold() {
        NotificationPriorityPolicy policy = new NotificationPriorityPolicy();
        assertThat(policy.classify(BigDecimal.valueOf(94), 75)).isEqualTo(PriorityBand.EXCEPTIONAL);
        assertThat(policy.classify(BigDecimal.valueOf(85), 75)).isEqualTo(PriorityBand.STRONG);
        assertThat(policy.classify(BigDecimal.valueOf(76), 75)).isEqualTo(PriorityBand.GOOD);
        assertThat(policy.classify(BigDecimal.valueOf(74.9), 75)).isEqualTo(PriorityBand.BELOW_ALERT_THRESHOLD);
        assertThat(policy.classify(BigDecimal.ZERO, 0)).isEqualTo(PriorityBand.GOOD);
    }

    @Test
    void eligibilityRejectsUnverifiedCompanyInvalidUrlUnparsedResumeNonEngineeringAndAlreadyApplied() {
        NotificationRepository notifRepo = mock(NotificationRepository.class);
        JobPreferenceRepository prefRepo = mock(JobPreferenceRepository.class);
        ApplicationRepository appRepo = mock(ApplicationRepository.class);
        AutoMatchingProperties props = new AutoMatchingProperties();
        props.setDefaultMinMatchScore(75);

        NotificationEligibilityService svc = new NotificationEligibilityService(notifRepo, prefRepo, props);
        svc.setExtendedDependencies(appRepo, new RoleClassificationService());

        User user = new User();
        user.setId(UUID.randomUUID());
        user.setAccountStatus(AccountStatus.ACTIVE);

        Company unverified = new Company();
        unverified.setActive(true);
        unverified.setVerificationStatus(CompanyVerificationStatus.PENDING_VERIFICATION);

        Job job = new Job();
        job.setId(UUID.randomUUID());
        job.setCompany(unverified);
        job.setTitle("Java Backend Developer");
        job.setStatus(JobStatus.ACTIVE);
        job.setCanonicalUrl("https://jobs.example.com/1");

        JobMatch match = new JobMatch();
        match.setLatest(true);
        match.setStale(false);
        match.setMatchScore(BigDecimal.valueOf(90));
        match.setQualificationStatus(MatchQualificationStatus.QUALIFIED);

        // Unverified company
        assertThat(svc.evaluate(match, user, job, null, Instant.now()).reason())
                .isEqualTo(NotificationDecisionReason.COMPANY_UNVERIFIED);

        // Fix company, break URL
        unverified.setVerificationStatus(CompanyVerificationStatus.VERIFIED);
        job.setCanonicalUrl("javascript:alert(1)");
        assertThat(svc.evaluate(match, user, job, null, Instant.now()).reason())
                .isEqualTo(NotificationDecisionReason.INVALID_JOB_URL);

        // Fix URL, unparsed resume
        job.setCanonicalUrl("https://jobs.example.com/1");
        Resume unparsed = new Resume();
        unparsed.setParseStatus(ResumeParseStatus.FAILED);
        match.setResume(unparsed);
        assertThat(svc.evaluate(match, user, job, null, Instant.now()).reason())
                .isEqualTo(NotificationDecisionReason.RESUME_NOT_PARSED);

        // Fix resume, non-engineering title
        unparsed.setParseStatus(ResumeParseStatus.PARSED);
        job.setTitle("Enterprise Account Executive");
        assertThat(svc.evaluate(match, user, job, null, Instant.now()).reason())
                .isEqualTo(NotificationDecisionReason.ROLE_OR_ELIGIBILITY_MISMATCH);

        // Fix title, already applied
        job.setTitle("Java Backend Developer");
        when(appRepo.existsByUserIdAndJobId(user.getId(), job.getId())).thenReturn(true);
        assertThat(svc.evaluate(match, user, job, null, Instant.now()).reason())
                .isEqualTo(NotificationDecisionReason.ALREADY_APPLIED);

        // Not applied -> eligible
        when(appRepo.existsByUserIdAndJobId(any(), any())).thenReturn(false);
        assertThat(svc.evaluate(match, user, job, null, Instant.now()).eligible()).isTrue();
    }

    @Test
    void digestRendererSkipsEmptyListEscapesHtmlAndWritesSafeLocalPreview() throws Exception {
        EmailTemplateRenderer renderer = new EmailTemplateRenderer();
        assertThat(renderer.renderDigest(List.of(), "test@example.com", "sender@example.com", "JobPilot AI", "http://localhost:5173"))
                .isEmpty();

        List<NotificationPayload> items = List.of(
                new NotificationPayload(
                        "Commure",
                        "Software Engineer (India)",
                        "Hyderabad, Remote",
                        "REMOTE",
                        "0–2 yrs",
                        BigDecimal.valueOf(89.2),
                        "HIGH",
                        List.of("JavaScript", "Python", "React", "SQL"),
                        List.of("System Design"),
                        List.of(),
                        "https://jobs.ashbyhq.com/Commure/example-1",
                        Instant.now()
                ),
                new NotificationPayload(
                        "Acme <script>",
                        "Java Backend Developer",
                        "Bengaluru",
                        "HYBRID",
                        "0–1 yrs",
                        BigDecimal.valueOf(94),
                        "HIGH",
                        List.of("Java", "Spring Boot", "PostgreSQL"),
                        List.of("Docker"),
                        List.of("Kubernetes"),
                        "https://boards.greenhouse.io/acme/jobs/123",
                        Instant.now()
                )
        );

        var renderedOpt = renderer.renderDigest(
                items,
                "candidate@example.com",
                "noreply@example.com",
                "JobPilot AI",
                "http://localhost:5173"
        );
        assertThat(renderedOpt).isPresent();
        var rendered = renderedOpt.get();
        assertThat(rendered.subject()).contains("Your 2 best job matches today");
        assertThat(rendered.htmlBody()).doesNotContain("<script>");
        assertThat(rendered.htmlBody()).contains("&lt;script&gt;");
        assertThat(rendered.htmlBody()).contains("89.2% match");
        assertThat(rendered.plainTextBody()).contains("Java Backend Developer");

        Path previewPath = Path.of("target", "digest-email-preview.html");
        Files.createDirectories(previewPath.getParent());
        Files.writeString(previewPath, rendered.htmlBody(), StandardCharsets.UTF_8);
        assertThat(Files.exists(previewPath)).isTrue();
    }
}
