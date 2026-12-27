package com.placementpilot.backend.user.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.notification.email.GmailProperties;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.EmailVerificationToken;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.EmailVerificationTokenRepository;
import com.placementpilot.backend.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Cryptographically secure, single-use, expiring email verification workflow.
 * Stores ONLY the SHA-256 digest of the token, enforces resend cooldown,
 * invalidates obsolete tokens, and never logs raw verification tokens.
 */
@Service
public class EmailVerificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);
    private static final Duration TOKEN_TTL = Duration.ofHours(24);
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmailVerificationTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final GmailProperties gmailProperties;

    public EmailVerificationService(
            EmailVerificationTokenRepository tokenRepository,
            UserRepository userRepository,
            GmailProperties gmailProperties
    ) {
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
        this.gmailProperties = gmailProperties;
    }

    public record VerificationRequestResult(
            String status,
            String maskedEmail,
            boolean liveDeliveryEnabled,
            Instant expiresAt,
            String message
    ) {
    }

    public record VerificationConfirmResult(
            boolean verified,
            boolean alreadyVerified,
            String message
    ) {
    }

    @Transactional
    public VerificationRequestResult requestVerification(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        if (user.getAccountStatus() != AccountStatus.ACTIVE || user.getDeletedAt() != null) {
            throw new BusinessValidationException("Account is not active.");
        }
        String masked = maskEmail(user.getEmail());
        if (user.isEmailVerified()) {
            return new VerificationRequestResult(
                    "ALREADY_VERIFIED",
                    masked,
                    gmailProperties.isEnabled() && !gmailProperties.isDryRun(),
                    null,
                    "Your email address is already verified."
            );
        }

        Instant now = Instant.now();
        var latest = tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(userId);
        if (latest.isPresent() && latest.get().getCreatedAt() != null) {
            Instant nextAllowed = latest.get().getCreatedAt().plus(RESEND_COOLDOWN);
            if (now.isBefore(nextAllowed)) {
                long secs = Math.max(1, Duration.between(now, nextAllowed).getSeconds());
                throw new BusinessValidationException(
                        "Please wait " + secs + " seconds before requesting another verification link.");
            }
        }

        tokenRepository.invalidateActiveTokensForUser(userId, now);

        byte[] rawBytes = new byte[32];
        RANDOM.nextBytes(rawBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes);
        String hash = sha256Hex(rawToken);
        Instant expiresAt = now.plus(TOKEN_TTL);

        EmailVerificationToken entity = new EmailVerificationToken();
        entity.setUser(user);
        entity.setEmailSnapshot(user.getEmail());
        entity.setTokenHash(hash);
        entity.setExpiresAt(expiresAt);
        tokenRepository.saveAndFlush(entity);

        boolean liveEnabled = gmailProperties.isEnabled() && !gmailProperties.isDryRun();
        log.info("Email verification token issued userId={} liveDeliveryEnabled={}", userId, liveEnabled);

        if (liveEnabled) {
            return new VerificationRequestResult(
                    "PREPARED",
                    masked,
                    true,
                    expiresAt,
                    "A verification request has been prepared for " + masked + ". Delivery is handled by the mail worker."
            );
        }
        return new VerificationRequestResult(
                "DELIVERY_DISABLED",
                masked,
                false,
                expiresAt,
                "Verification token created for " + masked + ", but live email delivery is currently disabled in this environment (GMAIL_ENABLED=false / dry-run)."
        );
    }

    /**
     * Issues a verification token and returns the raw token strictly for internal/test
     * callers (never exposed over public REST responses).
     */
    @Transactional
    public String issueTokenForTestOrInternal(UUID userId, Instant now) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        tokenRepository.invalidateActiveTokensForUser(userId, now);
        byte[] rawBytes = new byte[32];
        RANDOM.nextBytes(rawBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes);
        EmailVerificationToken entity = new EmailVerificationToken();
        entity.setUser(user);
        entity.setEmailSnapshot(user.getEmail());
        entity.setTokenHash(sha256Hex(rawToken));
        entity.setExpiresAt(now.plus(TOKEN_TTL));
        tokenRepository.saveAndFlush(entity);
        return rawToken;
    }

    @Transactional
    public VerificationConfirmResult confirmVerification(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 200) {
            throw new BusinessValidationException("Invalid verification token.");
        }
        String hash = sha256Hex(rawToken.trim());
        EmailVerificationToken token = tokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new BusinessValidationException("Invalid or expired verification token."));

        Instant now = Instant.now();
        if (token.getUsedAt() != null) {
            throw new BusinessValidationException("This verification link has already been used.");
        }
        if (token.getInvalidatedAt() != null) {
            throw new BusinessValidationException("This verification link is no longer valid.");
        }
        if (token.getExpiresAt().isBefore(now)) {
            throw new BusinessValidationException("This verification link has expired. Please request a new one.");
        }

        User user = token.getUser();
        if (user.getAccountStatus() != AccountStatus.ACTIVE || user.getDeletedAt() != null) {
            throw new BusinessValidationException("Account is not active.");
        }
        if (!token.getEmailSnapshot().equalsIgnoreCase(user.getEmail())) {
            throw new BusinessValidationException("This verification link does not match the current email address.");
        }

        token.setUsedAt(now);
        tokenRepository.save(token);

        if (user.isEmailVerified()) {
            return new VerificationConfirmResult(true, true, "Your email address is already verified.");
        }

        user.setEmailVerified(true);
        user.setEmailVerifiedAt(now);
        userRepository.save(user);
        tokenRepository.invalidateActiveTokensForUser(user.getId(), now);

        log.info("Email address verified successfully userId={}", user.getId());
        return new VerificationConfirmResult(true, false, "Your email address has been verified.");
    }

    public static String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return "***";
        }
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        String domain = email.substring(at);
        if (local.length() <= 1) {
            return "*" + domain;
        }
        return local.charAt(0) + "*****" + domain;
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
