package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.job.entity.CollectionRunStatus;
import com.placementpilot.backend.job.entity.CollectionRunTrigger;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.repository.JobCollectionRunRepository;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Manages auditable {@link JobCollectionRun} lifecycle records.
 */
@Service
public class JobCollectionRunService {

    private final JobCollectionRunRepository runRepository;
    private final JobSourceRepository jobSourceRepository;

    public JobCollectionRunService(
            JobCollectionRunRepository runRepository,
            JobSourceRepository jobSourceRepository
    ) {
        this.runRepository = runRepository;
        this.jobSourceRepository = jobSourceRepository;
    }

    @Transactional
    public JobCollectionRun startRun(UUID jobSourceId, CollectionRunTrigger trigger, Instant startedAt) {
        JobSource source = jobSourceRepository.findById(jobSourceId)
                .orElseThrow(() -> new ResourceNotFoundException("JobSource not found: " + jobSourceId));
        JobCollectionRun run = new JobCollectionRun();
        run.setJobSource(source);
        run.setTriggerType(trigger);
        run.setStatus(CollectionRunStatus.RUNNING);
        run.setStartedAt(startedAt);
        return runRepository.save(run);
    }

    @Transactional
    public JobCollectionRun completeRun(
            UUID runId,
            CollectionRunStatus status,
            JobCollectionResult result,
            String errorCategory,
            String errorSummary,
            Instant finishedAt
    ) {
        JobCollectionRun run = runRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("JobCollectionRun not found: " + runId));
        run.setStatus(status);
        run.setFinishedAt(finishedAt);
        if (result != null) {
            run.setRecordsCollected(result.recordsCollected());
            run.setRecordsCreated(result.recordsCreated());
            run.setRecordsUpdated(result.recordsUpdated());
            run.setRecordsFailed(result.recordsFailed());
            run.setDuplicatesFlagged(result.duplicatesFlagged());
            run.setNewJobs(result.newJobs());
            run.setRepostedJobs(result.repostedJobs());
            run.setRecordsMarkedInactive(result.recordsMarkedInactive());
        }
        run.setErrorCategory(truncate(errorCategory, 60));
        run.setErrorSummary(truncate(errorSummary, 1000));
        return runRepository.save(run);
    }

    @Transactional(readOnly = true)
    public JobCollectionRun getRun(UUID runId) {
        return runRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("JobCollectionRun not found: " + runId));
    }

    @Transactional(readOnly = true)
    public Page<JobCollectionRun> listRuns(UUID sourceId, CollectionRunStatus status, Pageable pageable) {
        if (sourceId != null && status != null) {
            return runRepository.findByJobSourceIdAndStatusOrderByStartedAtDesc(sourceId, status, pageable);
        }
        if (sourceId != null) {
            return runRepository.findByJobSourceIdOrderByStartedAtDesc(sourceId, pageable);
        }
        if (status != null) {
            return runRepository.findByStatusOrderByStartedAtDesc(status, pageable);
        }
        return runRepository.findAllByOrderByStartedAtDesc(pageable);
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }
}
