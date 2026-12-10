package com.placementpilot.backend.user.service;

import com.placementpilot.backend.auth.entity.RefreshToken;
import com.placementpilot.backend.auth.repository.RefreshTokenRepository;
import com.placementpilot.backend.config.JwtProperties;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.exception.InvalidTokenException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages high-entropy opaque refresh tokens, SHA-256 hash persistence,
 * pessimistic-locked rotation, family-based reuse detection, and revocation.
 */
@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final int TOKEN_BYTE_LENGTH = 32;

    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProperties jwtProperties;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository refreshTokenRepository, JwtProperties jwtProperties) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.jwtProperties = jwtProperties;
    }

    public record IssuedRefreshToken(String rawToken, RefreshToken entity) {
    }

    public record RotatedRefreshToken(User user, String rawToken) {
    }

    @Transactional
    public IssuedRefreshToken issueNewTokenFamily(User user, String deviceInfo) {
        return createToken(user, UUID.randomUUID(), deviceInfo, Instant.now());
    }

    @Transactional(noRollbackFor = InvalidTokenException.class)
    public RotatedRefreshToken rotateRefreshToken(String rawRefreshToken, String deviceInfo) {
        String tokenHash = sha256Hex(rawRefreshToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new InvalidTokenException("Invalid or expired refresh token."));

        Instant now = Instant.now();

        if (existing.isRevoked()) {
            // Reuse of a rotated/revoked token compromises the entire token family.
            refreshTokenRepository.revokeActiveByFamilyId(existing.getTokenFamilyId(), now);
            log.warn("Detected refresh token reuse for token family {}; active family tokens revoked.",
                    existing.getTokenFamilyId());
            throw new InvalidTokenException("Invalid or expired refresh token.");
        }

        if (existing.isExpired(now)) {
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            throw new InvalidTokenException("Invalid or expired refresh token.");
        }

        User user = existing.getUser();
        if (user.getAccountStatus() != AccountStatus.ACTIVE || user.getDeletedAt() != null) {
            refreshTokenRepository.revokeActiveByFamilyId(existing.getTokenFamilyId(), now);
            throw new InvalidTokenException("Invalid or expired refresh token.");
        }

        IssuedRefreshToken replacement = createToken(user, existing.getTokenFamilyId(), deviceInfo, now);
        existing.setRevokedAt(now);
        existing.setReplacedByToken(replacement.entity());
        refreshTokenRepository.save(existing);

        return new RotatedRefreshToken(user, replacement.rawToken());
    }

    @Transactional
    public void revokeToken(String rawRefreshToken, UUID authenticatedUserId, boolean isAdmin) {
        String tokenHash = sha256Hex(rawRefreshToken);
        Optional<RefreshToken> found = refreshTokenRepository.findByTokenHashForUpdate(tokenHash);
        if (found.isEmpty()) {
            return;
        }

        RefreshToken token = found.get();
        if (authenticatedUserId != null && !isAdmin && !token.getUser().getId().equals(authenticatedUserId)) {
            // Do not revoke another user's token and do not reveal its existence.
            log.warn("User {} attempted to revoke a refresh token owned by another account.", authenticatedUserId);
            return;
        }

        if (!token.isRevoked()) {
            token.setRevokedAt(Instant.now());
            refreshTokenRepository.save(token);
        }
    }

    @Transactional
    public int revokeAllUserTokens(UUID userId) {
        return refreshTokenRepository.revokeAllActiveByUserId(userId, Instant.now());
    }

    private IssuedRefreshToken createToken(User user, UUID familyId, String deviceInfo, Instant now) {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        secureRandom.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setTokenHash(sha256Hex(rawToken));
        entity.setTokenFamilyId(familyId);
        entity.setExpiresAt(now.plusMillis(jwtProperties.getRefreshExpirationMs()));
        entity.setDeviceInfo(truncateDeviceInfo(deviceInfo));

        RefreshToken saved = refreshTokenRepository.save(entity);
        return new IssuedRefreshToken(rawToken, saved);
    }

    public static String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private static String truncateDeviceInfo(String deviceInfo) {
        if (deviceInfo == null || deviceInfo.isBlank()) {
            return null;
        }
        String trimmed = deviceInfo.trim();
        return trimmed.length() <= 255 ? trimmed : trimmed.substring(0, 255);
    }
}
