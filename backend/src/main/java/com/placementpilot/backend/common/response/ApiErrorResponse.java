package com.placementpilot.backend.common.response;

import java.time.Instant;
import java.util.List;

/**
 * Standard API error envelope aligned with docs/API_DOCUMENTATION.md.
 */
public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        List<String> details
) {
}
