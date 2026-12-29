package com.placementpilot.backend.matching;

import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.dto.MatchDtos.FactorResultDto;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.service.MatchQualityEvaluator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MatchQualityEvaluatorThresholdTest {

    @Test
    void explicitZeroMinimumThresholdIsRespectedForValidZeroPercentScore() {
        AutoMatchingProperties props = new AutoMatchingProperties();
        props.setDefaultMinMatchScore(70);
        props.setDefaultMinConfidence("MEDIUM");
        props.setDefaultMinDataCompleteness(BigDecimal.valueOf(50));
        MatchQualityEvaluator evaluator = new MatchQualityEvaluator(props);

        Job job = new Job();
        job.setStatus(JobStatus.ACTIVE);

        JobMatch match = new JobMatch();
        match.setLatest(true);
        match.setStale(false);
        match.setMatchScore(BigDecimal.ZERO);
        match.setDataCompletenessScore(BigDecimal.valueOf(80));
        match.setConfidenceLevel("HIGH");

        List<FactorResultDto> factors = List.of(
                new FactorResultDto("SKILLS", 55.0, "MISMATCH", 0.0, "0/3 required skills matched.")
        );

        var withExplicitZero = evaluator.evaluate(
                match, job, "MATCHED", "MATCHED", "MATCHED", factors, List.of(), 0, Instant.now());
        assertThat(withExplicitZero.status()).isEqualTo(MatchQualificationStatus.QUALIFIED);

        var withNullOverride = evaluator.evaluate(
                match, job, "MATCHED", "MATCHED", "MATCHED", factors, List.of(), null, Instant.now());
        assertThat(withNullOverride.status()).isEqualTo(MatchQualificationStatus.BELOW_THRESHOLD);
    }

    @Test
    void belowThresholdStatusReturnedWhenScoreIsBelowConfiguredThreshold() {
        AutoMatchingProperties props = new AutoMatchingProperties();
        props.setDefaultMinMatchScore(60);
        props.setDefaultMinConfidence("MEDIUM");
        props.setDefaultMinDataCompleteness(BigDecimal.valueOf(50));
        MatchQualityEvaluator evaluator = new MatchQualityEvaluator(props);

        Job job = new Job();
        job.setStatus(JobStatus.ACTIVE);

        JobMatch match = new JobMatch();
        match.setLatest(true);
        match.setStale(false);
        match.setMatchScore(BigDecimal.valueOf(45.5));
        match.setDataCompletenessScore(BigDecimal.valueOf(80));
        match.setConfidenceLevel("HIGH");

        List<FactorResultDto> factors = List.of(
                new FactorResultDto("SKILLS", 55.0, "PARTIAL", 40.0, "1/2 required skills matched.")
        );

        var result = evaluator.evaluate(
                match, job, "MATCHED", "MATCHED", "MATCHED", factors, List.of(), 60, Instant.now());
        assertThat(result.status()).isEqualTo(MatchQualificationStatus.BELOW_THRESHOLD);
        assertThat(result.reason()).contains("45.5%").contains("60%");
    }
}
