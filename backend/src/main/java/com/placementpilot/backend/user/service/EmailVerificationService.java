package com.placementpilot.backend.user.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer.RenderedEmail;
import com.placementpilot.backend.notification.email.GmailApiClient;
import com.placementpilot.backend.notification.email.GmailApiClient.GmailSendResult;
import com.placementpilot.backend.notification.email.GmailApiClient.SendOutcome;
import com.placementpilot.backend.notification.email.GmailProperties;
import com.placementpilot.backend.notification.email.VerificationEmailTemplateRenderer;
import com.placementpilot.backend.notification.email.VerificationEmailTemplateRenderer.VerificationEmailPayload;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.EmailVerificationToken;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.EmailVerificationTokenRepository;
import com.placementpilot.backend.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * Cryptographically secure, single-use, expiring email verification workflow.
 * Stores ONLY the SHA-256 digest of the token, dispatches via Gmail using an
 * ephemeral in-memory token (never persisted plaintext or logged), uses URL
 * fragments ({@code #token=...}), and reports truthful delivery status.
 */
@Service
public class EmailVerificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);
    private static final Duration TOKEN_TTL = Duration.ofHours(24);
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmailVerificationTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final GmailProperties gmailProperties;
    private final GmailApiClient gmailApiClient;
    private final VerificationEmailTemplateRenderer templateRenderer = new VerificationEmailTemplateRenderer();
    private final String frontendBaseUrl;

    public EmailVerificationService(
            EmailVerificationTokenRepository tokenRepository,
            UserRepository userRepository,
            UserProfileRepository userProfileRepository,
            GmailProperties gmailProperties,
            GmailApiClient gmailApiClient,
            @Value("${app.frontend.base-url:http://localhost:5173}") String frontendBaseUrl
    ) {
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
        this.userProfileRepository = userProfileRepository;
        this.gmailProperties = gmailProperties;
        this.gmailApiClient = gmailApiClient;
        this.frontendBaseUrl = frontendBaseUrl == null || frontendBaseUrl.isBlank()
                ? "http://localhost:5173"
                : frontendBaseUrl.trim().replaceAll("/+$", "");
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

        boolean gmailEnabled = gmailProperties.isEnabled();
        boolean verifEnabled = gmailEnabled || gmailProperties.isVerificationEmailEnabled();
        boolean dryRun = gmailProperties.isDryRun();
        boolean liveDelivery = verifEnabled && !dryRun;

        // Avoid consuming cooldown or invalidating existing usable tokens when delivery is disabled.
        if (!verifEnabled) {
            return new VerificationRequestResult(
                    "DELIVERY_DISABLED",
                    masked,
                    false,
                    null,
                    "Verification email delivery is currently disabled (GMAIL_ENABLED=false and GMAIL_VERIFICATION_ENABLED=false). No verification email was sent to " + masked + "."
            );
        }

        if (liveDelivery && !gmailProperties.hasCredentialsConfigured()) {
            return new VerificationRequestResult(
                    "CREDENTIALS_MISSING",
                    masked,
                    false,
                    null,
                    "Gmail credentials are not fully configured in the environment. No verification email was sent to " + masked + "."
            );
        }

        if (liveDelivery && !isRecipientAllowed(user.getEmail())) {
            return new VerificationRequestResult(
                    "RECIPIENT_NOT_ALLOWLISTED",
                    masked,
                    false,
                    null,
                    "Live email delivery is restricted to allowlisted test recipients. No verification email was sent to " + masked + "."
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
        Instant expiresAt = now.plus(TOKEN_TTL);

        EmailVerificationToken entity = new EmailVerificationToken();
        entity.setUser(user);
        entity.setEmailSnapshot(user.getEmail());
        entity.setTokenHash(sha256Hex(rawToken));
        entity.setExpiresAt(expiresAt);
        tokenRepository.saveAndFlush(entity);

        String firstName = extractFirstName(userProfileRepository.findByUserId(userId)
                .map(UserProfile::getFullName).orElse(null));
        String verificationUrl = frontendBaseUrl + "/verify-email#token=" + rawToken;
        String senderAddr = gmailProperties.getSenderAddress().isBlank()
                ? "noreply@jobpilot.local"
                : gmailProperties.getSenderAddress();
        RenderedEmail rendered = templateRenderer.render(
                new VerificationEmailPayload(firstName, verificationUrl),
                user.getEmail(),
                senderAddr,
                gmailProperties.getSenderName()
        );

        if (dryRun) {
            log.info("Email verification dry-run prepared userId={}", userId);
            return new VerificationRequestResult(
                    "DRY_RUN_PREPARED",
                    masked,
                    false,
                    expiresAt,
                    "Verification email prepared in dry-run mode for " + masked + ". No real email was sent."
            );
        }

        GmailSendResult sendResult = gmailApiClient.sendRawMessage(rendered.base64UrlRawMime());
        if (sendResult.outcome() == SendOutcome.ACCEPTED) {
            log.info("Email verification accepted by Gmail userId={}", userId);
            return new VerificationRequestResult(
                    "GMAIL_ACCEPTED",
                    masked,
                    true,
                    expiresAt,
                    "Verification email submitted to Gmail for " + masked + ". Please check your inbox and spam folder."
            );
        }
        if (sendResult.outcome() == SendOutcome.AMBIGUOUS_OUTCOME) {
            log.warn("Email verification ambiguous outcome userId={}", userId);
            return new VerificationRequestResult(
                    "UNKNOWN_OUTCOME",
                    masked,
                    true,
                    expiresAt,
                    "The email provider did not confirm delivery for " + masked + ". Wait a moment before checking your inbox or requesting a new link."
            );
        }

        log.warn("Email verification send failed userId={} errorCode={}", userId, sendResult.errorCode());
        return new VerificationRequestResult(
                "DELIVERY_FAILED",
                masked,
                true,
                expiresAt,
                "Could not send the verification email to " + masked + ". Please try again shortly."
        );
    }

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

    private boolean isRecipientAllowed(String email) {
        var allowlist = gmailProperties.getRecipientAllowlist();
        if (allowlist == null || allowlist.isEmpty()) {
            return false; // Fail closed for live verification sends when allowlist is empty.
        }
        String norm = email.trim().toLowerCase(Locale.ROOT);
        return allowlist.stream()
                .filter(a -> a != null && !a.isBlank())
                .map(a -> a.trim().toLowerCase(Locale.ROOT))
                .anyMatch(norm::equals);
    }

    private static String extractFirstName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "there";
        String trimmed = fullName.trim();
        int sp = trimmed.indexOf(' ');
        return sp > 0 ? trimmed.substring(0, sp) : trimmed;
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
