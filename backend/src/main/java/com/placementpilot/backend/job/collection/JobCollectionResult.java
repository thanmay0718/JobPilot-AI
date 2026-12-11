package com.placementpilot.backend.job.collection;

/**
 * Aggregated outcome counters from processing a collection batch for a single {@code JobSource}.
 */
public record JobCollectionResult(
        int recordsCollected,
        int recordsCreated,
        int recordsUpdated,
        int recordsFailed,
        int duplicatesFlagged,
        int newJobs,
        int repostedJobs,
        int recordsMarkedInactive
) {
    public static JobCollectionResult empty() {
        return new JobCollectionResult(0, 0, 0, 0, 0, 0, 0, 0);
    }
}
