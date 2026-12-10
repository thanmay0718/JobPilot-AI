package com.placementpilot.backend;

import com.placementpilot.backend.config.JwtProperties;
import com.placementpilot.backend.user.security.JwtService;
import com.placementpilot.backend.user.service.PasswordService;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for BCrypt password hashing and JWT generation/validation security controls.
 */
class JwtAndPasswordUnitTest {

    private static final String VALID_SECRET = "unit-test-jwt-secret-key-at-least-32-bytes-long";

    @Test
    void passwordServiceHashesWithBcryptAndVerifies() {
        PasswordService passwordService = new PasswordService(new BCryptPasswordEncoder(10));
        String raw = "StrongPassword123!";
        String hash = passwordService.hash(raw);

        assertThat(hash).isNotEqualTo(raw);
        assertThat(hash).startsWith("$2");
        assertThat(passwordService.matches(raw, hash)).isTrue();
        assertThat(passwordService.matches("WrongPassword123!", hash)).isFalse();
    }

    @Test
    void jwtServiceGeneratesAndValidatesTokenAndRejectsTamperedOrUnsignedTokens() {
        JwtProperties props = new JwtProperties();
        props.setSecret(VALID_SECRET);
        props.setExpirationMs(60_000L);
        props.setRefreshExpirationMs(600_000L);
        props.setIssuer("placementpilot-test");
        props.setAudience("placementpilot-api");

        JwtService jwtService = new JwtService(props);
        UUID userId = UUID.randomUUID();
        String token = jwtService.generateAccessToken(userId, List.of("USER"));

        assertThat(jwtService.extractValidUserId(token)).isEqualTo(userId);

        // Tampered payload/signature rejected
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThatThrownBy(() -> jwtService.extractValidUserId(tampered))
                .isInstanceOf(JwtException.class);

        // Unsigned alg=none JWT rejected
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("{\"sub\":\"" + userId + "\",\"iss\":\"placementpilot-test\"}").getBytes(StandardCharsets.UTF_8));
        String unsignedToken = header + "." + payload + ".";
        assertThatThrownBy(() -> jwtService.extractValidUserId(unsignedToken))
                .isInstanceOf(JwtException.class);

        // Expired token rejected
        JwtProperties expiredProps = new JwtProperties();
        expiredProps.setSecret(VALID_SECRET);
        expiredProps.setExpirationMs(1L);
        expiredProps.setIssuer("placementpilot-test");
        expiredProps.setAudience("placementpilot-api");
        JwtService expiredService = new JwtService(expiredProps);
        String expiredToken = Jwts.builder()
                .subject(userId.toString())
                .issuer("placementpilot-test")
                .audience().add("placementpilot-api").and()
                .expiration(new java.util.Date(System.currentTimeMillis() - 10_000))
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(VALID_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertThatThrownBy(() -> expiredService.extractValidUserId(expiredToken))
                .isInstanceOf(JwtException.class);
    }
}
