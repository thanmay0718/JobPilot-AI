package com.placementpilot.backend.matching;

import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.dto.MatchDtos.FactorResultDto;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.service.MatchQualityEvaluator;
import com.placementpilot.backend.matching.service.MatchQualityEvaluator.QualificationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MatchQualityEvaluatorTest {

    private AutoMatchingProperties properties;
    private MatchQualityEvaluator evaluator;
    private Instant now;

    @BeforeEach
    void setUp() {
        properties = new AutoMatchingProperties();
        properties.setDefaultMinMatchScore(75);
        properties.setDefaultMinConfidence("MEDIUM");
        properties.setDefaultMinDataCompleteness(new BigDecimal("70.00"));
        evaluator = new MatchQualityEvaluator(properties);
        now = Instant.now();
    }

    private Job activeJob() {
        Job job = new Job();
        job.setStatus(JobStatus.ACTIVE);
        job.setFirstSeenAt(now.minusSeconds(3600));
        job.setLastSeenAt(now.minusSeconds(60));
        return job;
    }

    private JobMatch validMatch(String score, String completeness, String confidence) {
        JobMatch match = new JobMatch();
        match.setMatchScore(new BigDecimal(score));
        match.setDataCompletenessScore(new BigDecimal(completeness));
        match.setConfidenceLevel(confidence);
        match.setLatest(true);
        match.setStale(false);
        return match;
    }

    private List<FactorResultDto> knownSkillsFactor() {
        return List.of(new FactorResultDto("SKILLS", 55.0, "MATCHED", 90.0, "Matched skills."));
    }

    @Test
    void highScoreWithSufficientEvidenceQualifies() {
        QualificationResult res = evaluator.evaluate(
                validMatch("88.50", "100.00", "HIGH"),
                activeJob(),
                "MATCHED", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of(), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.QUALIFIED);
    }

    @Test
    void highScoreWithLowConfidenceDoesNotQualify() {
        QualificationResult res = evaluator.evaluate(
                validMatch("92.00", "75.00", "LOW"),
                activeJob(),
                "MATCHED", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of("RESUME_CONFIDENCE_LOW"), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.LOW_CONFIDENCE);
    }

    @Test
    void highScoreWithInsufficientCompletenessDoesNotQualify() {
        QualificationResult res = evaluator.evaluate(
                validMatch("90.00", "60.00", "MEDIUM"),
                activeJob(),
                "MATCHED", "UNKNOWN", "UNKNOWN",
                knownSkillsFactor(), List.of("JOB_LOCATION_UNSPECIFIED"), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.INSUFFICIENT_DATA);
    }

    @Test
    void hundredPercentMatchWithoutIdentifiableSkillsDoesNotQualify() {
        List<FactorResultDto> unknownSkills = List.of(
                new FactorResultDto("SKILLS", 55.0, "UNKNOWN", null, "No skills.")
        );
        QualificationResult res = evaluator.evaluate(
                validMatch("100.00", "45.00", "LOW"),
                activeJob(),
                "MATCHED", "MATCHED", "MATCHED",
                unknownSkills, List.of("CANDIDATE_SKILLS_UNSPECIFIED"), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.INSUFFICIENT_DATA);
    }

    @Test
    void explicitLocationMismatchDoesNotQualify() {
        QualificationResult res = evaluator.evaluate(
                validMatch("95.00", "100.00", "HIGH"),
                activeJob(),
                "MATCHED", "MISMATCH", "MATCHED",
                knownSkillsFactor(), List.of(), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.LOCATION_MISMATCH);
    }

    @Test
    void explicitExperienceMismatchDoesNotQualify() {
        QualificationResult res = evaluator.evaluate(
                validMatch("82.00", "100.00", "HIGH"),
                activeJob(),
                "MISMATCH", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of(), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.EXPERIENCE_MISMATCH);
    }

    @Test
    void explicitWorkModeMismatchDoesNotQualify() {
        QualificationResult res = evaluator.evaluate(
                validMatch("85.00", "100.00", "HIGH"),
                activeJob(),
                "MATCHED", "MATCHED", "MISMATCH",
                knownSkillsFactor(), List.of(), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.WORK_MODE_MISMATCH);
    }

    @Test
    void belowThresholdReturnsBelowThreshold() {
        QualificationResult res = evaluator.evaluate(
                validMatch("73.20", "100.00", "HIGH"),
                activeJob(),
                "MATCHED", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of(), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.BELOW_THRESHOLD);
    }

    @Test
    void userSpecificThresholdOverrideIsRespected() {
        QualificationResult belowUserThreshold = evaluator.evaluate(
                validMatch("80.00", "100.00", "HIGH"),
                activeJob(),
                "MATCHED", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of(), 85, now
        );
        assertThat(belowUserThreshold.status()).isEqualTo(MatchQualificationStatus.BELOW_THRESHOLD);

        QualificationResult meetsLowerUserThreshold = evaluator.evaluate(
                validMatch("70.00", "100.00", "HIGH"),
                activeJob(),
                "MATCHED", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of(), 65, now
        );
        assertThat(meetsLowerUserThreshold.status()).isEqualTo(MatchQualificationStatus.QUALIFIED);
    }

    @Test
    void unknownExperienceDoesNotCauseExperienceMismatch() {
        QualificationResult res = evaluator.evaluate(
                validMatch("90.00", "85.00", "HIGH"),
                activeJob(),
                "UNKNOWN", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of("CANDIDATE_EXPERIENCE_UNKNOWN"), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.QUALIFIED);
    }

    @Test
    void inactiveAndExpiredJobsAreRejected() {
        Job expired = activeJob();
        expired.markExpired(now.minusSeconds(60));
        QualificationResult res = evaluator.evaluate(
                validMatch("95.00", "100.00", "HIGH"),
                expired,
                "MATCHED", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of(), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.INACTIVE_JOB);

        Job staleSeen = activeJob();
        staleSeen.setLastSeenAt(now.minusSeconds(73 * 3600));
        QualificationResult res2 = evaluator.evaluate(
                validMatch("95.00", "100.00", "HIGH"),
                staleSeen,
                "MATCHED", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of(), null, now
        );
        assertThat(res2.status()).isEqualTo(MatchQualificationStatus.INACTIVE_JOB);
    }

    @Test
    void staleMatchIsRejected() {
        JobMatch stale = validMatch("95.00", "100.00", "HIGH");
        stale.setStale(true);
        QualificationResult res = evaluator.evaluate(
                stale,
                activeJob(),
                "MATCHED", "MATCHED", "MATCHED",
                knownSkillsFactor(), List.of(), null, now
        );
        assertThat(res.status()).isEqualTo(MatchQualificationStatus.STALE_MATCH);
    }
}
