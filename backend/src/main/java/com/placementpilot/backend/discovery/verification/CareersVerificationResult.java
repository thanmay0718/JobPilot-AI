package com.placementpilot.backend.discovery.verification;

import com.placementpilot.backend.company.entity.CareersVerificationStatus;

import java.time.Instant;

/**
 * Outcome of verifying a company careers URL or source endpoint.
 */
public record CareersVerificationResult(
        CareersVerificationStatus status,
        String initialUrl,
        String finalUrl,
        Integer httpStatus,
        long responseDurationMs,
        String reason,
        String errorCategory,
        String bodySnippet,
        Instant checkedAt
) {
}
