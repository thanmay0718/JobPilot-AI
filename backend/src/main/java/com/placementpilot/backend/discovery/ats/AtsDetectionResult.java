package com.placementpilot.backend.discovery.ats;

import com.placementpilot.backend.company.entity.AtsConfidenceLevel;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;

import java.time.Instant;
import java.util.List;

/**
 * Result of running the modular ATS detection engine against a careers URL.
 */
public record AtsDetectionResult(
        AtsPlatform detectedProvider,
        String tenantIdentifier,
        AtsConfidenceLevel confidence,
        int confidenceScore,
        CareersVerificationStatus verificationStatus,
        String sourceUrl,
        String finalUrl,
        List<AtsDetectionEvidence> evidence,
        Instant detectedAt,
        String notes
) {
}
