package com.placementpilot.backend.user;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.EmailVerificationTokenRepository;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.service.EmailVerificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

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

    @Test
    void supportsRequestCooldownSingleUseConfirmationAndMasksEmail() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail("tanmay-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(false);
        u = userRepository.saveAndFlush(u);

        assertThat(EmailVerificationService.maskEmail("tanmay@gmail.com")).isEqualTo("t*****@gmail.com");

        var req = verificationService.requestVerification(u.getId());
        assertThat(req.status()).isEqualTo("DELIVERY_DISABLED");
        assertThat(req.liveDeliveryEnabled()).isFalse();
        assertThat(req.maskedEmail()).isEqualTo("t*****@example.com");

        // Cooldown prevents immediate resend.
        UUID uid = u.getId();
        assertThatThrownBy(() -> verificationService.requestVerification(uid))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("wait");

        // Raw token issued internally is never stored in DB (only SHA-256 digest).
        String raw = verificationService.issueTokenForTestOrInternal(uid, Instant.now());
        String hash = EmailVerificationService.sha256Hex(raw);
        assertThat(tokenRepository.findByTokenHash(hash)).isPresent();
        assertThat(tokenRepository.findByTokenHash(raw)).isEmpty();

        // First confirmation verifies account.
        var confirm = verificationService.confirmVerification(raw);
        assertThat(confirm.verified()).isTrue();
        assertThat(confirm.alreadyVerified()).isFalse();
        assertThat(userRepository.findById(uid).orElseThrow().isEmailVerified()).isTrue();

        // Reusing the same token is rejected.
        assertThatThrownBy(() -> verificationService.confirmVerification(raw))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("already been used");

        // Requesting again after verification returns ALREADY_VERIFIED cleanly.
        var after = verificationService.requestVerification(uid);
        assertThat(after.status()).isEqualTo("ALREADY_VERIFIED");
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
