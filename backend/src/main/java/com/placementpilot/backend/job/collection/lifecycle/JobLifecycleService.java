package com.placementpilot.backend.job.collection.lifecycle;

import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.repository.JobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Controlled canonical job lifecycle service enforcing the approved 72-hour staleness
 * expiration policy. Expiration runs independently of provider collection so failed,
 * timed-out, rate-limited, or partial runs NEVER expire canonical jobs.
 * Historical jobs and {@code applications} records are never deleted or modified.
 */
@Service
public class JobLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(JobLifecycleService.class);

    private final JobRepository jobRepository;

    public JobLifecycleService(JobRepository jobRepository) {
        this.jobRepository = jobRepository;
    }

    /**
     * Marks ACTIVE jobs as EXPIRED when they have not been observed for 72 hours or have
     * passed their application deadline.
     *
     * @return number of jobs transitioned to EXPIRED
     */
    @Transactional
    public int expireStaleJobs(Instant evaluationTime) {
        Instant now = evaluationTime != null ? evaluationTime : Instant.now();
        Instant staleCutoff = now.minus(Job.EXPIRATION_STALENESS_THRESHOLD);

        Map<UUID, Job> candidates = new LinkedHashMap<>();
        for (Job job : jobRepository.findByStatusAndLastSeenAtBefore(JobStatus.ACTIVE, staleCutoff)) {
            candidates.put(job.getId(), job);
        }
        for (Job job : jobRepository.findByStatusAndApplicationDeadlineBefore(JobStatus.ACTIVE, now)) {
            candidates.put(job.getId(), job);
        }

        int expiredCount = 0;
        for (Job job : candidates.values()) {
            if (job.isEligibleForExpiration(now)) {
                job.markExpired(now);
                jobRepository.save(job);
                expiredCount++;
            }
        }
        if (expiredCount > 0) {
            log.info("Lifecycle sweep expired {} stale/past-deadline jobs at {}", expiredCount, now);
        }
        return expiredCount;
    }

    /**
     * Evaluates a single job's lifecycle eligibility against {@code evaluationTime}
     * (used by admin recheck operations).
     */
    @Transactional
    public Job recheckJob(UUID jobId, Instant evaluationTime) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));
        Instant now = evaluationTime != null ? evaluationTime : Instant.now();
        if (job.isEligibleForExpiration(now)) {
            job.markExpired(now);
            job = jobRepository.save(job);
        }
        return job;
    }
}
