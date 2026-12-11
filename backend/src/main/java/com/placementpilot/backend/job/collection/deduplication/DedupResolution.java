package com.placementpilot.backend.job.collection.deduplication;

import com.placementpilot.backend.job.entity.DedupDecision;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobSourceRecord;

/**
 * Result of resolving one raw observation against existing canonical jobs and source
 * records. Uncertain matches are flagged (never silently merged); the evidence string
 * preserves the reasoning for later review.
 */
public record DedupResolution(
        DedupDecision decision,
        Job job,
        JobSourceRecord existingRecord,
        String evidence) {
}
