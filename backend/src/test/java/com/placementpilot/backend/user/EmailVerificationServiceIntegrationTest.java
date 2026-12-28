package com.placementpilot.backend.user;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer.RenderedEmail;
import com.placementpilot.backend.notification.email.GmailProperties;
import com.placementpilot.backend.notification.email.VerificationEmailTemplateRenderer;
import com.placementpilot.backend.notification.email.VerificationEmailTemplateRenderer.VerificationEmailPayload;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.EmailVerificationTokenRepository;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.service.EmailVerificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class EmailVerificationServiceIntegrationTest {

    @Autowired private EmailVerificationService verificationService;
    @Autowired private UserRepository userRepository;
    @Autowired private EmailVerificationTokenRepository tokenRepository;
    @Autowired private GmailProperties gmailProperties;

    @Test
    void disabledDeliveryDoesNotConsumeCooldownAndDryRunPreparesSafely() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail("tanmay-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(false);
        u = userRepository.saveAndFlush(u);
        UUID uid = u.getId();

        assertThat(EmailVerificationService.maskEmail("tanmay@gmail.com")).isEqualTo("t*****@gmail.com");

        boolean prevEnabled = gmailProperties.isEnabled();
        boolean prevVerifEnabled = gmailProperties.isVerificationEmailEnabled();
        boolean prevDryRun = gmailProperties.isDryRun();
        try {
            gmailProperties.setEnabled(false);
            gmailProperties.setVerificationEmailEnabled(false);
            var disabled1 = verificationService.requestVerification(uid);
            assertThat(disabled1.status()).isEqualTo("DELIVERY_DISABLED");
            assertThat(disabled1.liveDeliveryEnabled()).isFalse();
            // Calling again while disabled does NOT hit cooldown or create bogus tokens.
            var disabled2 = verificationService.requestVerification(uid);
            assertThat(disabled2.status()).isEqualTo("DELIVERY_DISABLED");

            // General Gmail switch ON must NOT override explicit verificationEmailEnabled=false
            gmailProperties.setEnabled(true);
            gmailProperties.setVerificationEmailEnabled(false);
            var stillDisabled = verificationService.requestVerification(uid);
            assertThat(stillDisabled.status()).isEqualTo("DELIVERY_DISABLED");

            gmailProperties.setEnabled(false);
            gmailProperties.setVerificationEmailEnabled(true);
            gmailProperties.setDryRun(true);
            var dryRun = verificationService.requestVerification(uid);
            assertThat(dryRun.status()).isEqualTo("DRY_RUN_PREPARED");
            assertThat(dryRun.liveDeliveryEnabled()).isFalse();
            assertThat(dryRun.expiresAt()).isNotNull();

            // Cooldown applies once a real token has been issued for delivery/dry-run.
            assertThatThrownBy(() -> verificationService.requestVerification(uid))
                    .isInstanceOf(BusinessValidationException.class)
                    .hasMessageContaining("wait");
        } finally {
            gmailProperties.setEnabled(prevEnabled);
            gmailProperties.setVerificationEmailEnabled(prevVerifEnabled);
            gmailProperties.setDryRun(prevDryRun);
        }

        // Single-use confirmation & digest-only storage.
        String raw = verificationService.issueTokenForTestOrInternal(uid, Instant.now());
        assertThat(tokenRepository.findByTokenHash(EmailVerificationService.sha256Hex(raw))).isPresent();
        assertThat(tokenRepository.findByTokenHash(raw)).isEmpty();

        var confirm = verificationService.confirmVerification(raw);
        assertThat(confirm.verified()).isTrue();
        assertThat(confirm.alreadyVerified()).isFalse();
        assertThat(userRepository.findById(uid).orElseThrow().isEmailVerified()).isTrue();

        assertThatThrownBy(() -> verificationService.confirmVerification(raw))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("already been used");

        assertThat(verificationService.requestVerification(uid).status()).isEqualTo("ALREADY_VERIFIED");

        // Generate synthetic HTML preview using a nonfunctional example link.
        VerificationEmailTemplateRenderer renderer = new VerificationEmailTemplateRenderer();
        RenderedEmail rendered = renderer.render(
                new VerificationEmailPayload("Aarav", "http://localhost:5173/verify-email#token=EXAMPLE_NONFUNCTIONAL_TOKEN"),
                "aarav@example.com", "noreply@jobpilot.local", "JobPilot AI");
        assertThat(rendered.htmlBody()).contains("Verify your email address", "#token=EXAMPLE_NONFUNCTIONAL_TOKEN");
        String decodedMime = new String(
                java.util.Base64.getUrlDecoder().decode(rendered.base64UrlRawMime()),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(decodedMime).contains("Subject: =?UTF-8?B?");
        Path preview = Path.of("target/verification-email-preview.html");
        Files.createDirectories(preview.getParent());
        Files.writeString(preview, rendered.htmlBody());
    }

    @Test
    void rejectsInvalidAndExpiredTokens() {
        assertThatThrownBy(() -> verificationService.confirmVerification("invalid-token-value"))
                .isInstanceOf(BusinessValidationException.class);

        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail("exp-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(false);
        u = userRepository.saveAndFlush(u);

        String raw = verificationService.issueTokenForTestOrInternal(u.getId(), Instant.now().minusSeconds(48 * 3600));
        assertThatThrownBy(() -> verificationService.confirmVerification(raw))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("expired");
    }
}
