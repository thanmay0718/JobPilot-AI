package com.placementpilot.backend.matching.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.job.entity.Job;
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

import java.time.Instant;
import java.util.UUID;

/**
 * Persistent idempotency, retry, and recovery state for automatic matching
 * of a single (user_id, job_id) pair.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "auto_match_evaluations")
public class AutoMatchEvaluation extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @Column(name = "input_fingerprint", nullable = false, length = 64)
    private String inputFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private AutoMatchEvaluationStatus status = AutoMatchEvaluationStatus.PENDING;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount = 0;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts = 3;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "locked_at")
    private Instant lockedAt;

    @Column(name = "last_error_code", length = 80)
    private String lastErrorCode;

    @Column(name = "last_error_summary", length = 500)
    private String lastErrorSummary;

    @Column(name = "skip_reason", length = 120)
    private String skipReason;

    @Column(name = "last_match_id")
    private UUID lastMatchId;

    @Column(name = "last_evaluated_at")
    private Instant lastEvaluatedAt;
}
