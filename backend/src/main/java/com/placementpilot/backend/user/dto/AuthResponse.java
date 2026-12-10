package com.placementpilot.backend.user.dto;

/**
 * Authentication response containing JWT access token, opaque refresh token, and safe user info.
 */
public record AuthResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresInMs,
        UserResponse user
) {
    public AuthResponse(String accessToken, String refreshToken, long expiresInMs, UserResponse user) {
        this(accessToken, refreshToken, "Bearer", expiresInMs, user);
    }
}
