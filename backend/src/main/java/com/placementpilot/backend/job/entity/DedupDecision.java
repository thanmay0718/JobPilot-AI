package com.placementpilot.backend.job.entity;

/**
 * Explicit deduplication decision recorded on a job source observation.
 * Uncertain matches are never silently merged; they are flagged with evidence.
 */
public enum DedupDecision {
    NEW_JOB,
    EXISTING_JOB_UPDATED,
    SAME_SOURCE_OBSERVATION,
    POSSIBLE_DUPLICATE,
    REPOSTED_JOB,
    MANUAL_REVIEW_REQUIRED
}
