package com.placementpilot.backend.matching.service;

import com.placementpilot.backend.job.collection.normalization.RoleClassificationService;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService.RoleClassification;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService.RoleFamily;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.dto.MatchDtos.FactorResultDto;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic match quality evaluator separating raw match score from
 * suitability for future job alerts. Unknown factors are never silently
 * treated as confirmed mismatches.
 */
@Service
public class MatchQualityEvaluator {

    private final AutoMatchingProperties properties;
    private RoleClassificationService roleClassificationService;

    public MatchQualityEvaluator(AutoMatchingProperties properties) {
        this.properties = properties;
    }

    @Autowired(required = false)
    public void setRoleClassificationService(RoleClassificationService roleClassificationService) {
        this.roleClassificationService = roleClassificationService;
    }

    public QualificationResult evaluate(
            JobMatch match,
            Job job,
            String experienceFit,
            String locationFit,
            String workModeFit,
            List<FactorResultDto> factors,
            List<String> unknownData,
            Integer userMinScoreOverride,
            Instant now
    ) {
        if (job == null || job.getStatus() != JobStatus.ACTIVE || job.isEligibleForExpiration(now)) {
            return new QualificationResult(
                    MatchQualificationStatus.INACTIVE_JOB,
                    "Job is no longer active or has expired."
            );
        }

        if (match == null || !match.isLatest() || match.isStale()) {
            return new QualificationResult(
                    MatchQualificationStatus.STALE_MATCH,
                    "Match snapshot is stale or superseded by a newer evaluation."
            );
        }

        if ("MISMATCH".equalsIgnoreCase(locationFit)) {
            return new QualificationResult(
                    MatchQualificationStatus.LOCATION_MISMATCH,
                    "Job location is explicitly incompatible with candidate preferred locations."
            );
        }

        if ("MISMATCH".equalsIgnoreCase(workModeFit)) {
            return new QualificationResult(
                    MatchQualificationStatus.WORK_MODE_MISMATCH,
                    "Job work mode is explicitly incompatible with candidate work-mode preference."
            );
        }

        if ("MISMATCH".equalsIgnoreCase(experienceFit)) {
            return new QualificationResult(
                    MatchQualificationStatus.EXPERIENCE_MISMATCH,
                    "Candidate experience is explicitly incompatible with job requirement."
            );
        }

        if (roleClassificationService != null && job.getTitle() != null && !job.getTitle().isBlank()) {
            RoleClassification rc = roleClassificationService.classify(job.getTitle());
            if (rc.family() == RoleFamily.NON_ENGINEERING) {
                return new QualificationResult(
                        MatchQualificationStatus.INSUFFICIENT_DATA,
                        "Non-engineering role (" + rc.roleType() + ") does not match software engineering preferences."
                );
            }
            if (rc.family() == RoleFamily.ENGINEERING_MANAGEMENT) {
                return new QualificationResult(
                        MatchQualificationStatus.EXPERIENCE_MISMATCH,
                        "Engineering management/leadership role is not entry-level eligible."
                );
            }
            if (rc.family() == RoleFamily.TECHNICAL_CUSTOMER_FACING && rc.seniorOrLeadership()) {
                return new QualificationResult(
                        MatchQualificationStatus.EXPERIENCE_MISMATCH,
                        "Senior/founding customer-facing engineering role (" + rc.roleType() + ") is not entry-level eligible."
                );
            }
        }

        if (hasMissingSkillEvidence(factors, unknownData)) {
            return new QualificationResult(
                    MatchQualificationStatus.INSUFFICIENT_DATA,
                    "Meaningful candidate and job skill evidence is required for alert qualification."
            );
        }

        BigDecimal minCompleteness = properties.getDefaultMinDataCompleteness();
        BigDecimal completeness = match.getDataCompletenessScore() != null
                ? match.getDataCompletenessScore()
                : BigDecimal.ZERO;
        if (completeness.compareTo(minCompleteness) < 0) {
            return new QualificationResult(
                    MatchQualificationStatus.INSUFFICIENT_DATA,
                    "Data completeness (" + completeness + "%) is below minimum required (" + minCompleteness + "%)."
            );
        }

        int requiredConfRank = confidenceRank(properties.getDefaultMinConfidence());
        int actualConfRank = confidenceRank(match.getConfidenceLevel());
        if (actualConfRank < requiredConfRank) {
            return new QualificationResult(
                    MatchQualificationStatus.LOW_CONFIDENCE,
                    "Match confidence (" + match.getConfidenceLevel()
                            + ") is below minimum required (" + properties.getDefaultMinConfidence() + ")."
            );
        }

        BigDecimal effectiveMinScore = BigDecimal.valueOf(
                userMinScoreOverride != null && userMinScoreOverride >= 0
                        ? userMinScoreOverride
                        : properties.getDefaultMinMatchScore()
        );
        BigDecimal score = match.getMatchScore() != null ? match.getMatchScore() : BigDecimal.ZERO;
        if (score.compareTo(effectiveMinScore) < 0) {
            return new QualificationResult(
                    MatchQualificationStatus.BELOW_THRESHOLD,
                    "Match score (" + score + "%) is below minimum threshold (" + effectiveMinScore + "%)."
            );
        }

        return new QualificationResult(
                MatchQualificationStatus.QUALIFIED,
                "Match meets score (" + score + "% >= " + effectiveMinScore + "%), confidence ("
                        + match.getConfidenceLevel() + "), completeness (" + completeness
                        + "%), and compatibility requirements."
        );
    }

    private static boolean hasMissingSkillEvidence(List<FactorResultDto> factors, List<String> unknownData) {
        if (unknownData != null) {
            for (String code : unknownData) {
                if ("CANDIDATE_SKILLS_UNSPECIFIED".equalsIgnoreCase(code)
                        || "JOB_SKILLS_UNSPECIFIED".equalsIgnoreCase(code)) {
                    return true;
                }
            }
        }
        if (factors != null) {
            for (FactorResultDto f : factors) {
                if ("SKILLS".equalsIgnoreCase(f.factor())
                        && ("UNKNOWN".equalsIgnoreCase(f.status()) || f.score() == null)) {
                    return true;
                }
            }
        }
        return false;
    }

    static int confidenceRank(String level) {
        if (level == null) {
            return 0;
        }
        return switch (level.trim().toUpperCase(Locale.ROOT)) {
            case "HIGH" -> 3;
            case "MEDIUM" -> 2;
            case "LOW" -> 1;
            default -> 0;
        };
    }

    public record QualificationResult(
            MatchQualificationStatus status,
            String reason
    ) {
    }
}
