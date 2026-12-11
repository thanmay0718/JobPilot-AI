package com.placementpilot.backend.job.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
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
 * Observability record for a single job collection execution against one job source.
 * Records per-run outcome, counters, and error classification; failed runs never
 * mutate canonical job lifecycle fields.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "job_collection_runs")
public class JobCollectionRun extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_source_id", nullable = false)
    private JobSource jobSource;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 20)
    private CollectionRunTrigger triggerType = CollectionRunTrigger.MANUAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CollectionRunStatus status = CollectionRunStatus.RUNNING;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "records_collected", nullable = false)
    private int recordsCollected = 0;

    @Column(name = "records_created", nullable = false)
    private int recordsCreated = 0;

    @Column(name = "records_updated", nullable = false)
    private int recordsUpdated = 0;

    @Column(name = "records_failed", nullable = false)
    private int recordsFailed = 0;

    @Column(name = "duplicates_flagged", nullable = false)
    private int duplicatesFlagged = 0;

    @Column(name = "new_jobs", nullable = false)
    private int newJobs = 0;

    @Column(name = "reposted_jobs", nullable = false)
    private int repostedJobs = 0;

    @Column(name = "records_marked_inactive", nullable = false)
    private int recordsMarkedInactive = 0;

    @Column(name = "error_category", length = 60)
    private String errorCategory;

    @Column(name = "error_summary", length = 1000)
    private String errorSummary;
}
