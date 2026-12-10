package com.placementpilot.backend.discovery.ats;

import com.placementpilot.backend.company.entity.AtsConfidenceLevel;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import com.placementpilot.backend.discovery.verification.CareersUrlVerificationService;
import com.placementpilot.backend.discovery.verification.CareersVerificationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class AtsDetectionServiceTest {

    @Mock
    private CareersUrlVerificationService verificationService;

    private AtsDetectionService atsDetectionService;

    @BeforeEach
    void setUp() {
        List<AtsDetectionRule> rules = List.of(
                new StandardAtsRules.GreenhouseRule(),
                new StandardAtsRules.LeverRule(),
                new StandardAtsRules.AshbyRule(),
                new StandardAtsRules.WorkdayRule(),
                new StandardAtsRules.SmartRecruitersRule(),
                new StandardAtsRules.IcimsRule(),
                new StandardAtsRules.WorkableRule(),
                new StandardAtsRules.TaleoRule()
        );
        atsDetectionService = new AtsDetectionService(verificationService, rules);
    }

    @Test
    void detectsAllSupportedAtsProvidersWithTenantAndEvidence() {
        assertDetected("https://boards.greenhouse.io/razorpay", "boards.greenhouse.io", AtsPlatform.GREENHOUSE, "razorpay");
        assertDetected("https://jobs.lever.co/cred", "jobs.lever.co", AtsPlatform.LEVER, "cred");
        assertDetected("https://jobs.ashbyhq.com/linear", "jobs.ashbyhq.com", AtsPlatform.ASHBY, "linear");
        assertDetected("https://acme.wd5.myworkdayjobs.com/External", "myworkdayjobs.com", AtsPlatform.WORKDAY, "acme");
        assertDetected("https://jobs.smartrecruiters.com/Visa", "smartrecruiters.com", AtsPlatform.SMARTRECRUITERS, "Visa");
        assertDetected("https://careers-acme.icims.com/jobs", "icims.com", AtsPlatform.ICIMS, "careers-acme");
        assertDetected("https://apply.workable.com/acme", "apply.workable.com", AtsPlatform.WORKABLE, "acme");
        assertDetected("https://acme.taleo.net/careersection/ext", "taleo.net", AtsPlatform.TALEO, "acme");
    }

    @Test
    void classifiesVerifiedNonAtsPageAsCustom() {
        CareersVerificationResult verified = new CareersVerificationResult(
                CareersVerificationStatus.VERIFIED,
                "https://careers.example.com",
                "https://careers.example.com",
                200, 40, "OK", null, "<html>Join our engineering team - Careers</html>", Instant.now()
        );

        AtsDetectionResult result = atsDetectionService.evaluate(verified);

        assertThat(result.detectedProvider()).isEqualTo(AtsPlatform.CUSTOM);
        assertThat(result.confidence()).isEqualTo(AtsConfidenceLevel.MEDIUM);
        assertThat(result.verificationStatus()).isEqualTo(CareersVerificationStatus.VERIFIED);
    }

    @Test
    void classifiesUnavailablePageAsUnknownRequiringManualReview() {
        CareersVerificationResult unavailable = new CareersVerificationResult(
                CareersVerificationStatus.UNAVAILABLE,
                "https://careers.example.com",
                null,
                404, 20, "Not Found", "HTTP_404", "", Instant.now()
        );

        AtsDetectionResult result = atsDetectionService.evaluate(unavailable);

        assertThat(result.detectedProvider()).isEqualTo(AtsPlatform.UNKNOWN);
        assertThat(result.confidence()).isEqualTo(AtsConfidenceLevel.LOW);
        assertThat(result.verificationStatus()).isEqualTo(CareersVerificationStatus.REQUIRES_MANUAL_REVIEW);
    }

    @Test
    void marksBodyOnlyWeakSignalAsLowConfidenceAndNeverVerified() {
        CareersVerificationResult weak = new CareersVerificationResult(
                CareersVerificationStatus.VERIFIED,
                "https://careers.example.com",
                "https://careers.example.com",
                200, 30, "OK", null, "Powered by boards.greenhouse.io widget", Instant.now()
        );

        AtsDetectionResult result = atsDetectionService.evaluate(weak);

        assertThat(result.detectedProvider()).isEqualTo(AtsPlatform.GREENHOUSE);
        assertThat(result.confidence()).isEqualTo(AtsConfidenceLevel.LOW);
        assertThat(result.verificationStatus()).isEqualTo(CareersVerificationStatus.REQUIRES_MANUAL_REVIEW);
    }

    @Test
    void flagsConflictingEvidenceForManualReview() {
        CareersVerificationResult conflicting = new CareersVerificationResult(
                CareersVerificationStatus.VERIFIED,
                "https://boards.greenhouse.io/acme",
                "https://boards.greenhouse.io/acme",
                200, 30, "OK", null, "Also see jobs.lever.co/acme", Instant.now()
        );

        AtsDetectionResult result = atsDetectionService.evaluate(conflicting);

        assertThat(result.detectedProvider()).isEqualTo(AtsPlatform.UNKNOWN);
        assertThat(result.confidence()).isEqualTo(AtsConfidenceLevel.LOW);
        assertThat(result.verificationStatus()).isEqualTo(CareersVerificationStatus.REQUIRES_MANUAL_REVIEW);
        assertThat(result.notes()).contains("Conflicting ATS signals");
    }

    private void assertDetected(String url, String bodyMarker, AtsPlatform expected, String expectedTenant) {
        CareersVerificationResult verified = new CareersVerificationResult(
                CareersVerificationStatus.VERIFIED,
                url, url, 200, 25, "OK", null, "Careers portal " + bodyMarker, Instant.now()
        );
        AtsDetectionResult result = atsDetectionService.evaluate(verified);
        assertThat(result.detectedProvider()).isEqualTo(expected);
        assertThat(result.tenantIdentifier()).isEqualTo(expectedTenant);
        assertThat(result.confidence()).isEqualTo(AtsConfidenceLevel.HIGH);
        assertThat(result.evidence()).isNotEmpty();
    }
}
