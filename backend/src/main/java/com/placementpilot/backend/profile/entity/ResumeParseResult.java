package com.placementpilot.backend.profile.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Structured resume parsing snapshot stored separately from candidate-entered profile tables.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "resume_parse_results")
public class ResumeParseResult extends BaseAuditEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "resume_id", nullable = false, unique = true)
    private Resume resume;

    @Column(name = "parser_version", nullable = false, length = 50)
    private String parserVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "parse_status", nullable = false, length = 30)
    private ResumeParseStatus parseStatus;

    @Column(name = "detected_format", nullable = false, length = 20)
    private String detectedFormat;

    @Column(name = "overall_confidence", length = 20)
    private String overallConfidence;

    @Column(name = "total_experience_months")
    private Integer totalExperienceMonths;

    @Column(name = "experience_duration_status", nullable = false, length = 20)
    private String experienceDurationStatus = "UNKNOWN";

    @Column(name = "parsed_payload_json", columnDefinition = "TEXT")
    private String parsedPayloadJson;

    @Column(name = "warnings_json", columnDefinition = "TEXT")
    private String warningsJson;

    @Column(name = "error_code", length = 60)
    private String errorCode;

    @Column(name = "error_summary", length = 500)
    private String errorSummary;

    @Column(name = "parsed_at", nullable = false)
    private Instant parsedAt;
}
