package com.placementpilot.backend.matching.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Detailed AI rationale and skill-gap explanation for a JobMatch snapshot (1:1).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "match_explanations")
public class MatchExplanation extends BaseAuditEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_match_id", nullable = false, unique = true)
    private JobMatch jobMatch;

    @Column(name = "summary", nullable = false, columnDefinition = "TEXT")
    private String summary;

    @Column(name = "matched_skills_summary", columnDefinition = "TEXT")
    private String matchedSkillsSummary;

    @Column(name = "missing_skills_summary", columnDefinition = "TEXT")
    private String missingSkillsSummary;

    @Column(name = "eligibility_notes", columnDefinition = "TEXT")
    private String eligibilityNotes;

    @Column(name = "details_json", columnDefinition = "TEXT")
    private String detailsJson;
}
