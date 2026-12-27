package com.placementpilot.backend.matching.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseResult;
import com.placementpilot.backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Immutable-by-convention candidate-job match snapshot; rescoring inserts a new row with isLatest=true.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "job_matches")
public class JobMatch extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "algorithm_version_id", nullable = false)
    private MatchingAlgorithmVersion algorithmVersion;

    @Column(name = "match_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal matchScore;

    @Column(name = "skill_match_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal skillMatchScore;

    @Column(name = "role_relevance_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal roleRelevanceScore;

    @Column(name = "confidence_level", nullable = false, length = 20)
    private String confidenceLevel = "LOW";

    @Column(name = "data_completeness_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal dataCompletenessScore = BigDecimal.ZERO;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resume_id")
    private Resume resume;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resume_parse_result_id")
    private ResumeParseResult resumeParseResult;

    @Column(name = "location_compatible", nullable = false)
    private boolean locationCompatible;

    @Column(name = "graduation_eligible", nullable = false)
    private boolean graduationEligible;

    @Column(name = "experience_compatible", nullable = false)
    private boolean experienceCompatible;

    @Column(name = "is_latest", nullable = false)
    private boolean latest = true;

    @Column(name = "is_stale", nullable = false)
    private boolean stale = false;

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt;

    @Column(name = "input_fingerprint", length = 64)
    private String inputFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(name = "qualification_status", length = 30)
    private MatchQualificationStatus qualificationStatus;

    @Column(name = "qualification_reason", length = 500)
    private String qualificationReason;
}
