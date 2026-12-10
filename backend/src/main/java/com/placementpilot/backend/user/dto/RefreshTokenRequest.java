package com.placementpilot.backend.user.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Refresh token rotation request payload.
 */
public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token is required")
        String refreshToken
) {
}
