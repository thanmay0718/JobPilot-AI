package com.placementpilot.backend.notification;

import com.placementpilot.backend.notification.email.EmailDeliveryWorkerService;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer.RenderedEmail;
import com.placementpilot.backend.notification.email.GmailProperties;
import com.placementpilot.backend.notification.email.LoginEmailTemplateRenderer;
import com.placementpilot.backend.notification.email.LoginEmailTemplateRenderer.LoginEmailPayload;
import com.placementpilot.backend.notification.email.LoginSecurityEmailProperties;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationType;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.notification.service.LoginSecurityNotificationService;
import com.placementpilot.backend.notification.service.LoginSecurityNotificationService.LoginSucceededEvent;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class LoginSecurityNotificationIntegrationTest {

    @Autowired private LoginSecurityNotificationService loginSecurityService;
    @Autowired private LoginSecurityEmailProperties loginEmailProperties;
    @Autowired private EmailDeliveryWorkerService emailWorker;
    @Autowired private GmailProperties gmailProperties;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationDeliveryLogRepository deliveryLogRepository;
    @Autowired private com.placementpilot.backend.notification.service.NotificationOrchestrationService orchestrationService;
    @Autowired private UserRepository userRepository;

    @Test
    void rendersCleanWhiteBackgroundHtmlWithoutSensitiveMetadataAndWritesPreview() throws Exception {
        LoginEmailTemplateRenderer renderer = new LoginEmailTemplateRenderer();
        Instant t = Instant.parse("2026-12-27T16:30:00Z");
        String maliciousUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/131.0 <script>alert(1)</script>";

        LoginEmailPayload payload = new LoginEmailPayload(
                "Aarav",
                t,
                "Asia/Kolkata",
                LoginEmailTemplateRenderer.deriveDeviceLabel(maliciousUa),
                LoginEmailTemplateRenderer.deriveBrowserLabel(maliciousUa),
                ""
        );

        RenderedEmail rendered = renderer.render(payload, "aarav@example.com", "noreply@jobpilot.local", "JobPilot AI");
        assertThat(rendered.subject()).isEqualTo("Successful sign-in to JobPilot AI");
        assertThat(rendered.htmlBody())
                .contains("You've successfully signed in", "Hello Aarav,", "Windows PC", "Google Chrome", "IST")
                .doesNotContain("<script>", "Mozilla/5.0", "tracking", "Manage account security");
        assertThat(rendered.plainTextBody())
                .contains("Hello Aarav,", "Windows PC", "Google Chrome");

        Path preview = Path.of("target/login-email-preview.html");
        Files.createDirectories(preview.getParent());
        Files.writeString(preview, rendered.htmlBody());
    }

    @Test
    void enqueuesOncePerLoginEventSkipsUnverifiedAndProcessesViaDryRunWithoutJobMatch() {
        User verified = createUser("sec_ver", true, AccountStatus.ACTIVE);
        User unverified = createUser("sec_unv", false, AccountStatus.ACTIVE);
        User disabled = createUser("sec_dis", true, AccountStatus.SUSPENDED);

        UUID event1 = UUID.randomUUID();
        UUID event2 = UUID.randomUUID();
        Instant now = Instant.now();

        boolean prevLoginEnabled = loginEmailProperties.isEnabled();
        boolean prevGmailEnabled = gmailProperties.isEnabled();
        boolean prevLoginGmail = gmailProperties.isLoginEmailEnabled();
        boolean prevDryRun = gmailProperties.isDryRun();
        List<String> prevAllowlist = gmailProperties.getRecipientAllowlist();
        try {
            loginEmailProperties.setEnabled(true);
            gmailProperties.setEnabled(true);
            gmailProperties.setLoginEmailEnabled(true);
            gmailProperties.setDryRun(true);
            gmailProperties.setRecipientAllowlist(List.of(verified.getEmail()));

            // Verified login creates notification + EMAIL delivery.
            assertThat(loginSecurityService.enqueueIfEligible(
                    new LoginSucceededEvent(event1, verified.getId(), "Aarav Mehta", now, "Mozilla/5.0 (iPhone) Safari/605"))).isTrue();
            // Duplicate processing of same eventId is idempotent.
            assertThat(loginSecurityService.enqueueIfEligible(
                    new LoginSucceededEvent(event1, verified.getId(), "Aarav Mehta", now, "Mozilla/5.0 (iPhone) Safari/605"))).isFalse();
            // Separate genuine login event gets its own notification.
            assertThat(loginSecurityService.enqueueIfEligible(
                    new LoginSucceededEvent(event2, verified.getId(), "Aarav Mehta", now.plusSeconds(60), "Mozilla/5.0 (Macintosh) Chrome/130"))).isTrue();

            // Unverified & suspended accounts are strictly skipped.
            assertThat(loginSecurityService.enqueueIfEligible(
                    new LoginSucceededEvent(UUID.randomUUID(), unverified.getId(), "NoVerify", now, "Chrome/130"))).isFalse();
            assertThat(loginSecurityService.enqueueIfEligible(
                    new LoginSucceededEvent(UUID.randomUUID(), disabled.getId(), "Suspended", now, "Chrome/130"))).isFalse();

            // Email-only: must NOT appear in visible in-app job alert feed.
            assertThat(notificationRepository.countByUserIdAndInAppVisibleTrueAndReadFalse(verified.getId())).isZero();

            String key1 = LoginSecurityNotificationService.IDEMPOTENCY_PREFIX + verified.getId() + ":" + event1;
            Notification n1 = notificationRepository.findByIdempotencyKey(key1).orElseThrow();
            assertThat(n1.getNotificationType()).isEqualTo(NotificationType.SYSTEM_ALERT);
            assertThat(n1.getJob()).isNull();
            assertThat(n1.getJobMatch()).isNull();
            assertThat(n1.isInAppVisible()).isFalse();

            NotificationDeliveryLog d1 = deliveryLogRepository
                    .findByNotificationIdAndChannel(n1.getId(), NotificationChannel.EMAIL).orElseThrow();
            assertThat(d1.getDeliveryStatus()).isEqualTo(DeliveryStatus.PENDING);

            // Revalidation cycle MUST NOT cancel login security emails as JOB_INACTIVE!
            orchestrationService.revalidatePendingDeliveries(now.plusSeconds(5), 50);
            assertThat(deliveryLogRepository.findById(d1.getId()).orElseThrow().getDeliveryStatus())
                    .isEqualTo(DeliveryStatus.PENDING);

            // Worker dry-run prepares security email without failing on missing job/match.
            var summary = emailWorker.runCycle(now.plusSeconds(10));
            assertThat(summary.prepared()).isGreaterThanOrEqualTo(2);
            assertThat(summary.accepted()).isZero();
        } finally {
            loginEmailProperties.setEnabled(prevLoginEnabled);
            gmailProperties.setEnabled(prevGmailEnabled);
            gmailProperties.setLoginEmailEnabled(prevLoginGmail);
            gmailProperties.setDryRun(prevDryRun);
            gmailProperties.setRecipientAllowlist(prevAllowlist);
        }
    }

    private User createUser(String prefix, boolean verified, AccountStatus status) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail(prefix + "-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(status);
        u.setEmailVerified(verified);
        if (verified) u.setEmailVerifiedAt(Instant.now());
        return userRepository.saveAndFlush(u);
    }
}
