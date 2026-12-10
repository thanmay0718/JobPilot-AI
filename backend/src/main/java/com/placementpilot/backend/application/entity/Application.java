package com.placementpilot.backend.application.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.matching.entity.JobMatch;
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

/**
 * Human-in-the-loop job application record (at most one per user and canonical job).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "applications")
public class Application extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_match_id")
    private JobMatch jobMatch;

    @Column(name = "application_url", nullable = false, length = 1000)
    private String applicationUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ApplicationStatus status = ApplicationStatus.PENDING_APPROVAL;

    @Column(name = "user_approved_at")
    private Instant userApprovedAt;

    @Column(name = "applied_at")
    private Instant appliedAt;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;
}
