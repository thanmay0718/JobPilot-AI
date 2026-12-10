package com.placementpilot.backend.discovery.ats;

/**
 * Individual signal observed during ATS detection.
 */
public record AtsDetectionEvidence(
        String signalType,
        String detail,
        int weight
) {
}
