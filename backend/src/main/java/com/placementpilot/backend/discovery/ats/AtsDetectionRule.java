package com.placementpilot.backend.discovery.ats;

import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;

import java.net.URI;
import java.util.List;
import java.util.Optional;

/**
 * Extensible rule contract for detecting an ATS provider from URL, redirect, and response signals.
 */
public interface AtsDetectionRule {

    AtsPlatform provider();

    Optional<RuleMatch> evaluate(DetectionContext context);

    record DetectionContext(
            String initialUrl,
            String finalUrl,
            URI finalUri,
            String bodySnippet,
            CareersVerificationStatus verificationStatus
    ) {
    }

    record RuleMatch(
            AtsPlatform provider,
            String tenantIdentifier,
            int score,
            List<AtsDetectionEvidence> evidence
    ) {
    }
}
