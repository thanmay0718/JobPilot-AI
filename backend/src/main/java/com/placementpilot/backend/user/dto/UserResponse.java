package com.placementpilot.backend.user.dto;

import com.placementpilot.backend.user.entity.AccountStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Safe user representation returned by authentication endpoints (never includes credentials).
 */
public record UserResponse(
        UUID id,
        String email,
        String fullName,
        AccountStatus accountStatus,
        boolean emailVerified,
        List<String> roles,
        Instant lastLoginAt,
        Instant createdAt
) {
}
