package com.placementpilot.backend.matching.entity;

/**
 * Lifecycle state for an automatic candidate-job matching evaluation record.
 */
public enum AutoMatchEvaluationStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    SKIPPED,
    RETRY_SCHEDULED,
    FAILED,
    SUPERSEDED
}
