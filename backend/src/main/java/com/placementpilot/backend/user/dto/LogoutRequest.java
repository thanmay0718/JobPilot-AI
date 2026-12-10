package com.placementpilot.backend.user.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Logout request payload revoking a submitted refresh token.
 */
public record LogoutRequest(
        @NotBlank(message = "Refresh token is required")
        String refreshToken
) {
}
