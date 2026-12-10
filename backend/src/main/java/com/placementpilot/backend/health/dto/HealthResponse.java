package com.placementpilot.backend.health.dto;

import java.time.Instant;

/**
 * Response payload for the backend health-check endpoint.
 */
public record HealthResponse(
        String status,
        String service,
        String version,
        String profile,
        Instant timestamp
) {
}
