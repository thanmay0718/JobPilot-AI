package com.placementpilot.backend.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Strongly-typed JWT configuration bound from {@code app.security.jwt.*}.
 * Fails startup clearly if the signing secret is missing or too short for HS256.
 */
@Component
@ConfigurationProperties(prefix = "app.security.jwt")
public class JwtProperties {

    private static final int MIN_SECRET_BYTES = 32;

    private String secret;
    private long expirationMs = 86_400_000L;
    private long refreshExpirationMs = 604_800_000L;
    private String issuer = "placementpilot-backend";
    private String audience = "placementpilot-api";

    @PostConstruct
    void validate() {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "JWT secret (app.security.jwt.secret / JWT_SECRET) must be configured."
            );
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT secret (app.security.jwt.secret / JWT_SECRET) must be at least 32 bytes for HS256."
            );
        }
        if (expirationMs <= 0) {
            throw new IllegalStateException("app.security.jwt.expiration-ms must be positive.");
        }
        if (refreshExpirationMs <= 0) {
            throw new IllegalStateException("app.security.jwt.refresh-expiration-ms must be positive.");
        }
    }

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    public void setExpirationMs(long expirationMs) {
        this.expirationMs = expirationMs;
    }

    public long getRefreshExpirationMs() {
        return refreshExpirationMs;
    }

    public void setRefreshExpirationMs(long refreshExpirationMs) {
        this.refreshExpirationMs = refreshExpirationMs;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }
}
