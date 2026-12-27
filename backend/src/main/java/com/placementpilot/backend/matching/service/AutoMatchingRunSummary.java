package com.placementpilot.backend.matching.service;

/**
 * Operational counters emitted at the end of each automatic job matching cycle.
 * Contains no PII, resume content, or sensitive payloads.
 */
public record AutoMatchingRunSummary(
        int candidatesEvaluated,
        int jobsEvaluated,
        int eligibleCombinations,
        int matchesCalculated,
        int qualifiedMatches,
        int unchangedSkipped,
        int ineligibleSkipped,
        int staleReEvaluated,
        int failedEvaluations,
        int retriesScheduled,
        int obsoleteDiscarded,
        int staleProcessingRecovered,
        long durationMs
) {
}
