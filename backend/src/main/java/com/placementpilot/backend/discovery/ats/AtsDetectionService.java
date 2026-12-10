package com.placementpilot.backend.discovery.ats;

import com.placementpilot.backend.company.entity.AtsConfidenceLevel;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import com.placementpilot.backend.discovery.verification.CareersUrlVerificationService;
import com.placementpilot.backend.discovery.verification.CareersVerificationResult;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Modular ATS detection engine combining safe URL verification with extensible provider rules.
 */
@Service
public class AtsDetectionService {

    private final CareersUrlVerificationService verificationService;
    private final List<AtsDetectionRule> rules;

    public AtsDetectionService(
            CareersUrlVerificationService verificationService,
            List<AtsDetectionRule> rules
    ) {
        this.verificationService = verificationService;
        this.rules = rules;
    }

    public AtsDetectionResult detect(String sourceUrl) {
        CareersVerificationResult verification = verificationService.verify(sourceUrl);
        return evaluate(verification);
    }

    public AtsDetectionResult evaluate(CareersVerificationResult verification) {
        Instant now = Instant.now();
        String targetUrl = verification.finalUrl() != null ? verification.finalUrl() : verification.initialUrl();
        URI finalUri = safeParseUri(targetUrl);

        AtsDetectionRule.DetectionContext context = new AtsDetectionRule.DetectionContext(
                verification.initialUrl(),
                verification.finalUrl(),
                finalUri,
                verification.bodySnippet(),
                verification.status()
        );

        List<AtsDetectionRule.RuleMatch> matches = rules.stream()
                .map(rule -> rule.evaluate(context))
                .flatMap(Optional::stream)
                .sorted(Comparator.comparingInt(AtsDetectionRule.RuleMatch::score).reversed())
                .toList();

        if (matches.size() > 1) {
            List<AtsDetectionEvidence> combinedEvidence = matches.stream()
                    .flatMap(m -> m.evidence().stream())
                    .toList();
            return new AtsDetectionResult(
                    AtsPlatform.UNKNOWN,
                    null,
                    AtsConfidenceLevel.LOW,
                    30,
                    CareersVerificationStatus.REQUIRES_MANUAL_REVIEW,
                    verification.initialUrl(),
                    verification.finalUrl(),
                    combinedEvidence,
                    now,
                    "Conflicting ATS signals detected across multiple providers; manual review required."
            );
        }

        if (matches.size() == 1) {
            AtsDetectionRule.RuleMatch match = matches.get(0);
            AtsConfidenceLevel confidence = toConfidenceLevel(match.score());
            CareersVerificationStatus effectiveStatus = resolveVerificationStatus(verification.status(), confidence);
            return new AtsDetectionResult(
                    match.provider(),
                    match.tenantIdentifier(),
                    confidence,
                    match.score(),
                    effectiveStatus,
                    verification.initialUrl(),
                    verification.finalUrl(),
                    match.evidence(),
                    now,
                    verification.reason()
            );
        }

        if (verification.status() == CareersVerificationStatus.VERIFIED
                || verification.status() == CareersVerificationStatus.REDIRECTED) {
            return new AtsDetectionResult(
                    AtsPlatform.CUSTOM,
                    null,
                    AtsConfidenceLevel.MEDIUM,
                    60,
                    verification.status(),
                    verification.initialUrl(),
                    verification.finalUrl(),
                    List.of(new AtsDetectionEvidence("CUSTOM_CAREERS_PAGE", "Verified non-ATS careers page", 60)),
                    now,
                    "No standard ATS matched; classified as CUSTOM careers page."
            );
        }

        return new AtsDetectionResult(
                AtsPlatform.UNKNOWN,
                null,
                AtsConfidenceLevel.LOW,
                10,
                CareersVerificationStatus.REQUIRES_MANUAL_REVIEW,
                verification.initialUrl(),
                verification.finalUrl(),
                List.of(new AtsDetectionEvidence("NO_ATS_SIGNAL", verification.reason() != null ? verification.reason() : "No reliable ATS signals", 10)),
                now,
                "Unable to verify or classify ATS provider; manual review required."
        );
    }

    private static AtsConfidenceLevel toConfidenceLevel(int score) {
        if (score >= 80) {
            return AtsConfidenceLevel.HIGH;
        }
        if (score >= 50) {
            return AtsConfidenceLevel.MEDIUM;
        }
        return AtsConfidenceLevel.LOW;
    }

    private static CareersVerificationStatus resolveVerificationStatus(
            CareersVerificationStatus httpStatus,
            AtsConfidenceLevel confidence
    ) {
        if (confidence == AtsConfidenceLevel.LOW) {
            return CareersVerificationStatus.REQUIRES_MANUAL_REVIEW;
        }
        return httpStatus;
    }

    private static URI safeParseUri(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return URI.create(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
